package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.AssistantStatus
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private val GoldWhiteCore = Color(0xFFFFF6CC)
private val GoldBright = Color(0xFFFFD54F)
private val GoldMolten = Color(0xFFFFB300)
private val GoldAmberDeep = Color(0xFFD97706)
private val GoldVoidCenter = Color(0xFF1A0F03)
private val GoldVoidEdge = Color(0xFF060300)

private data class GoldenShardSeed(
    val baseAngleDeg: Float,
    val radialRatio: Float,
    val twistRad: Float,
    val sizeWeight: Float,
    val phaseOffset: Float
)

private val SHARD_SEEDS = List(22) { idx ->
    GoldenShardSeed(
        baseAngleDeg = idx * (360f / 22f),
        radialRatio = 0.28f + ((idx * 37) % 62) / 100f,
        twistRad = ((idx % 5) - 2) * 0.42f,
        sizeWeight = 0.7f + ((idx * 19) % 60) / 100f,
        phaseOffset = idx * 0.55f
    )
}

/**
 * Golden Holographic Jarvis Neural Sphere:
 * - Shatters outward into swirling golden neural filaments & shards and smoothly
 *   assembles into a 3D rotating planetary wireframe sphere.
 * - Continuously spins its latitude/longitude lattice, glowing concentric core rings,
 *   and counter-tilted stardust orbital arcs.
 * - Dynamically pulses, ripples, and accelerates whenever Jarvis speaks, listens, or thinks.
 */
@Composable
fun JarvisOrb(
    status: AssistantStatus,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 112.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_gold_globe")

    // Shatter-to-globe scatter driver: 1f = shattered outward in fragments, 0f = locked golden globe
    val scatterAnim = remember { Animatable(1f) }
    var previousStatus by remember { mutableStateOf(status) }

    // Initial boot/appearance shatter -> swirl -> assemble into golden sphere
    LaunchedEffect(Unit) {
        scatterAnim.snapTo(1f)
        scatterAnim.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 1050, easing = FastOutSlowInEasing)
        )
    }

    // Whenever Jarvis wakes up from IDLE into speaking/listening/thinking, burst briefly & re-form globe
    LaunchedEffect(status) {
        val enteringActive = previousStatus == AssistantStatus.IDLE && status != AssistantStatus.IDLE
        previousStatus = status
        if (enteringActive) {
            scatterAnim.animateTo(
                targetValue = 0.62f,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
            )
            scatterAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 620, easing = FastOutSlowInEasing)
            )
        }
    }

    val hoverPhase by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "globe_hover"
    )

    val tiltSway by infiniteTransition.animateFloat(
        initialValue = -3.8f,
        targetValue = 3.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "globe_tilt"
    )

    val spinDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    AssistantStatus.THINKING -> 2100
                    AssistantStatus.SPEAKING -> 2800
                    AssistantStatus.LISTENING -> 3200
                    else -> 6400
                },
                easing = LinearEasing
            )
        ),
        label = "globe_spin"
    )

    val rippleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing)
        ),
        label = "voice_ripple"
    )

    val pulsePhase = (hoverPhase + 1f) * 0.5f

    val smoothedRms by animateFloatAsState(
        targetValue = when (status) {
            AssistantStatus.LISTENING -> rmsLevel.coerceAtLeast(0.26f)
            AssistantStatus.SPEAKING -> (0.46f + pulsePhase * 0.42f + rmsLevel * 0.25f).coerceIn(0.35f, 1f)
            AssistantStatus.THINKING -> 0.34f + pulsePhase * 0.22f
            AssistantStatus.AWAITING_CONFIRMATION -> 0.24f
            AssistantStatus.IDLE -> 0.08f
        },
        animationSpec = spring(stiffness = 340f),
        label = "globe_rms"
    )

    val primaryGlow by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.IDLE -> GoldMolten
            AssistantStatus.LISTENING -> Color(0xFFFFD740)
            AssistantStatus.THINKING -> Color(0xFFFFE57F)
            AssistantStatus.SPEAKING -> GoldBright
            AssistantStatus.AWAITING_CONFIRMATION -> Color(0xFFFF9100)
        },
        label = "globe_primary_glow"
    )

    val secondaryAccent by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.LISTENING -> Color(0xFF69F0AE) // subtle emerald energy spark on listen rim
            AssistantStatus.THINKING -> Color(0xFFFFAB00)
            AssistantStatus.SPEAKING -> GoldWhiteCore
            else -> GoldAmberDeep
        },
        label = "globe_secondary_accent"
    )

    val statusDescription = when (status) {
        AssistantStatus.IDLE -> "Tap to speak to Jarvis"
        AssistantStatus.LISTENING -> "Jarvis is listening, tap to stop"
        AssistantStatus.THINKING -> "Jarvis is thinking"
        AssistantStatus.SPEAKING -> "Jarvis is speaking, tap to stop"
        AssistantStatus.AWAITING_CONFIRMATION -> "Jarvis is awaiting your confirmation"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(orbSize)
            .clip(CircleShape)
            .testTag("jarvis_orb_button")
            .semantics { contentDescription = statusDescription }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = GoldBright),
                onClick = onClick
            )
    ) {
        Canvas(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    val activeMotionBoost = if (status == AssistantStatus.IDLE) 1f else 1.45f
                    val maxFloatPx = (orbSize.toPx() * 0.028f * activeMotionBoost).coerceIn(1.0f, 5.0f)
                    translationY = hoverPhase * maxFloatPx
                    val breath = 0.96f + pulsePhase * 0.045f + smoothedRms * 0.06f
                    scaleX = breath
                    scaleY = breath
                }
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            val scatter = scatterAnim.value.coerceIn(0f, 1f)
            val globeR = maxR * (0.76f - scatter * 0.14f)
            val strokeThin = (maxR * 0.036f).coerceIn(0.85.dp.toPx(), 2.2.dp.toPx())
            val strokeFine = (strokeThin * 0.62f).coerceAtLeast(0.65.dp.toPx())

            // 1. Deep obsidian space backdrop sphere so golden lattice gleams brightly on any theme
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        GoldVoidCenter,
                        GoldVoidEdge,
                        Color.Black
                    ),
                    center = center,
                    radius = globeR * 1.06f
                ),
                center = center,
                radius = globeR * 1.06f
            )

            // Outer golden atmospheric corona + dynamic speech/listen shockwave
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = 0.28f + smoothedRms * 0.28f),
                        secondaryAccent.copy(alpha = 0.12f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                center = center,
                radius = maxR
            )

            if (status == AssistantStatus.SPEAKING || status == AssistantStatus.LISTENING) {
                val waveR = globeR + (maxR - globeR) * rippleProgress
                val waveAlpha = (1f - rippleProgress) * (0.35f + smoothedRms * 0.45f)
                drawCircle(
                    color = secondaryAccent.copy(alpha = waveAlpha),
                    radius = waveR,
                    center = center,
                    style = Stroke(width = strokeFine * 1.3f)
                )
            }

            // 2. Rotating 3D Golden Earth Wireframe (Latitudes + Spinning Meridians)
            val assembleAlpha = (1f - scatter * 0.65f).coerceIn(0.2f, 1f)
            val globeTilt = when (status) {
                AssistantStatus.SPEAKING -> tiltSway * 1.6f + sin((spinDeg * 2f) * (PI / 180.0)).toFloat() * 3f
                AssistantStatus.THINKING -> tiltSway * 2.1f
                else -> tiltSway
            }
            rotate(degrees = 14f + globeTilt, pivot = center) {
                // Equatorial & latitude parallels
                listOf(0f, -0.44f, 0.44f).forEachIndexed { idx, latFactor ->
                    val yOffset = globeR * latFactor
                    val chordR = globeR * cos(latFactor * (PI / 2.2)).toFloat()
                    val latRy = chordR * 0.30f
                    drawOval(
                        color = primaryGlow.copy(alpha = (if (idx == 0) 0.72f else 0.44f) * assembleAlpha),
                        topLeft = Offset(center.x - chordR, center.y + yOffset - latRy),
                        size = Size(chordR * 2f, latRy * 2f),
                        style = Stroke(width = if (idx == 0) strokeThin * 0.85f else strokeFine)
                    )
                }

                // 5 spinning 3D longitude meridians sweeping across the golden planet
                for (m in 0 until 5) {
                    val lonRad = ((spinDeg + m * 36f) % 180f) * (PI / 180.0)
                    val rx = (globeR * abs(cos(lonRad)).toFloat()).coerceAtLeast(globeR * 0.04f)
                    val frontWeight = 0.35f + 0.50f * abs(sin(lonRad)).toFloat()
                    drawOval(
                        color = GoldBright.copy(alpha = frontWeight * assembleAlpha),
                        topLeft = Offset(center.x - rx, center.y - globeR),
                        size = Size(rx * 2f, globeR * 2f),
                        style = Stroke(width = strokeFine * (0.75f + 0.4f * frontWeight))
                    )
                }
            }

            // Outer golden planet boundary rim
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        GoldWhiteCore.copy(alpha = 0.90f * assembleAlpha),
                        GoldMolten.copy(alpha = 0.65f * assembleAlpha),
                        GoldAmberDeep.copy(alpha = 0.45f * assembleAlpha),
                        GoldBright.copy(alpha = 0.85f * assembleAlpha),
                        GoldWhiteCore.copy(alpha = 0.90f * assembleAlpha)
                    ),
                    center = center
                ),
                radius = globeR,
                center = center,
                style = Stroke(width = strokeThin * 1.15f)
            )

            // 3. Sweeping Broken Holographic Golden Gyro Rings (just like the reference image!)
            val ringOuterRx = globeR * (1.14f + scatter * 0.18f)
            val ringOuterRy = globeR * (0.58f + smoothedRms * 0.08f)
            rotate(degrees = 32f + spinDeg * 0.75f, pivot = center) {
                drawArc(
                    color = GoldBright.copy(alpha = 0.82f),
                    startAngle = 15f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringOuterRx, center.y - ringOuterRy),
                    size = Size(ringOuterRx * 2f, ringOuterRy * 2f),
                    style = Stroke(width = strokeThin * 0.9f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = GoldMolten.copy(alpha = 0.62f),
                    startAngle = 195f,
                    sweepAngle = 125f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringOuterRx, center.y - ringOuterRy),
                    size = Size(ringOuterRx * 2f, ringOuterRy * 2f),
                    style = Stroke(width = strokeFine, cap = StrokeCap.Round)
                )
            }
            rotate(degrees = -34f - spinDeg * 0.95f, pivot = center) {
                drawArc(
                    color = secondaryAccent.copy(alpha = 0.76f),
                    startAngle = 50f,
                    sweepAngle = 135f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringOuterRx, center.y - ringOuterRy),
                    size = Size(ringOuterRx * 2f, ringOuterRy * 2f),
                    style = Stroke(width = strokeThin * 0.8f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = GoldWhiteCore.copy(alpha = 0.65f),
                    startAngle = 230f,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - ringOuterRx, center.y - ringOuterRy),
                    size = Size(ringOuterRx * 2f, ringOuterRy * 2f),
                    style = Stroke(width = strokeFine, cap = StrokeCap.Round)
                )
            }

            // 4. Radiating Neural Spokes & Shatter/Converge Stardust Shards
            val spinDirectionRad = spinDeg * (PI / 180.0)
            SHARD_SEEDS.forEachIndexed { idx, seed ->
                val swirlTwist = scatter * (1.8f + seed.twistRad)
                val theta = seed.baseAngleDeg * (PI / 180.0) +
                    spinDirectionRad * (if (idx % 2 == 0) 0.45 else -0.32) +
                    swirlTwist

                // When scattered, filaments break outward toward maxR and converge back inside globeR
                val targetR = globeR * seed.radialRatio
                val burstR = maxR * (0.78f + (idx % 3) * 0.08f)
                val nodeR = targetR + (burstR - targetR) * scatter
                val nx = center.x + (nodeR * cos(theta)).toFloat()
                val ny = center.y + (nodeR * sin(theta)).toFloat()

                // Radiating golden filament spoke from core edge to stardust node
                val spokeStartR = globeR * (0.18f + scatter * 0.25f)
                val sx = center.x + (spokeStartR * cos(theta)).toFloat()
                val sy = center.y + (spokeStartR * sin(theta)).toFloat()
                val spokePulse = 0.35f + 0.45f * abs(sin(spinDirectionRad * 1.5 + seed.phaseOffset)).toFloat()

                if (idx % 2 == 0 || scatter > 0.08f) {
                    drawLine(
                        color = GoldMolten.copy(alpha = (spokePulse + smoothedRms * 0.3f).coerceAtMost(0.92f)),
                        start = Offset(sx, sy),
                        end = Offset(nx, ny),
                        strokeWidth = strokeFine * (0.7f + scatter * 0.6f),
                        cap = StrokeCap.Round
                    )
                }

                // Glowing golden shard / starlight particle node
                val particleRadius = (strokeThin * (0.58f + seed.sizeWeight * 0.38f + scatter * 0.45f))
                    .coerceIn(0.8.dp.toPx(), 2.8.dp.toPx())
                drawCircle(
                    color = if (idx % 3 == 0) GoldWhiteCore else GoldBright,
                    radius = particleRadius,
                    center = Offset(nx, ny)
                )
            }

            // 5. Concentric Blazing Molten-Gold Core (the iconic Jarvis matrix heart!)
            val coreScale = (1f + smoothedRms * 0.26f) * (1f - scatter * 0.35f)
            val coreOuterR = globeR * 0.34f * coreScale
            val coreMidR = globeR * 0.23f * coreScale
            val coreInnerR = globeR * 0.12f * coreScale

            // Core furnace glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        GoldWhiteCore.copy(alpha = 0.92f),
                        GoldMolten.copy(alpha = 0.65f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = coreOuterR * 1.45f
                ),
                radius = coreOuterR * 1.45f,
                center = center
            )

            // Outer core ring
            drawCircle(
                color = GoldBright.copy(alpha = 0.90f),
                radius = coreOuterR,
                center = center,
                style = Stroke(width = strokeThin * 1.05f)
            )
            // Mid spinning segmented core ring
            rotate(degrees = -spinDeg * 1.6f, pivot = center) {
                drawArc(
                    color = GoldWhiteCore,
                    startAngle = 0f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = Offset(center.x - coreMidR, center.y - coreMidR),
                    size = Size(coreMidR * 2f, coreMidR * 2f),
                    style = Stroke(width = strokeThin * 0.95f, cap = StrokeCap.Round)
                )
            }
            // Inner golden iris heart
            drawCircle(
                color = GoldWhiteCore.copy(alpha = 0.96f),
                radius = coreInnerR,
                center = center,
                style = Stroke(width = strokeFine * 1.1f)
            )
            drawCircle(
                color = primaryGlow.copy(alpha = 0.85f),
                radius = (coreInnerR * 0.45f).coerceAtLeast(1.0.dp.toPx()),
                center = center
            )
        }
    }
}
