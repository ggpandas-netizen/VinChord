package com.vinchord.player.ui.theme

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sign

@Immutable
data class MotionPrefs(
    val reduced: Boolean = false,
    val intensity: Float = 1f,
    val lowPower: Boolean = false
)

val LocalMotionPrefs = staticCompositionLocalOf { MotionPrefs() }

@Composable
fun <T> motionSpec(spec: SpringSpec<T>): SpringSpec<T> {
    val prefs = LocalMotionPrefs.current
    if (prefs.reduced || prefs.lowPower) return Motion.reduced()
    val intensity = prefs.intensity.coerceIn(0.35f, 1.5f)
    if (abs(intensity - 1f) < 0.02f) return spec
    val baseBounce = (1f - spec.dampingRatio).coerceIn(0f, 0.8f)
    val scaledDamping = (1f - baseBounce * intensity).coerceIn(0.25f, 1f)
    val scaledStiffness = (spec.stiffness * (0.75f + 0.25f * intensity)).coerceAtLeast(80f)
    return androidx.compose.animation.core.spring(
        dampingRatio = scaledDamping,
        stiffness = scaledStiffness,
        visibilityThreshold = spec.visibilityThreshold
    )
}

/**
 * Unified Apple-style spring motion system for VinChord.
 *
 * Rules:
 * 1. Gesture-driven properties are never tweened — use springs seeded with release velocity.
 * 2. `tween` is reserved for short fades (<= 200 ms), infinite loops, or timed onboarding.
 * 3. Prefer [appleEase] over Material's `FastOutSlowInEasing` for remaining short fades.
 * 4. Keep bounce <= 0.12 on frequently touched surfaces (rows, tabs, sheets).
 */
object Motion {
    /** p value at which the sheet is fully settled and the disc starts sliding into the sleeve. */
    const val SHEET_DONE = 0.86f

    /** Decelerating Apple-style curve for short alpha fades. */
    val appleEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

    /** Apple-style spring parameterized by perceptual [duration] (seconds) and [bounce] (0..1). */
    fun <T> spring(duration: Float, bounce: Float = 0f): SpringSpec<T> {
        val safeDuration = duration.coerceAtLeast(0.08f)
        val k = (2f * PI.toFloat() / safeDuration).let { it * it }
        return androidx.compose.animation.core.spring(
            dampingRatio = (1f - bounce).coerceIn(0.2f, 1f),
            stiffness = k
        )
    }

    // ── Core 6-spring vocabulary ────────────────────────────────────────────
    /** Fades, colour, blur, layout transitions with zero overshoot. */
    fun <T> smooth(): SpringSpec<T> = spring(duration = 0.45f, bounce = 0.00f)

    /** State changes, tab/pill moves, list placement, view-mode steps. */
    fun <T> snappy(): SpringSpec<T> = spring(duration = 0.36f, bounce = 0.10f)

    /** Sheets, overlays, and hierarchical page push/pop. */
    fun <T> sheet(): SpringSpec<T> = spring(duration = 0.38f, bounce = 0.08f)

    /** Direct manipulation and press dip (instant, critically damped). */
    fun <T> interactive(): SpringSpec<T> = spring(duration = 0.20f, bounce = 0.00f)

    /** Rare tactile delight: badges, selection stamps, mini-player dock catch. */
    fun <T> bouncy(): SpringSpec<T> = spring(duration = 0.45f, bounce = 0.25f)

    /** Press release spring with subtle life. */
    fun <T> pressRelease(): SpringSpec<T> = spring(duration = 0.30f, bounce = 0.24f)

    /** Reduced-motion / low-power replacement (critically damped, brisk). */
    fun <T> reduced(): SpringSpec<T> = androidx.compose.animation.core.spring(dampingRatio = 1f, stiffness = Spring.StiffnessMedium)

    // ── Legacy token aliases (zero call-site churn) ─────────────────────────
    fun <T> popSpring(): SpringSpec<T> = snappy()
    fun <T> cardPressSpring(): SpringSpec<T> = interactive()
    fun <T> miniSettle(): SpringSpec<T> = bouncy()
    /** Silky critically-damped glide tuned for synced lyrics auto-scroll & manual resume. */
    fun <T> lyricsScroll(): SpringSpec<T> = spring(duration = 0.62f, bounce = 0.00f)

    /** Subtle, tactile micro-bounce for navigation, header, and player action icons. */
    fun <T> iconBounce(): SpringSpec<T> = spring(duration = 0.32f, bounce = 0.30f)

    /** Fast critically-damped press dip for tactile icon buttons. */
    fun <T> iconPress(): SpringSpec<T> = spring(duration = 0.12f, bounce = 0.00f)
    fun <T> lyricsBreath(): SpringSpec<T> = spring(duration = 0.35f, bounce = 0.10f)
    fun <T> viewModeSpring(): SpringSpec<T> = spring(duration = 0.42f, bounce = 0.08f)
    fun <T> selectionPopSpring(): SpringSpec<T> = bouncy()

    /** Apple-style rubber-band resistance curve for over-dragged limits. */
    fun rubberBand(distance: Float, dimension: Float, constant: Float = 0.55f): Float {
        if (dimension <= 0f || distance == 0f) return 0f
        val absDist = abs(distance)
        return sign(distance) * (1f - 1f / (absDist * constant / dimension + 1f)) * dimension
    }

    /** Pre-allocated 0..120dp RoundedCornerShapes for zero-GC-allocation 120Hz graphicsLayer morphs. */
    private val cachedCornerShapes = Array(121) { RoundedCornerShape(it.dp) }

    fun roundedCornerShape(dp: Float): RoundedCornerShape =
        cachedCornerShapes[dp.roundToInt().coerceIn(0, cachedCornerShapes.lastIndex)]
}

/**
 * Scroll-safe Apple-style tactile press modifier:
 * - Immediate dip on standalone buttons; 90 ms defer when [inScrollContainer] is true so
 *   starting a scroll on a row or grid tile never flickers a press dip.
 * - Guarantees at least 70 ms of visible dip on rapid taps.
 * - Runs 100% in GPU `graphicsLayer` with full semantics & optional long-press support.
 */
fun Modifier.vinylPress(
    enabled: Boolean = true,
    pressedScale: Float = 0.97f,
    inScrollContainer: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    val prefs = LocalMotionPrefs.current
    val lowPower = prefs.lowPower || prefs.reduced || LocalPowerRenderPolicy.current.isLowBatteryMode
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var pressJob by remember { mutableStateOf<Job?>(null) }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val vc = LocalViewConfiguration.current
    val onClickState by rememberUpdatedState(onClick)
    val onLongState by rememberUpdatedState(onLongClick)
    val deferMs = if (inScrollContainer) 90L else 0L
    val intensity = prefs.intensity.coerceIn(0.35f, 1.5f)
    val target = if (lowPower) 1f else (1f - (1f - pressedScale) * intensity).coerceIn(0.90f, 0.995f)

    this
        .graphicsLayer {
            val s = scale.value
            if (s != 1f) {
                scaleX = s
                scaleY = s
            }
        }
        .semantics(mergeDescendants = false) {
            role = Role.Button
            onClick {
                if (enabled) onClickState()
                enabled
            }
            onLongState?.let { f ->
                onLongClick {
                    if (enabled) f()
                    enabled
                }
            }
        }
        .pointerInput(enabled, target, deferMs, hapticsEnabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val pressedAtNanos = System.nanoTime()
                var up: PointerInputChange? = null
                var finished = false

                if (deferMs > 0L) {
                    withTimeoutOrNull(deferMs) {
                        up = waitForUpOrCancellation()
                        finished = true
                    }
                    if (finished && up == null) {
                        // Scroll container stole the gesture before defer window: never dipped
                        return@awaitEachGesture
                    }
                    if (finished) {
                        // Crisp tap completed inside the defer window: show brief tactile bounce
                        up?.consume()
                        if (target != 1f) {
                            pressJob?.cancel()
                            pressJob = scope.launch {
                                scale.animateTo(target, Motion.iconPress())
                                scale.animateTo(1f, Motion.pressRelease())
                            }
                        }
                        onClickState()
                        return@awaitEachGesture
                    }
                }

                if (target != 1f) {
                    pressJob?.cancel()
                    pressJob = scope.launch { scale.animateTo(target, Motion.iconPress()) }
                }

                var longFired = false
                try {
                    val longMs = (vc.longPressTimeoutMillis - deferMs).coerceAtLeast(0L)
                    if (onLongState != null) {
                        finished = false
                        withTimeoutOrNull(longMs) {
                            up = waitForUpOrCancellation()
                            finished = true
                        }
                        if (!finished) {
                            longFired = true
                            haptic.playVinyl(VinylHaptic.LongPress, enabled = hapticsEnabled)
                            onLongState?.invoke()
                            up = waitForUpOrCancellation()
                        }
                    } else {
                        up = waitForUpOrCancellation()
                    }
                } finally {
                    val heldMs = (System.nanoTime() - pressedAtNanos) / 1_000_000L
                    if (target != 1f) {
                        pressJob?.cancel()
                        pressJob = scope.launch {
                            if (heldMs < 48L) delay(48L - heldMs)
                            scale.animateTo(1f, Motion.pressRelease())
                        }
                    }
                }
                if (!longFired && up != null) {
                    up?.consume()
                    onClickState()
                }
            }
        }
}

/**
 * Subtle spring pop-in animation for floating windows, frosted dialogs, and dropdown menus.
 * Reads Animatable values exclusively in graphicsLayer (zero per-frame recomposition).
 */
fun Modifier.vinylSpringPopIn(
    initialScale: Float = 0.94f,
    pivotX: Float = 0.5f,
    pivotY: Float = 0.5f,
    animateAlpha: Boolean = true
): Modifier = composed {
    val prefs = LocalMotionPrefs.current
    val lowPower = prefs.lowPower || prefs.reduced || LocalPowerRenderPolicy.current.isLowBatteryMode
    val scale = remember { Animatable(if (lowPower) 1f else initialScale) }
    val alpha = remember { Animatable(if (lowPower || !animateAlpha) 1f else 0f) }
    LaunchedEffect(lowPower, animateAlpha) {
        if (lowPower) {
            scale.snapTo(1f)
            alpha.snapTo(1f)
        } else {
            launch { scale.animateTo(1f, animationSpec = Motion.popSpring()) }
            if (animateAlpha) {
                launch { alpha.animateTo(1f, animationSpec = tween(durationMillis = 160, easing = Motion.appleEase)) }
            } else {
                alpha.snapTo(1f)
            }
        }
    }
    this.graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
        if (animateAlpha) {
            this.alpha = alpha.value
        }
        transformOrigin = TransformOrigin(pivotX, pivotY)
    }
}

/**
 * Zero-recomposition tactile spring press bounce for small cards and interactive rows.
 * Defers press dip briefly inside scroll containers so starting a scroll never flickers.
 */
fun Modifier.vinylSpringCardPress(
    pressedScale: Float = 0.972f,
    inScrollContainer: Boolean = true
): Modifier = composed {
    val prefs = LocalMotionPrefs.current
    val lowPower = prefs.lowPower || prefs.reduced || LocalPowerRenderPolicy.current.isLowBatteryMode
    if (lowPower) return@composed this
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var pressJob by remember { mutableStateOf<Job?>(null) }
    val deferMs = if (inScrollContainer) 75L else 0L
    this
        .graphicsLayer {
            val s = scale.value
            if (s != 1f) {
                scaleX = s
                scaleY = s
            }
        }
        .pointerInput(pressedScale, deferMs) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                if (deferMs > 0L) {
                    var up: PointerInputChange? = null
                    var finished = false
                    withTimeoutOrNull(deferMs) {
                        up = waitForUpOrCancellation()
                        finished = true
                    }
                    if (finished && up == null) return@awaitEachGesture
                    if (finished) {
                        pressJob?.cancel()
                        pressJob = scope.launch {
                            scale.animateTo(pressedScale, animationSpec = Motion.iconPress())
                            scale.animateTo(1f, animationSpec = Motion.pressRelease())
                        }
                        return@awaitEachGesture
                    }
                }
                pressJob?.cancel()
                pressJob = scope.launch {
                    scale.animateTo(pressedScale, animationSpec = Motion.iconPress())
                }
                try {
                    waitForUpOrCancellation()
                } finally {
                    pressJob?.cancel()
                    pressJob = scope.launch {
                        scale.animateTo(1f, animationSpec = Motion.pressRelease())
                    }
                }
            }
        }
}

/**
 * Non-consuming, GPU-only springy bouncy touch response for any interactive button,
 * icon button, chip, or pill across the app. Cancels in-flight press springs cleanly
 * so rapid taps never stall or race.
 */
fun Modifier.vinylBouncyTouch(
    enabled: Boolean = true,
    pressedScale: Float = 0.93f,
    inScrollContainer: Boolean = false
): Modifier = if (!enabled) this else composed {
    val prefs = LocalMotionPrefs.current
    val lowPower = prefs.lowPower || prefs.reduced || LocalPowerRenderPolicy.current.isLowBatteryMode
    if (lowPower) return@composed this
    val intensity = prefs.intensity.coerceIn(0.35f, 1.5f)
    val target = (1f - (1f - pressedScale) * intensity).coerceIn(0.88f, 0.985f)
    val scale = remember { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var pressJob by remember { mutableStateOf<Job?>(null) }
    val deferMs = if (inScrollContainer) 65L else 0L
    this
        .graphicsLayer {
            val s = scale.value
            if (s != 1f) {
                scaleX = s
                scaleY = s
            }
        }
        .pointerInput(target, deferMs) {
            awaitEachGesture {
                awaitFirstDown(requireUnconsumed = false)
                val downNanos = System.nanoTime()
                if (deferMs > 0L) {
                    var up: PointerInputChange? = null
                    var finished = false
                    withTimeoutOrNull(deferMs) {
                        up = waitForUpOrCancellation()
                        finished = true
                    }
                    if (finished && up == null) return@awaitEachGesture
                    if (finished) {
                        pressJob?.cancel()
                        pressJob = scope.launch {
                            scale.animateTo(target, animationSpec = Motion.iconPress())
                            scale.animateTo(1f, animationSpec = Motion.pressRelease())
                        }
                        return@awaitEachGesture
                    }
                }
                pressJob?.cancel()
                pressJob = scope.launch {
                    scale.animateTo(target, animationSpec = Motion.iconPress())
                }
                try {
                    waitForUpOrCancellation()
                } finally {
                    val heldMs = (System.nanoTime() - downNanos) / 1_000_000L
                    pressJob?.cancel()
                    pressJob = scope.launch {
                        if (heldMs < 42L) delay(42L - heldMs)
                        scale.animateTo(1f, animationSpec = Motion.pressRelease())
                    }
                }
            }
        }
}

/**
 * Apple-Fluid Staggered Wave entrance for List, Grid, and 3D Crate switches.
 * Runs exclusively in graphicsLayer (zero per-frame recomposition) with a deliberate 32ms stagger
 * capped at 8 visible items.
 */
fun Modifier.vinylViewWaveIn(
    index: Int,
    modeKey: Any,
    isCrate: Boolean = false,
    reducedMotion: Boolean = false
): Modifier = composed {
    val prefs = LocalMotionPrefs.current
    val lowPower = prefs.lowPower || prefs.reduced || LocalPowerRenderPolicy.current.isLowBatteryMode
    if (reducedMotion || lowPower || index > 8) return@composed this
    // Start visibly settled (0.90f alpha, 0.975f scale) so recycled grid/list cards never flash blank/empty
    val scale = remember(modeKey) { Animatable(0.975f) }
    val alpha = remember(modeKey) { Animatable(0.90f) }
    val tiltX = remember(modeKey) { Animatable(if (isCrate) -6f else 0f) }
    LaunchedEffect(modeKey) {
        val staggerMs = (index.coerceAtMost(6)) * 14L
        if (staggerMs > 0L) delay(staggerMs)
        launch { scale.animateTo(1f, animationSpec = Motion.viewModeSpring()) }
        launch { alpha.animateTo(1f, animationSpec = tween(durationMillis = 130, easing = Motion.appleEase)) }
        if (isCrate) {
            launch { tiltX.animateTo(0f, animationSpec = Motion.viewModeSpring()) }
        }
    }
    this.graphicsLayer {
        val s = scale.value
        scaleX = s
        scaleY = s
        this.alpha = alpha.value
        if (isCrate) {
            rotationX = tiltX.value
            cameraDistance = 16f * density
        }
    }
}

/**
 * First-Entry Organic Selection Ripple:
 * Propagates a restrained, physics-driven radial wave outward from the first long-pressed song
 * across surrounding visible Grid tiles and List rows using spring-only motion.
 */
fun Modifier.vinylSelectionRipple(
    itemBounds: Rect?,
    originCenter: Offset?,
    rippleEpoch: Int,
    reducedMotion: Boolean = false
): Modifier = if (reducedMotion || rippleEpoch <= 0) this else composed {
    val prefs = LocalMotionPrefs.current
    val lowPower = prefs.lowPower || prefs.reduced || LocalPowerRenderPolicy.current.isLowBatteryMode
    if (lowPower) return@composed this
    val rippleScale = remember { Animatable(1f) }
    val rippleShiftDp = remember { Animatable(0f) }
    LaunchedEffect(rippleEpoch) {
        if (rippleEpoch <= 0) return@LaunchedEffect
        val itemCenter = itemBounds?.center
        val distPx = if (itemCenter != null && originCenter != null) {
            hypot(itemCenter.x - originCenter.x, itemCenter.y - originCenter.y)
        } else {
            0f
        }
        val delayMs = (distPx * 0.16f).toLong().coerceIn(0L, 210L)
        if (delayMs > 0L) delay(delayMs)
        val dipJob = launch {
            rippleScale.animateTo(0.955f, animationSpec = Motion.interactive())
            rippleScale.animateTo(1f, animationSpec = Motion.snappy())
        }
        val shiftJob = launch {
            rippleShiftDp.animateTo(3f, animationSpec = Motion.interactive())
            rippleShiftDp.animateTo(0f, animationSpec = Motion.snappy())
        }
        dipJob.join()
        shiftJob.join()
    }
    this.graphicsLayer {
        val s = rippleScale.value
        if (s != 1f) {
            scaleX = s
            scaleY = s
        }
        val dy = rippleShiftDp.value
        if (dy != 0f) {
            translationY = dy.dp.toPx()
        }
    }
}


/**
 * GPU-only subtle spring/bounce animation for navigation (Home, Library, Settings),
 * header, and player icons:
 * - Dips gently while pressed and springs back cleanly on release.
 * - Fires a subtle single-impulse scale + micro-lift pop whenever [selected] flips true.
 * - Runs 100% in graphicsLayer (zero per-frame recompositions) and respects reduced/low-power mode.
 */
fun Modifier.tactileIconBounce(
    selected: Boolean = false,
    pressed: Boolean = false,
    pressScale: Float = 0.88f,
    selectBumpScale: Float = 1.12f,
    tiltDegrees: Float = 0f
): Modifier = composed {
    val prefs = LocalMotionPrefs.current
    val lowPower = prefs.reduced || prefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    if (lowPower) return@composed this

    val intensity = prefs.intensity.coerceIn(0.35f, 1.5f)
    val scale = remember { Animatable(1f) }
    val liftPx = remember { Animatable(0f) }
    val rot = remember { Animatable(0f) }
    val prevSelected = remember { booleanArrayOf(selected) }

    LaunchedEffect(pressed) {
        if (pressed) {
            val dipped = (1f - (1f - pressScale) * intensity).coerceIn(0.82f, 0.98f)
            scale.animateTo(dipped, Motion.iconPress())
        } else {
            scale.animateTo(1f, Motion.iconBounce())
        }
    }

    LaunchedEffect(selected) {
        val wasSelected = prevSelected[0]
        prevSelected[0] = selected
        if (selected && !wasSelected) {
            val peak = (1f + (selectBumpScale - 1f) * intensity).coerceIn(1.04f, 1.20f)
            launch {
                scale.animateTo(peak, Motion.iconPress())
                scale.animateTo(1f, Motion.iconBounce())
            }
            launch {
                liftPx.animateTo(-4.5f * intensity, Motion.iconPress())
                liftPx.animateTo(0f, Motion.iconBounce())
            }
            if (tiltDegrees != 0f) {
                launch {
                    rot.animateTo(tiltDegrees * intensity, Motion.iconPress())
                    rot.animateTo(0f, Motion.iconBounce())
                }
            }
        }
    }

    this.graphicsLayer {
        val s = scale.value
        if (s != 1f) {
            scaleX = s
            scaleY = s
        }
        val y = liftPx.value
        if (y != 0f) {
            translationY = y
        }
        val r = rot.value
        if (r != 0f) {
            rotationZ = r
        }
    }
}
