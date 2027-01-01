package com.vinchord.player.ui.player

import kotlinx.coroutines.flow.StateFlow
import com.vinchord.player.playback.PlaybackClockTick
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.exp

private const val SPIN_UP_DPS2 = 155f
private const val SPIN_DOWN_DPS2 = 165f
private const val BASE_DPS = 96f
private const val STALL_FREEZE_MS = 1_600L

@Stable
class DiscSpinState {
    /** Vinyl platter degrees 0..360. Read ONLY in graphicsLayer / draw phases. */
    var angle by mutableFloatStateOf(0f)

    /** Continuous optical CD degrees 0..360 at 1.45x RPM (never snaps on wraparound). Read ONLY in draw phase. */
    var opticalAngle by mutableFloatStateOf(0f)

    /** Current angular velocity in deg/s; persists across LaunchedEffect restarts for true inertia. */
    var velocity: Float = 0f

    /** True while the seekbar or sleeve drag directly controls the disc angle. */
    var frozen by mutableStateOf(false)

    fun addAngle(delta: Float) {
        angle = ((angle + delta) % 360f + 360f) % 360f
        opticalAngle = ((opticalAngle + delta * 1.45f) % 360f + 360f) % 360f
    }
}

/**
 * Shared vinyl disc spin driver synced to real playback state (`isPlaying`), playback speed,
 * and live playback position (`positionMs`):
 * - Lifecycle-aware: automatically suspends the frame loop when app is backgrounded or screen is off.
 * - Native VSync cadence in normal mode (eliminates 60/120 Hz beat-frequency judder on high-refresh
 *   displays while costing only 1 GPU matrix rotation on a cached GraphicsLayer), stepping down to
 *   30 fps automatically on low battery / Battery Saver mode.
 * - Spins ONLY when `isPlaying == true` and stops smoothly if `positionMs` stalls.
 */
@Composable
fun rememberDiscSpin(
    isPlaying: Boolean,
    playbackSpeed: Float = 1.0f,
    positionMs: Long = 0L,
    clockTickFlow: StateFlow<PlaybackClockTick>? = null,
    reducedMotion: Boolean,
    intensity: Float,
    active: Boolean = true
): DiscSpinState {
    val spin = remember { DiscSpinState() }
    val lifecycleOwner = LocalLifecycleOwner.current
    val maxFps = LocalPowerRenderPolicy.current.discSpinMaxFps.coerceIn(15, 120)
    // Allow native VSync when > 30 fps so 90/120 Hz screens never suffer modulo-beat frame skips;
    // subtract 2 ms jitter tolerance when capped to 30 fps in low-battery mode.
    val minFrameStepNanos = if (maxFps <= 30) {
        (1_000_000_000L / maxFps) - 2_000_000L
    } else {
        0L
    }

    // Plain non-snapshot clock avoids Compose snapshot invalidation on every positionMs tick
    val posClock = remember { longArrayOf(positionMs, System.nanoTime()) }

    LaunchedEffect(positionMs, clockTickFlow) {
        fun handlePos(newPos: Long) {
            val deltaMs = newPos - posClock[0]
            if (deltaMs != 0L) {
                posClock[0] = newPos
                posClock[1] = System.nanoTime()
                if (!reducedMotion && !spin.frozen && abs(deltaMs) >= 1_200L) {
                    val nudgeDeg = (deltaMs / 1_000f * 24f).coerceIn(-180f, 180f)
                    spin.addAngle(nudgeDeg)
                }
            }
        }
        handlePos(positionMs)
        clockTickFlow?.collect { tick -> handlePos(tick.positionMs) }
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            posClock[1] = System.nanoTime()
        }
    }

    LaunchedEffect(lifecycleOwner, active, isPlaying, playbackSpeed, reducedMotion, spin.frozen, intensity, minFrameStepNanos) {
        if (!active || reducedMotion || spin.frozen) return@LaunchedEffect
        if (!isPlaying && spin.velocity <= 0.01f) return@LaunchedEffect

        val speedFactor = playbackSpeed.coerceIn(0.25f, 3.0f)
        val nominalTarget = BASE_DPS * speedFactor * intensity.coerceIn(0.4f, 1f)

        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            if (isPlaying) {
                posClock[1] = System.nanoTime()
            }
            var lastTickNanos = 0L
            while (true) {
                val now = withFrameNanos { it }
                if (lastTickNanos == 0L) {
                    lastTickNanos = now
                    continue
                }
                val elapsedNanos = now - lastTickNanos
                if (minFrameStepNanos > 0L && elapsedNanos < minFrameStepNanos) continue

                val dt = (elapsedNanos / 1_000_000_000f).coerceIn(0.001f, 0.033f)
                lastTickNanos = now

                val stalled = isPlaying && ((System.nanoTime() - posClock[1]) / 1_000_000L > STALL_FREEZE_MS)
                val target = if (isPlaying && !stalled) nominalTarget else 0f
                // Smooth exponential brushless-motor inertia (eliminates linear acceleration corners)
                val motorRate = if (target > spin.velocity) 3.8f else 4.6f
                val blend = 1f - exp((-motorRate * dt).toDouble()).toFloat()
                spin.velocity += (target - spin.velocity) * blend
                if (abs(target - spin.velocity) < 0.08f) {
                    spin.velocity = target
                }
                if (spin.velocity > 0.01f) {
                    spin.addAngle(spin.velocity * dt)
                } else if (target == 0f && !isPlaying) {
                    spin.velocity = 0f
                    break
                } else if (stalled && spin.velocity <= 0.01f) {
                    // Avoid burning frame callbacks while audio is stalled
                    lastTickNanos = 0L
                    delay(120L)
                }
            }
        }
    }
    return spin
}
