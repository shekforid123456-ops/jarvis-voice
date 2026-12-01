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
import com.example.ui.theme.DaylightAmber
import com.example.ui.theme.DaylightCyan
import com.example.ui.theme.DaylightCyanDeep
import com.example.ui.theme.DaylightEmerald
import com.example.ui.theme.JarvisCyanGlow
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun JarvisOrb(
    status: AssistantStatus,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 112.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "jarvis_orb_anim")

    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_phase"
    )

    val rotationDeg by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (status == AssistantStatus.THINKING) 1800 else 8000,
                easing = LinearEasing
            )
        ),
        label = "rotation_deg"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = if (status == AssistantStatus.LISTENING) rmsLevel else 0f,
        animationSpec = spring(stiffness = 380f),
        label = "smoothed_rms"
    )

    val primaryAccent by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.IDLE -> DaylightCyan
            AssistantStatus.LISTENING -> DaylightEmerald
            AssistantStatus.THINKING -> JarvisCyanGlow
            AssistantStatus.SPEAKING -> DaylightCyan
            AssistantStatus.AWAITING_CONFIRMATION -> DaylightAmber
        },
        label = "orb_primary_color"
    )

    val deepAccent by animateColorAsState(
        targetValue = when (status) {
            AssistantStatus.IDLE -> DaylightCyanDeep
            AssistantStatus.LISTENING -> Color(0xFF0F766E)
            AssistantStatus.THINKING -> DaylightCyan
            AssistantStatus.SPEAKING -> DaylightEmerald
            AssistantStatus.AWAITING_CONFIRMATION -> Color(0xFFB45309)
        },
        label = "orb_deep_color"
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
            val dynamicBoost = smoothedRms * maxR * 0.14f
            val breathe = pulsePhase * maxR * 0.055f

            // Soft crisp ambient halo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryAccent.copy(alpha = 0.24f + smoothedRms * 0.18f),
                        primaryAccent.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR
                ),
                center = center,
                radius = maxR
            )

            // Crisp outer acoustic pulse ring
            val outerRingR = maxR * 0.78f + breathe + dynamicBoost
            drawCircle(
                color = primaryAccent.copy(alpha = 0.26f),
                radius = outerRingR,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )

            // Clean rotating jewel orbital arc
            val arcR = maxR * 0.72f + dynamicBoost * 0.6f
            val arcTopLeft = Offset(center.x - arcR, center.y - arcR)
            val arcSize = Size(arcR * 2f, arcR * 2f)
            drawArc(
                color = primaryAccent.copy(alpha = 0.80f),
                startAngle = rotationDeg,
                sweepAngle = 82f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
            )
            drawArc(
                color = deepAccent.copy(alpha = 0.45f),
                startAngle = rotationDeg + 180f,
                sweepAngle = 60f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
            )

            // Clean inner white-halo cushion ring
            val cushionR = maxR * 0.56f + dynamicBoost * 0.35f
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = cushionR,
                center = center
            )

            // Crisp jewel-gradient sphere core
            val coreRadius = maxR * 0.49f + dynamicBoost * 0.30f
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        primaryAccent,
                        deepAccent
                    ),
                    start = Offset(center.x - coreRadius, center.y - coreRadius),
                    end = Offset(center.x + coreRadius, center.y + coreRadius)
                ),
                radius = coreRadius,
                center = center
            )

            // Soft orbiting sparkle dot
            val dotAngle = Math.toRadians(rotationDeg.toDouble())
            val dotR = maxR * 0.72f + dynamicBoost * 0.6f
            drawCircle(
                color = primaryAccent,
                radius = 3.2.dp.toPx(),
                center = Offset(
                    center.x + (dotR * cos(dotAngle)).toFloat(),
                    center.y + (dotR * sin(dotAngle)).toFloat()
                )
            )

            // Glossy top-left sheen
            val glintR = coreRadius * 0.74f
            drawArc(
                color = Color.White.copy(alpha = 0.48f),
                startAngle = -145f,
                sweepAngle = 64f,
                useCenter = false,
                topLeft = Offset(center.x - glintR, center.y - glintR),
                size = Size(glintR * 2f, glintR * 2f),
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        val iconSize = (orbSize * 0.28f).coerceIn(18.dp, 36.dp)
        Icon(
            imageVector = centerIcon,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}
