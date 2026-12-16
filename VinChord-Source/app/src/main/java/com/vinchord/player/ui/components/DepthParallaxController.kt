package com.vinchord.player.ui.components

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * GPU-only 3D Gyroscope / Gravity Depth Parallax state tuned for subtle, iPhone-like
 * spatial depth with zero hand-tremor jitter:
 * - Time-step (`dt`) normalized exponential damping for identical feel across 50–200 Hz sensors.
 * - Continuous soft dead-zone ramp (no hard step jump near rest).
 * - Quantized resting epsilon avoids waking Compose draw phases when the phone is still.
 */
@Stable
class DepthParallaxState {
    var tiltX by mutableFloatStateOf(0f)
        internal set
    var tiltY by mutableFloatStateOf(0f)
        internal set

    private var baselineX: Float? = null
    private var baselineY: Float? = null
    private var lastSampleNanos: Long = 0L

    fun reset() {
        tiltX = 0f
        tiltY = 0f
        baselineX = null
        baselineY = null
        lastSampleNanos = 0L
    }

    internal fun onGravitySample(gx: Float, gy: Float, timestampNanos: Long) {
        val dtSec = if (lastSampleNanos == 0L) {
            0.016f
        } else {
            ((timestampNanos - lastSampleNanos) / 1_000_000_000f).coerceIn(0.002f, 0.08f)
        }
        lastSampleNanos = timestampNanos

        // Normalize gravity vector (9.81 m/s^2) to [-1f, 1f]
        val nx = (gx / 9.81f).coerceIn(-1f, 1f)
        val ny = (gy / 9.81f).coerceIn(-1f, 1f)
        val bx = baselineX ?: nx.also { baselineX = it }
        val by = baselineY ?: ny.also { baselineY = it }

        // Time-normalized posture baseline adaptation (~3.5s time constant) so parallax
        // naturally re-centers as the user shifts holding angle without drifting mid-tilt.
        val baseAlpha = 1f - exp(-dtSec / 3.5f)
        val nextBx = bx + (nx - bx) * baseAlpha
        val nextBy = by + (ny - by) * baseAlpha
        baselineX = nextBx
        baselineY = nextBy

        // Restrained iPhone-like gain (2.1x vs aggressive 3.8x) with soft cubic dead-zone
        val rawDx = ((nx - nextBx) * 2.15f).coerceIn(-1f, 1f)
        val rawDy = ((ny - nextBy) * 2.15f).coerceIn(-1f, 1f)

        val targetX = applySoftDeadZone(rawDx)
        val targetY = applySoftDeadZone(rawDy)

        // Critically-smooth low-pass filter (tau = 0.095s) removes sensor micro-jitter
        val smoothAlpha = 1f - exp(-dtSec / 0.095f)
        val nextX = tiltX + (targetX - tiltX) * smoothAlpha
        val nextY = tiltY + (targetY - tiltY) * smoothAlpha

        // Avoid redundant snapshot invalidations when resting
        if (abs(nextX - tiltX) > 0.0005f || (nextX == 0f && tiltX != 0f)) {
            tiltX = if (abs(nextX) < 0.0006f && targetX == 0f) 0f else nextX
        }
        if (abs(nextY - tiltY) > 0.0005f || (nextY == 0f && tiltY != 0f)) {
            tiltY = if (abs(nextY) < 0.0006f && targetY == 0f) 0f else nextY
        }
    }

    private fun applySoftDeadZone(value: Float): Float {
        val mag = abs(value)
        val deadZone = 0.028f
        if (mag <= deadZone) return 0f
        // Continuous ramp from 0 at deadZone to 1 at 1.0 (zero discontinuous jump)
        val normalized = ((mag - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        return sign(value) * normalized
    }
}

val LocalParallaxTilt = compositionLocalOf<DepthParallaxState?> { null }

@Composable
fun rememberDepthParallaxState(enabled: Boolean): DepthParallaxState {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val state = remember { DepthParallaxState() }

    DisposableEffect(context, lifecycleOwner, enabled) {
        if (!enabled) {
            state.reset()
            return@DisposableEffect onDispose {}
        }
        val sensorManager = context.applicationContext.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

        if (sensorManager == null || sensor == null) {
            state.reset()
            return@DisposableEffect onDispose {}
        }

        val listener = object : SensorEventListener {
            override fun onSensorChanged(event: SensorEvent) {
                if (event.values.size >= 2) {
                    state.onGravitySample(event.values[0], event.values[1], event.timestamp)
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }

        var registered = false
        fun startListening() {
            if (!registered) {
                registered = runCatching {
                    sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_GAME)
                }.getOrDefault(false)
            }
        }
        fun stopListening() {
            if (registered) {
                runCatching { sensorManager.unregisterListener(listener) }
                registered = false
                state.reset()
            }
        }

        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            startListening()
        }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> startListening()
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> stopListening()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopListening()
        }
    }

    return state
}

/**
 * Applies GPU-only translation and optional subtle 3D perspective tilt driven by [LocalParallaxTilt].
 */
fun Modifier.vinylParallaxDepth(
    depthDp: Float,
    tiltDegrees: Float = 0f,
    invert: Boolean = false
): Modifier = composed {
    val parallax = LocalParallaxTilt.current ?: return@composed this
    val density = LocalDensity.current
    val maxShiftPx = with(density) { depthDp.dp.toPx() }
    val sign = if (invert) -1f else 1f
    val camDist = 20f * density.density
    this.graphicsLayer {
        val tx = parallax.tiltX
        val ty = parallax.tiltY
        translationX += tx * maxShiftPx * sign
        translationY += ty * maxShiftPx * sign
        if (tiltDegrees > 0f) {
            rotationY += -tx * tiltDegrees
            rotationX += ty * tiltDegrees
            cameraDistance = camDist
        }
    }
}
