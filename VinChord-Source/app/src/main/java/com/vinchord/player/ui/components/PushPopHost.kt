package com.vinchord.player.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.Motion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Reusable Apple-style horizontal push/pop overlay wrapper:
 * - Translates the incoming page from the right edge (`translationX = (1 - p) * width`)
 * - Draws a soft 24dp left-edge shadow on the incoming page purely in the draw phase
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
            }
            .drawBehind {
                val p = progressProvider().coerceIn(0f, 1f)
                if (p > 0.005f && p < 0.999f) {
                    val shadowWidth = 24.dp.toPx()
                    val edgeAlpha = 0.20f * p
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = edgeAlpha)),
                            startX = -shadowWidth,
                            endX = 0f
                        ),
                        topLeft = Offset(-shadowWidth, 0f),
                        size = Size(shadowWidth, size.height)
                    )
                }
            }
    ) {
        content()
    }
}

/**
 * Stack-based Apple push/pop state for hierarchical screens driven by one [progress] value
 * so taps, edge swipes, and Predictive Back gestures share the exact same physics.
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

    val top: T get() = stack.last()
    val below: T? get() = stack.getOrNull(stack.lastIndex - 1)
    val canPop: Boolean get() = stack.size > 1

    fun push(next: T, reduced: Boolean = false) {
        activeJob?.cancel()
        stack = stack + next
        activeJob = scope.launch {
            progress.snapTo(0f)
            progress.animateTo(1f, if (reduced) Motion.reduced() else Motion.sheet())
        }
    }

    fun dragBack(p: Float) {
        activeJob?.cancel()
        activeJob = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            progress.snapTo(p.coerceIn(0f, 1f))
        }
    }

    fun finishPop(velocity: Float = 0f, reduced: Boolean = false) {
        if (!canPop) return
        activeJob?.cancel()
        activeJob = scope.launch {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = if (reduced) Motion.reduced() else Motion.sheet(),
                initialVelocity = velocity.coerceIn(-6.5f, 6.5f)
            )
            if (stack.size > 1) {
                stack = stack.dropLast(1)
            }
            progress.snapTo(1f)
        }
    }

    fun cancelPop(velocity: Float = 0f, reduced: Boolean = false) {
        activeJob?.cancel()
        activeJob = scope.launch {
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (reduced) Motion.reduced() else Motion.sheet(),
                initialVelocity = velocity.coerceIn(-6.5f, 6.5f)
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
    Box(modifier = modifier.fillMaxSize()) {
        state.below?.let { below ->
            key(below) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            translationX = -size.width * 0.30f * state.progress.value
                        }
                        .drawWithContent {
                            drawContent()
                            val dim = 0.10f * state.progress.value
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
                progressProvider = { state.progress.value },
                content = { content(state.top) }
            )
        }
    }
}
