package com.example.ui.components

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.engine.AssistantStatus
import com.example.ui.theme.AmberNotice
import com.example.ui.theme.AzureGlow
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPulse
import com.example.ui.theme.DeepSurface
import com.example.ui.theme.ElevatedSurface
import com.example.ui.theme.TealSpeaking

@Composable
fun VoiceOrb(
    status: AssistantStatus,
    rmsLevel: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    orbSize: Dp = 188.dp
) {
    val infinite = rememberInfiniteTransition(label = "orb_transition")

    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    is AssistantStatus.Processing -> 1800
                    is AssistantStatus.ActiveListening -> 3600
                    is AssistantStatus.WakeListening -> 8000
                    is AssistantStatus.Speaking -> 3000
                    else -> 12000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_rotation"
    )

    val breath by infinite.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (status) {
                    is AssistantStatus.Speaking -> 650
                    is AssistantStatus.ActiveListening -> 750
                    is AssistantStatus.Processing -> 900
                    else -> 2600
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )

    val animatedRms by animateFloatAsState(
        targetValue = if (status is AssistantStatus.ActiveListening) rmsLevel else 0f,
        animationSpec = spring(stiffness = 280f, dampingRatio = 0.72f),
        label = "orb_rms"
    )

    val primaryGlow = when (status) {
        is AssistantStatus.ActiveListening -> CyanPulse
        is AssistantStatus.Speaking -> TealSpeaking
        is AssistantStatus.Processing -> AzureGlow
        is AssistantStatus.PermissionNeeded -> AmberNotice
        is AssistantStatus.Unavailable -> CoralAlert
        is AssistantStatus.WakeListening -> CyanPulse.copy(alpha = 0.78f)
        AssistantStatus.Idle -> AzureGlow.copy(alpha = 0.65f)
    }

    val secondaryGlow = when (status) {
        is AssistantStatus.Speaking -> CyanPulse
        is AssistantStatus.ActiveListening -> TealSpeaking
        is AssistantStatus.PermissionNeeded -> AmberNotice.copy(alpha = 0.5f)
        is AssistantStatus.Unavailable -> CoralAlert.copy(alpha = 0.5f)
        else -> AzureGlow
    }

    val icon = when (status) {
        is AssistantStatus.ActiveListening -> Icons.Rounded.GraphicEq
        is AssistantStatus.Speaking -> Icons.Rounded.VolumeUp
        is AssistantStatus.PermissionNeeded -> Icons.Rounded.MicOff
        is AssistantStatus.Unavailable -> Icons.Rounded.MicOff
        is AssistantStatus.Processing -> Icons.Rounded.Stop
        else -> Icons.Rounded.Mic
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(orbSize)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = primaryGlow),
                onClick = onClick
            )
            .testTag("assistant_orb_button"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = size.minDimension
            val center = Offset(size.width / 2f, size.height / 2f)
            val baseRadius = minDim * 0.36f
            val voiceBoost = animatedRms * (minDim * 0.085f)
            val ringRadius = (baseRadius * breath) + voiceBoost

            // Halo radial suave de fundo
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryGlow.copy(alpha = if (status is AssistantStatus.ActiveListening) 0.38f else 0.22f),
                        secondaryGlow.copy(alpha = 0.09f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.50f
                ),
                radius = minDim * 0.50f,
                center = center
            )

            // Núcleo escuro vitrificado estilo Echo/Alexa
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(ElevatedSurface, DeepSurface),
                    center = Offset(center.x, center.y - baseRadius * 0.2f),
                    radius = baseRadius * 1.1f
                ),
                radius = baseRadius * 0.90f,
                center = center
            )

            // Anel orbital animado
            val strokePx = (minDim * 0.032f).coerceAtLeast(4f)
            rotate(degrees = rotation, pivot = center) {
                val topLeft = Offset(center.x - ringRadius, center.y - ringRadius)
                val arcSize = Size(ringRadius * 2f, ringRadius * 2f)

                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            primaryGlow,
                            secondaryGlow,
                            primaryGlow.copy(alpha = 0.25f),
                            primaryGlow
                        ),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = if (status is AssistantStatus.Processing) 250f else 360f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )

                // Segundo arco fino para profundidade
                if (status is AssistantStatus.ActiveListening ||
                    status is AssistantStatus.Speaking ||
                    status is AssistantStatus.WakeListening
                ) {
                    val outerRadius = (ringRadius + strokePx * 2.1f).coerceAtMost(minDim * 0.48f)
                    val outerTopLeft = Offset(center.x - outerRadius, center.y - outerRadius)
                    val outerSize = Size(outerRadius * 2f, outerRadius * 2f)
                    drawArc(
                        color = secondaryGlow.copy(alpha = if (status is AssistantStatus.WakeListening) 0.35f else 0.55f),
                        startAngle = 35f,
                        sweepAngle = 115f,
                        useCenter = false,
                        topLeft = outerTopLeft,
                        size = outerSize,
                        style = Stroke(width = strokePx * 0.48f, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = primaryGlow.copy(alpha = if (status is AssistantStatus.WakeListening) 0.28f else 0.5f),
                        startAngle = 215f,
                        sweepAngle = 90f,
                        useCenter = false,
                        topLeft = outerTopLeft,
                        size = outerSize,
                        style = Stroke(width = strokePx * 0.48f, cap = StrokeCap.Round)
                    )
                }
            }
        }

        Icon(
            imageVector = icon,
            contentDescription = stringResource(R.string.cd_assistant_orb),
            tint = when (status) {
                is AssistantStatus.Idle -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> primaryGlow
            },
            modifier = Modifier.size(orbSize * 0.24f)
        )
    }
}
