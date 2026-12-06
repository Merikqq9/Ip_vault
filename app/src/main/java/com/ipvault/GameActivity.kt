package com.ipvault

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

class GameActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        window.statusBarColor = android.graphics.Color.rgb(17, 24, 39)
        window.navigationBarColor = android.graphics.Color.rgb(17, 24, 39)
        setContent {
            MaterialTheme {
                CatchShapesGame(onOpenVault = {
                    startActivity(Intent(this, MainActivity::class.java))
                })
            }
        }
    }
}

private data class FallingShape(
    val id: Int,
    val x: Float,
    var y: Float,
    val size: Float,
    val kind: Int,
    val speed: Float
)

@Composable
private fun CatchShapesGame(onOpenVault: () -> Unit) {
    val palette = listOf(
        Color(0xFFFF6B6B), Color(0xFFFFC857), Color(0xFF52D6C7),
        Color(0xFF6C8CFF), Color(0xFFB78CFF)
    )
    val shapes = remember { mutableStateListOf<FallingShape>() }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var basketX by remember { mutableFloatStateOf(0.5f) }
    var score by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(3) }
    var best by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(true) }
    var bannerClosed by remember { mutableStateOf(false) }
    var bannerIndex by remember { mutableIntStateOf(0) }
    var adTaps by remember { mutableIntStateOf(0) }
    var lastAdTap by remember { mutableLongStateOf(0L) }
    var spawnClock by remember { mutableIntStateOf(0) }

    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) {
        best = context.getSharedPreferences("catch_shapes", 0).getInt("best", 0)
    }
    LaunchedEffect(bannerClosed) {
        if (!bannerClosed) {
            while (true) {
                delay(8000)
                bannerIndex = (bannerIndex + 1) % 3
            }
        }
    }
    LaunchedEffect(running, canvasSize) {
        if (running && canvasSize.width > 0 && canvasSize.height > 0) {
            var last = System.nanoTime()
            while (running) {
                delay(16)
                val now = System.nanoTime()
                val dt = ((now - last) / 1_000_000_000f).coerceIn(0f, 0.04f)
                last = now
                spawnClock += 16
                val width = canvasSize.width.toFloat()
                val height = canvasSize.height.toFloat()
                val difficulty = (score / 80).coerceAtMost(5)
                val spawnEvery = (720 - difficulty * 65).coerceAtLeast(360)
                if (spawnClock >= spawnEvery) {
                    spawnClock = 0
                    val size = (24..36).random().toFloat()
                    shapes.add(
                        FallingShape(
                            id = Random.nextInt(),
                            x = Random.nextFloat() * (width - size * 2) + size,
                            y = -size,
                            size = size,
                            kind = Random.nextInt(5),
                            speed = (240 + difficulty * 45 + Random.nextInt(0, 100)).toFloat()
                        )
                    )
                }
                val basketCenter = basketX * width
                val basketY = height - 58f
                val iterator = shapes.iterator()
                while (iterator.hasNext()) {
                    val shape = iterator.next()
                    shape.y += shape.speed * dt
                    val caught = shape.y + shape.size >= basketY - 18f &&
                        shape.y <= basketY + 28f &&
                        abs(shape.x - basketCenter) < 62f
                    if (caught) {
                        score += 1
                        if (score > best) {
                            best = score
                            context.getSharedPreferences("catch_shapes", 0).edit().putInt("best", best).apply()
                        }
                        iterator.remove()
                    } else if (shape.y - shape.size > height) {
                        iterator.remove()
                        lives -= 1
                        if (lives <= 0) {
                            running = false
                            break
                        }
                    }
                }
            }
        }
    }

    val bannerTitles = listOf("BUILD YOUR DREAM CITY", "CUTE CAT CHALLENGE", "COLLECT THE TREASURE")
    val bannerSubtitles = listOf("Create • Explore • Upgrade", "Play a little. Smile a lot.", "Find rewards and unlock levels")
    val bannerGradients = listOf(
        listOf(Color(0xFF355CDE), Color(0xFF8A5CE6)),
        listOf(Color(0xFFFF8A5B), Color(0xFFFFC857)),
        listOf(Color(0xFF087F8C), Color(0xFF35B779))
    )
    val bannerEmojis = listOf("🏙️", "🐱", "💎")

    Column(
        modifier = Modifier.fillMaxSize().background(Color(0xFF111827))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("CATCH SHAPES", color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Text("MOVE • CATCH • BEAT YOUR RECORD", color = Color(0xFF9CA3AF), fontSize = 9.sp, letterSpacing = 1.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("BEST  $best", color = Color(0xFFFFD166), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("SCORE  $score", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }

        Box(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF243B64), Color(0xFF17243D), Color(0xFF111827))))
                .onSizeChanged { canvasSize = it }
        ) {
            Canvas(
                modifier = Modifier.fillMaxSize().pointerInput(canvasSize) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        if (size.width > 0) basketX = (change.position.x / size.width).coerceIn(0.10f, 0.90f)
                    }
                }
            ) {
                val w = size.width
                val h = size.height
                // Soft decorative stars
                for (i in 0 until 34) {
                    val x = ((i * 97) % w.toInt().coerceAtLeast(1)).toFloat()
                    val y = ((i * 151) % h.toInt().coerceAtLeast(1)).toFloat()
                    drawCircle(Color.White.copy(alpha = 0.22f), radius = if (i % 4 == 0) 2.2f else 1.1f, center = Offset(x, y))
                }
                shapes.forEach { shape ->
                    val color = palette[shape.kind]
                    when (shape.kind) {
                        0 -> drawCircle(color, shape.size, Offset(shape.x, shape.y))
                        1 -> drawRect(color, Offset(shape.x - shape.size, shape.y - shape.size), Size(shape.size * 2, shape.size * 2))
                        2 -> drawRoundRect(color, Offset(shape.x - shape.size, shape.y - shape.size), Size(shape.size * 2, shape.size * 2), androidx.compose.ui.geometry.CornerRadius(9f))
                        3 -> {
                            val p = Path().apply {
                                moveTo(shape.x, shape.y - shape.size)
                                lineTo(shape.x + shape.size, shape.y + shape.size)
                                lineTo(shape.x - shape.size, shape.y + shape.size)
                                close()
                            }
                            drawPath(p, color)
                        }
                        else -> {
                            val p = Path().apply {
                                moveTo(shape.x, shape.y - shape.size)
                                lineTo(shape.x + shape.size, shape.y)
                                lineTo(shape.x, shape.y + shape.size)
                                lineTo(shape.x - shape.size, shape.y)
                                close()
                            }
                            drawPath(p, color)
                        }
                    }
                    drawCircle(Color.White.copy(alpha = 0.22f), shape.size * 0.22f, Offset(shape.x - shape.size * 0.28f, shape.y - shape.size * 0.28f))
                }
                val bx = basketX * w
                val by = h - 58f
                drawRoundRect(Color(0xFFFFD166), Offset(bx - 55f, by - 15f), Size(110f, 34f), androidx.compose.ui.geometry.CornerRadius(10f))
                drawRoundRect(Color(0xFFFFA62B), Offset(bx - 48f, by - 8f), Size(96f, 24f), androidx.compose.ui.geometry.CornerRadius(8f))
                drawRoundRect(Color(0xFFFFD166), Offset(bx - 60f, by - 21f), Size(120f, 8f), androidx.compose.ui.geometry.CornerRadius(5f))
            }

            Row(
                modifier = Modifier.align(Alignment.TopStart).padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                repeat(3) { index ->
                    Text(if (index < lives) "❤️" else "🖤", fontSize = 17.sp)
                }
            }
            Text("DRAG TO MOVE", modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), color = Color.White.copy(alpha = 0.55f), fontSize = 10.sp, letterSpacing = 2.sp)

            if (!running) {
                Column(
                    modifier = Modifier.fillMaxSize().background(Color(0xCC101827)),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("GAME OVER", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Black)
                    Spacer(Modifier.height(8.dp))
                    Text("YOUR SCORE  $score", color = Color(0xFFFFD166), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = {
                            shapes.clear()
                            score = 0
                            lives = 3
                            spawnClock = 0
                            basketX = 0.5f
                            running = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD166), contentColor = Color(0xFF172033))
                    ) { Text("PLAY AGAIN", fontWeight = FontWeight.Bold) }
                }
            }
        }

        if (!bannerClosed) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp)
                    .height(100.dp).clip(RoundedCornerShape(18.dp))
                    .background(Brush.horizontalGradient(bannerGradients[bannerIndex]))
                    .padding(start = 13.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(bannerEmojis[bannerIndex], fontSize = 38.sp)
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(bannerTitles[bannerIndex], color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Black, maxLines = 1)
                    Text(bannerSubtitles[bannerIndex], color = Color.White.copy(alpha = 0.88f), fontSize = 9.sp, maxLines = 1)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Ad", color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(4.dp)).background(Color.Black.copy(alpha = 0.22f)).padding(horizontal = 5.dp, vertical = 2.dp))
                        Spacer(Modifier.width(7.dp))
                        Text("FEATURED", color = Color.White.copy(alpha = 0.78f), fontSize = 8.sp, letterSpacing = 1.sp)
                    }
                }
                Button(
                    onClick = {
                        val now = System.currentTimeMillis()
                        if (now - lastAdTap > 2200L) adTaps = 0
                        lastAdTap = now
                        adTaps += 1
                        if (adTaps >= 3) {
                            adTaps = 0
                            onOpenVault()
                        }
                    },
                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 8.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF172033)),
                    shape = RoundedCornerShape(10.dp)
                ) { Text("Ad", fontSize = 12.sp, fontWeight = FontWeight.Black) }
                Spacer(Modifier.width(4.dp))
                Text(
                    "×", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Light,
                    modifier = Modifier.padding(horizontal = 4.dp).clip(CircleShape).pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                if (event.changes.any { it.pressed }) {
                                    bannerClosed = true
                                    adTaps = 0
                                    break
                                }
                            }
                        }
                    }
                )
            }
        } else {
            Spacer(Modifier.height(10.dp))
        }
    }
}
