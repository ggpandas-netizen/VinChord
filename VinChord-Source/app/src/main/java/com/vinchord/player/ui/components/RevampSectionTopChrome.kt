package com.vinchord.player.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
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
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.ui.theme.vinylBouncyTouch

/**
 * Phase 3 Revamp Unified 2-Row Floating Glass Header:
 * - Row 1: [<] Back orb · [Title ↑↓] centered pill + [Layout] switcher orb beside it · [🔍] Search orb
 *   (expands cleanly into an inline frosted/liquid glass search field when active).
 * - Row 2: [▶ Play] glass pill · [🔀 Shuffle] glass pill · [📁] Folder orb (plus optional extra action).
 *
 * Shared consistently across Local Storage, Albums, Artists, Playlists, and Cloud so every section
 * breathes with the exact same sleek floating glass geometry.
 */
@Composable
fun RevampSectionTopChrome(
    title: String,
    onTitlePillClick: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    onTitleAnchorPositioned: ((Rect) -> Unit)? = null,
    layoutIcon: ImageVector? = null,
    layoutContentDescription: String = "Switch layout",
    onLayoutClick: (() -> Unit)? = null,
    onLayoutAnchorPositioned: ((Rect) -> Unit)? = null,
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
    showFolderButton: Boolean = true,
    folderHighlighted: Boolean = false,
    folderContentDescription: String = "Folders and grid options",
    onFolderClick: () -> Unit = {},
    onFolderAnchorPositioned: ((Rect) -> Unit)? = null,
    extraRowActions: (@Composable RowScope.() -> Unit)? = null
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val accent = LocalVinylDynamicAccent.current.readableAccentOnGlass(isDarkSurface = isDark)
    val pillHeight = 42.dp
    val keyboard = LocalSoftwareKeyboardController.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            runCatching { focusRequester.requestFocus() }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Row 1: [<] Back · [Title ↑↓] + [Layout] · [🔍] Search (or expanded inline glass search pill)
        AnimatedContent(
            targetState = searchExpanded && showSearch,
            transitionSpec = { fadeIn(tween(170)) togetherWith fadeOut(tween(130)) },
            label = "revampTopRowSearch"
        ) { isSearching ->
            if (isSearching) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(pillHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 5.dp,
                        glassMode = QuietGlassMode.FROSTED_BLUR,
                        modifier = Modifier
                            .weight(1f)
                            .height(pillHeight)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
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
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(pillHeight),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (onBack != null) {
                        VinylBackButton(
                            onClick = onBack,
                            size = pillHeight
                        )
                    }

                    // Centered Title + Sort/Source pill (Local Storage ↑↓ / Albums ↑↓ / Artists ↑↓ / Playlists ↑↓ / Cloud ↑↓)
                    QuietGlassSurface(
                        shape = CircleShape,
                        shadowElevation = 5.dp,
                        glassMode = QuietGlassMode.FROSTED_BLUR,
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .weight(1f)
                            .height(pillHeight)
                            .then(
                                if (onTitleAnchorPositioned != null) {
                                    Modifier.onGloballyPositioned { coords ->
                                        onTitleAnchorPositioned(coords.boundsInRoot())
                                    }
                                } else Modifier
                            )
                            .vinylBouncyTouch(pressedScale = 0.96f)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onTitlePillClick
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = title,
                                fontFamily = LocalVinylFontRoles.current.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(
                                imageVector = Icons.Default.SwapVert,
                                contentDescription = "Sort and source options",
                                tint = accent,
                                modifier = Modifier.size(17.dp)
                            )
                        }
                    }

                    // Dedicated Layout / View-Mode switcher button right beside the Local Storage / Section pill
                    if (layoutIcon != null && onLayoutClick != null) {
                        VinylTopBarCircleButton(
                            onClick = onLayoutClick,
                            icon = layoutIcon,
                            contentDescription = layoutContentDescription,
                            size = pillHeight,
                            modifier = Modifier.then(
                                if (onLayoutAnchorPositioned != null) {
                                    Modifier.onGloballyPositioned { coords ->
                                        onLayoutAnchorPositioned(coords.boundsInRoot())
                                    }
                                } else Modifier
                            )
                        )
                    }

                    if (showSearch) {
                        VinylTopBarCircleButton(
                            onClick = onExpandSearch,
                            icon = Icons.Default.Search,
                            contentDescription = "Search",
                            size = pillHeight
                        )
                    }
                }
            }
        }

        // Row 2: [▶ Play] pill · [🔀 Shuffle] pill · [📁] Folder button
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
                    glassMode = QuietGlassMode.FROSTED_BLUR,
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
                    glassMode = QuietGlassMode.FROSTED_BLUR,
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

                if (showFolderButton) {
                    VinylTopBarCircleButton(
                        onClick = onFolderClick,
                        icon = Icons.Default.Folder,
                        contentDescription = folderContentDescription,
                        highlighted = folderHighlighted,
                        size = pillHeight,
                        modifier = Modifier.then(
                            if (onFolderAnchorPositioned != null) {
                                Modifier.onGloballyPositioned { coords ->
                                    onFolderAnchorPositioned(coords.boundsInRoot())
                                }
                            } else Modifier
                        )
                    )
                }

                extraRowActions?.invoke(this)
            }
        }
    }
}
