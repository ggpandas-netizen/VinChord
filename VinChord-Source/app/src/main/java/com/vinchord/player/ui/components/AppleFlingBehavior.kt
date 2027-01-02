package com.vinchord.player.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.ScrollableDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import com.vinchord.player.ui.theme.LocalMotionPrefs
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sign

/**
 * Native Compose 120 Hz spline fling behavior (replaces legacy Apple exponential decay so
 * Android's native fling velocity & Adaptive Refresh Rate scaling work with zero extra overhead).
 */
@Composable
fun rememberAppleFling(frictionMultiplier: Float = 0.46f): FlingBehavior =
    ScrollableDefaults.flingBehavior()

/** Native Compose spline fling behavior for smooth manual lyric browsing. */
@Composable
fun rememberLyricsFling(frictionMultiplier: Float = 0.40f): FlingBehavior =
    ScrollableDefaults.flingBehavior()

private class ElasticDrawNode(
    var offsetState: MutableFloatState,
    var orientation: Orientation
) : Modifier.Node(), DrawModifierNode {
    override fun ContentDrawScope.draw() {
        val offset = offsetState.floatValue
        if (abs(offset) <= 0.1f) {
            drawContent()
            return
        }
        if (orientation == Orientation.Vertical) {
            translate(top = offset) { this@draw.drawContent() }
        } else {
            translate(left = offset) { this@draw.drawContent() }
        }
    }
}

private data class ElasticDrawElement(
    val offsetState: MutableFloatState,
    val orientation: Orientation
) : ModifierNodeElement<ElasticDrawNode>() {
    override fun create(): ElasticDrawNode = ElasticDrawNode(offsetState, orientation)
    override fun update(node: ElasticDrawNode) {
        node.offsetState = offsetState
        node.orientation = orientation
    }
    override fun InspectorInfo.inspectableProperties() {
        name = "elasticOverscrollDraw"
    }
}

/**
 * Lightweight, zero-recomposition elastic overscroll effect using a [DrawModifierNode] for direct
 * Canvas pixel translation, synchronous drag-offset updates (no coroutine lag behind the finger),
 * quadratic resistance `(1 - progress)^2`, and a single critically damped snap-back with zero
 * double-bounce.
 */
fun Modifier.appleBouncyOverscroll(
    enabled: Boolean = true,
    orientation: Orientation = Orientation.Vertical,
    maxPullDp: Float = 88f
): Modifier = composed {
    val reducedMotion = LocalMotionPrefs.current.reduced
    if (!enabled || reducedMotion) return@composed this

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val maxPullPx = with(density) { maxPullDp.dp.toPx() }.coerceAtLeast(1f)
    val offsetState = remember { mutableFloatStateOf(0f) }
    val springJobRef = remember { arrayOfNulls<Job>(1) }

    fun cancelSpring() {
        springJobRef[0]?.cancel()
        springJobRef[0] = null
    }

    fun applyResistance(currentPx: Float, deltaPx: Float): Float {
        val progress = (abs(currentPx) / maxPullPx).coerceIn(0f, 1f)
        val resistance = (1f - progress) * (1f - progress) * 0.55f
        return (currentPx + deltaPx * resistance).coerceIn(-maxPullPx, maxPullPx)
    }

    fun settleToRest() {
        val start = offsetState.floatValue
        if (abs(start) <= 0.25f) {
            offsetState.floatValue = 0f
            return
        }
        cancelSpring()
        springJobRef[0] = scope.launch {
            val anim = Animatable(start)
            anim.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 1f, stiffness = 420f)
            ) {
                offsetState.floatValue = value
            }
            offsetState.floatValue = 0f
        }
    }

    val connection = remember(orientation, maxPullPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val cur = offsetState.floatValue
                if (abs(cur) < 0.25f || source != NestedScrollSource.UserInput) return Offset.Zero
                val axisDelta = if (orientation == Orientation.Vertical) available.y else available.x
                if (axisDelta != 0f && sign(axisDelta) != sign(cur)) {
                    cancelSpring()
                    val next = cur + axisDelta * 0.65f
                    val clamped = if (sign(next) != sign(cur)) 0f else next
                    val consumedAxis = (clamped - cur) / 0.65f
                    offsetState.floatValue = clamped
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
                cancelSpring()
                offsetState.floatValue = applyResistance(offsetState.floatValue, axisAvail)
                return if (orientation == Orientation.Vertical) Offset(0f, axisAvail) else Offset(axisAvail, 0f)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (abs(offsetState.floatValue) > 0.25f) {
                    settleToRest()
                    return available
                }
                return Velocity.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                if (abs(offsetState.floatValue) > 0.25f) {
                    settleToRest()
                }
                return Velocity.Zero
            }
        }
    }

    this
        .nestedScroll(connection)
        .then(ElasticDrawElement(offsetState = offsetState, orientation = orientation))
}
