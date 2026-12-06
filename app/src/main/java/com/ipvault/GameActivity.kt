package com.ipvault

import android.content.Intent
import android.os.Bundle
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.runtime.*
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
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
                CompositionLocalProvider(LocalTextStyle provides TextStyle(fontFamily = FontFamily.Serif)) {
                CatchShapesGame(onOpenVault = {
                    startActivity(Intent(this, MainActivity::class.java))
                })
                }
            }
        }
    }
}


private class ArcadeAudio {
    companion object { private const val RATE = 22050 }
    @Volatile private var musicOn = false
    private var musicTrack: AudioTrack? = null
    private var musicThread: Thread? = null

    fun startMusic() {
        if (musicOn) return
        musicOn = true
        val track = AudioTrack(
            AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT, 8192, AudioTrack.MODE_STREAM
        )
        musicTrack = track
        track.play()
        musicThread = Thread {
            val notes = floatArrayOf(261.63f, 329.63f, 392.00f, 523.25f, 392.00f, 329.63f, 293.66f, 440.00f)
            val samples = ShortArray(2048)
            var cursor = 0L
            while (musicOn) {
                for (i in samples.indices) {
                    val t = cursor.toDouble() / RATE
                    val noteIndex = ((t / 0.32).toInt() % notes.size)
                    val beat = t % 0.32
                    val envelope = (0.72 + 0.28 * sin(beat * Math.PI / 0.32)).toFloat()
                    val frequency = notes[noteIndex]
                    val fundamental = sin(2.0 * Math.PI * frequency * t)
                    val harmony = sin(2.0 * Math.PI * frequency * 1.5 * t) * 0.22
                    samples[i] = ((fundamental + harmony) * envelope * 2300.0).toInt().coerceIn(-32767, 32767).toShort()
                    cursor++
                }
                if (musicOn) track.write(samples, 0, samples.size)
            }
        }.apply { name = "CatchShapesMusic"; isDaemon = true; start() }
    }

    fun playPop() {
        val count = (RATE * 0.16f).toInt()
        val samples = ShortArray(count)
        var noise = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / RATE
            val decay = (1f - i.toFloat() / count).coerceAtLeast(0f)
            noise = noise * 0.72 + (Random.nextFloat() * 2f - 1f) * 0.28
            val thump = sin(2.0 * Math.PI * (190.0 - 105.0 * t) * t) * 0.65
            samples[i] = ((thump + noise * 0.8) * decay * decay * 14500.0).toInt().coerceIn(-32767, 32767).toShort()
        }
        val pop = AudioTrack(
            AudioManager.STREAM_MUSIC, RATE, AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT, samples.size * 2, AudioTrack.MODE_STATIC
        )
        pop.write(samples, 0, samples.size)
        pop.play()
        Thread {
            try { Thread.sleep(210) } catch (_: InterruptedException) {}
            try { pop.stop() } catch (_: Exception) {}
            pop.release()
        }.apply { isDaemon = true; start() }
    }

    fun release() {
        musicOn = false
        try { musicTrack?.pause(); musicTrack?.flush(); musicTrack?.release() } catch (_: Exception) {}
        musicTrack = null
        musicThread = null
    }
}

private data class BurstParticle(
    val x: Float, val y: Float, val vx: Float, val vy: Float,
    val life: Float, val color: Color, val radius: Float
)

private data class PopRing(val x: Float, val y: Float, val age: Float, val color: Color)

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
    val burstParticles = remember { mutableStateListOf<BurstParticle>() }
    val popRings = remember { mutableStateListOf<PopRing>() }
    val audio = remember { ArcadeAudio() }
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
    val ambience = rememberInfiniteTransition(label = "ambient-background")
    val backgroundPhase by ambience.animateFloat(initialValue = 0f, targetValue = 1f, animationSpec = infiniteRepeatable(animation = tween(14000, easing = LinearEasing), repeatMode = RepeatMode.Restart), label = "nebula-drift")
    val context = androidx.compose.ui.platform.LocalContext.current

    DisposableEffect(Unit) {
        audio.startMusic()
        onDispose { audio.release() }
    }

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
                val caughtShapes = ArrayList<FallingShape>()
                for (shape in shapes) {
                    val rawX = shape.x + shape.drift * dt + kotlin.math.sin((shape.y + shape.phase) * 0.012f) * shape.sway * dt
                    val nextX = rawX.coerceIn(shape.size, width - shape.size)
                    val nextDrift = if (rawX <= shape.size || rawX >= width - shape.size) -shape.drift else shape.drift
                    val moved = shape.copy(x = nextX, y = shape.y + shape.speed * dt, rotation = shape.rotation + shape.spin * dt, drift = nextDrift)
                    val isCaught = moved.y + moved.size >= basketY - 20f && moved.y <= basketY + 30f && abs(moved.x - basketCenter) < 108f
                    when {
                        isCaught -> { caught++; caughtShapes.add(moved) }
                        moved.y - moved.size > height -> missed++
                        else -> updated.add(moved)
                    }
                }
                if (caught > 0) {
                    caughtShapes.forEach { item ->
                        val color = palette[item.kind]
                        popRings.add(PopRing(item.x, item.y, 0f, color))
                        repeat(14) {
                            val angle = Random.nextFloat() * 6.28318f
                            val velocity = Random.nextFloat() * 150f + 65f
                            burstParticles.add(BurstParticle(
                                item.x, item.y, cos(angle) * velocity, sin(angle) * velocity,
                                Random.nextFloat() * 0.28f + 0.28f, color, Random.nextFloat() * 3.5f + 2f
                            ))
                        }
                        audio.playPop()
                    }
                    combo += caught
                    score += caught * (1 + (combo / 8).coerceAtMost(3))
                    if (score > best) {
                        best = score
                        context.getSharedPreferences("catch_shapes", 0).edit().putInt("best", best).apply()
                    }
                }
                val movedParticles = burstParticles.mapNotNull { p ->
                    val life = p.life - dt
                    if (life <= 0f) null else p.copy(
                        x = p.x + p.vx * dt,
                        y = p.y + p.vy * dt,
                        vx = p.vx * 0.985f,
                        vy = p.vy + 230f * dt,
                        life = life
                    )
                }
                burstParticles.clear()
                burstParticles.addAll(movedParticles)
                val movedRings = popRings.mapNotNull { ring ->
                    val age = ring.age + dt
                    if (age >= 0.30f) null else ring.copy(age = age)
                }
                popRings.clear()
                popRings.addAll(movedRings)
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
                Text("CATCH", color = Color(0xFF7CF7D4), fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp, fontFamily = FontFamily.Monospace)
                Text("SHAPES", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, fontFamily = FontFamily.Monospace)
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
                .background(Brush.verticalGradient(listOf(Color(0xFF30265F), Color(0xFF172D50), Color(0xFF101827))))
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
                // Atmospheric arcade backdrop: layered nebulae, orbit rings and a subtle grid.
                val driftX = kotlin.math.sin(backgroundPhase * 6.28318f) * w * 0.22f
                val driftY = kotlin.math.cos(backgroundPhase * 6.28318f) * h * 0.12f
                val nebulaOne = Offset(w * 0.18f + driftX, h * 0.20f + driftY)
                val nebulaTwo = Offset(w * 0.82f - driftX, h * 0.62f - driftY)
                drawCircle(Brush.radialGradient(listOf(Color(0xAA755BFF), Color(0x447A52D6), Color.Transparent), center = nebulaOne, radius = w * 0.82f), radius = w * 0.82f, center = nebulaOne)
                drawCircle(Brush.radialGradient(listOf(Color(0x8830E4D0), Color(0x333A8DCD), Color.Transparent), center = nebulaTwo, radius = w * 0.72f), radius = w * 0.72f, center = nebulaTwo)
                // Slow moving luminous ribbons and a field of twinkling stars.
                for (i in 0..4) {
                    val y = h * (0.18f + i * 0.17f) + kotlin.math.sin(backgroundPhase * 6.28318f + i) * 22f
                    drawLine(Brush.horizontalGradient(listOf(Color.Transparent, Color(0x5577E8FF), Color(0x447D72FF), Color.Transparent)), Offset(0f, y), Offset(w, y - 42f), strokeWidth = 2.2f)
                }
                for (i in 0 until 54) {
                    val x = ((i * 73) % w.toInt().coerceAtLeast(1)).toFloat()
                    val baseY = ((i * 137) % h.toInt().coerceAtLeast(1)).toFloat()
                    val y = (baseY + backgroundPhase * (h + 30f) * (0.25f + (i % 5) * 0.12f)) % h
                    val twinkle = 0.25f + 0.65f * (0.5f + 0.5f * kotlin.math.sin(backgroundPhase * 18f + i))
                    drawCircle(Color(0xFFB8F8FF).copy(alpha = twinkle), if (i % 7 == 0) 2.8f else 1.4f, Offset(x, y))
                }
                for (i in 0..3) {
                    val x = w * (0.18f + i * 0.22f) + kotlin.math.sin(backgroundPhase * 6.28318f + i * 2) * 24f
                    drawCircle(Color(0x4478F7E5), 35f + i * 8f, Offset(x, h * (0.25f + i * 0.16f)), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.5f))
                }
                for (i in 0..10) {
                    val y = h * 0.16f + i * h * 0.075f
                    drawLine(Color(0x12A7C9FF), Offset(0f, y), Offset(w, y), 1f)
                }
                for (i in 0..7) {
                    val x = i * w / 7f
                    drawLine(Color(0x0EA7C9FF), Offset(x, h * 0.12f), Offset(x, h), 1f)
                }
                drawCircle(Color(0x2257E7E0), w * 0.28f, Offset(w * 0.82f, h * 0.24f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f))
                drawCircle(Color(0x1857E7E0), w * 0.38f, Offset(w * 0.82f, h * 0.24f), style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1f))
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
                popRings.forEach { ring ->
                    val progress = (ring.age / 0.30f).coerceIn(0f, 1f)
                    drawCircle(
                        ring.color.copy(alpha = (1f - progress) * 0.9f),
                        8f + progress * 34f,
                        Offset(ring.x, ring.y),
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 4f * (1f - progress) + 0.5f)
                    )
                }
                burstParticles.forEach { particle ->
                    val alpha = (particle.life / 0.56f).coerceIn(0f, 1f)
                    drawCircle(particle.color.copy(alpha = alpha), particle.radius * alpha, Offset(particle.x, particle.y))
                    drawCircle(Color.White.copy(alpha = alpha * 0.7f), particle.radius * 0.35f * alpha, Offset(particle.x, particle.y))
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
                Column(
                    Modifier.fillMaxSize().background(Color(0x55071325)).padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("✦  ARCADE EDITION  ✦", color = Color(0xFFFFD166), fontSize = 10.sp, letterSpacing = 4.sp, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(8.dp))
                    Text("CATCH", color = Color.White, fontSize = 47.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, fontFamily = FontFamily.Cursive)
                    Text("SHAPES", color = Color(0xFF78F8DC), fontSize = 47.sp, fontWeight = FontWeight.Black, letterSpacing = 1.sp, fontFamily = FontFamily.Cursive)
                    Spacer(Modifier.height(8.dp))
                    Text("THE SKY IS FALLING. CATCH YOUR CHANCE.", color = Color(0xFFD4E4FF), fontSize = 9.sp, letterSpacing = 1.sp)
                    Spacer(Modifier.height(28.dp))
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xDD263B69), Color(0xDD15535A))))
                            .border(1.dp, Color(0x887CF7D4), RoundedCornerShape(22.dp))
                            .padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("TOP SCORE", color = Color(0xFFB8CBE8), fontSize = 9.sp, letterSpacing = 1.5.sp)
                            Text("$best", color = Color(0xFFFFD166), fontSize = 27.sp, fontWeight = FontWeight.Bold)
                        }
                        Box(Modifier.width(1.dp).height(42.dp).background(Color(0x667CF7D4)))
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("STARTING LIVES", color = Color(0xFFB8CBE8), fontSize = 9.sp, letterSpacing = 1.sp)
                            Text("♥  ♥  ♥", color = Color(0xFFFF8999), fontSize = 19.sp)
                        }
                    }
                    Spacer(Modifier.height(28.dp))
                    Box(
                        Modifier.fillMaxWidth(0.90f).height(62.dp).clip(RoundedCornerShape(20.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFD5FFF5), Color(0xFF62EBCF), Color(0xFF18B99F))))
                            .border(2.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(20.dp))
                            .clickable {
                                shapes.clear(); score = 0; combo = 0; lives = 3; spawnClock = 0; basketX = 0.5f
                                started = true; running = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("▶   LET'S PLAY", color = Color(0xFF082D38), fontSize = 17.sp, fontWeight = FontWeight.Black, letterSpacing = 1.6.sp)
                    }
                    Spacer(Modifier.height(15.dp))
                    Text("SWIPE TO MOVE  ·  CATCH TO SCORE", color = Color(0xFFB8D7E9), fontSize = 9.sp, letterSpacing = 1.3.sp)
                }
            } else if (!running) {
                Column(
                    Modifier.fillMaxSize().background(Color(0xCC081426)).padding(horizontal = 25.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("✦  GAME OVER  ✦", color = Color(0xFFFF8999), fontSize = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 3.sp, fontFamily = FontFamily.Monospace)
                    Spacer(Modifier.height(12.dp))
                    Text("NICE TRY!", color = Color.White, fontSize = 37.sp, fontWeight = FontWeight.Black, fontFamily = FontFamily.Cursive)
                    Text("EVERY ROUND MAKES YOU BETTER", color = Color(0xFFB8CBE8), fontSize = 9.sp, letterSpacing = 1.2.sp)
                    Spacer(Modifier.height(26.dp))
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xDD263B69), Color(0xDD15434F))))
                            .border(1.dp, Color(0x887CF7D4), RoundedCornerShape(24.dp))
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text("YOUR SCORE", color = Color(0xFFB8CBE8), fontSize = 10.sp, letterSpacing = 2.sp)
                        Text("$score", color = Color(0xFFFFD166), fontSize = 48.sp, fontWeight = FontWeight.Black)
                        Spacer(Modifier.height(9.dp))
                        Box(Modifier.fillMaxWidth(0.72f).height(1.dp).background(Color(0x557CF7D4)))
                        Spacer(Modifier.height(9.dp))
                        Text("PERSONAL BEST     $best", color = Color(0xFF9FFFE7), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(25.dp))
                    Box(
                        Modifier.fillMaxWidth(0.90f).height(58.dp).clip(RoundedCornerShape(18.dp))
                            .background(Brush.verticalGradient(listOf(Color(0xFFD5FFF5), Color(0xFF62EBCF), Color(0xFF18B99F))))
                            .border(2.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(18.dp))
                            .clickable {
                                shapes.clear(); score = 0; combo = 0; lives = 3; spawnClock = 0; basketX = 0.5f; running = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("↻   PLAY AGAIN", color = Color(0xFF082D38), fontSize = 15.sp, fontWeight = FontWeight.Black, letterSpacing = 1.3.sp)
                    }
                    Spacer(Modifier.height(12.dp))
                    Box(
                        Modifier.fillMaxWidth(0.90f).height(48.dp).clip(RoundedCornerShape(16.dp))
                            .background(Color(0xAA192B4A))
                            .border(1.dp, Color(0x887D9DCA), RoundedCornerShape(16.dp))
                            .clickable { shapes.clear(); score = 0; combo = 0; lives = 3; spawnClock = 0; basketX = 0.5f; started = false; running = false },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("⌂   MAIN MENU", color = Color(0xFFD8E8FF), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    }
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
