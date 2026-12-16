package com.vinchord.player.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pill transport button (Previous / Next):
 * - Tap always skips to previous/next track.
 * - Hold animates a smooth directional fill sweep and invokes the configured hold action.
 */
@Composable
fun HoldFillSkipButton(
    icon: ImageVector,
    contentDescription: String,
    fillLeftToRight: Boolean,
    onTap: () -> Unit,
    onHoldStart: () -> Unit,
    onHoldRepeat: () -> Unit,
    onHoldEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnHoldStart by rememberUpdatedState(onHoldStart)
    val latestOnHoldRepeat by rememberUpdatedState(onHoldRepeat)
    val latestOnHoldEnd by rememberUpdatedState(onHoldEnd)

    val fillAnim = remember { Animatable(0f) }
    var isHolding by remember { mutableStateOf(false) }

    val baseBg = MaterialTheme.colorScheme.surfaceVariant
    val fillBg = MaterialTheme.colorScheme.primary
    val baseIconColor = MaterialTheme.colorScheme.onBackground
    val filledIconColor = MaterialTheme.colorScheme.onPrimary

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = baseBg,
        modifier = modifier
            .width(84.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(28.dp))
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    var holdTriggered = false
                    val holdJob = scope.launch {
                        delay(220L)
                        holdTriggered = true
                        isHolding = true
                        if (hapticsEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        launch {
                            fillAnim.animateTo(
                                targetValue = 1f,
                                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                            )
                        }
                        latestOnHoldStart()
                        while (isActive) {
                            delay(420L)
                            latestOnHoldRepeat()
                        }
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) break
                            change.consume()
                        }
                    } finally {
                        holdJob.cancel()
                        if (holdTriggered) {
                            isHolding = false
                            latestOnHoldEnd()
                            scope.launch {
                                fillAnim.animateTo(
                                    targetValue = 0f,
                                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                )
                            }
                        } else {
                            latestOnTap()
                        }
                    }
                }
            }
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            val f = fillAnim.value
            if (f > 0.001f) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val fillW = size.width * f
                    val left = if (fillLeftToRight) 0f else size.width - fillW
                    drawRect(
                        color = fillBg,
                        topLeft = Offset(left, 0f),
                        size = Size(fillW, size.height)
                    )
                }
            }
            val iconTint = lerp(baseIconColor, filledIconColor, f.coerceIn(0f, 1f))
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.width(26.dp).height(26.dp)
            )
        }
    }
}
