package com.vinchord.player.ui.components

import android.os.Build
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.ui.theme.vinylBouncyTouch
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay

/**
 * Screen-scoped live glass backdrop host with Home-style song-reactive 2-panel ambient gradient.
 *
 * Captures [backdropContent] (and the dynamic 2-panel accent gradient behind it) into a local
 * Haze 2.3.0 [HazeState] and Kyant0 [LayerBackdrop] (with null locals inside [backdropContent]
 * to prevent cyclic self-sampling), then exposes both live backdrops to [overlayContent] as a
 * true sibling so every floating pill, circular button, and floating glass menu refracts
 * scrolling content and ambient color live in both Liquid Glass (Kyant0) and Frosted Glass (Haze).
 */
@Composable
fun RevampGlassBackdropHost(
    modifier: Modifier = Modifier,
    showAmbientGradient: Boolean = true,
    backdropContent: @Composable BoxScope.() -> Unit,
    overlayContent: @Composable BoxScope.() -> Unit
) {
    val localHazeState = remember { HazeState() }
    val localLiquidBackdrop = rememberLayerBackdrop()
    val isWaveTransitionActive = LocalWaveTransitionActive.current
    val isGlassmorphism = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
        !isWaveTransitionActive

    val bgColor = MaterialTheme.colorScheme.background
    val isDark = bgColor.luminance() < 0.5f
    val rawAccent = LocalVinylDynamicAccent.current
    val primaryWash by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(durationMillis = 520),
        label = "revampPrimaryWash"
    )
    val secondaryTarget = remember(rawAccent, isDark) {
        val companion = if (isDark) Color(0xFF1F2A3C) else Color(0xFFDCE4F2)
        lerpColor(rawAccent, companion, if (isDark) 0.42f else 0.52f)
    }
    val secondaryWash by animateColorAsState(
        targetValue = secondaryTarget,
        animationSpec = tween(durationMillis = 560),
        label = "revampSecondaryWash"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // Sibling 1: Song-reactive 2-panel ambient gradient + full-bleed scrollable screen content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = localHazeState)
                .then(if (isGlassmorphism) Modifier.layerBackdrop(localLiquidBackdrop) else Modifier)
                .then(
                    if (showAmbientGradient) {
                        Modifier.drawWithCache {
                            val gradHeight = (size.height * 0.54f).coerceAtLeast(360.dp.toPx())
                            val topAlpha = if (isDark) 0.46f else 0.22f
                            val midPeakAlpha = if (isDark) 0.52f else 0.28f
                            val panePrimaryAlpha = if (isDark) 0.34f else 0.18f
                            val paneSecondaryAlpha = if (isDark) 0.28f else 0.15f
                            val maxDim = maxOf(size.width, gradHeight).coerceAtLeast(1f)

                            val studioWash = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to primaryWash.copy(alpha = topAlpha),
                                    0.28f to primaryWash.copy(alpha = midPeakAlpha * 0.88f),
                                    0.54f to secondaryWash.copy(alpha = midPeakAlpha * 0.72f),
                                    0.76f to secondaryWash.copy(alpha = topAlpha * 0.34f),
                                    0.91f to secondaryWash.copy(alpha = topAlpha * 0.08f),
                                    1.00f to Color.Transparent
                                ),
                                startY = 0f,
                                endY = gradHeight
                            )
                            val leftPaneGlow = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to primaryWash.copy(alpha = panePrimaryAlpha),
                                    0.50f to primaryWash.copy(alpha = panePrimaryAlpha * 0.40f),
                                    1.00f to Color.Transparent
                                ),
                                center = Offset(size.width * 0.20f, gradHeight * 0.26f),
                                radius = maxDim * 0.76f
                            )
                            val rightPaneGlow = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.00f to secondaryWash.copy(alpha = paneSecondaryAlpha),
                                    0.52f to secondaryWash.copy(alpha = paneSecondaryAlpha * 0.36f),
                                    1.00f to Color.Transparent
                                ),
                                center = Offset(size.width * 0.84f, gradHeight * 0.42f),
                                radius = maxDim * 0.72f
                            )
                            val bottomFeather = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.00f to Color.Transparent,
                                    0.66f to Color.Transparent,
                                    0.88f to bgColor.copy(alpha = 0.65f),
                                    1.00f to bgColor
                                ),
                                startY = 0f,
                                endY = gradHeight
                            )
                            onDrawBehind {
                                drawRect(color = bgColor)
                                drawRect(brush = studioWash, size = size.copy(height = gradHeight))
                                drawRect(brush = leftPaneGlow, size = size.copy(height = gradHeight))
                                drawRect(brush = rightPaneGlow, size = size.copy(height = gradHeight))
                                drawRect(brush = bottomFeather, size = size.copy(height = gradHeight))
                            }
                        }
                    } else Modifier
                )
        ) {
            CompositionLocalProvider(
                LocalQuietGlassHazeState provides null,
                LocalLiquidGlassBackdrop provides null
            ) {
                backdropContent()
            }
        }

        // Sibling 2: Floating pills, circular orbs & popovers sampling live Haze / Kyant0 glass
        CompositionLocalProvider(
            LocalQuietGlassHazeState provides localHazeState,
            LocalLiquidGlassBackdrop provides if (isGlassmorphism) localLiquidBackdrop else null
        ) {
            overlayContent()
        }
    }
}

/**
 * Option displayed inside the bouncy spring-expanding centered source pill
 * (e.g., Local Storage with '>' folder shortcut, and Cloud).
 */
data class RevampSourceOption(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val isSelected: Boolean,
    val onSelect: () -> Unit,
    val accessoryIcon: ImageVector? = null,
    val accessoryContentDescription: String? = null,
    val onAccessoryClick: (() -> Unit)? = null
)

/**
 * Pure floating transparent 2-row glass header (zero backdrop bar behind pills):
 * - Row 1: [<] Back orb · Compact centered [Title > ⌄] floating glass pill (bouncy spring-expanding
 *   clean source dropdown without duplicating the active source name, plus optional idle peek-scroll
 *   subtitle like "3/5 folders" with cooldown) · [🔍] Search orb (stretches smoothly across Row 1).
 * - Row 2 (optional): Left compact floating pill (e.g., "248 songs · A–Z ⌄" or "A–Z ⌄" on Artists)
 *   + Right circular glass Shuffle button (accent icon only) and circular glass Play button
 *   (filled with dynamic accent color; omitted on Artists via [showPlayShuffle] = false).
 *
 * Follows both Kyant0 Liquid Glass (Glassmorphism) and Haze 2.3.0 Frosted Glass automatically.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RevampSectionTopChrome(
    title: String,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onTitlePillClick: (() -> Unit)? = null,
    onTitleAccessoryClick: (() -> Unit)? = null,
    titleAccessoryContentDescription: String = "Folders",
    peekSubtitle: String? = null,
    sourceOptions: List<RevampSourceOption> = emptyList(),
    onTitleAnchorPositioned: ((Rect) -> Unit)? = null,
    showSearch: Boolean = true,
    searchExpanded: Boolean = false,
    searchQuery: String = "",
    searchPlaceholder: String = "Search...",
    onExpandSearch: () -> Unit = {},
    onCollapseSearch: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    showActionRow: Boolean = true,
    showPlayShuffle: Boolean = true,
    leftPillText: String? = null,
    hasTracks: Boolean = true,
    onPlayAll: () -> Unit = {},
    onShuffleAll: () -> Unit = {},
    showMoreButton: Boolean = true,
    moreHighlighted: Boolean = false,
    moreContentDescription: String = "View, sort, and folder options",
    onMoreClick: () -> Unit = {},
    onMoreLongClick: (() -> Unit)? = null,
    onMoreAnchorPositioned: ((Rect) -> Unit)? = null,
    extraRowActions: (@Composable RowScope.() -> Unit)? = null
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val rawAccent = LocalVinylDynamicAccent.current
    val accent = rawAccent.readableAccentOnGlass(isDarkSurface = isDark)
    val playIconOnAccent = if (rawAccent.luminance() > 0.48f) Color(0xFF101014) else Color.White
    val pillHeight = 42.dp
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var sourcePillExpanded by remember(title, sourceOptions.size) { mutableStateOf(false) }

    // One-shot idle peek-scroll ticker for folder count (e.g. "3/5 folders") with 35s cooldown
    var showingPeek by remember { mutableStateOf(false) }
    var lastPeekAtMs by remember { mutableLongStateOf(0L) }
    var lastPeekedValue by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(peekSubtitle, sourcePillExpanded, searchExpanded) {
        if (peekSubtitle.isNullOrBlank() || sourcePillExpanded || searchExpanded) {
            showingPeek = false
            return@LaunchedEffect
        }
        val now = SystemClock.elapsedRealtime()
        val cooldownElapsed = lastPeekAtMs == 0L || (now - lastPeekAtMs) >= 35_000L
        val valueChanged = peekSubtitle != lastPeekedValue
        if (!cooldownElapsed && !valueChanged) return@LaunchedEffect

        delay(1500L)
        showingPeek = true
        lastPeekAtMs = SystemClock.elapsedRealtime()
        lastPeekedValue = peekSubtitle
        delay(2600L)
        showingPeek = false
    }

    val searchProgress by animateFloatAsState(
        targetValue = if (searchExpanded && showSearch) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "revampSearchStretch"
    )

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            sourcePillExpanded = false
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: Floating [<] Back · Compact centered [Title > ⌄] pill · Stretching [🔍] Search pill
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
        ) {
            val totalWidth = maxWidth
            val gap = 8.dp
            val hasBack = onBack != null
            val leftSpace = if (hasBack) pillHeight + gap else 0.dp
            val rightSpace = if (showSearch) pillHeight + gap else 0.dp
            val symmetricSideInset = maxOf(leftSpace, rightSpace)
            val availableCenterWidth = (totalWidth - symmetricSideInset * 2).coerceAtLeast(136.dp)
            val pillCapWidth = if (sourcePillExpanded) {
                minOf(availableCenterWidth, 238.dp)
            } else {
                minOf(availableCenterWidth, 218.dp)
            }

            // Left [<] Back orb (fades out gently as search stretches)
            if (hasBack) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .graphicsLayer {
                            alpha = (1f - searchProgress * 1.45f).coerceIn(0f, 1f)
                            scaleX = 1f - searchProgress * 0.14f
                            scaleY = 1f - searchProgress * 0.14f
                        }
                ) {
                    VinylBackButton(
                        onClick = { if (searchProgress < 0.25f) onBack?.invoke() },
                        size = pillHeight
                    )
                }
            }

            // Compact centered [Title > ⌄] floating glass pill with clean non-duplicating dropdown
            val canExpandSource = sourceOptions.isNotEmpty()
            val canTapTitle = canExpandSource || onTitlePillClick != null
            Box(
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(max = pillCapWidth)
                    .graphicsLayer {
                        val fade = (1f - searchProgress * 1.65f).coerceIn(0f, 1f)
                        alpha = fade
                        scaleX = 0.94f + 0.06f * fade
                        scaleY = 0.94f + 0.06f * fade
                    }
            ) {
                val pillShape = if (sourcePillExpanded) RoundedCornerShape(22.dp) else CircleShape
                QuietGlassSurface(
                    shape = pillShape,
                    shadowElevation = if (sourcePillExpanded) 10.dp else 5.dp,
                    contentAlignment = Alignment.TopCenter,
                    modifier = Modifier
                        .widthIn(min = 128.dp, max = pillCapWidth)
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = 0.66f,
                                stiffness = 420f
                            )
                        )
                        .then(
                            if (onTitleAnchorPositioned != null) {
                                Modifier.onGloballyPositioned { coords ->
                                    onTitleAnchorPositioned(coords.boundsInRoot())
                                }
                            } else Modifier
                        )
                        .clip(pillShape)
                ) {
                    if (!sourcePillExpanded || !canExpandSource) {
                        // Collapsed floating pill: [Title / PeekSubtitle] + optional '>' folder button + '⌄' dropdown arrow
                        Row(
                            modifier = Modifier
                                .height(pillHeight)
                                .then(
                                    if (canTapTitle) {
                                        Modifier
                                            .vinylBouncyTouch(pressedScale = 0.96f)
                                            .clickable(
                                                enabled = searchProgress < 0.2f,
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) {
                                                if (canExpandSource) {
                                                    sourcePillExpanded = true
                                                } else {
                                                    onTitlePillClick?.invoke()
                                                }
                                            }
                                    } else Modifier
                                )
                                .padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            AnimatedContent(
                                targetState = if (showingPeek && !peekSubtitle.isNullOrBlank()) peekSubtitle else title,
                                transitionSpec = {
                                    (slideInVertically(
                                        animationSpec = spring(dampingRatio = 0.82f, stiffness = 360f)
                                    ) { fullH -> fullH } + fadeIn(tween(220))) togetherWith
                                        (slideOutVertically(
                                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 380f)
                                        ) { fullH -> -fullH } + fadeOut(tween(180)))
                                },
                                label = "revampTitlePeekTicker"
                            ) { displayedText ->
                                val isPeekState = showingPeek && displayedText == peekSubtitle
                                Text(
                                    text = displayedText,
                                    fontFamily = LocalVinylFontRoles.current.title,
                                    fontWeight = if (isPeekState) FontWeight.SemiBold else FontWeight.Bold,
                                    fontSize = if (isPeekState) 14.sp else 15.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    color = if (isPeekState) accent else MaterialTheme.colorScheme.onSurface
                                )
                            }

                            if (onTitleAccessoryClick != null) {
                                Spacer(modifier = Modifier.width(2.dp))
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(26.dp)
                                        .clip(CircleShape)
                                        .vinylBouncyTouch(pressedScale = 0.86f)
                                        .clickable(
                                            enabled = searchProgress < 0.2f,
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onTitleAccessoryClick
                                        )
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                        contentDescription = titleAccessoryContentDescription,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            if (canExpandSource) {
                                Spacer(modifier = Modifier.width(3.dp))
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Switch source",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    } else {
                        // Expanded clean source menu: shows ONLY Local Storage (with > folder icon) & Cloud — never duplicated!
                        Column(
                            modifier = Modifier
                                .widthIn(min = 204.dp, max = pillCapWidth)
                                .padding(vertical = 4.dp)
                        ) {
                            sourceOptions.forEachIndexed { idx, option ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            sourcePillExpanded = false
                                            option.onSelect()
                                        }
                                        .padding(horizontal = 14.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = option.icon,
                                        contentDescription = null,
                                        tint = if (option.isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (option.isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (option.isSelected) accent else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (option.onAccessoryClick != null && option.accessoryIcon != null) {
                                            Box(
                                                contentAlignment = Alignment.Center,
                                                modifier = Modifier
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .vinylBouncyTouch(pressedScale = 0.86f)
                                                    .clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null
                                                    ) {
                                                        sourcePillExpanded = false
                                                        option.onAccessoryClick.invoke()
                                                    }
                                            ) {
                                                Icon(
                                                    imageVector = option.accessoryIcon,
                                                    contentDescription = option.accessoryContentDescription,
                                                    tint = if (option.isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    }
                                    if (idx == 0) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier
                                                .size(24.dp)
                                                .clip(CircleShape)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) { sourcePillExpanded = false }
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.KeyboardArrowUp,
                                                contentDescription = "Collapse source menu",
                                                tint = accent,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Right [🔍] Search orb that stretches smoothly across Row 1 when expanded
            if (showSearch) {
                val expandedBarWidth = (totalWidth - pillHeight - gap).coerceAtLeast(pillHeight)
                val currentSearchWidth = pillHeight + (expandedBarWidth - pillHeight) * searchProgress

                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .height(pillHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 5.dp,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .width(currentSearchWidth)
                            .height(pillHeight)
                            .clip(CircleShape)
                            .then(
                                if (!searchExpanded) {
                                    Modifier
                                        .vinylBouncyTouch(pressedScale = 0.90f)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = onExpandSearch
                                        )
                                } else Modifier
                            )
                    ) {
                        if (searchProgress < 0.25f) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 14.dp)
                                    .graphicsLayer { alpha = ((searchProgress - 0.22f) / 0.55f).coerceIn(0f, 1f) },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp)
                                )
                                Box(
                                    modifier = Modifier.weight(1f),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (searchQuery.isEmpty()) {
                                        Text(
                                            text = searchPlaceholder,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = searchQuery,
                                        onValueChange = onQueryChange,
                                        singleLine = true,
                                        textStyle = TextStyle(
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 14.5.sp,
                                            fontWeight = FontWeight.Medium
                                        ),
                                        cursorBrush = SolidColor(accent),
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester)
                                    )
                                }
                                if (searchQuery.isNotEmpty()) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(26.dp)
                                            .clip(CircleShape)
                                            .vinylBouncyTouch(pressedScale = 0.86f)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { onQueryChange("") }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear search",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (searchProgress > 0.12f) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                alpha = ((searchProgress - 0.12f) / 0.5f).coerceIn(0f, 1f)
                                scaleX = 0.75f + 0.25f * searchProgress
                                scaleY = 0.75f + 0.25f * searchProgress
                            }
                        ) {
                            VinylTopBarCircleButton(
                                onClick = {
                                    keyboard?.hide()
                                    onCollapseSearch()
                                },
                                icon = Icons.Default.Close,
                                contentDescription = "Close search",
                                size = pillHeight
                            )
                        }
                    }
                }
            }
        }

        // Row 2: Left compact floating pill ("248 songs · A–Z ⌄" or "A–Z ⌄") + Right circular Shuffle & Accent-filled Play
        if (showActionRow && !searchExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pillHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!leftPillText.isNullOrBlank()) {
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 4.dp,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .height(38.dp)
                            .then(
                                if (onMoreAnchorPositioned != null) {
                                    Modifier.onGloballyPositioned { coords ->
                                        onMoreAnchorPositioned(coords.boundsInRoot())
                                    }
                                } else Modifier
                            )
                            .vinylBouncyTouch(pressedScale = 0.95f)
                            .clip(CircleShape)
                            .combinedClickable(
                                enabled = showMoreButton,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onMoreClick,
                                onLongClick = onMoreLongClick
                            )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.padding(horizontal = 14.dp)
                        ) {
                            Text(
                                text = leftPillText,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = if (moreHighlighted) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (showMoreButton) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = moreContentDescription,
                                    tint = if (moreHighlighted) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                } else if (showMoreButton) {
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 5.dp,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(pillHeight)
                            .then(
                                if (onMoreAnchorPositioned != null) {
                                    Modifier.onGloballyPositioned { coords ->
                                        onMoreAnchorPositioned(coords.boundsInRoot())
                                    }
                                } else Modifier
                            )
                            .vinylBouncyTouch(pressedScale = 0.90f)
                            .clip(CircleShape)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onMoreClick,
                                onLongClick = onMoreLongClick
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreHoriz,
                            contentDescription = moreContentDescription,
                            tint = if (moreHighlighted) accent else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(21.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.weight(1f))

                extraRowActions?.invoke(this)

                if (showPlayShuffle) {
                    // Circular Shuffle button: Kyant0 / Haze glass texture, accent-colored icon only (no accent fill)
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 5.dp,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(pillHeight)
                            .vinylBouncyTouch(pressedScale = 0.90f)
                            .clip(CircleShape)
                            .clickable(
                                enabled = hasTracks,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onShuffleAll
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (hasTracks) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Circular Play button: Kyant0 / Haze glass texture filled with dynamic accent color
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 6.dp,
                        tintColor = rawAccent.copy(alpha = if (hasTracks) 0.84f else 0.34f),
                        fallbackColor = rawAccent.copy(alpha = if (hasTracks) 0.92f else 0.38f),
                        borderColor = Color.White.copy(alpha = if (hasTracks) 0.32f else 0.14f),
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(pillHeight)
                            .vinylBouncyTouch(pressedScale = 0.90f)
                            .clip(CircleShape)
                            .clickable(
                                enabled = hasTracks,
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onPlayAll
                            )
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = if (hasTracks) playIconOnAccent else playIconOnAccent.copy(alpha = 0.55f),
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
            }
        }
    }
}
