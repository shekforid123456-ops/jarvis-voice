package com.example.ui.components

import androidx.compose.animation.animateColorAsState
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.AssistantStatus
import com.example.ui.theme.JarvisAmber
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisCyanGlow
import com.example.ui.theme.JarvisEmerald
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisOrb(
    status: AssistantStatus,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 152.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_orb_anim")

    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_phase"
    )

    val rotationDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.THINKING) 2200 else 9000,
                easing = LinearEasing
            )
        ),
        label = "rotation_deg"
    )

    val counterRotationDeg by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.THINKING) 3200 else 13000,
                easing = LinearEasing
            )
        ),
        label = "counter_rotation_deg"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = if (status == AssistantStatus.LISTENING) rmsLevel else 0f,
        animationSpec = spring(stiffness = 380f),
        label = "smoothed_rms"
    )

    val primaryAccent by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.IDLE -> JarvisCyan
            AssistantStatus.LISTENING -> JarvisEmerald
            AssistantStatus.THINKING -> JarvisCyanGlow
            AssistantStatus.SPEAKING -> JarvisCyan
            AssistantStatus.AWAITING_CONFIRMATION -> JarvisAmber
        },
        label = "orb_primary_color"
    )

    val secondaryAccent by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.IDLE -> Color(0xFF0284C7)
            AssistantStatus.LISTENING -> JarvisCyan
            AssistantStatus.THINKING -> Color(0xFF38BDF8)
            AssistantStatus.SPEAKING -> JarvisEmerald
            AssistantStatus.AWAITING_CONFIRMATION -> Color(0xFFFB923C)
        },
        label = "orb_secondary_color"
    )

    val statusDescription = when (status) {
        AssistantStatus.IDLE -> "Tap to speak to Jarvis"
        AssistantStatus.LISTENING -> "Jarvis is listening, tap to stop"
        AssistantStatus.THINKING -> "Jarvis is thinking"
        AssistantStatus.SPEAKING -> "Jarvis is speaking, tap to stop"
        AssistantStatus.AWAITING_CONFIRMATION -> "Jarvis is awaiting your confirmation"
    }

    val centerIcon = when (status) {
        AssistantStatus.IDLE -> Icons.Rounded.Mic
        AssistantStatus.LISTENING -> Icons.Rounded.GraphicEq
        AssistantStatus.THINKING -> Icons.Rounded.AutoAwesome
        AssistantStatus.SPEAKING -> Icons.Rounded.GraphicEq
        AssistantStatus.AWAITING_CONFIRMATION -> Icons.Rounded.QuestionAnswer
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
                indication = ripple(bounded = true, color = primaryAccent),
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val maxR = size.minDimension / 2f
            val dynamicBoost = smoothedRms * maxR * 0.16f
            val breathe = pulsePhase * maxR * 0.06f

            // Outer ambient halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.28f + smoothedRms * 0.18f),
                        primaryAccent.copy(alpha = 0.06f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                center = center,
                radius = maxR
            )

            // Outer acoustic ring
            val outerRingR = maxR * 0.74f + breathe + dynamicBoost
            drawCircle(
                color = primaryAccent.copy(alpha = 0.30f),
                radius = outerRingR,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )

            // Dual counter-rotating HUD arcs
            val outerArcR = maxR * 0.80f + dynamicBoost * 0.65f
            val outerArcOffset = Offset(center.x - outerArcR, center.y - outerArcR)
            val outerArcSize = Size(outerArcR * 2f, outerArcR * 2f)
            drawArc(
                color = primaryAccent.copy(alpha = 0.72f),
                startAngle = rotationDeg,
                sweepAngle = 72f,
                useCenter = false,
                topLeft = outerArcOffset,
                size = outerArcSize,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = secondaryAccent.copy(alpha = 0.55f),
                startAngle = rotationDeg + 180f,
                sweepAngle = 54f,
                useCenter = false,
                topLeft = outerArcOffset,
                size = outerArcSize,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            )

            val innerArcR = maxR * 0.54f + breathe * 0.4f
            val innerArcOffset = Offset(center.x - innerArcR, center.y - innerArcR)
            val innerArcSize = Size(innerArcR * 2f, innerArcR * 2f)
            drawArc(
                color = secondaryAccent.copy(alpha = 0.65f),
                startAngle = counterRotationDeg,
                sweepAngle = 105f,
                useCenter = false,
                topLeft = innerArcOffset,
                size = innerArcSize,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )

            // Rotating segmented HUD arc dots
            val orbitRadius = maxR * 0.63f + dynamicBoost * 0.5f
            val dotCount = 12
            for (i in 0 until dotCount) {
                val angleRad = Math.toRadians((rotationDeg + i * (360f / dotCount)).toDouble())
                val dx = center.x + (orbitRadius * cos(angleRad)).toFloat()
                val dy = center.y + (orbitRadius * sin(angleRad)).toFloat()
                val dotRadius = if (i % 3 == 0) 3.dp.toPx() else 1.8.dp.toPx()
                drawCircle(
                    color = if (i % 2 == 0) primaryAccent.copy(alpha = 0.85f) else secondaryAccent.copy(alpha = 0.55f),
                    radius = dotRadius,
                    center = Offset(dx, dy)
                )
            }

            // Inner glowing core
            val coreRadius = maxR * 0.44f + dynamicBoost * 0.35f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.94f),
                        secondaryAccent.copy(alpha = 0.78f),
                        primaryAccent.copy(alpha = 0.25f)
                    ),
                    center = center,
                    radius = coreRadius
                ),
                radius = coreRadius,
                center = center
            )

            // Specular core rim highlight
            drawCircle(
                color = Color.White.copy(alpha = 0.28f),
                radius = coreRadius * 0.96f,
                center = center,
                style = Stroke(width = 1.2.dp.toPx())
            )
        }

        Icon(
            imageVector = centerIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.size(34.dp)
        )
    }
}
