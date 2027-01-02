package com.vinchord.player.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalMotionPrefs
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * Longer, silky Apple-style scroll deceleration (`frictionMultiplier = 0.46f` vs Android's
 * steeper default decay) that glides naturally through large music libraries and hands residual
 * boundary velocity cleanly to [appleBouncyOverscroll] for a springy iOS rubber-band bounce.
 */
class AppleFlingBehavior(
    frictionMultiplier: Float = 0.46f
) : FlingBehavior {
    private val decay = exponentialDecay<Float>(
        frictionMultiplier = frictionMultiplier,
        absVelocityThreshold = 2.5f
    )

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) < 2.5f) return initialVelocity
        var lastValue = 0f
        var velocityLeft = initialVelocity
        AnimationState(initialValue = 0f, initialVelocity = initialVelocity)
            .animateDecay(decay) {
                val delta = value - lastValue
                val consumed = scrollBy(delta)
                lastValue = value
                velocityLeft = velocity
                if (abs(delta - consumed) > 0.5f) {
                    cancelAnimation()
                }
            }
        return velocityLeft
    }
}

@Composable
fun rememberAppleFling(frictionMultiplier: Float = 0.46f): FlingBehavior =
    remember(frictionMultiplier) { AppleFlingBehavior(frictionMultiplier) }

/** Extra-silky low-friction fling tuned for smooth manual lyric browsing. */
@Composable
fun rememberLyricsFling(frictionMultiplier: Float = 0.40f): FlingBehavior =
    remember(frictionMultiplier) { AppleFlingBehavior(frictionMultiplier) }

/**
 * iOS-style rubber-band bouncy overscroll for any LazyColumn, LazyVerticalGrid, LazyRow,
 * or verticalScroll container. Smoothly stretches with logarithmic resistance when pulling past
 * the top/bottom (or start/end) edge and springs back with a tactile damped bounce on release.
 */
fun Modifier.appleBouncyOverscroll(
    enabled: Boolean = true,
    orientation: Orientation = Orientation.Vertical,
    maxPullDp: Float = 104f
): Modifier = composed {
    val reducedMotion = LocalMotionPrefs.current.reduced
    if (!enabled || reducedMotion) return@composed this

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxPullPx = with(density) { maxPullDp.dp.toPx() }.coerceAtLeast(1f)
    val overscroll = remember { Animatable(0f) }

    fun rubberDamp(currentPx: Float, deltaPx: Float): Float {
        val ratio = (abs(currentPx) / maxPullPx).coerceIn(0f, 3f)
        val factor = 0.52f / (1f + ratio * 1.45f)
        return (currentPx + deltaPx * factor).coerceIn(-maxPullPx, maxPullPx)
    }

    val connection = remember(orientation, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val cur = overscroll.value
                if (abs(cur) < 0.25f || source != NestedScrollSource.UserInput) return Offset.Zero
                val axisDelta = if (orientation == Orientation.Vertical) available.y else available.x
                // If user pulls back toward rest while stretched, unwind overscroll first like iOS
                if (axisDelta != 0f && sign(axisDelta) != sign(cur)) {
                    val next = cur + axisDelta * 0.65f
                    val clamped = if (sign(next) != sign(cur)) 0f else next
                    val consumedAxis = (clamped - cur) / 0.65f
                    scope.launch { overscroll.snapTo(clamped) }
                    return if (orientation == Orientation.Vertical) Offset(0f, consumedAxis) else Offset(consumedAxis, 0f)
                }
                return Offset.Zero
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                if (source != NestedScrollSource.UserInput) return Offset.Zero
                val axisAvail = if (orientation == Orientation.Vertical) available.y else available.x
                if (abs(axisAvail) < 0.1f) return Offset.Zero
                val next = rubberDamp(overscroll.value, axisAvail)
                scope.launch { overscroll.snapTo(next) }
                return if (orientation == Orientation.Vertical) Offset(0f, axisAvail) else Offset(axisAvail, 0f)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (abs(overscroll.value) > 0.25f) {
                    // Single crisp iOS critically-damped return; consume release velocity
                    // so onPostFling never triggers a second bounce after finger lift.
                    overscroll.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 360f)
                    )
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                // Only apply a single boundary-impact bounce when flinging from mid-list into an edge
                val axisVel = if (orientation == Orientation.Vertical) available.y else available.x
                if (abs(overscroll.value) < 0.25f && abs(axisVel) > 420f) {
                    val kick = (axisVel * 0.016f).coerceIn(-maxPullPx * 0.34f, maxPullPx * 0.34f)
                    overscroll.animateTo(
                        targetValue = kick,
                        animationSpec = spring(dampingRatio = 0.95f, stiffness = 560f)
                    )
                    overscroll.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.92f, stiffness = 360f)
                    )
                }
                return Velocity.Zero
            }
        }
    }

    this
        .nestedScroll(connection)
        .graphicsLayer {
            val offset = overscroll.value
            if (abs(offset) > 0.1f) {
                val stretch = 1f + (abs(offset) / (maxPullPx * 28f)).coerceAtMost(0.032f)
                if (orientation == Orientation.Vertical) {
                    translationY = offset
                    scaleY = stretch
                    transformOrigin = if (offset > 0f) TransformOrigin(0.5f, 0f) else TransformOrigin(0.5f, 1f)
                } else {
                    translationX = offset
                    scaleX = stretch
                    transformOrigin = if (offset > 0f) TransformOrigin(0f, 0.5f) else TransformOrigin(1f, 0.5f)
                }
            }
        }
}
