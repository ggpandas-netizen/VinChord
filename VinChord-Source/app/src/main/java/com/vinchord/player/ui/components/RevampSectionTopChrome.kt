package com.vinchord.player.ui.components

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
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

/**
 * Screen-scoped live glass backdrop host.
 *
 * Captures [backdropContent] into a local Haze 2.3.0 [HazeState] and Kyant0 [LayerBackdrop]
 * (with null locals inside [backdropContent] to prevent cyclic self-sampling), then exposes
 * both live backdrops to [overlayContent] as a true sibling so every floating pill, circular
 * button, and floating glass menu refracts scrolling content live in both Liquid Glass
 * (Kyant0) and Frosted Glass (Haze) themes.
 */
@Composable
fun RevampGlassBackdropHost(
    modifier: Modifier = Modifier,
    backdropContent: @Composable BoxScope.() -> Unit,
    overlayContent: @Composable BoxScope.() -> Unit
) {
    val localHazeState = remember { HazeState() }
    val localLiquidBackdrop = rememberLayerBackdrop()
    val isGlassmorphism = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(modifier = modifier.fillMaxSize()) {
        // Sibling 1: Captured full-bleed scrollable screen content
        Box(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = localHazeState)
                .then(if (isGlassmorphism) Modifier.layerBackdrop(localLiquidBackdrop) else Modifier)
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
 * (e.g., Local Storage / Cloud).
 */
data class RevampSourceOption(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val isSelected: Boolean,
    val onSelect: () -> Unit
)

/**
 * Pure floating transparent 2-row glass header (zero backdrop bar behind pills):
 * - Row 1: [<] Back orb · Compact centered [Title ⌄] floating glass pill (bouncy spring-expanding
 *   when [sourceOptions] is provided) · [🔍] Search orb (stretches smoothly across Row 1 while the
 *   centered title pill fades out).
 * - Row 2 (optional): [▶ Play] glass pill · [🔀 Shuffle] glass pill · [⋯] multi-function orb
 *   (1-tap opens floating glass menu; long-press triggers quick-cycle layout).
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
    val accent = LocalVinylDynamicAccent.current.readableAccentOnGlass(isDarkSurface = isDark)
    val pillHeight = 42.dp
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }
    var sourcePillExpanded by remember(title, sourceOptions.size) { mutableStateOf(false) }

    val searchProgress by animateFloatAsState(
        targetValue = if (searchExpanded && showSearch) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 460f),
        label = "revampSearchStretch"
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (sourcePillExpanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "revampSourceChevron"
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
        // Row 1: Floating [<] Back · Compact centered [Title ⌄] pill · Stretching [🔍] Search pill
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
            // Keep title pill sleek & compact-medium (consistent across Favourites, Settings, Local Storage, Cloud)
            val availableCenterWidth = (totalWidth - symmetricSideInset * 2).coerceAtLeast(136.dp)
            val pillCapWidth = if (sourcePillExpanded) {
                minOf(availableCenterWidth, 232.dp)
            } else {
                minOf(availableCenterWidth, 212.dp)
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

            // Compact centered [Title ⌄] floating glass pill with bouncy spring expansion
            val canExpandSource = sourceOptions.isNotEmpty()
            val canTapTitle = canExpandSource || onTitlePillClick != null
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .widthIn(min = 142.dp, max = pillCapWidth)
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
                        .animateContentSize(
                            animationSpec = spring(
                                dampingRatio = 0.62f,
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
                    Column {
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
                                                    sourcePillExpanded = !sourcePillExpanded
                                                } else {
                                                    onTitlePillClick?.invoke()
                                                }
                                            }
                                    } else Modifier
                                )
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = title,
                                fontFamily = LocalVinylFontRoles.current.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            if (canExpandSource) {
                                Spacer(modifier = Modifier.width(5.dp))
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Switch source",
                                    tint = accent,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .graphicsLayer { rotationZ = chevronRotation }
                                )
                            }
                        }

                        AnimatedVisibility(
                            visible = sourcePillExpanded && canExpandSource,
                            enter = fadeIn() + expandVertically(
                                animationSpec = spring(dampingRatio = 0.64f, stiffness = 420f)
                            ),
                            exit = fadeOut() + shrinkVertically(
                                animationSpec = spring(dampingRatio = 0.85f, stiffness = 480f)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(min = 196.dp, max = pillCapWidth)
                                    .padding(bottom = 6.dp)
                            ) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                                )
                                sourceOptions.forEach { option ->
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
                                            .padding(horizontal = 16.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = option.icon,
                                            contentDescription = null,
                                            tint = if (option.isSelected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (option.isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                            color = if (option.isSelected) accent else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (option.isSelected) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = accent,
                                                modifier = Modifier.size(16.dp)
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

        // Row 2: [▶ Play] pill · [🔀 Shuffle] pill · [⋯] Multi-function orb
        if (showActionRow && !searchExpanded) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pillHeight),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuietGlassSurface(
                    shape = CircleShape,
                    shadowElevation = 4.dp,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(pillHeight)
                        .vinylBouncyTouch(pressedScale = 0.95f)
                        .clip(CircleShape)
                        .clickable(
                            enabled = hasTracks,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onPlayAll
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play",
                            tint = if (hasTracks) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Play",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasTracks) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            maxLines = 1
                        )
                    }
                }

                QuietGlassSurface(
                    shape = CircleShape,
                    shadowElevation = 4.dp,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .weight(1f)
                        .height(pillHeight)
                        .vinylBouncyTouch(pressedScale = 0.95f)
                        .clip(CircleShape)
                        .clickable(
                            enabled = hasTracks,
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onShuffleAll
                        )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Shuffle",
                            tint = if (hasTracks) accent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Shuffle",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (hasTracks) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            maxLines = 1
                        )
                    }
                }

                if (showMoreButton) {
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

                extraRowActions?.invoke(this)
            }
        }
    }
}
