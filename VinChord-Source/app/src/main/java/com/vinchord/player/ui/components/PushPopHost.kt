package com.vinchord.player.ui.components

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.Motion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.drawWithCache

/**
 * Reusable Apple-style horizontal push/pop overlay wrapper:
 * - Translates the incoming page from the right edge (`translationX = (1 - p) * width`)
 *   preserving natural spring overshoot settle.
 * - Draws a soft 24dp left-edge shadow on the incoming page purely in the draw phase.
 * - Zero recompositions while animating or scrubbing via Predictive Back.
 */
@Composable
fun PushPopOverlayLayer(
    progressProvider: () -> Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val p = progressProvider().coerceIn(0f, 1f)
                translationX = size.width * (1f - p)
                alpha = (p * 1.45f).coerceIn(0f, 1f)
            }
            .drawWithCache {
                val shadowWidth = 22.dp.toPx()
                val shadowBrush = Brush.horizontalGradient(
                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.18f)),
                    startX = -shadowWidth,
                    endX = 0f
                )
                onDrawBehind {
                    val p = progressProvider().coerceIn(0f, 1f)
                    if (p > 0.01f && p < 0.995f) {
                        drawRect(
                            brush = shadowBrush,
                            topLeft = Offset(-shadowWidth, 0f),
                            size = Size(shadowWidth, size.height),
                            alpha = p
                        )
                    }
                }
            }
    ) {
        content()
    }
}

/**
 * Stack-based Apple push/pop state for hierarchical screens driven by one [progress] value
 * so taps, edge swipes, and Predictive Back gestures share the exact same unbreakable physics.
 */
@Stable
class PushPopState<T>(
    initial: T,
    private val scope: CoroutineScope
) {
    var stack by mutableStateOf(listOf(initial))
        private set

    /** 1f = top fully shown, 0f = previous page revealed. */
    val progress = Animatable(1f)
    private var activeJob: Job? = null
    var isPopping by mutableStateOf(false)
        private set
    var pendingPopTarget: T? by mutableStateOf(null)
        private set

    val top: T get() = stack.last()
    val below: T? get() = stack.getOrNull(stack.lastIndex - 1)
    val canPop: Boolean get() = stack.size > 1
    /** True when there is another level to pop even if the top-most level is already finishing its pop. */
    val canInteractivePop: Boolean get() = if (isPopping) stack.size > 2 else stack.size > 1

    fun push(next: T, reduced: Boolean = false) {
        if (isPopping && stack.size > 1) {
            stack = stack.dropLast(1)
            isPopping = false
            pendingPopTarget = null
        }
        if (stack.lastOrNull() == next) {
            activeJob?.cancel()
            activeJob = scope.launch {
                progress.animateTo(1f, if (reduced) Motion.reduced() else Motion.sheet())
            }
            return
        }
        activeJob?.cancel()
        // UNDISPATCHED snaps progress to 0f synchronously BEFORE the incoming page renders Frame 1 (zero flash/skip!)
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo(0f)
            stack = stack + next
            progress.animateTo(1f, if (reduced) Motion.reduced() else Motion.sheet())
        }
    }

    fun replaceTop(next: T) {
        if (isPopping && stack.size > 1) {
            stack = stack.dropLast(1)
            isPopping = false
            pendingPopTarget = null
        }
        activeJob?.cancel()
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            stack = stack.dropLast(1) + next
            progress.snapTo(1f)
        }
    }

    fun popTo(target: T, reduced: Boolean = false) {
        if (isPopping && stack.size > 1) {
            stack = stack.dropLast(1)
            isPopping = false
            pendingPopTarget = null
        }
        if (stack.lastOrNull() == target) {
            activeJob?.cancel()
            activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) { progress.snapTo(1f) }
            return
        }
        val currentTop = stack.last()
        val existingIdx = stack.indexOfLast { it == target }
        val baseStack = if (existingIdx >= 0) {
            stack.subList(0, existingIdx + 1)
        } else {
            listOf(target)
        }
        activeJob?.cancel()
        isPopping = true
        pendingPopTarget = target
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                stack = baseStack + currentTop
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = if (reduced) Motion.reduced() else Motion.sheet()
                )
                stack = baseStack
                progress.snapTo(1f)
            } finally {
                isPopping = false
                pendingPopTarget = null
            }
        }
    }

    fun dragBack(p: Float) {
        // If a previous pop is still animating out and another level exists beneath it, commit it cleanly first
        if (isPopping && stack.size > 2) {
            activeJob?.cancel()
            stack = stack.dropLast(1)
            isPopping = false
            pendingPopTarget = null
        } else if (isPopping) {
            isPopping = false
            pendingPopTarget = null
        }
        activeJob?.cancel()
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo(p.coerceIn(0f, 1f))
        }
    }

    fun finishPop(
        velocity: Float = 0f,
        reduced: Boolean = false,
        onBeforeAnimate: ((T) -> Unit)? = null
    ) {
        if (!canPop) return
        // If user rapidly swipes/taps back while a pop is already animating, commit the previous pop cleanly first
        if (isPopping && stack.size > 1) {
            activeJob?.cancel()
            stack = stack.dropLast(1)
            isPopping = false
            pendingPopTarget = null
            if (!canPop) {
                activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) { progress.snapTo(1f) }
                return
            }
        }
        val targetBelow = stack.getOrNull(stack.lastIndex - 1) ?: return
        val carryVelocity = (if (velocity != 0f) velocity else progress.velocity).coerceIn(-6.5f, 6.5f)
        activeJob?.cancel()
        isPopping = true
        pendingPopTarget = targetBelow
        onBeforeAnimate?.invoke(targetBelow)
        activeJob = scope.launch {
            try {
                progress.animateTo(
                    targetValue = 0f,
                    animationSpec = if (reduced) Motion.reduced() else Motion.sheet(),
                    initialVelocity = carryVelocity
                )
                if (stack.size > 1) {
                    stack = stack.dropLast(1)
                }
                progress.snapTo(1f)
            } finally {
                isPopping = false
                pendingPopTarget = null
            }
        }
    }

    fun cancelPop(velocity: Float = 0f, reduced: Boolean = false) {
        isPopping = false
        pendingPopTarget = null
        val carryVelocity = (if (velocity != 0f) velocity else progress.velocity).coerceIn(-6.5f, 6.5f)
        activeJob?.cancel()
        activeJob = scope.launch {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (reduced) Motion.reduced() else Motion.sheet(),
                initialVelocity = carryVelocity
            )
        }
    }
}

@Composable
fun <T> PushPopHost(
    state: PushPopState<T>,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit
) {
    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val dimMax = if (isDark) 0.28f else 0.14f

    Box(modifier = modifier.fillMaxSize().background(bgColor)) {
        state.below?.let { below ->
            key(below) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(bgColor)
                        .graphicsLayer {
                            val p = state.progress.value.coerceIn(0f, 1f)
                            translationX = -size.width * 0.30f * p
                        }
                        .drawWithContent {
                            drawContent()
                            val dim = dimMax * state.progress.value.coerceIn(0f, 1f)
                            if (dim > 0.002f) {
                                drawRect(Color.Black.copy(alpha = dim))
                            }
                        }
                ) {
                    content(below)
                }
            }
        }
        key(state.top) {
            PushPopOverlayLayer(
                progressProvider = { state.progress.value }
            ) {
                Box(modifier = Modifier.fillMaxSize().background(bgColor)) {
                    content(state.top)
                }
            }
        }
    }
}

/**
 * State-driven hierarchical Push/Pop host with built-in velocity-carrying [PredictiveBackHandler].
 * Drop-in replacement for [LinerCurtainHost] on hierarchical pages (Settings, Home, Library) so rapid
 * back gestures, finger-tracked predictive back, and programmatic pushes share the exact same
 * unbreakable single-Animatable physics as the Profile overlay.
 */
@Composable
fun <T> PushPopPageHost(
    targetState: T,
    depthOf: (T) -> Int,
    onPop: (poppedTo: T) -> Unit,
    modifier: Modifier = Modifier,
    predictiveBackEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    content: @Composable (T) -> Unit
) {
    val scope = rememberCoroutineScope()
    val motionPrefs = LocalMotionPrefs.current
    val effectiveReduced = reducedMotion || motionPrefs.reduced || motionPrefs.lowPower
    val state = remember { PushPopState(targetState, scope) }
    val latestOnPop by rememberUpdatedState(onPop)
    val latestReduced by rememberUpdatedState(effectiveReduced)

    LaunchedEffect(targetState, effectiveReduced) {
        if (state.isPopping && state.pendingPopTarget == targetState) {
            return@LaunchedEffect
        }
        if (targetState == state.top) {
            if (state.isPopping) {
                // User re-entered the same page while it was popping out: smoothly cancel the pop!
                state.cancelPop(reduced = effectiveReduced)
            }
            return@LaunchedEffect
        }
        val effectiveTop = if (state.isPopping) (state.pendingPopTarget ?: state.below ?: state.top) else state.top
        val targetDepth = depthOf(targetState)
        val currentDepth = depthOf(effectiveTop)
        when {
            targetDepth > currentDepth -> state.push(targetState, reduced = effectiveReduced)
            targetDepth < currentDepth -> {
                if (targetState == state.below) {
                    state.finishPop(reduced = effectiveReduced)
                } else {
                    state.popTo(targetState, reduced = effectiveReduced)
                }
            }
            else -> state.replaceTop(targetState)
        }
    }

    PredictiveBackHandler(
        enabled = predictiveBackEnabled && state.canInteractivePop
    ) { events ->
        var lastP = if (state.isPopping && state.stack.size > 2) 1f else state.progress.value
        var lastT = System.nanoTime()
        var vel = 0f
        var committed = false
        try {
            events.collect { e ->
                val p = (1f - e.progress).coerceIn(0f, 1f)
                val now = System.nanoTime()
                val dt = (now - lastT) / 1_000_000_000f
                if (dt > 0.0005f) vel = ((p - lastP) / dt).coerceIn(-6.5f, 6.5f)
                lastP = p
                lastT = now
                state.dragBack(p)
            }
            committed = true
            state.finishPop(
                velocity = vel,
                reduced = latestReduced,
                onBeforeAnimate = { poppedTo -> latestOnPop(poppedTo) }
            )
        } catch (_: CancellationException) {
            if (!committed) {
                state.cancelPop(velocity = vel, reduced = latestReduced)
            }
        }
    }

    PushPopHost(
        state = state,
        modifier = modifier,
        content = content
    )
}
