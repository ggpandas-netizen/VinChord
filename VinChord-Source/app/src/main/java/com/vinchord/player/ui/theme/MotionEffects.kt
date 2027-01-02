package com.vinchord.player.ui.theme

import android.app.Activity
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import android.view.Display
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import android.view.View
import android.view.Window

private const val DIRECTIONAL_MOTION_BLUR_AGSL = """
    uniform shader content;
    uniform float2 velocity;

    half4 main(float2 fragCoord) {
        float speed = length(velocity);
        if (speed < 0.25) {
            return content.eval(fragCoord);
        }
        float2 stepVec = velocity * 0.1666667;
        half4 acc = content.eval(fragCoord) * 0.24;
        acc += content.eval(fragCoord - stepVec) * 0.16;
        acc += content.eval(fragCoord + stepVec) * 0.16;
        acc += content.eval(fragCoord - stepVec * 2.0) * 0.12;
        acc += content.eval(fragCoord + stepVec * 2.0) * 0.12;
        acc += content.eval(fragCoord - stepVec * 3.0) * 0.06;
        acc += content.eval(fragCoord + stepVec * 3.0) * 0.06;
        acc += content.eval(fragCoord - stepVec * 4.0) * 0.04;
        acc += content.eval(fragCoord + stepVec * 4.0) * 0.04;
        return acc;
    }
"""

/**
 * True directional motion blur using a single cached Android 13+ AGSL RuntimeShader per modifier instance.
 * Sets renderEffect = null when stationary (magnitude < 0.35px).
 */
fun Modifier.directionalMotionBlur(
    vxPx: Float,
    vyPx: Float,
    enabled: Boolean = true
): Modifier = composed {
    if (!enabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return@composed this
    }
    val shader = remember { RuntimeShader(DIRECTIONAL_MOTION_BLUR_AGSL) }
    this.graphicsLayer {
        val mag = hypot(vxPx.toDouble(), vyPx.toDouble()).toFloat()
        if (mag < 0.35f) {
            renderEffect = null
        } else {
            shader.setFloatUniform("velocity", vxPx.coerceIn(-48f, 48f), vyPx.coerceIn(-48f, 48f))
            renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }
    }
}

/**
 * Zero-recomposition lambda-based directional motion blur for draw-phase animated velocities (e.g. flying disc).
 */
fun Modifier.directionalMotionBlurProvider(
    velocityProvider: () -> Pair<Float, Float>,
    enabled: Boolean = true
): Modifier = composed {
    val lowPower = LocalPowerRenderPolicy.current.isLowBatteryMode
    if (!enabled || lowPower || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        return@composed this
    }
    val shader = remember { RuntimeShader(DIRECTIONAL_MOTION_BLUR_AGSL) }
    val lastVel = remember { floatArrayOf(0f, 0f) }
    var cachedEffect: androidx.compose.ui.graphics.RenderEffect? = remember { null }
    this.graphicsLayer {
        val (vx, vy) = velocityProvider()
        val mag = hypot(vx.toDouble(), vy.toDouble()).toFloat()
        if (mag < 0.35f) {
            lastVel[0] = 0f
            lastVel[1] = 0f
            cachedEffect = null
            renderEffect = null
        } else {
            val cvx = vx.coerceIn(-24f, 24f)
            val cvy = vy.coerceIn(-24f, 24f)
            if (cachedEffect == null || abs(cvx - lastVel[0]) > 0.25f || abs(cvy - lastVel[1]) > 0.25f) {
                lastVel[0] = cvx
                lastVel[1] = cvy
                shader.setFloatUniform("velocity", cvx, cvy)
                cachedEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
            }
            renderEffect = cachedEffect
        }
    }
}

/**
 * Soft depth-of-field blur strictly for recessed layers (API 31+ gated).
 */
fun Modifier.depthOfFieldBlur(radius: Dp, enabled: Boolean = true): Modifier {
    if (!enabled || radius <= 0.2.dp) return this
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        this.blur(radius = radius, edgeTreatment = BlurredEdgeTreatment.Unbounded)
    } else {
        this
    }
}

object RefreshRateManager {
    @Volatile
    private var lastHighRefreshRequested: Boolean = true

    /**
     * Android 15+ (API 35+) LTPO frame-rate category vote for active 120 Hz gestures.
     * Requests [View.REQUESTED_FRAME_RATE_CATEGORY_HIGH] during drags/spring flights
     * and returns to [View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE] when settled.
     */
    fun voteInteractiveFrameRate(view: View, highPriority: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
            runCatching {
                view.requestedFrameRate = if (highPriority || lastHighRefreshRequested) {
                    View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                } else {
                    View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE
                }
            }
        }
    }

    fun isHighRefreshRequested(): Boolean = lastHighRefreshRequested

    fun applyRefreshRate(activity: Activity, highRefreshRate: Boolean = lastHighRefreshRequested) {
        lastHighRefreshRequested = highRefreshRate
        val window = activity.window ?: return
        applyToWindow(window, highRefreshRate)
    }

    /**
     * Applies the user's selected refresh rate (Peak / Standard) consistently to ANY Android
     * [Window] — main Activity, floating Dialogs, or BottomSheets — and sets the Android 15+
     * decorView frame-rate category vote to prevent LTPO 60Hz/120Hz thrashing and tearing.
     */
    fun applyToWindow(window: Window, highRefreshRate: Boolean = lastHighRefreshRequested) {
        runCatching {
            val attrs = window.attributes
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val display: Display? = window.decorView.display ?: window.context.display
                val modes = display?.supportedModes
                if (display != null && modes != null && modes.isNotEmpty()) {
                    val currentMode = display.mode
                    val sameResModes = modes.filter {
                        it.physicalWidth == currentMode.physicalWidth &&
                            it.physicalHeight == currentMode.physicalHeight
                    }.ifEmpty { modes.toList() }

                    val chosen = if (highRefreshRate) {
                        sameResModes.maxByOrNull { it.refreshRate }
                    } else {
                        sameResModes
                            .filter { it.refreshRate <= 62f }
                            .maxByOrNull { it.refreshRate }
                            ?: sameResModes.minByOrNull { abs(it.refreshRate - 60f) }
                    }

                    if (chosen != null) {
                        val changed = attrs.preferredDisplayModeId != chosen.modeId ||
                            abs(attrs.preferredRefreshRate - chosen.refreshRate) > 0.5f
                        if (changed) {
                            attrs.preferredDisplayModeId = chosen.modeId
                            attrs.preferredRefreshRate = chosen.refreshRate
                            window.attributes = attrs
                        }
                    }
                }
            } else {
                val targetHz = if (highRefreshRate) 120f else 60f
                if (abs(attrs.preferredRefreshRate - targetHz) > 0.5f) {
                    attrs.preferredRefreshRate = targetHz
                    window.attributes = attrs
                }
            }
            voteInteractiveFrameRate(window.decorView, highRefreshRate)
        }
    }
}
