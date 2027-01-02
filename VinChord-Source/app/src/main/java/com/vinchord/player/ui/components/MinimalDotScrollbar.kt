package com.vinchord.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.SatoshiFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Minimalist dotted vertical scrollbar with precise alphabetical section pinpointing,
 * solid circular thumb, velocity-reporting scrubbing, subtle haptic ticks (toggleable in Settings),
 * and gentle idle auto-fade.
 */
@Composable
fun MinimalDotScrollbar(
    listState: LazyListState,
    itemCount: Int,
    modifier: Modifier = Modifier,
    labelForIndex: ((Int) -> String)? = null,
    onScrubVelocityChanged: (Float) -> Unit = {}
) {
    if (itemCount <= 1) return
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var activeLabel by remember { mutableStateOf<String?>(null) }
    var lastHapticIdx by remember { mutableIntStateOf(-1) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var showIdle by remember { mutableStateOf(false) }

    // Build exact alphabetical bucket table (Letter -> first item index) so scrubbing pinpoints A-Z cleanly!
    val alphaSections = remember(itemCount, labelForIndex) {
        if (labelForIndex == null) {
            emptyList()
        } else {
            val map = LinkedHashMap<String, Int>()
            for (i in 0 until itemCount) {
                val lbl = labelForIndex(i)
                if (!map.containsKey(lbl)) {
                    map[lbl] = i
                }
            }
            map.entries.map { it.key to it.value }
        }
    }

    val scrollFractionState = remember(listState, itemCount) {
        derivedStateOf {
            val info = listState.layoutInfo
            val visible = info.visibleItemsInfo.size.coerceAtLeast(1)
            val maxFirst = (itemCount - visible).coerceAtLeast(1)
            val firstIdx = listState.firstVisibleItemIndex.toFloat()
            val firstSize = info.visibleItemsInfo.firstOrNull()?.size?.coerceAtLeast(1) ?: 1
            val subFrac = (listState.firstVisibleItemScrollOffset.toFloat() / firstSize).coerceIn(0f, 1f)
            ((firstIdx + subFrac) / maxFirst.toFloat()).coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(listState.isScrollInProgress, isDragging) {
        if (listState.isScrollInProgress || isDragging) {
            showIdle = true
        } else {
            delay(1150)
            showIdle = false
        }
    }

    fun jumpToFraction(f: Float) {
        if (alphaSections.size > 1) {
            // Pinpoint exact alphabetical section + smooth intra-section offset!
            val secPos = f * (alphaSections.size - 1)
            val secIdx = secPos.toInt().coerceIn(0, alphaSections.lastIndex)
            val (lbl, startItemIdx) = alphaSections[secIdx]
            val nextStartIdx = if (secIdx < alphaSections.lastIndex) alphaSections[secIdx + 1].second else itemCount
            val secSpan = (nextStartIdx - startItemIdx).coerceAtLeast(1)
            val subSecFrac = (secPos - secIdx).coerceIn(0f, 0.999f)
            val targetIdx = (startItemIdx + (subSecFrac * secSpan).toInt()).coerceIn(0, itemCount - 1)

            if (lbl != activeLabel) {
                activeLabel = lbl
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            scope.launch { listState.scrollToItem(targetIdx) }
        } else {
            val exactPos = f * (itemCount - 1)
            val targetIdx = exactPos.toInt().coerceIn(0, itemCount - 1)
            val subOffsetFraction = exactPos - targetIdx
            val avgItemHeight = listState.layoutInfo.visibleItemsInfo.firstOrNull()?.size ?: 180
            val pixelOffset = (subOffsetFraction * avgItemHeight).roundToInt()

            val bucket = targetIdx / (itemCount / 18).coerceAtLeast(1)
            if (bucket != lastHapticIdx) {
                lastHapticIdx = bucket
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            scope.launch { listState.scrollToItem(targetIdx, pixelOffset) }
        }
    }

    MinimalDotScrollbarCore(
        fractionProvider = { if (isDragging) dragFraction else scrollFractionState.value },
        isDragging = isDragging,
        isVisible = showIdle || isDragging,
        activeLabel = activeLabel,
        alphabetMode = alphaSections.size > 1,
        onTrackHeightMeasured = { trackHeightPx = it.coerceAtLeast(1f) },
        onDragStart = { startY ->
            isDragging = true
            lastHapticIdx = -1
            val f = (startY / trackHeightPx).coerceIn(0f, 1f)
            dragFraction = f
            jumpToFraction(f)
        },
        onDragDelta = { dragAmountY ->
            val nextF = (dragFraction + dragAmountY / trackHeightPx).coerceIn(0f, 1f)
            dragFraction = nextF
            val velocityPxPerSec = (dragAmountY * 52f).coerceIn(-4200f, 4200f)
            onScrubVelocityChanged(velocityPxPerSec)
            jumpToFraction(nextF)
        },
        onDragEnd = {
            isDragging = false
            activeLabel = null
            onScrubVelocityChanged(0f)
        },
        modifier = modifier
    )
}

@Composable
fun MinimalDotScrollbar(
    gridState: LazyGridState,
    itemCount: Int,
    columns: Int = 2,
    modifier: Modifier = Modifier,
    labelForIndex: ((Int) -> String)? = null
) {
    if (itemCount <= columns) return
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var activeLabel by remember { mutableStateOf<String?>(null) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var showIdle by remember { mutableStateOf(false) }

    val alphaSections = remember(itemCount, labelForIndex) {
        if (labelForIndex == null) emptyList() else {
            val map = LinkedHashMap<String, Int>()
            for (i in 0 until itemCount) {
                val lbl = labelForIndex(i)
                if (!map.containsKey(lbl)) map[lbl] = i
            }
            map.entries.map { it.key to it.value }
        }
    }

    val scrollFractionState = remember(gridState, itemCount) {
        derivedStateOf {
            val visible = gridState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
            val maxFirst = (itemCount - visible).coerceAtLeast(1)
            (gridState.firstVisibleItemIndex.toFloat() / maxFirst.toFloat()).coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(gridState.isScrollInProgress, isDragging) {
        if (gridState.isScrollInProgress || isDragging) {
            showIdle = true
        } else {
            delay(1150)
            showIdle = false
        }
    }

    fun jumpGrid(f: Float) {
        if (alphaSections.size > 1) {
            val secIdx = (f * (alphaSections.size - 1)).roundToInt().coerceIn(0, alphaSections.lastIndex)
            val (lbl, targetIdx) = alphaSections[secIdx]
            if (lbl != activeLabel) {
                activeLabel = lbl
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            scope.launch { gridState.scrollToItem(targetIdx) }
        } else {
            val targetIdx = (f * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
            scope.launch { gridState.scrollToItem(targetIdx) }
        }
    }

    MinimalDotScrollbarCore(
        fractionProvider = { if (isDragging) dragFraction else scrollFractionState.value },
        isDragging = isDragging,
        isVisible = showIdle || isDragging,
        activeLabel = activeLabel,
        alphabetMode = alphaSections.size > 1,
        onTrackHeightMeasured = { trackHeightPx = it.coerceAtLeast(1f) },
        onDragStart = { startY ->
            isDragging = true
            val f = (startY / trackHeightPx).coerceIn(0f, 1f)
            dragFraction = f
            jumpGrid(f)
        },
        onDragDelta = { dragAmountY ->
            val nextF = (dragFraction + dragAmountY / trackHeightPx).coerceIn(0f, 1f)
            dragFraction = nextF
            jumpGrid(nextF)
        },
        onDragEnd = {
            isDragging = false
            activeLabel = null
        },
        modifier = modifier
    )
}

@Composable
fun MinimalDotScrollbar(
    scrollState: ScrollState,
    modifier: Modifier = Modifier
) {
    if (scrollState.maxValue <= 0) return
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var lastStep by remember { mutableIntStateOf(-1) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var showIdle by remember { mutableStateOf(false) }

    val scrollFractionState = remember(scrollState) {
        derivedStateOf {
            val max = scrollState.maxValue.coerceAtLeast(1)
            (scrollState.value.toFloat() / max.toFloat()).coerceIn(0f, 1f)
        }
    }

    LaunchedEffect(scrollState.isScrollInProgress, isDragging) {
        if (scrollState.isScrollInProgress || isDragging) {
            showIdle = true
        } else {
            delay(1150)
            showIdle = false
        }
    }

    MinimalDotScrollbarCore(
        fractionProvider = { if (isDragging) dragFraction else scrollFractionState.value },
        isDragging = isDragging,
        isVisible = showIdle || isDragging,
        activeLabel = null,
        alphabetMode = false,
        onTrackHeightMeasured = { trackHeightPx = it.coerceAtLeast(1f) },
        onDragStart = { startY ->
            isDragging = true
            lastStep = -1
            val f = (startY / trackHeightPx).coerceIn(0f, 1f)
            dragFraction = f
            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            scope.launch { scrollState.scrollTo((f * scrollState.maxValue).roundToInt()) }
        },
        onDragDelta = { dragAmountY ->
            val nextF = (dragFraction + dragAmountY / trackHeightPx).coerceIn(0f, 1f)
            dragFraction = nextF
            val step = (nextF * 16f).toInt()
            if (step != lastStep) {
                lastStep = step
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
            scope.launch { scrollState.scrollTo((nextF * scrollState.maxValue).roundToInt()) }
        },
        onDragEnd = { isDragging = false },
        modifier = modifier
    )
}

@Composable
fun MinimalDotScrollbar(
    currentIndex: Float,
    itemCount: Int,
    onSeekToIndex: (Float) -> Unit,
    modifier: Modifier = Modifier,
    labelForIndex: ((Int) -> String)? = null
) {
    if (itemCount <= 1) return
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled by rememberUpdatedState(LocalVinylHapticsEnabled.current)
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var activeLabel by remember { mutableStateOf<String?>(null) }
    var lastHapticIdx by remember { mutableIntStateOf(-1) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    val maxIdx = (itemCount - 1).coerceAtLeast(1)
    val currentIndexState = rememberUpdatedState(currentIndex)

    fun seekFraction(frac: Float) {
        val clamped = frac.coerceIn(0f, 1f)
        dragFraction = clamped
        val target = clamped * maxIdx.toFloat()
        val intIdx = target.roundToInt().coerceIn(0, maxIdx)
        activeLabel = labelForIndex?.invoke(intIdx)
        if (intIdx != lastHapticIdx) {
            lastHapticIdx = intIdx
            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        onSeekToIndex(target)
    }

    MinimalDotScrollbarCore(
        fractionProvider = { if (isDragging) dragFraction else (currentIndexState.value / maxIdx.toFloat()).coerceIn(0f, 1f) },
        isDragging = isDragging,
        isVisible = isDragging,
        activeLabel = activeLabel,
        alphabetMode = labelForIndex != null,
        onTrackHeightMeasured = { h -> trackHeightPx = h.coerceAtLeast(1f) },
        onDragStart = { startY ->
            isDragging = true
            seekFraction(startY / trackHeightPx)
        },
        onDragDelta = { dy ->
            seekFraction(dragFraction + dy / trackHeightPx)
        },
        onDragEnd = {
            isDragging = false
            activeLabel = null
        },
        modifier = modifier
    )
}

@Composable
private fun MinimalDotScrollbarCore(
    fractionProvider: () -> Float,
    isDragging: Boolean,
    isVisible: Boolean,
    activeLabel: String?,
    alphabetMode: Boolean = true,
    onTrackHeightMeasured: (Float) -> Unit,
    onDragStart: (Float) -> Unit,
    onDragDelta: (Float) -> Unit,
    onDragEnd: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Auto-hide completely when idle (0f) so the scrollbar never clutters static pages
    val barAlpha by animateFloatAsState(
        targetValue = if (isDragging) 1f else if (isVisible) 0.82f else 0f,
        animationSpec = Motion.smooth(),
        label = "dotScrollbarAlpha"
    )
    val thumbRadiusDp by animateDpAsState(
        targetValue = if (isDragging) 6.dp else 4.4.dp,
        animationSpec = Motion.bouncy(),
        label = "dotThumbRadius"
    )
    val hairlineWidthDp by animateDpAsState(
        targetValue = if (isDragging) 3.5.dp else 2.25.dp,
        animationSpec = Motion.bouncy(),
        label = "hairlineThumbWidth"
    )
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = LocalVinylDynamicAccent.current.readableAccentOnGlass(isDarkSurface = isDark)
    val dotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f * barAlpha)
    val thumbColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.82f * barAlpha)
    val hairlineColor = MaterialTheme.colorScheme.onBackground.copy(alpha = (if (isDragging) 0.72f else 0.44f) * barAlpha)
    val density = LocalDensity.current
    var measuredHeightPx by remember { mutableFloatStateOf(1f) }
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDragDelta by rememberUpdatedState(onDragDelta)
    val latestOnDragEnd by rememberUpdatedState(onDragEnd)

    Box(
        modifier = modifier
            .fillMaxHeight()
            .width(if (alphabetMode) 26.dp else 18.dp)
            .onSizeChanged { sz ->
                measuredHeightPx = sz.height.toFloat().coerceAtLeast(1f)
                onTrackHeightMeasured(measuredHeightPx)
            }
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { offset -> latestOnDragStart(offset.y) },
                    onDragEnd = { latestOnDragEnd() },
                    onDragCancel = { latestOnDragEnd() },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        latestOnDragDelta(dragAmount)
                    }
                )
            },
        contentAlignment = Alignment.TopCenter
    ) {
        if (barAlpha > 0.01f) {
            Canvas(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(if (alphabetMode) 18.dp else 10.dp)
                    .align(Alignment.CenterEnd)
            ) {
                val fraction = fractionProvider()
                val padY = 10.dp.toPx()
                val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

                if (!alphabetMode) {
                    // Subtle thin hairline scrollbar for non-alphabetical views (Settings, Playlists, non-A–Z)
                    val thumbW = hairlineWidthDp.toPx()
                    val thumbH = 38.dp.toPx().coerceAtMost(usableH * 0.45f).coerceAtLeast(18.dp.toPx())
                    val maxTravel = (usableH - thumbH).coerceAtLeast(0f)
                    val topY = padY + fraction.coerceIn(0f, 1f) * maxTravel
                    val leftX = (size.width - thumbW - 2.dp.toPx()).coerceAtLeast(0f)
                    drawRoundRect(
                        color = hairlineColor,
                        topLeft = Offset(leftX, topY),
                        size = Size(thumbW, thumbH),
                        cornerRadius = CornerRadius(thumbW / 2f, thumbW / 2f)
                    )
                } else {
                    // Alphabetical dotted scrubber (auto-hides when idle)
                    val cx = size.width / 2f
                    val dotSpacing = 9.dp.toPx()
                    val dotR = 1.35.dp.toPx()
                    val thumbY = padY + fraction.coerceIn(0f, 1f) * usableH
                    val thumbR = thumbRadiusDp.toPx()

                    var y = padY
                    while (y <= size.height - padY) {
                        if (abs(y - thumbY) > thumbR + 2.dp.toPx()) {
                            drawCircle(
                                color = dotColor,
                                radius = dotR,
                                center = Offset(cx, y)
                            )
                        }
                        y += dotSpacing
                    }

                    if (isDragging) {
                        drawCircle(
                            color = accent.copy(alpha = 0.22f * barAlpha),
                            radius = thumbR * 1.95f,
                            center = Offset(cx, thumbY)
                        )
                    }
                    drawCircle(
                        color = if (isDragging) accent.copy(alpha = barAlpha) else thumbColor,
                        radius = thumbR,
                        center = Offset(cx, thumbY)
                    )
                }
            }
        }

        // Live Kyant0 Liquid Glass / Haze 2.3.0 Frosted Glass alphabet indicator bubble
        if (alphabetMode) {
            AnimatedVisibility(
                visible = isDragging && !activeLabel.isNullOrBlank(),
                enter = fadeIn(Motion.smooth()),
                exit = fadeOut(Motion.smooth()),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset {
                        val padY = with(density) { 10.dp.toPx() }
                        val usableH = (measuredHeightPx - padY * 2f).coerceAtLeast(1f)
                        val thumbY = padY + fractionProvider().coerceIn(0f, 1f) * usableH
                        val bubbleOffsetY = (thumbY - with(density) { 23.dp.toPx() }).roundToInt()
                        IntOffset(with(density) { (-34).dp.roundToPx() }, bubbleOffsetY)
                    }
            ) {
                QuietGlassSurface(
                    shape = CircleShape,
                    shadowElevation = 8.dp,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(46.dp)
                ) {
                    Text(
                        text = activeLabel.orEmpty(),
                        fontFamily = SatoshiFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = accent
                    )
                }
            }
        }
    }
}
