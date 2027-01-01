package com.vinchord.player.ui.components

import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.vinchord.player.playback.UsbWarmupPhase
import com.vinchord.player.playback.UsbWarmupUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun UsbDacWarmupOverlay(
    state: UsbWarmupUiState,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val visible = state.phase != UsbWarmupPhase.IDLE
    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val onSurfaceColor = MaterialTheme.colorScheme.onSurface
    val mutedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val errorColor = MaterialTheme.colorScheme.error

    val animatedProgress by animateFloatAsState(
        targetValue = state.progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "dacWarmupProgress"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "dacWarmupPulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.86f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dacPulseScale"
    )
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.36f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dacPulseAlpha"
    )
    val sweepAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "dacSweep"
    )

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + scaleIn(initialScale = 0.94f, animationSpec = tween(240)),
        exit = fadeOut(tween(240)) + scaleOut(targetScale = 0.96f, animationSpec = tween(220)),
        modifier = modifier.fillMaxSize()
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.44f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            contentAlignment = Alignment.Center
        ) {
            QuietGlassSurface(
                shape = RoundedCornerShape(26.dp),
                shadowElevation = 16.dp,
                modifier = Modifier
                    .padding(horizontal = 28.dp)
                    .widthIn(max = 340.dp)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    val accent = when (state.phase) {
                        UsbWarmupPhase.FAILED -> errorColor
                        else -> primaryColor
                    }

                    Box(
                        modifier = Modifier.size(96.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = size.width / 2f
                            val cy = size.height / 2f
                            val baseR = size.minDimension * 0.36f

                            if (state.phase == UsbWarmupPhase.SETTLING || state.phase == UsbWarmupPhase.WARMING) {
                                // Concentric warm-up pulse ring
                                drawCircle(
                                    color = accent.copy(alpha = pulseAlpha),
                                    radius = baseR * pulseScale * 1.25f,
                                    center = Offset(cx, cy),
                                    style = Stroke(width = 2.dp.toPx())
                                )
                            }

                            // Subtle track ring
                            val trackR = baseR * 1.15f
                            drawCircle(
                                color = mutedColor.copy(alpha = 0.16f),
                                radius = trackR,
                                center = Offset(cx, cy),
                                style = Stroke(width = 3.5.dp.toPx())
                            )

                            // Precision clock-lock progress arc
                            val arcTopLeft = Offset(cx - trackR, cy - trackR)
                            val arcSize = Size(trackR * 2f, trackR * 2f)
                            drawArc(
                                color = accent,
                                startAngle = -90f,
                                sweepAngle = 360f * animatedProgress,
                                useCenter = false,
                                topLeft = arcTopLeft,
                                size = arcSize,
                                style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                            )

                            // Orbiting clock-lock indicator dot during active warm-up
                            if (state.phase == UsbWarmupPhase.SETTLING || state.phase == UsbWarmupPhase.WARMING) {
                                val rad = (sweepAngle - 90f) * (PI / 180.0)
                                val dotX = cx + (trackR * cos(rad)).toFloat()
                                val dotY = cy + (trackR * sin(rad)).toFloat()
                                drawCircle(
                                    color = accent,
                                    radius = 3.5.dp.toPx(),
                                    center = Offset(dotX, dotY)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = when (state.phase) {
                                    UsbWarmupPhase.READY -> Icons.Default.Check
                                    UsbWarmupPhase.FAILED -> Icons.Default.ErrorOutline
                                    else -> Icons.Default.Usb
                                },
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    val headline = when (state.phase) {
                        UsbWarmupPhase.SETTLING -> "Settling USB Bus…"
                        UsbWarmupPhase.WARMING -> "Warming Up DAC…"
                        UsbWarmupPhase.READY -> "DAC Ready"
                        UsbWarmupPhase.FAILED -> "USB DAC Unresponsive"
                        UsbWarmupPhase.IDLE -> ""
                    }
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = onSurfaceColor,
                        textAlign = TextAlign.Center
                    )

                    if (state.dacName.isNotBlank()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = state.dacName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = accent,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = state.detail.ifBlank {
                            "Locking DAC clock and bypassing Android's mixer for clean bit-perfect playback."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = mutedColor,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        color = accent,
                        trackColor = mutedColor.copy(alpha = 0.18f),
                        strokeCap = StrokeCap.Round,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(4.dp))
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                        Text(
                            text = if (state.phase == UsbWarmupPhase.FAILED || state.phase == UsbWarmupPhase.READY) "Dismiss" else "Hide",
                            style = MaterialTheme.typography.labelMedium,
                            color = mutedColor
                        )
                    }
                }
            }
        }
    }
}
