package com.vinchord.player.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.Motion
import androidx.compose.ui.graphics.graphicsLayer

@Composable
fun VinChordSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(1e-5f)
    val fraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    MinimalGlowProgressBar(
        progress = fraction,
        activeColor = MaterialTheme.colorScheme.onBackground,
        trackColor = MaterialTheme.colorScheme.surfaceVariant,
        glowColor = MaterialTheme.colorScheme.onBackground,
        onValueChange = { f ->
            if (enabled) {
                onValueChange((valueRange.start + f * span).coerceIn(valueRange.start, valueRange.endInclusive))
            }
        },
        onValueChangeFinished = {
            if (enabled) {
                onValueChangeFinished?.invoke()
            }
        },
        showThumb = true,
        modifier = modifier.graphicsLayer { alpha = if (enabled) 1f else 0.4f }
    )
}

@Composable
fun MinimalGlowProgressBar(
    progress: Float,
    activeColor: Color,
    trackColor: Color,
    glowColor: Color = activeColor,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    showThumb: Boolean = false,
    modifier: Modifier = Modifier
) {
    var isTouching by remember { mutableStateOf(false) }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    val latestOnValueChange by rememberUpdatedState(onValueChange)
    val latestOnValueChangeFinished by rememberUpdatedState(onValueChangeFinished)
    val clamped = progress.coerceIn(0f, 1f)

    val barHeightState = animateDpAsState(
        targetValue = if (isTouching) 7.5.dp else 3.5.dp,
        animationSpec = Motion.snappy(),
        label = "minimalBarHeight"
    )

    val tipGlowPaint = remember {
        android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    isTouching = true
                    if (hapticsEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    try {
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        latestOnValueChange((down.position.x / w).coerceIn(0f, 1f))

                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                break
                            }
                            change.consume()
                            latestOnValueChange((change.position.x / w).coerceIn(0f, 1f))
                        }
                    } finally {
                        isTouching = false
                        latestOnValueChangeFinished()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(24.dp)) {
            val w = size.width
            val cy = size.height / 2f
            val h = barHeightState.value.toPx()
            val cr = h / 2f
            val activeW = (w * clamped).coerceIn(0f, w)

            drawRoundRect(
                color = trackColor,
                topLeft = Offset(0f, cy - cr),
                size = Size(w, h),
                cornerRadius = CornerRadius(cr, cr)
            )

            if (activeW > 0.5f) {
                val trailWidth = (w * 0.24f).coerceAtMost(activeW)
                val trailStart = (activeW - trailWidth).coerceAtLeast(0f)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            activeColor.copy(alpha = 0.85f),
                            activeColor
                        ),
                        startX = 0f,
                        endX = activeW
                    ),
                    topLeft = Offset(0f, cy - cr),
                    size = Size(activeW, h),
                    cornerRadius = CornerRadius(cr, cr)
                )

                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            glowColor.copy(alpha = if (isTouching) 0.26f else 0.16f)
                        ),
                        startX = trailStart,
                        endX = activeW
                    ),
                    topLeft = Offset(trailStart, cy - h * 1.15f),
                    size = Size(activeW - trailStart, h * 2.3f),
                    cornerRadius = CornerRadius(h, h)
                )

                val glowR = (if (isTouching) 13.dp else 9.dp).toPx()
                val glowCenter = Offset(activeW, cy)
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glowColor.copy(alpha = if (isTouching) 0.48f else 0.32f),
                            glowColor.copy(alpha = if (isTouching) 0.16f else 0.09f),
                            Color.Transparent
                        ),
                        center = glowCenter,
                        radius = glowR
                    ),
                    radius = glowR,
                    center = glowCenter
                )

                drawCircle(
                    color = activeColor,
                    radius = cr * (if (isTouching) 1.18f else 1.05f),
                    center = Offset(activeW, cy)
                )
            }
            if (showThumb) {
                val thumbR = (if (isTouching) 8.5.dp else 7.dp).toPx()
                val thumbX = activeW.coerceIn(thumbR, (w - thumbR).coerceAtLeast(thumbR))
                val thumbCenter = Offset(thumbX, cy)
                drawCircle(
                    color = Color.Black.copy(alpha = 0.22f),
                    radius = thumbR + 1.5.dp.toPx(),
                    center = Offset(thumbX, cy + 1.dp.toPx())
                )
                drawCircle(
                    color = activeColor,
                    radius = thumbR,
                    center = thumbCenter
                )
                drawCircle(
                    color = trackColor,
                    radius = thumbR * 0.36f,
                    center = thumbCenter
                )
            }
        }
    }
}
