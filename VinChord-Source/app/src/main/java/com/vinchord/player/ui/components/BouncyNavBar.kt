package com.vinchord.player.ui.components

import com.vinchord.player.ui.theme.Motion

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.readableAccentOnGlass
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.input.pointer.util.VelocityTracker
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.tactileIconBounce
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.displayCutoutPadding
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout

data class NavTabItem(
    val id: String,
    val label: String,
    val icon: ImageVector
)

/**
 * 2-Piece Flat Subtle-Frosted Navbar with Bug-Free Clear Glass Slider:
 * - Left frosted pill holds primary tabs (Home & Library) with a flat subtle-glass slider thumb.
 * - Dragging tracks finger 1:1 continuously without mid-drag stutter/restart, firing a gentle
 *   haptic tick on slot crossing and committing tab switch cleanly on release.
 * - Tap-to-switch springs smoothly between tabs.
 * - Right separate frosted circular orb holds Settings independently.
 */
@Composable
fun BouncyFloatingNavBar(
    items: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    activeAccentColor: Color? = null,
    showRightSettingsOrb: Boolean = true
) {
    if (items.isEmpty()) return
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val rawTargetAccent = activeAccentColor ?: LocalVinylDynamicAccent.current
    val targetAccent = rawTargetAccent.readableAccentOnGlass(isDarkSurface = isDark)
    val activeAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = Motion.smooth(),
        label = "navActiveAccent"
    )
    val haptics = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    val settingsOriginalIndex = items.indexOfLast { it.id.equals("SETTINGS", ignoreCase = true) }
    val hasSeparateSettingsOrb = settingsOriginalIndex >= 0 && items.size >= 2
    val mainEntries = remember(items, hasSeparateSettingsOrb) {
        items.mapIndexedNotNull { origIdx, item ->
            if (hasSeparateSettingsOrb && origIdx == settingsOriginalIndex) null else (origIdx to item)
        }
    }
    val settingsItem = if (hasSeparateSettingsOrb) items[settingsOriginalIndex] else null
    val isSettingsSelected = hasSeparateSettingsOrb && selectedIndex == settingsOriginalIndex
    val activeMainPos = mainEntries.indexOfFirst { it.first == selectedIndex }.coerceAtLeast(0)

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = 16.dp,
                end = if (showRightSettingsOrb || !hasSeparateSettingsOrb) 16.dp else 84.dp
            )
            .height(58.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 1. Left Subtle Frosted Pill with Smooth Flat Clear-Glass Slider (Home <-> Library)
        QuietGlassSurface(
            shape = RoundedCornerShape(999.dp),
            shadowElevation = 6.dp,
            glassMode = QuietGlassMode.FROSTED_BLUR,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(5.dp)
            ) {
                val tabCount = mainEntries.size.coerceAtLeast(1)
                val trackW = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
                val slotW = trackW / tabCount.toFloat()
                val slotWDp = maxWidth / tabCount

                val sliderPos = remember { Animatable(activeMainPos.toFloat()) }
                var isDragging by remember { mutableStateOf(false) }
                var dragPreviewIndex by remember { mutableIntStateOf(activeMainPos) }

                val latestSlotW by rememberUpdatedState(slotW)
                val latestMainEntries by rememberUpdatedState(mainEntries)
                val latestSelectedIndex by rememberUpdatedState(selectedIndex)
                val latestActiveMainPos by rememberUpdatedState(activeMainPos)
                val latestOnSelect by rememberUpdatedState(onSelect)
                val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)
                val motionPrefs = LocalMotionPrefs.current
                val reducedNav = motionPrefs.reduced || motionPrefs.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
                val latestReducedNav by rememberUpdatedState(reducedNav)
                val velocityTracker = remember { VelocityTracker() }

                LaunchedEffect(activeMainPos, reducedNav) {
                    if (!isDragging) {
                        dragPreviewIndex = activeMainPos
                        if (reducedNav) {
                            sliderPos.snapTo(activeMainPos.toFloat())
                        } else {
                            sliderPos.animateTo(
                                targetValue = activeMainPos.toFloat(),
                                animationSpec = Motion.snappy()
                            )
                        }
                    }
                }

                val sliderAlphaState = animateFloatAsState(
                    targetValue = if (isSettingsSelected && !isDragging) 0f else 1f,
                    animationSpec = if (reducedNav) Motion.reduced() else Motion.smooth(),
                    label = "glassSliderAlpha"
                )

                val gestureModifier = if (tabCount > 1) {
                    Modifier.pointerInput(tabCount) {
                        detectHorizontalDragGestures(
                            onDragStart = {
                                velocityTracker.resetTracking()
                                isDragging = true
                                dragPreviewIndex = sliderPos.value.roundToInt().coerceIn(0, tabCount - 1)
                            },
                            onDragCancel = {
                                isDragging = false
                                scope.launch {
                                    sliderPos.animateTo(
                                        latestActiveMainPos.toFloat(),
                                        if (latestReducedNav) Motion.reduced() else Motion.snappy()
                                    )
                                }
                            },
                            onDragEnd = {
                                val sw = latestSlotW.coerceAtLeast(1f)
                                val velSlotsPerSec = (velocityTracker.calculateVelocity().x / sw).coerceIn(-6f, 6f)
                                val projected = sliderPos.value + velSlotsPerSec * 0.10f
                                val targetIdx = projected.roundToInt().coerceIn(0, tabCount - 1)
                                isDragging = false
                                dragPreviewIndex = targetIdx
                                scope.launch {
                                    sliderPos.animateTo(
                                        targetValue = targetIdx.toFloat(),
                                        animationSpec = if (latestReducedNav) Motion.reduced() else Motion.snappy(),
                                        initialVelocity = velSlotsPerSec
                                    )
                                }
                                val entries = latestMainEntries
                                if (targetIdx in entries.indices) {
                                    val targetOriginal = entries[targetIdx].first
                                    if (targetOriginal != latestSelectedIndex) {
                                        latestOnSelect(targetOriginal)
                                    }
                                }
                            },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                velocityTracker.addPosition(change.uptimeMillis, change.position)
                                val sw = latestSlotW.coerceAtLeast(1f)
                                val maxSlot = (tabCount - 1).toFloat()
                                val rawNext = sliderPos.value + dragAmount / sw
                                val nextVal = when {
                                    rawNext < 0f -> -Motion.rubberBand(-rawNext, 0.32f, 0.45f)
                                    rawNext > maxSlot -> maxSlot + Motion.rubberBand(rawNext - maxSlot, 0.32f, 0.45f)
                                    else -> rawNext
                                }
                                scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                    sliderPos.snapTo(nextVal)
                                }
                                val crossed = nextVal.roundToInt().coerceIn(0, tabCount - 1)
                                if (crossed != dragPreviewIndex) {
                                    dragPreviewIndex = crossed
                                    if (latestHapticsEnabled) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                }
                            }
                        )
                    }
                } else Modifier

                Box(modifier = Modifier.fillMaxSize().then(gestureModifier)) {
                    // Subtle flat clear-glass thumb — translationX + alpha run 100% in Draw phase
                    val flatGlassFill = if (isDark) {
                        Color.White.copy(alpha = 0.11f)
                    } else {
                        Color.White.copy(alpha = 0.62f)
                    }
                    val subtleFlatBorder = if (isDark) {
                        Color.White.copy(alpha = 0.14f)
                    } else {
                        Color.Black.copy(alpha = 0.07f)
                    }

                    Box(
                        modifier = Modifier
                            .width(slotWDp)
                            .fillMaxHeight()
                            .graphicsLayer {
                                translationX = sliderPos.value * slotW
                                alpha = sliderAlphaState.value
                            }
                            .clip(RoundedCornerShape(999.dp))
                            .background(flatGlassFill)
                            .border(
                                width = 0.75.dp,
                                color = subtleFlatBorder,
                                shape = RoundedCornerShape(999.dp)
                            )
                    )

                    // Tab items (tap-to-switch always crisp & immediate)
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        mainEntries.forEachIndexed { localIdx, (origIdx, item) ->
                            val selected = if (isDragging) {
                                dragPreviewIndex == localIdx
                            } else {
                                !isSettingsSelected && origIdx == selectedIndex
                            }
                            val iconTint by animateColorAsState(
                                targetValue = if (selected) activeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                animationSpec = tween(durationMillis = 180),
                                label = "navTint_${item.id}"
                            )
                            val tabInteraction = remember { MutableInteractionSource() }
                            val tabPressed by tabInteraction.collectIsPressedAsState()
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .clickable(
                                        interactionSource = tabInteraction,
                                        indication = null,
                                        onClick = { onSelect(origIdx) }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                                ) {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = item.label,
                                        tint = iconTint,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .tactileIconBounce(
                                                selected = selected,
                                                pressed = tabPressed
                                            )
                                    )
                                    Text(
                                        text = item.label,
                                        style = TextStyle(
                                            fontSize = 10.5.sp,
                                            lineHeight = 11.5.sp,
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                            platformStyle = PlatformTextStyle(includeFontPadding = false)
                                        ),
                                        color = iconTint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Right Separate Subtle Frosted Circular Settings Orb
        if (showRightSettingsOrb && settingsItem != null) {
            val orbTint by animateColorAsState(
                targetValue = if (isSettingsSelected) activeAccent else MaterialTheme.colorScheme.onSurface,
                animationSpec = Motion.smooth(),
                label = "settingsOrbTint"
            )
            val settingsOrbInteraction = remember { MutableInteractionSource() }
            val settingsOrbPressed by settingsOrbInteraction.collectIsPressedAsState()
            QuietGlassSurface(
                shape = CircleShape,
                shadowElevation = 6.dp,
                glassMode = QuietGlassMode.FROSTED_BLUR,
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(58.dp)
                    .clickable(
                        interactionSource = settingsOrbInteraction,
                        indication = null,
                        onClick = { onSelect(settingsOriginalIndex) }
                    )
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                    if (isSettingsSelected) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(5.dp)
                                .clip(CircleShape)
                                .background(activeAccent.copy(alpha = if (isDark) 0.16f else 0.12f))
                        )
                    }
                    Icon(
                        imageVector = settingsItem.icon,
                        contentDescription = settingsItem.label,
                        tint = orbTint,
                        modifier = Modifier
                            .size(22.dp)
                            .tactileIconBounce(
                                selected = isSettingsSelected,
                                pressed = settingsOrbPressed,
                                tiltDegrees = 18f
                            )
                    )
                }
            }
        }
    }
}

/**
 * Circular frosted glass orb used in the collapsed scroll-down dock.
 */
@Composable
fun FloatingNavOrb(
    icon: ImageVector,
    contentDescription: String,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onSwipeUp: (() -> Unit)? = null,
    onCenterPositioned: ((Offset) -> Unit)? = null
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val activeAccent = LocalVinylDynamicAccent.current.readableAccentOnGlass(isDarkSurface = isDark)
    val glowAlphaState = animateFloatAsState(
        targetValue = if (highlighted) 1f else 0f,
        animationSpec = Motion.smooth(),
        label = "orbGlow_$contentDescription"
    )
    val tint by animateColorAsState(
        targetValue = if (highlighted) activeAccent else MaterialTheme.colorScheme.onSurface,
        animationSpec = Motion.smooth(),
        label = "orbTint_$contentDescription"
    )

    val orbMotion = LocalMotionPrefs.current
    val orbLowPower = orbMotion.reduced || orbMotion.lowPower || LocalPowerRenderPolicy.current.isLowBatteryMode
    val orbInteraction = remember { MutableInteractionSource() }
    val orbPressed by orbInteraction.collectIsPressedAsState()
    val orbScaleState = animateFloatAsState(
        targetValue = if (orbPressed && !orbLowPower) 0.93f else 1f,
        animationSpec = if (orbLowPower) Motion.reduced() else Motion.pressRelease(),
        label = "orbPressScale_$contentDescription"
    )

    val orbHaptics = LocalHapticFeedback.current
    val orbHapticsEnabled = LocalVinylHapticsEnabled.current
    val orbDensity = LocalDensity.current
    val latestOnSwipeUp by rememberUpdatedState(onSwipeUp)
    val latestOnCenterPositioned by rememberUpdatedState(onCenterPositioned)
    val swipeUpThresholdPx = with(orbDensity) { 20.dp.toPx() }

    QuietGlassSurface(
        shape = CircleShape,
        shadowElevation = 6.dp,
        glassMode = QuietGlassMode.FROSTED_BLUR,
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(58.dp)
            .then(
                if (onCenterPositioned != null) {
                    Modifier.onGloballyPositioned { coords ->
                        val topLeft = coords.positionInRoot()
                        val center = Offset(
                            topLeft.x + coords.size.width * 0.5f,
                            topLeft.y + coords.size.height * 0.5f
                        )
                        latestOnCenterPositioned?.invoke(center)
                    }
                } else Modifier
            )
            .graphicsLayer {
                val s = orbScaleState.value
                if (s != 1f) {
                    scaleX = s
                    scaleY = s
                }
            }
            .clip(CircleShape)
            .then(
                if (onSwipeUp != null) {
                    Modifier.pointerInput(swipeUpThresholdPx) {
                        var dragSumY = 0f
                        var fired = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragSumY = 0f
                                fired = false
                            },
                            onVerticalDrag = { change, dragAmount ->
                                dragSumY += dragAmount
                                if (!fired && dragSumY <= -swipeUpThresholdPx) {
                                    fired = true
                                    change.consume()
                                    if (orbHapticsEnabled) {
                                        orbHaptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    latestOnSwipeUp?.invoke()
                                }
                            }
                        )
                    }
                } else Modifier
            )
            .clickable(
                interactionSource = orbInteraction,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Canvas(modifier = Modifier.size(28.dp)) {
                val a = glowAlphaState.value
                if (a <= 0.01f) return@Canvas
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.48f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            activeAccent.copy(alpha = (if (isDark) 0.24f else 0.16f) * a),
                            Color.Transparent
                        ),
                        center = c,
                        radius = r
                    ),
                    radius = r,
                    center = c
                )
            }
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = tint,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

/**
 * Audiophile Console frosted vertical Navigation Rail used on Tablets, Foldables (unfolded),
 * and Phone Landscape.
 */
@Composable
fun QuietGlassNavRail(
    items: List<NavTabItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    compact: Boolean,
    modifier: Modifier = Modifier,
    activeAccentColor: Color? = null
) {
    if (items.isEmpty()) return
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val rawTargetAccent = activeAccentColor ?: LocalVinylDynamicAccent.current
    val targetAccent = rawTargetAccent.readableAccentOnGlass(isDarkSurface = isDark)
    val activeAccent by animateColorAsState(
        targetValue = targetAccent,
        animationSpec = Motion.smooth(),
        label = "railActiveAccent"
    )
    val railAdaptive = LocalVinylAdaptiveLayout.current
    val ultraShortRail = compact && railAdaptive.heightDp < 410
    val railWidth = if (compact) 56.dp else 72.dp

    QuietGlassSurface(
        shape = RoundedCornerShape(32.dp),
        shadowElevation = 6.dp,
        glassMode = QuietGlassMode.FROSTED_BLUR,
        modifier = modifier
            .displayCutoutPadding()
            .width(railWidth)
            .wrapContentHeight()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = if (ultraShortRail) 6.dp else 10.dp, horizontal = 4.dp),
            verticalArrangement = Arrangement.spacedBy(if (ultraShortRail) 3.dp else 6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            items.forEachIndexed { idx, item ->
                val selected = idx == selectedIndex
                val glowAlphaState = animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = Motion.smooth(),
                    label = "railGlow_${item.id}"
                )
                val iconTint by animateColorAsState(
                    targetValue = if (selected) activeAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(durationMillis = 180),
                    label = "railTint_${item.id}"
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(when { ultraShortRail -> 38.dp; compact -> 44.dp; else -> 54.dp })
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onSelect(idx) }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically)
                    ) {
                        Box(
                            modifier = Modifier.size(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                val a = glowAlphaState.value
                                if (a <= 0.01f) return@Canvas
                                val c = Offset(size.width / 2f, size.height / 2f)
                                val r = size.minDimension * 0.48f
                                drawCircle(
                                    brush = Brush.radialGradient(
                                        colors = listOf(
                                            activeAccent.copy(alpha = (if (isDark) 0.24f else 0.16f) * a),
                                            Color.Transparent
                                        ),
                                        center = c,
                                        radius = r
                                    ),
                                    radius = r,
                                    center = c
                                )
                            }
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = iconTint,
                                modifier = Modifier.size(21.dp)
                            )
                        }
                        if (!compact) {
                            Text(
                                text = item.label,
                                style = TextStyle(
                                    fontSize = 9.5.sp,
                                    lineHeight = 10.5.sp,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    platformStyle = PlatformTextStyle(includeFontPadding = false)
                                ),
                                color = iconTint,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}
