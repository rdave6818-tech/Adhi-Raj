package com.example.ui.screens

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.VolumeOff
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.remote.FirestoreGameScore
import com.example.ui.UiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

private enum class ArcadePhase {
    TITLE,
    PLAYING,
    PAUSED,
    GAME_OVER
}

private enum class EnemyKind {
    DRONE,
    DASHER,
    SPLITTER
}

private data class ArcadeEnemy(
    val id: Int,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val radius: Float,
    val kind: EnemyKind,
    var windupSec: Float,
    var hitFlashSec: Float = 0f
)

private data class ArcadeParticle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val color: Color,
    val size: Float
)

@Composable
fun ArcadeGameScreen(
    showMenuButton: Boolean,
    onOpenDrawer: () -> Unit,
    onBackToChat: () -> Unit,
    scoresState: UiState<List<FirestoreGameScore>>,
    onRecordScore: (score: Long, wave: Long) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBackToChat() }

    val soundEngine = remember { ProceduralSoundEngine() }
    val scope = rememberCoroutineScope()

    DisposableEffect(soundEngine) {
        onDispose { soundEngine.release() }
    }

    var phase by remember { mutableStateOf(ArcadePhase.TITLE) }
    var muted by remember { mutableStateOf(false) }

    var score by remember { mutableLongStateOf(0L) }
    var wave by remember { mutableIntStateOf(1) }
    var lives by remember { mutableIntStateOf(3) }
    var pulseCharge by remember { mutableFloatStateOf(1f) }
    var shieldAngle by remember { mutableFloatStateOf(-PI.toFloat() / 2f) }
    var shakeAmount by remember { mutableFloatStateOf(0f) }
    var pulseWaveRadius by remember { mutableFloatStateOf(-1f) }

    val enemies = remember { mutableStateListOf<ArcadeEnemy>() }
    val particles = remember { mutableStateListOf<ArcadeParticle>() }

    val bestCloudScore = remember(scoresState) {
        (scoresState as? UiState.Success)?.data?.maxOfOrNull { it.score } ?: 0L
    }
    var localBest by remember { mutableLongStateOf(0L) }
    val displayBest = maxOf(bestCloudScore, localBest)

    fun playSfx(freqHz: Double, durationMs: Int, sweepHz: Double = freqHz) {
        if (!muted) {
            scope.launch(Dispatchers.Default) {
                soundEngine.playTone(freqHz, sweepHz, durationMs)
            }
        }
    }

    fun startNewRun() {
        enemies.clear()
        particles.clear()
        score = 0L
        wave = 1
        lives = 3
        pulseCharge = 1f
        pulseWaveRadius = -1f
        shakeAmount = 0f
        phase = ArcadePhase.PLAYING
        playSfx(440.0, 90, 760.0)
    }

    // 60 FPS frame loop
    LaunchedEffect(phase) {
        if (phase != ArcadePhase.PLAYING) return@LaunchedEffect
        var lastNanos = 0L
        var spawnTimer = 0.6f
        var hitstopTimer = 0f
        var nextId = 1
        var elapsed = 0f

        while (phase == ArcadePhase.PLAYING) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dt = ((frameNanos - lastNanos) / 1_000_000_000f).coerceAtMost(0.05f)
                lastNanos = frameNanos

                if (hitstopTimer > 0f) {
                    hitstopTimer = (hitstopTimer - dt).coerceAtLeast(0f)
                    return@withFrameNanos
                }

                elapsed += dt
                wave = 1 + (elapsed / 14f).toInt()
                pulseCharge = (pulseCharge + dt * 0.14f).coerceAtMost(1f)
                shakeAmount = (shakeAmount - dt * 28f).coerceAtLeast(0f)

                if (pulseWaveRadius >= 0f) {
                    pulseWaveRadius += dt * 1.9f
                    if (pulseWaveRadius > 1.25f) pulseWaveRadius = -1f
                }

                // Spawn enemies along outer normalized perimeter (normalized arena 0..1 with center 0.5,0.5)
                spawnTimer -= dt
                if (spawnTimer <= 0f) {
                    val spawnInterval = (1.35f - wave * 0.08f).coerceAtLeast(0.42f)
                    spawnTimer = spawnInterval
                    val angle = Random.nextFloat() * (2f * PI.toFloat())
                    val spawnDist = 0.62f
                    val ex = 0.5f + cos(angle) * spawnDist
                    val ey = 0.5f + sin(angle) * spawnDist
                    val kind = when {
                        wave >= 3 && Random.nextFloat() < 0.25f -> EnemyKind.SPLITTER
                        wave >= 2 && Random.nextFloat() < 0.35f -> EnemyKind.DASHER
                        else -> EnemyKind.DRONE
                    }
                    val speed = when (kind) {
                        EnemyKind.DRONE -> 0.16f + wave * 0.014f
                        EnemyKind.DASHER -> 0.27f + wave * 0.018f
                        EnemyKind.SPLITTER -> 0.13f + wave * 0.012f
                    }
                    val dirX = 0.5f - ex
                    val dirY = 0.5f - ey
                    val len = hypot(dirX, dirY).coerceAtLeast(0.001f)
                    enemies += ArcadeEnemy(
                        id = nextId++,
                        x = ex,
                        y = ey,
                        vx = (dirX / len) * speed,
                        vy = (dirY / len) * speed,
                        radius = if (kind == EnemyKind.SPLITTER) 0.036f else 0.025f,
                        kind = kind,
                        windupSec = if (kind == EnemyKind.DASHER) 0.45f else 0f
                    )
                }

                val toRemove = mutableListOf<ArcadeEnemy>()
                val spawnedFragments = mutableListOf<ArcadeEnemy>()
                val shieldArcRadius = 0.135f
                val shieldHalfSpan = 0.62f

                for (enemy in enemies) {
                    if (enemy.hitFlashSec > 0f) enemy.hitFlashSec -= dt
                    if (enemy.windupSec > 0f) {
                        enemy.windupSec -= dt
                    } else {
                        enemy.x += enemy.vx * dt
                        enemy.y += enemy.vy * dt
                    }

                    val dx = enemy.x - 0.5f
                    val dy = enemy.y - 0.5f
                    val dist = hypot(dx, dy)

                    // Pulse shockwave check
                    if (pulseWaveRadius > 0f && dist <= pulseWaveRadius + enemy.radius) {
                        toRemove += enemy
                        score += 35L * wave
                        repeat(10) {
                            val pa = Random.nextFloat() * 2f * PI.toFloat()
                            val ps = 0.15f + Random.nextFloat() * 0.25f
                            particles += ArcadeParticle(
                                enemy.x, enemy.y, cos(pa) * ps, sin(pa) * ps,
                                0.35f, 0.35f, Color(0xFF38BDF8), 7f
                            )
                        }
                        continue
                    }

                    // Orbital Shield deflection check
                    if (dist in (shieldArcRadius - enemy.radius)..(shieldArcRadius + enemy.radius)) {
                        val enemyAngle = atan2(dy, dx)
                        var diff = enemyAngle - shieldAngle
                        while (diff > PI) diff -= (2 * PI).toFloat()
                        while (diff < -PI) diff += (2 * PI).toFloat()
                        if (kotlin.math.abs(diff) <= shieldHalfSpan) {
                            toRemove += enemy
                            score += if (enemy.kind == EnemyKind.DASHER) 40L else 20L
                            pulseCharge = (pulseCharge + 0.12f).coerceAtMost(1f)
                            hitstopTimer = 0.042f
                            shakeAmount = 6f
                            playSfx(520.0, 55, 880.0)
                            repeat(12) {
                                val pa = Random.nextFloat() * 2f * PI.toFloat()
                                val ps = 0.18f + Random.nextFloat() * 0.3f
                                particles += ArcadeParticle(
                                    enemy.x, enemy.y, cos(pa) * ps, sin(pa) * ps,
                                    0.38f, 0.38f, Color(0xFF22D3EE), 6f
                                )
                            }
                            if (enemy.kind == EnemyKind.SPLITTER) {
                                val baseAng = atan2(dy, dx)
                                listOf(-0.45f, 0.45f).forEach { offset ->
                                    val fragAng = baseAng + offset
                                    val sx = 0.5f + cos(fragAng) * 0.34f
                                    val sy = 0.5f + sin(fragAng) * 0.34f
                                    spawnedFragments += ArcadeEnemy(
                                        id = nextId++,
                                        x = sx,
                                        y = sy,
                                        vx = -cos(fragAng) * 0.21f,
                                        vy = -sin(fragAng) * 0.21f,
                                        radius = 0.018f,
                                        kind = EnemyKind.DRONE,
                                        windupSec = 0.2f
                                    )
                                }
                            }
                            continue
                        }
                    }

                    // Core impact check
                    if (dist <= 0.068f + enemy.radius) {
                        toRemove += enemy
                        lives -= 1
                        shakeAmount = 18f
                        hitstopTimer = 0.055f
                        playSfx(190.0, 140, 85.0)
                        repeat(18) {
                            val pa = Random.nextFloat() * 2f * PI.toFloat()
                            val ps = 0.2f + Random.nextFloat() * 0.35f
                            particles += ArcadeParticle(
                                0.5f, 0.5f, cos(pa) * ps, sin(pa) * ps,
                                0.45f, 0.45f, Color(0xFFF43F5E), 8f
                            )
                        }
                        if (lives <= 0) {
                            phase = ArcadePhase.GAME_OVER
                            if (score > localBest) localBest = score
                            if (score > 0L) onRecordScore(score, wave.toLong())
                            break
                        }
                    }
                }

                enemies.removeAll(toRemove)
                enemies.addAll(spawnedFragments)

                val deadParticles = mutableListOf<ArcadeParticle>()
                for (p in particles) {
                    p.x += p.vx * dt
                    p.y += p.vy * dt
                    p.life -= dt
                    if (p.life <= 0f) deadParticles += p
                }
                particles.removeAll(deadParticles)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF060913))
    ) {
        // Fullscreen interactive game canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(phase) {
                    detectDragGestures { change, _ ->
                        if (phase == ArcadePhase.PLAYING) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            shieldAngle = atan2(change.position.y - cy, change.position.x - cx)
                        }
                    }
                }
                .testTag("arcade_game_canvas")
        ) {
            val minDim = size.minDimension
            val cx = size.width / 2f + (if (shakeAmount > 0.5f) (Random.nextFloat() - 0.5f) * shakeAmount else 0f)
            val cy = size.height / 2f + (if (shakeAmount > 0.5f) (Random.nextFloat() - 0.5f) * shakeAmount else 0f)

            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xFF0F1B33), Color(0xFF060913)),
                    center = Offset(cx, cy),
                    radius = minDim * 0.72f
                )
            )

            // Subtle arena grid rings
            listOf(0.135f, 0.28f, 0.44f).forEach { r ->
                drawCircle(
                    color = Color(0x1E38BDF8),
                    radius = r * minDim,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2f)
                )
            }

            // Expanding pulse shockwave
            if (pulseWaveRadius > 0f) {
                drawCircle(
                    color = Color(0xAA38BDF8),
                    radius = pulseWaveRadius * minDim,
                    center = Offset(cx, cy),
                    style = Stroke(width = 10f)
                )
            }

            // Central Aether Core
            val coreColor = when {
                lives >= 3 -> Color(0xFF38BDF8)
                lives == 2 -> Color(0xFFF59E0B)
                else -> Color(0xFFF43F5E)
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, coreColor, Color.Transparent),
                    center = Offset(cx, cy),
                    radius = 0.085f * minDim
                ),
                radius = 0.085f * minDim,
                center = Offset(cx, cy)
            )

            // Orbital Deflector Arc
            val shieldPxRadius = 0.135f * minDim
            val sweepDeg = Math.toDegrees(1.24).toFloat()
            val startDeg = Math.toDegrees(shieldAngle.toDouble()).toFloat() - sweepDeg / 2f
            drawArc(
                color = Color(0xFF22D3EE),
                startAngle = startDeg,
                sweepAngle = sweepDeg,
                useCenter = false,
                topLeft = Offset(cx - shieldPxRadius, cy - shieldPxRadius),
                size = androidx.compose.ui.geometry.Size(shieldPxRadius * 2f, shieldPxRadius * 2f),
                style = Stroke(width = 14f, cap = StrokeCap.Round)
            )

            // Enemies
            enemies.forEach { enemy ->
                val ex = cx + (enemy.x - 0.5f) * minDim
                val ey = cy + (enemy.y - 0.5f) * minDim
                val er = enemy.radius * minDim
                val eColor = when {
                    enemy.windupSec > 0f -> Color(0xFFFDE047)
                    enemy.kind == EnemyKind.DASHER -> Color(0xFFF43F5E)
                    enemy.kind == EnemyKind.SPLITTER -> Color(0xFFA855F7)
                    else -> Color(0xFFFB923C)
                }
                if (enemy.windupSec > 0f) {
                    drawLine(
                        color = Color(0x55FDE047),
                        start = Offset(ex, ey),
                        end = Offset(cx, cy),
                        strokeWidth = 3f
                    )
                }
                drawCircle(
                    color = eColor,
                    radius = er,
                    center = Offset(ex, ey)
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.65f),
                    radius = er * 0.4f,
                    center = Offset(ex, ey)
                )
            }

            // Particle bursts
            particles.forEach { p ->
                val px = cx + (p.x - 0.5f) * minDim
                val py = cy + (p.y - 0.5f) * minDim
                val alpha = (p.life / p.maxLife).coerceIn(0f, 1f)
                drawCircle(
                    color = p.color.copy(alpha = alpha),
                    radius = p.size * alpha,
                    center = Offset(px, py)
                )
            }
        }

        // Translucent Top HUD
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showMenuButton) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xCC0F172A),
                        border = BorderStroke(1.dp, Color(0x4438BDF8))
                    ) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("arcade_drawer_button")
                        ) {
                            Icon(Icons.Filled.Menu, contentDescription = "Open navigation drawer", tint = Color.White)
                        }
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color(0x4438BDF8))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("SCORE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                            Text(
                                "$score",
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column {
                            Text("WAVE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                            Text("W$wave", style = MaterialTheme.typography.titleMedium, color = Color(0xFF38BDF8))
                        }
                        Column {
                            Text("CORE", style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                            Text(
                                "♥".repeat(lives.coerceAtLeast(0)),
                                style = MaterialTheme.typography.titleMedium,
                                color = Color(0xFFF43F5E)
                            )
                        }
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xCC0F172A),
                    border = BorderStroke(1.dp, Color(0x4438BDF8))
                ) {
                    IconButton(onClick = { muted = !muted }) {
                        Icon(
                            imageVector = if (muted) Icons.Outlined.VolumeOff else Icons.Outlined.VolumeUp,
                            contentDescription = if (muted) "Unmute sound effects" else "Mute sound effects",
                            tint = Color.White
                        )
                    }
                }
                if (phase == ArcadePhase.PLAYING || phase == ArcadePhase.PAUSED) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xCC0F172A),
                        border = BorderStroke(1.dp, Color(0x4438BDF8))
                    ) {
                        IconButton(
                            onClick = {
                                phase = if (phase == ArcadePhase.PLAYING) ArcadePhase.PAUSED else ArcadePhase.PLAYING
                            },
                            modifier = Modifier.testTag("arcade_pause_button")
                        ) {
                            Icon(
                                imageVector = if (phase == ArcadePhase.PLAYING) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (phase == ArcadePhase.PLAYING) "Pause game" else "Resume game",
                                tint = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Bottom Pulse Shockwave Trigger (only visible during active play)
        if (phase == ArcadePhase.PLAYING) {
            Button(
                onClick = {
                    if (pulseCharge >= 0.99f) {
                        pulseCharge = 0f
                        pulseWaveRadius = 0.08f
                        shakeAmount = 14f
                        playSfx(260.0, 180, 920.0)
                    }
                },
                enabled = pulseCharge >= 0.99f,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFF0284C7),
                    disabledContainerColor = Color(0x991E293B)
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 18.dp)
                    .height(50.dp)
                    .testTag("arcade_pulse_button")
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text(
                    text = if (pulseCharge >= 0.99f) "RELEASE PULSE SHOCKWAVE" else "CHARGING ${(pulseCharge * 100).toInt()}%"
                )
            }
        }

        // Title / Pause / Game Over Overlays
        if (phase != ArcadePhase.PLAYING) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x99030712)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF0F172A),
                    border = BorderStroke(1.dp, Color(0x6638BDF8)),
                    modifier = Modifier
                        .padding(24.dp)
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        when (phase) {
                            ArcadePhase.TITLE -> {
                                Text(
                                    text = "AETHER PULSE",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Color.White
                                )
                                Text(
                                    text = "Drag anywhere around the core to aim your orbital deflector shield. Release charged Pulse Shockwaves to clear incoming swarms.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFCBD5E1)
                                )
                                if (displayBest > 0L) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color(0xFF1E293B)
                                    ) {
                                        Text(
                                            text = "Cloud Best: $displayBest",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = Color(0xFF38BDF8),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                                Button(
                                    onClick = { startNewRun() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("arcade_start_button")
                                ) {
                                    Text("Launch Arena")
                                }
                            }

                            ArcadePhase.PAUSED -> {
                                Text(
                                    text = "PAUSED",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color.White
                                )
                                Text(
                                    text = "Score: $score • Wave $wave",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFF94A3B8)
                                )
                                Button(
                                    onClick = { phase = ArcadePhase.PLAYING },
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Resume")
                                }
                                OutlinedButton(
                                    onClick = { startNewRun() },
                                    modifier = Modifier.fillMaxWidth().height(48.dp)
                                ) {
                                    Text("Restart")
                                }
                            }

                            ArcadePhase.GAME_OVER -> {
                                Text(
                                    text = "CORE BREACHED",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = Color(0xFFF43F5E)
                                )
                                Text(
                                    text = "Final Score: $score  •  Reached Wave $wave",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White
                                )
                                Text(
                                    text = "Cloud Best: $displayBest",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color(0xFF38BDF8)
                                )
                                Button(
                                    onClick = { startNewRun() },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(50.dp)
                                        .testTag("arcade_retry_button")
                                ) {
                                    Text("Play Again")
                                }
                            }

                            ArcadePhase.PLAYING -> Unit
                        }
                    }
                }
            }
        }
    }
}

private class ProceduralSoundEngine {
    private val sampleRate = 22050

    fun playTone(startFreqHz: Double, endFreqHz: Double, durationMs: Int) {
        val sampleCount = (sampleRate * durationMs) / 1000
        if (sampleCount <= 0) return
        val buffer = ShortArray(sampleCount)
        var phase = 0.0
        for (i in 0 until sampleCount) {
            val t = i.toDouble() / sampleCount
            val freq = startFreqHz + (endFreqHz - startFreqHz) * t
            val env = (1.0 - t) * (1.0 - t)
            phase += 2.0 * PI * freq / sampleRate
            buffer[i] = (sin(phase) * env * 9000.0).toInt().toShort()
        }
        runCatching {
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(buffer.size * 2)
                .build()
            track.write(buffer, 0, buffer.size)
            track.play()
            Thread.sleep(durationMs.toLong() + 25L)
            track.release()
        }
    }

    fun release() = Unit
}
