package com.ipvault

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.random.Random

class GameActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        WindowCompat.setDecorFitsSystemWindows(window, true)
        window.statusBarColor = android.graphics.Color.rgb(17, 24, 39)
        window.navigationBarColor = android.graphics.Color.rgb(17, 24, 39)
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility = 0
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
    val y: Float,
    val size: Float,
    val kind: Int,
    val speed: Float,
    val drift: Float,
    val rotation: Float,
    val spin: Float,
    val sway: Float,
    val phase: Float
)

@Composable
private fun CatchShapesGame(onOpenVault: () -> Unit) {
    val palette = listOf(Color(0xFFFF6B6B), Color(0xFFFFC857), Color(0xFF52D6C7), Color(0xFF6C8CFF), Color(0xFFB78CFF))
    val shapes = remember { mutableStateListOf<FallingShape>() }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var basketX by remember { mutableFloatStateOf(0.5f) }
    var score by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(0) }
    var lives by remember { mutableIntStateOf(3) }
    var best by remember { mutableIntStateOf(0) }
    var running by remember { mutableStateOf(false) }
    var started by remember { mutableStateOf(false) }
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
        if (!bannerClosed) while (true) {
            delay(15000)
            bannerIndex = (bannerIndex + 1) % 3
        }
    }

    // Frame-clock animation invalidates the Canvas every frame; no touch is needed to refresh it.
    LaunchedEffect(running, canvasSize) {
        if (running && canvasSize.width > 0 && canvasSize.height > 0) {
            var previousFrame = 0L
            while (running) {
                val frame = withFrameNanos { it }
                if (previousFrame == 0L) {
                    previousFrame = frame
                    continue
                }
                val dt = ((frame - previousFrame) / 1_000_000_000f).coerceIn(0f, 0.032f)
                previousFrame = frame
                spawnClock += (dt * 1000f).toInt()
                val width = canvasSize.width.toFloat()
                val height = canvasSize.height.toFloat()
                val difficulty = (score / 80).coerceAtMost(5)
                val spawnEvery = (760 - difficulty * 65).coerceAtLeast(420)
                if (spawnClock >= spawnEvery) {
                    spawnClock = 0
                    val itemSize = Random.nextInt(20, 43).toFloat()
                    val startX = Random.nextFloat() * (width - itemSize * 2) + itemSize
                    shapes.add(FallingShape(Random.nextInt(), startX, -itemSize, itemSize, Random.nextInt(5), (185 + difficulty * 42 + Random.nextInt(0, 125)).toFloat(), Random.nextFloat() * 260f - 130f, Random.nextFloat() * 360f, Random.nextFloat() * 440f - 220f, Random.nextFloat() * 95f + 18f, Random.nextFloat() * 6.28f))
                }
                val basketCenter = basketX * width
                val basketY = height - 58f
                val updated = ArrayList<FallingShape>(shapes.size)
                var missed = 0
                var caught = 0
                for (shape in shapes) {
                    val rawX = shape.x + shape.drift * dt + kotlin.math.sin((shape.y + shape.phase) * 0.012f) * shape.sway * dt
                    val nextX = rawX.coerceIn(shape.size, width - shape.size)
                    val nextDrift = if (rawX <= shape.size || rawX >= width - shape.size) -shape.drift else shape.drift
                    val moved = shape.copy(x = nextX, y = shape.y + shape.speed * dt, rotation = shape.rotation + shape.spin * dt, drift = nextDrift)
                    val isCaught = moved.y + moved.size >= basketY - 20f && moved.y <= basketY + 30f && abs(moved.x - basketCenter) < 108f
                    when {
                        isCaught -> caught++
                        moved.y - moved.size > height -> missed++
                        else -> updated.add(moved)
                    }
                }
                if (caught > 0) {
                    combo += caught
                    score += caught * (1 + (combo / 8).coerceAtMost(3))
                    if (score > best) {
                        best = score
                        context.getSharedPreferences("catch_shapes", 0).edit().putInt("best", best).apply()
                    }
                }
                if (missed > 0) {
                    combo = 0
                    lives = (lives - missed).coerceAtLeast(0)
                    if (lives == 0) running = false
                }
                shapes.clear()
                shapes.addAll(updated)
            }
        }
    }

    val titles = listOf("BUILD YOUR DREAM CITY", "CUTE CAT CHALLENGE", "COLLECT THE TREASURE")
    val subtitles = listOf("Create • Explore • Upgrade", "Play a little. Smile a lot.", "Find rewards and unlock levels")
    val gradients = listOf(
        listOf(Color(0xFF355CDE), Color(0xFF8A5CE6)),
        listOf(Color(0xFFFF8A5B), Color(0xFFFFC857)),
        listOf(Color(0xFF087F8C), Color(0xFF35B779))
    )
    val emojis = listOf("🏙️", "🐱", "💎")

    Column(Modifier.fillMaxSize().background(Color(0xFF111827)).statusBarsPadding().navigationBarsPadding()) {
        // Content starts below the Android status bar; keep a compact top HUD.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text("CATCH", color = Color(0xFF7CF7D4), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                Text("SHAPES", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                Text("MOVE FAST. CATCH EVERYTHING.", color = Color(0xFF8293B5), fontSize = 7.sp, letterSpacing = 1.2.sp)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("BEST  $best", color = Color(0xFFFFD166), fontSize = 12.sp, fontWeight = FontWeight.Black, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFF1C2942)).padding(horizontal = 12.dp, vertical = 7.dp))
                Text("SCORE  $score", color = Color(0xFF7CF7D4), fontSize = 15.sp, fontWeight = FontWeight.Black, modifier = Modifier.padding(top = 5.dp))
            }
        }

        Box(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp, vertical = 3.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF243B64), Color(0xFF17243D), Color(0xFF111827))))
                .onSizeChanged { canvasSize = it }
        ) {
            Canvas(Modifier.fillMaxSize().pointerInput(canvasSize) {
                detectDragGestures { change, _ ->
                    change.consume()
                    if (size.width > 0) basketX = (change.position.x / size.width).coerceIn(0.10f, 0.90f)
                }
            }) {
                val w = size.width
                val h = size.height
                for (i in 0 until 22) {
                    val x = ((i * 97) % w.toInt().coerceAtLeast(1)).toFloat()
                    val y = ((i * 151) % h.toInt().coerceAtLeast(1)).toFloat()
                    drawCircle(Color.White.copy(alpha = 0.18f), if (i % 4 == 0) 2f else 1f, Offset(x, y))
                }
                shapes.forEach { item ->
                    val color = palette[item.kind]
                    drawCircle(color.copy(alpha = 0.14f), item.size * 1.65f, Offset(item.x, item.y))
                    drawLine(color.copy(alpha = 0.28f), Offset(item.x - item.drift * 0.10f, item.y - item.size * 1.9f), Offset(item.x, item.y - item.size * 0.55f), strokeWidth = 3f)
                    rotate(item.rotation, Offset(item.x, item.y)) {
                    when (item.kind) {
                        0 -> drawCircle(color, item.size, Offset(item.x, item.y))
                        1 -> drawRect(color, Offset(item.x - item.size, item.y - item.size), Size(item.size * 2, item.size * 2))
                        2 -> drawRoundRect(color, Offset(item.x - item.size, item.y - item.size), Size(item.size * 2, item.size * 2), androidx.compose.ui.geometry.CornerRadius(9f))
                        3 -> {
                            val p = Path().apply { moveTo(item.x, item.y - item.size); lineTo(item.x + item.size, item.y + item.size); lineTo(item.x - item.size, item.y + item.size); close() }
                            drawPath(p, color)
                        }
                        else -> {
                            val p = Path().apply { moveTo(item.x, item.y - item.size); lineTo(item.x + item.size, item.y); lineTo(item.x, item.y + item.size); lineTo(item.x - item.size, item.y); close() }
                            drawPath(p, color)
                        }
                    }
                    drawCircle(Color.White.copy(alpha = 0.24f), item.size * 0.20f, Offset(item.x - item.size * 0.28f, item.y - item.size * 0.28f))
                    }
                }
                val bx = basketX * w
                val by = h - 58f
                drawRoundRect(Color(0x337CF7D4), Offset(bx - 112f, by - 22f), Size(224f, 48f), androidx.compose.ui.geometry.CornerRadius(18f))
                drawRoundRect(Color(0xFF7CF7D4), Offset(bx - 104f, by - 17f), Size(208f, 42f), androidx.compose.ui.geometry.CornerRadius(15f))
                drawRoundRect(Color(0xFF087F83), Offset(bx - 94f, by - 10f), Size(188f, 31f), androidx.compose.ui.geometry.CornerRadius(12f))
                drawRoundRect(Color(0xFFC4FFF1), Offset(bx - 112f, by - 25f), Size(224f, 9f), androidx.compose.ui.geometry.CornerRadius(5f))
            }

            Row(Modifier.align(Alignment.TopStart).padding(12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(3) { index -> Text(if (index < lives) "❤️" else "🖤", fontSize = 16.sp) }
            }
            if (!started) {
                Column(Modifier.fillMaxSize().background(Color(0xB8101827)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("✦  CATCH SHAPES  ✦", color = Color(0xFF7CF7D4), fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Catch the falling shapes. Don't let them drop!", color = Color(0xFFD1D5DB), fontSize = 12.sp)
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = {
                        shapes.clear(); score = 0; combo = 0; lives = 3; spawnClock = 0; basketX = 0.5f
                        started = true; running = true
                    }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD166), contentColor = Color(0xFF172033))) {
                        Text("PLAY", fontWeight = FontWeight.Black, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
                    }
                    Spacer(Modifier.height(10.dp))
                    Text("←  DRAG TO MOVE  →", color = Color(0xFF7CF7D4), fontSize = 9.sp, letterSpacing = 1.5.sp)
                }
            } else if (!running) {
                Column(Modifier.fillMaxSize().background(Color(0xCC101827)), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Text("RUN COMPLETE", color = Color(0xFFFF8B8B), fontSize = 26.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("YOUR SCORE  $score", color = Color(0xFFFFD166), fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(18.dp))
                    Button(onClick = {
                        shapes.clear(); score = 0; lives = 3; spawnClock = 0; basketX = 0.5f; running = true
                    }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD166), contentColor = Color(0xFF172033))) {
                        Text("PLAY AGAIN", fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("BEST  $best", color = Color.White.copy(alpha = 0.7f), fontSize = 11.sp)
                }
            } else {
                Text(if (combo >= 8) "✦  ${(combo / 8 + 1)}× COMBO  ✦" else "DRAG TO MOVE", Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp).clip(RoundedCornerShape(20.dp)).background(Color(0x66202F4B)).padding(horizontal = 14.dp, vertical = 7.dp), color = Color(0xFF9FFFE7), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
            }
        }

        if (!bannerClosed) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                    .height(62.dp).clip(RoundedCornerShape(13.dp))
                    .background(Brush.horizontalGradient(gradients[bannerIndex]))
                    .padding(horizontal = 9.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(emojis[bannerIndex], fontSize = 27.sp)
                Spacer(Modifier.width(8.dp))
                Column(Modifier.weight(1f)) {
                    Text(titles[bannerIndex], color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Black, maxLines = 1)
                    Text(subtitles[bannerIndex], color = Color.White.copy(alpha = 0.88f), fontSize = 8.sp, maxLines = 1)
                    Text("Ad  •  FEATURED", color = Color.White.copy(alpha = 0.72f), fontSize = 7.sp, letterSpacing = 0.5.sp)
                }
                // Both controls are transparent; Ad is intentionally smaller and quieter.
                Box(
                    Modifier.clickable {
                        val now = System.currentTimeMillis()
                        if (now - lastAdTap > 2200L) adTaps = 0
                        lastAdTap = now
                        adTaps++
                        if (adTaps >= 3) { adTaps = 0; onOpenVault() }
                    }.padding(horizontal = 4.dp, vertical = 3.dp)
                ) { Text("Ad", color = Color.White.copy(alpha = 0.78f), fontSize = 7.sp, fontWeight = FontWeight.Normal) }
                Spacer(Modifier.width(5.dp))
                Box(
                    Modifier.clickable { bannerClosed = true; adTaps = 0 }
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text("×", color = Color.White.copy(alpha = 0.78f), fontSize = 23.sp, fontWeight = FontWeight.Normal)
                }
            }
        } else {
            Spacer(Modifier.height(4.dp))
        }
    }
}
