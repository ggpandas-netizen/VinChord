package com.vinchord.player.ui.components

import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.abs

/**
 * Longer, gentler Apple-style scroll deceleration (`frictionMultiplier = 0.52f` vs Android's
 * steeper default decay) that glides naturally through large music libraries and stops cleanly
 * at list edges without wasted residual work.
 */
class AppleFlingBehavior(
    frictionMultiplier: Float = 0.52f
) : FlingBehavior {
    private val decay = exponentialDecay<Float>(
        frictionMultiplier = frictionMultiplier,
        absVelocityThreshold = 4f
    )

    override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
        if (abs(initialVelocity) < 4f) return initialVelocity
        var lastValue = 0f
        var velocityLeft = initialVelocity
        AnimationState(initialValue = 0f, initialVelocity = initialVelocity)
            .animateDecay(decay) {
                val delta = value - lastValue
                val consumed = scrollBy(delta)
                lastValue = value
                velocityLeft = velocity
                // Stop decay immediately when hitting the top or bottom boundary
                if (abs(delta - consumed) > 0.5f) {
                    cancelAnimation()
                }
            }
        return velocityLeft
    }
}

@Composable
fun rememberAppleFling(frictionMultiplier: Float = 0.52f): FlingBehavior =
    remember(frictionMultiplier) { AppleFlingBehavior(frictionMultiplier) }

/** Extra-silky low-friction fling tuned for smooth manual lyric browsing. */
@Composable
fun rememberLyricsFling(frictionMultiplier: Float = 0.42f): FlingBehavior =
    remember(frictionMultiplier) { AppleFlingBehavior(frictionMultiplier) }
