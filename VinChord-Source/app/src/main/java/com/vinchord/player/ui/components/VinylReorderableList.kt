package com.vinchord.player.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.border

/**
 * Shared VinChord drag-to-reorder engine used consistently across Queue and Playlists:
 * - Captures drag handle gestures in [PointerEventPass.Initial] so parent LazyColumn never steals drag.
 * - Matches swaps directly against live [LazyListState.layoutInfo] visible neighbor midpoints (0.55f hysteresis)
 *   with layout synchronization (`draggedInfo.index == baseLazyOffset + draggingIndex`) so swaps never jitter.
 * - Clamps cleanly at list top/bottom boundaries and settles smoothly via spring animation on release.
 * - Auto-scrolls smoothly up/down when holding a dragged track near the top or bottom viewport edge.
 */
private val ReorderRowShape = RoundedCornerShape(14.dp)
private val ReorderColumnShape = RoundedCornerShape(12.dp)

@Stable
class VinylReorderState(
    val listState: LazyListState,
    private val scope: CoroutineScope,
    private val itemCountProvider: () -> Int,
    private val onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    private val onDragEnd: ((startIndex: Int, endIndex: Int) -> Unit)? = null,
    val indexOffset: Int = 0
) {
    var draggingItemKey by mutableStateOf<Any?>(null)
        private set

    var settlingItemKey by mutableStateOf<Any?>(null)
        private set

    var dragStartIndex by mutableIntStateOf(-1)
        private set

    var draggingIndex by mutableIntStateOf(-1)
        private set

    var dragOffsetY by mutableFloatStateOf(0f)
        private set

    internal val settleAnim = Animatable(0f)
    private var settleJob: Job? = null

    var activeRowHeightPx: Float = 160f
        internal set

    private var baseLazyOffset: Int = 0

    fun startDrag(key: Any, currentIndex: Int, fallbackRowHeightPx: Float) {
        settlingItemKey = null
        draggingItemKey = key
        dragStartIndex = currentIndex
        draggingIndex = currentIndex
        dragOffsetY = 0f
        val info = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
        if (info != null) {
            baseLazyOffset = info.index - currentIndex
            if (info.size > 10) activeRowHeightPx = info.size.toFloat()
        } else {
            baseLazyOffset = indexOffset
            if (fallbackRowHeightPx > 10f) activeRowHeightPx = fallbackRowHeightPx
        }
    }

    fun onDragDelta(deltaY: Float, fallbackRowHeightPx: Float = activeRowHeightPx, onSwapHaptic: () -> Unit = {}) {
        if (draggingIndex < 0) return
        val key = draggingItemKey ?: return
        val maxIdx = itemCountProvider() - 1
        if (maxIdx <= 0) return

        val edgeLimit = activeRowHeightPx * 0.28f
        val nextOffset = dragOffsetY + deltaY
        dragOffsetY = when {
            draggingIndex == 0 && nextOffset < -edgeLimit -> -edgeLimit
            draggingIndex == maxIdx && nextOffset > edgeLimit -> edgeLimit
            else -> nextOffset
        }

        val visible = listState.layoutInfo.visibleItemsInfo
        val draggedInfo = visible.firstOrNull { it.key == key } ?: return
        if (draggedInfo.size > 10) activeRowHeightPx = draggedInfo.size.toFloat()

        // Wait until LazyColumn has laid out the previous swap before evaluating the next swap
        val expectedLazyIdx = baseLazyOffset + draggingIndex
        if (draggedInfo.index != expectedLazyIdx) return

        val visualCenter = draggedInfo.offset + dragOffsetY + draggedInfo.size * 0.5f

        if (dragOffsetY > 0f && draggingIndex < maxIdx) {
            val nextInfo = visible.firstOrNull { it.index == expectedLazyIdx + 1 }
            if (nextInfo != null && visualCenter > nextInfo.offset + nextInfo.size * 0.55f) {
                val nextIdx = draggingIndex + 1
                val deltaOffset = (nextInfo.offset - draggedInfo.offset).toFloat()
                onMove(draggingIndex, nextIdx)
                draggingIndex = nextIdx
                dragOffsetY -= deltaOffset
                onSwapHaptic()
            }
        } else if (dragOffsetY < 0f && draggingIndex > 0) {
            val prevInfo = visible.firstOrNull { it.index == expectedLazyIdx - 1 }
            if (prevInfo != null && visualCenter < prevInfo.offset + prevInfo.size * 0.45f) {
                val prevIdx = draggingIndex - 1
                val deltaOffset = (draggedInfo.offset - prevInfo.offset).toFloat()
                onMove(draggingIndex, prevIdx)
                draggingIndex = prevIdx
                dragOffsetY += deltaOffset
                onSwapHaptic()
            }
        }
    }

    fun endDrag() {
        val key = draggingItemKey
        val start = dragStartIndex
        val end = draggingIndex
        val releaseOffset = dragOffsetY

        draggingItemKey = null
        dragStartIndex = -1
        draggingIndex = -1
        dragOffsetY = 0f

        if (start >= 0 && end >= 0 && start != end) {
            onDragEnd?.invoke(start, end)
        }

        settleJob?.cancel()
        if (key != null && kotlin.math.abs(releaseOffset) > 1f) {
            settlingItemKey = key
            settleJob = scope.launch {
                try {
                    settleAnim.snapTo(releaseOffset)
                    settleAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                } catch (_: CancellationException) {
                    return@launch
                } finally {
                    if (settlingItemKey == key) {
                        settlingItemKey = null
                    }
                }
            }
        }
    }

    fun isDragging(key: Any): Boolean = draggingItemKey == key
    fun isSettling(key: Any): Boolean = settlingItemKey == key
    fun isElevated(key: Any): Boolean = draggingItemKey == key || settlingItemKey == key
}

@Composable
fun rememberVinylReorderState(
    listState: LazyListState,
    itemCount: Int,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onDragEnd: ((startIndex: Int, endIndex: Int) -> Unit)? = null,
    indexOffset: Int = 0
): VinylReorderState {
    val scope = rememberCoroutineScope()
    val countRef = rememberUpdatedState(itemCount)
    val moveRef = rememberUpdatedState(onMove)
    val endRef = rememberUpdatedState(onDragEnd)
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val edgeThresholdPx = with(LocalDensity.current) { 84.dp.toPx() }
    val maxScrollSpeedPxPerSec = with(LocalDensity.current) { 560.dp.toPx() }

    val state = remember(listState, indexOffset) {
        VinylReorderState(
            listState = listState,
            scope = scope,
            itemCountProvider = { countRef.value },
            onMove = { f, t -> moveRef.value(f, t) },
            onDragEnd = { s, e -> endRef.value?.invoke(s, e) },
            indexOffset = indexOffset
        )
    }

    // Continuous smooth edge auto-scroll whenever a dragged item is held near the top or bottom viewport edge
    LaunchedEffect(state.draggingItemKey) {
        val activeKey = state.draggingItemKey ?: return@LaunchedEffect
        var lastNanos = 0L
        while (state.draggingItemKey == activeKey) {
            val now = withFrameNanos { it }
            if (lastNanos == 0L) {
                lastNanos = now
                continue
            }
            val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastNanos = now

            val layoutInfo = listState.layoutInfo
            val draggedInfo = layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey } ?: continue
            val itemTop = draggedInfo.offset + state.dragOffsetY
            val itemBottom = itemTop + draggedInfo.size
            val vpStart = layoutInfo.viewportStartOffset.toFloat()
            val vpEnd = layoutInfo.viewportEndOffset.toFloat()

            val scrollDelta = when {
                itemBottom > vpEnd - edgeThresholdPx -> {
                    val ratio = ((itemBottom - (vpEnd - edgeThresholdPx)) / edgeThresholdPx).coerceIn(0f, 1.5f)
                    maxScrollSpeedPxPerSec * ratio * dtSec
                }
                itemTop < vpStart + edgeThresholdPx -> {
                    val ratio = (((vpStart + edgeThresholdPx) - itemTop) / edgeThresholdPx).coerceIn(0f, 1.5f)
                    -maxScrollSpeedPxPerSec * ratio * dtSec
                }
                else -> 0f
            }

            if (scrollDelta != 0f) {
                val consumed = listState.scrollBy(scrollDelta)
                if (consumed != 0f) {
                    state.onDragDelta(consumed, state.activeRowHeightPx) {
                        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                }
            }
        }
    }

    return state
}

fun Modifier.vinylReorderableRow(
    state: VinylReorderState,
    key: Any
): Modifier = composed {
    val active = state.isDragging(key)
    val settling = state.isSettling(key)
    val elevated = active || settling
    val liftProgress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "reorderRowLift"
    )
    val cardTint = MaterialTheme.colorScheme.surfaceVariant
    val outlineTint = MaterialTheme.colorScheme.outline
    this
        .zIndex(if (elevated) 10f else 0f)
        .graphicsLayer {
            val scale = 1f + liftProgress * 0.018f
            translationY = when {
                active -> state.dragOffsetY
                settling -> state.settleAnim.value
                else -> 0f
            }
            scaleX = scale
            scaleY = scale
        }
        .background(
            color = if (liftProgress > 0.02f) cardTint.copy(alpha = liftProgress * 0.92f) else Color.Transparent,
            shape = ReorderRowShape
        )
        .border(
            width = 0.75.dp,
            color = if (liftProgress > 0.02f) outlineTint.copy(alpha = liftProgress * 0.24f) else Color.Transparent,
            shape = ReorderRowShape
        )
}

@Composable
fun VinylDragHandle(
    state: VinylReorderState,
    itemKey: Any,
    currentIndex: Int,
    rowHeightPx: Float,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val latestIndex by rememberUpdatedState(currentIndex)
    val latestRowHeight by rememberUpdatedState(rowHeightPx)
    val active = state.isDragging(itemKey)

    Box(
        modifier = modifier
            .size(44.dp)
            .pointerInput(itemKey) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    val pointerId = down.id
                    state.startDrag(itemKey, latestIndex, latestRowHeight)
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) {
                                break
                            }
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val dy = change.positionChange().y
                            change.consume()
                            if (dy != 0f) {
                                state.onDragDelta(dy, latestRowHeight) {
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    } finally {
                        state.endDrag()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = "Reorder",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (active) 0.95f else 0.50f),
            modifier = Modifier.size(19.dp)
        )
    }
}

/**
 * Lightweight Column-based drag-to-reorder engine for Settings ordering lists
 * (Customize Home Page, Customize Bottom Navigation) matching the exact same tactile feel.
 */
@Stable
class VinylColumnReorderState(
    private val scope: CoroutineScope,
    private val itemCountProvider: () -> Int,
    private val rowPitchPx: Float,
    private val onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    private val onDragEnd: (() -> Unit)? = null
) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set
    var settlingKey by mutableStateOf<Any?>(null)
        private set
    var draggingIndex by mutableIntStateOf(-1)
        private set
    var dragOffsetY by mutableFloatStateOf(0f)
        private set
    internal val settleAnim = Animatable(0f)
    private var settleJob: Job? = null

    fun startDrag(key: Any, index: Int) {
        settlingKey = null
        draggingKey = key
        draggingIndex = index
        dragOffsetY = 0f
    }

    fun onDragDelta(deltaY: Float, onSwapHaptic: () -> Unit = {}) {
        if (draggingIndex < 0) return
        val maxIdx = itemCountProvider() - 1
        if (maxIdx <= 0) return

        val edgeLimit = rowPitchPx * 0.28f
        val nextOffset = dragOffsetY + deltaY
        dragOffsetY = when {
            draggingIndex == 0 && nextOffset < -edgeLimit -> -edgeLimit
            draggingIndex == maxIdx && nextOffset > edgeLimit -> edgeLimit
            else -> nextOffset
        }

        val threshold = rowPitchPx * 0.54f
        if (dragOffsetY > threshold && draggingIndex < maxIdx) {
            val next = draggingIndex + 1
            onMove(draggingIndex, next)
            draggingIndex = next
            dragOffsetY -= rowPitchPx
            onSwapHaptic()
        } else if (dragOffsetY < -threshold && draggingIndex > 0) {
            val prev = draggingIndex - 1
            onMove(draggingIndex, prev)
            draggingIndex = prev
            dragOffsetY += rowPitchPx
            onSwapHaptic()
        }
    }

    fun endDrag() {
        val key = draggingKey
        val releaseOffset = dragOffsetY
        draggingKey = null
        draggingIndex = -1
        dragOffsetY = 0f
        onDragEnd?.invoke()
        settleJob?.cancel()
        if (key != null && kotlin.math.abs(releaseOffset) > 1f) {
            settlingKey = key
            settleJob = scope.launch {
                try {
                    settleAnim.snapTo(releaseOffset)
                    settleAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
                    )
                } catch (_: CancellationException) {
                    return@launch
                } finally {
                    if (settlingKey == key) settlingKey = null
                }
            }
        }
    }

    fun isDragging(key: Any): Boolean = draggingKey == key
    fun isSettling(key: Any): Boolean = settlingKey == key
}

@Composable
fun rememberVinylColumnReorderState(
    itemCount: Int,
    rowPitchPx: Float,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onDragEnd: (() -> Unit)? = null
): VinylColumnReorderState {
    val scope = rememberCoroutineScope()
    val countRef = rememberUpdatedState(itemCount)
    val moveRef = rememberUpdatedState(onMove)
    val endRef = rememberUpdatedState(onDragEnd)
    return remember(rowPitchPx) {
        VinylColumnReorderState(
            scope = scope,
            itemCountProvider = { countRef.value },
            rowPitchPx = rowPitchPx,
            onMove = { f, t -> moveRef.value(f, t) },
            onDragEnd = { endRef.value?.invoke() }
        )
    }
}

fun Modifier.vinylColumnReorderableRow(
    state: VinylColumnReorderState,
    key: Any
): Modifier = composed {
    val active = state.isDragging(key)
    val settling = state.isSettling(key)
    val liftProgress by animateFloatAsState(
        targetValue = if (active) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "colReorderLift"
    )
    val outlineTint = MaterialTheme.colorScheme.outline
    this
        .zIndex(if (active || settling) 10f else 0f)
        .graphicsLayer {
            val scale = 1f + liftProgress * 0.018f
            translationY = when {
                active -> state.dragOffsetY
                settling -> state.settleAnim.value
                else -> 0f
            }
            scaleX = scale
            scaleY = scale
        }
        .border(
            width = 0.75.dp,
            color = if (liftProgress > 0.02f) outlineTint.copy(alpha = liftProgress * 0.24f) else Color.Transparent,
            shape = ReorderColumnShape
        )
}

@Composable
fun VinylColumnDragHandle(
    state: VinylColumnReorderState,
    itemKey: Any,
    currentIndex: Int,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val latestIndex by rememberUpdatedState(currentIndex)
    val active = state.isDragging(itemKey)

    Box(
        modifier = modifier
            .size(40.dp)
            .pointerInput(itemKey) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    down.consume()
                    val pointerId = down.id
                    state.startDrag(itemKey, latestIndex)
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.count { it.pressed } > 1) break
                            val change = event.changes.firstOrNull { it.id == pointerId } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val dy = change.positionChange().y
                            change.consume()
                            if (dy != 0f) {
                                state.onDragDelta(dy) {
                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                        }
                    } finally {
                        state.endDrag()
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.DragHandle,
            contentDescription = "Drag to reorder",
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (active) 0.95f else 0.52f),
            modifier = Modifier.size(19.dp)
        )
    }
}
