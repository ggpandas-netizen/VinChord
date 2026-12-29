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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.Motion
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
    liquidGlass: Boolean = false,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    val latestOnTap by rememberUpdatedState(onTap)
    val latestOnHoldStart by rememberUpdatedState(onHoldStart)
    val latestOnHoldRepeat by rememberUpdatedState(onHoldRepeat)
    val latestOnHoldEnd by rememberUpdatedState(onHoldEnd)

    val motionPrefs = LocalMotionPrefs.current
    val lowPower = motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    val latestLowPower by rememberUpdatedState(lowPower)
    val fillAnim = remember { Animatable(0f) }
    val pressScale = remember { Animatable(1f) }
    var isHolding by remember { mutableStateOf(false) }

    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val surfaceStyle = LocalGlassSurfaceStyle.current
    val useLiquidGlass = liquidGlass || surfaceStyle == GlassSurfaceStyle.GLASSMORPHISM
    val useFrostedGlass = !useLiquidGlass && surfaceStyle == GlassSurfaceStyle.FROSTED
    val pillShape = RoundedCornerShape(28.dp)
    val baseBg = when {
        useLiquidGlass -> if (isDarkSurface) Color(0xFF121620).copy(alpha = 0.46f) else Color.White.copy(alpha = 0.38f)
        useFrostedGlass -> if (isDarkSurface) Color(0xFF181C26).copy(alpha = 0.64f) else Color(0xFFF3EFE6).copy(alpha = 0.72f)
        else -> MaterialTheme.colorScheme.surfaceVariant
    }
    val fillBg = MaterialTheme.colorScheme.primary
    val baseIconColor = MaterialTheme.colorScheme.onBackground
    val filledIconColor = MaterialTheme.colorScheme.onPrimary

    Surface(
        shape = pillShape,
        color = baseBg,
        modifier = modifier
            .width(84.dp)
            .height(52.dp)
            .graphicsLayer {
                val s = pressScale.value
                if (s != 1f) {
                    scaleX = s
                    scaleY = s
                }
            }
            .clip(pillShape)
            .then(
                when {
                    useLiquidGlass -> Modifier.liquidGlassRimOverlay(
                        shape = pillShape,
                        isDarkSurface = isDarkSurface,
                        rimWidth = 1.1.dp,
                        rainbowIntensity = 0.28f
                    )
                    useFrostedGlass -> Modifier.liquidGlassRimOverlay(
                        shape = pillShape,
                        isDarkSurface = isDarkSurface,
                        rimWidth = 0.95.dp,
                        rainbowIntensity = 0.08f
                    )
                    else -> Modifier
                }
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (!latestLowPower) {
                        scope.launch { pressScale.animateTo(0.94f, Motion.interactive()) }
                    }
                    var holdTriggered = false
                    var releasedInside = true
                    val holdJob = scope.launch {
                        delay(220L)
                        holdTriggered = true
                        isHolding = true
                        if (hapticsEnabled) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        }
                        launch {
                            if (latestLowPower) {
                                fillAnim.snapTo(1f)
                            } else {
                                fillAnim.animateTo(
                                    targetValue = 1f,
                                    animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                                )
                            }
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
                            val change = event.changes.firstOrNull { it.id == down.id } ?: run {
                                releasedInside = false
                                break
                            }
                            val inBounds = change.position.x in 0f..size.width.toFloat() &&
                                change.position.y in 0f..size.height.toFloat()
                            if (!change.pressed) {
                                releasedInside = inBounds
                                break
                            }
                            change.consume()
                        }
                    } finally {
                        holdJob.cancel()
                        if (!latestLowPower) {
                            scope.launch { pressScale.animateTo(1f, Motion.pressRelease()) }
                        } else {
                            scope.launch { pressScale.snapTo(1f) }
                        }
                        if (holdTriggered) {
                            isHolding = false
                            latestOnHoldEnd()
                            scope.launch {
                                if (latestLowPower) {
                                    fillAnim.snapTo(0f)
                                } else {
                                    fillAnim.animateTo(
                                        targetValue = 0f,
                                        animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing)
                                    )
                                }
                            }
                        } else if (releasedInside) {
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
            // Read fillAnim.value exclusively in Draw phase (zero per-frame recomposition while holding)
            Canvas(modifier = Modifier.fillMaxSize()) {
                val f = fillAnim.value
                if (f > 0.001f) {
                    val fillW = size.width * f
                    val left = if (fillLeftToRight) 0f else size.width - fillW
                    drawRect(
                        color = fillBg,
                        topLeft = Offset(left, 0f),
                        size = Size(fillW, size.height)
                    )
                }
            }
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isHolding) filledIconColor else baseIconColor,
                modifier = Modifier.width(26.dp).height(26.dp)
            )
        }
    }
}
