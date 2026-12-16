package com.vinchord.player.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import com.vinchord.player.ui.theme.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Stable
class PlayerTransition(
    private val scope: CoroutineScope,
    private val travelPx: () -> Float
) {
    /** 0 = mini player, 1 = full player (may briefly rubber-band slightly past ends during drag). */
    val progress = Animatable(0f)

    /** True while an interactive finger drag is actively driving [progress]. */
    var isDragging by mutableStateOf(false)
        private set

    private var activeJob: Job? = null

    /**
     * dyPx > 0 means the finger moves down. Cancels any running settle and snaps synchronously
     * (0-frame lag) with gentle Apple rubber-band resistance beyond 0..1.
     */
    fun dragBy(dyPx: Float) {
        activeJob?.cancel()
        isDragging = true
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            val safeTravel = travelPx().coerceAtLeast(1f)
            val raw = progress.value - dyPx / safeTravel
            val shown = when {
                raw > 1f -> 1f + Motion.rubberBand(raw - 1f, 0.16f) * 0.45f
                raw < 0f -> -Motion.rubberBand(-raw, 0.14f) * 0.40f
                else -> raw
            }
            progress.snapTo(shown)
        }
    }

    /** Direct synchronous snap used by Predictive Back gestures (0-frame lag). */
    fun snapToProgress(value: Float) {
        activeJob?.cancel()
        isDragging = true
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo(value.coerceIn(0f, 1f))
        }
    }

    /** velocityYPxPerSec > 0 means a downward fling. */
    fun release(velocityYPxPerSec: Float, reducedMotion: Boolean = false) {
        isDragging = false
        val safeTravel = travelPx().coerceAtLeast(1f)
        val v = -velocityYPxPerSec / safeTravel
        val target = when {
            velocityYPxPerSec < -320f -> 1f
            velocityYPxPerSec > 320f -> 0f
            else -> if (progress.value + v * 0.18f > 0.5f) 1f else 0f
        }
        settle(target, v, reducedMotion)
    }

    fun open(reducedMotion: Boolean = false, normalizedVelocity: Float? = null) {
        isDragging = false
        settle(1f, normalizedVelocity ?: progress.velocity, reducedMotion)
    }

    fun close(reducedMotion: Boolean = false, normalizedVelocity: Float? = null) {
        isDragging = false
        settle(0f, normalizedVelocity ?: progress.velocity, reducedMotion)
    }

    /** Synchronously locks Player open (progress = 1f) when SongBridgeController owns the visual reveal. */
    fun snapOpen() {
        isDragging = false
        activeJob?.cancel()
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo(1f)
        }
    }

    /** Synchronously locks Player closed (progress = 0f) when SongBridgeController finishes docking to Mini-Player. */
    fun snapClosed() {
        isDragging = false
        activeJob?.cancel()
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo(0f)
        }
    }

    private fun settle(target: Float, velocity: Float, reduced: Boolean) {
        activeJob?.cancel()
        activeJob = scope.launch {
            val clampedVel = velocity.coerceIn(-6.5f, 6.5f)
            val spec = if (reduced) Motion.reduced<Float>() else Motion.sheet<Float>()
            progress.animateTo(
                targetValue = target,
                animationSpec = spec,
                initialVelocity = clampedVel
            )
        }
    }
}

@Composable
fun rememberPlayerTransition(screenHeightPx: Float): PlayerTransition {
    val scope = rememberCoroutineScope()
    val travel by rememberUpdatedState(screenHeightPx * 0.72f)
    return remember { PlayerTransition(scope) { travel } }
}
