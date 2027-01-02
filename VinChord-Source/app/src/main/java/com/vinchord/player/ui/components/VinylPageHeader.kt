package com.vinchord.player.ui.components

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.tactileIconBounce
import com.vinchord.player.ui.theme.rememberSmoothReadableAccent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.vinchord.player.ui.theme.vinylBouncyTouch

/**
 * Shared top-level page header geometry across Home, Library, and Settings.
 * Guarantees pixel-identical title baseline, action pill vertical/horizontal alignment,
 * and stationary Profile Avatar & '+' button while ONLY the search pill smoothly
 * stretches leftward and retracts back to its resting 36.dp circle.
 */
object VinylPageHeaderSpec {
    val RowHeight: Dp = 44.dp
    val PillSize: Dp = 36.dp
    val ActionGap: Dp = 8.dp
    val HorizontalPadding: Dp = 20.dp
    val TopPadding: Dp = 12.dp
}

@Composable
fun VinylUnifiedPageHeader(
    title: String,
    profileName: String,
    profileAvatarUri: String,
    onOpenProfile: () -> Unit,
    modifier: Modifier = Modifier,
    showSearch: Boolean = false,
    searchExpanded: Boolean = false,
    searchQuery: String = "",
    searchPlaceholder: String = "Search...",
    onExpandSearch: () -> Unit = {},
    onCollapseSearch: () -> Unit = {},
    onQueryChange: (String) -> Unit = {},
    showAddButton: Boolean = false,
    onAddAction: () -> Unit = {},
    onOpenSettings: ((Offset?) -> Unit)? = null
) {
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            runCatching { focusRequester.requestFocus() }
            keyboardController?.show()
        } else {
            focusManager.clearFocus(force = false)
            keyboardController?.hide()
        }
    }

    val titleAlphaState = animateFloatAsState(
        targetValue = if (showSearch && searchExpanded) 0f else 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 320f),
        label = "headerTitleAlpha"
    )

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(VinylPageHeaderSpec.RowHeight)
    ) {
        val pillSize = VinylPageHeaderSpec.PillSize
        val gap = VinylPageHeaderSpec.ActionGap

        // Right-side stationary width occupied by Profile Avatar (+ optional Settings & Add orbs)
        val orbSize = 40.dp
        val rightButtonCount = 1 + (if (showAddButton) 1 else 0) + (if (onOpenSettings != null) 1 else 0)
        val stationaryRightWidth = orbSize * rightButtonCount + gap * rightButtonCount

        // Maximum leftward stretch width for the search pill while keeping + and Avatar stationary
        val expandedSearchWidth = (maxWidth - stationaryRightWidth).coerceAtLeast(pillSize)
        val restingRightReserve = if (showSearch) {
            stationaryRightWidth + pillSize + gap
        } else if (showAddButton) {
            stationaryRightWidth
        } else {
            pillSize + gap
        }

        val animatedSearchWidth by animateDpAsState(
            targetValue = if (showSearch && searchExpanded) expandedSearchWidth else pillSize,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = 310f),
            label = "searchPillWidth"
        )

        val fieldContentAlphaState = animateFloatAsState(
            targetValue = if (showSearch && searchExpanded) 1f else 0f,
            animationSpec = spring(dampingRatio = 0.90f, stiffness = 340f),
            label = "searchFieldAlpha"
        )

        // Left: Page title (identical baseline & font across Home, Library, Settings)
        Text(
            text = title,
            fontFamily = LocalVinylFontRoles.current.title,
            fontWeight = FontWeight.Bold,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .fillMaxWidth()
                .padding(end = restingRightReserve)
                .graphicsLayer { alpha = titleAlphaState.value }
        )

        // Right: Anchored to CenterEnd so growing the search pill stretches ONLY leftward
        // while '+' and Profile Avatar remain 100% stationary.
        val isDarkHeader = MaterialTheme.colorScheme.background.luminance() < 0.5f
        val useUnifiedGlassHeader = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(gap)
        ) {
            if (showSearch) {
                val searchInteraction = remember { MutableInteractionSource() }
                val searchPressed by searchInteraction.collectIsPressedAsState()
                val searchPillShape = RoundedCornerShape(999.dp)
                val searchPillContent: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Leftmost 36.dp search icon box — mathematically dead-center when collapsed
                        Box(
                            modifier = Modifier
                                .size(pillSize)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = searchInteraction,
                                    indication = LocalIndication.current,
                                    onClick = {
                                        if (!searchExpanded) {
                                            onExpandSearch()
                                        }
                                    }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .size(19.dp)
                                    .tactileIconBounce(selected = searchExpanded, pressed = searchPressed)
                            )
                        }

                        // Text input + Close button smoothly appear as the pill stretches leftward
                        if (animatedSearchWidth > pillSize + 32.dp) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .graphicsLayer { alpha = fieldContentAlphaState.value },
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = searchPlaceholder,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.68f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                FluidCursorBasicTextField(
                                    value = searchQuery,
                                    onValueChange = onQueryChange,
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    cursorBrush = SolidColor(LocalVinylDynamicAccent.current),
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(
                                        onSearch = {
                                            keyboardController?.hide()
                                            focusManager.clearFocus()
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .focusRequester(focusRequester)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .graphicsLayer { alpha = fieldContentAlphaState.value }
                                    .clickable(onClick = onCollapseSearch),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close search",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
                if (useUnifiedGlassHeader) {
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .width(animatedSearchWidth)
                            .height(pillSize)
                            .vinChordGlassButtonSurface(
                                shape = searchPillShape,
                                isDarkSurface = isDarkHeader
                            )
                    ) { searchPillContent() }
                } else {
                    Surface(
                        shape = searchPillShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .width(animatedSearchWidth)
                            .height(pillSize)
                    ) {
                        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.fillMaxSize()) {
                            searchPillContent()
                        }
                    }
                }
            }

            if (showAddButton) {
                val addInteraction = remember { MutableInteractionSource() }
                val addPressed by addInteraction.collectIsPressedAsState()
                val addIcon: @Composable () -> Unit = {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Create playlist or add",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .size(20.dp)
                            .tactileIconBounce(pressed = addPressed)
                    )
                }
                if (useUnifiedGlassHeader) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(pillSize)
                            .vinChordGlassButtonSurface(
                                shape = CircleShape,
                                isDarkSurface = isDarkHeader
                            )
                            .clickable(
                                interactionSource = addInteraction,
                                indication = LocalIndication.current,
                                onClick = onAddAction
                            )
                    ) { addIcon() }
                } else {
                    Surface(
                        onClick = onAddAction,
                        interactionSource = addInteraction,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.size(pillSize)
                    ) {
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                            addIcon()
                        }
                    }
                }
            }

            if (onOpenSettings != null) {
                var settingsOrbCenter by remember { mutableStateOf<Offset?>(null) }
                QuietGlassSurface(
                    shape = CircleShape,
                    shadowElevation = 6.dp,
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .onGloballyPositioned { coords ->
                            settingsOrbCenter = coords.boundsInRoot().center
                        }
                        .vinylBouncyTouch(pressedScale = 0.90f)
                        .clip(CircleShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onOpenSettings(settingsOrbCenter) }
                        )
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = "Settings",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            VinylProfileAvatarButton(
                profileName = profileName,
                profileAvatarUri = profileAvatarUri,
                onClick = onOpenProfile
            )
        }
    }
}

@Composable
fun VinylProfileAvatarButton(
    profileName: String,
    profileAvatarUri: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    QuietGlassSurface(
        shape = CircleShape,
        shadowElevation = 6.dp,
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(40.dp)
            .vinylBouncyTouch(pressedScale = 0.90f)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(2.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)),
            contentAlignment = Alignment.Center
        ) {
            VinylProfileAvatarContent(
                profileAvatarUri = profileAvatarUri,
                profileName = profileName,
                fallbackFontSize = 15.sp,
                fallbackIconSize = 19.dp
            )
        }
    }
}

@Composable
fun VinylTopBarCircleButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    size: Dp = VinylPageHeaderSpec.PillSize,
    iconSize: Dp = 19.dp,
    tint: Color? = null
) {
    val accent = LocalVinylDynamicAccent.current
    val surfaceStyle = LocalGlassSurfaceStyle.current
    val isGlass = surfaceStyle != GlassSurfaceStyle.MATERIAL
    val smoothAccent = rememberSmoothReadableAccent(
        accent = accent,
        surface = MaterialTheme.colorScheme.background,
        isGlass = isGlass
    )
    val containerColor = if (highlighted) accent.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
    val iconTint = tint ?: if (highlighted) smoothAccent else MaterialTheme.colorScheme.onBackground
    val circleInteraction = remember { MutableInteractionSource() }
    val circlePressed by circleInteraction.collectIsPressedAsState()

    if (isGlass) {
        QuietGlassSurface(
            shape = CircleShape,
            shadowElevation = 5.dp,
            borderWidth = if (highlighted) 1.1.dp else 0.75.dp,
            borderColor = if (highlighted) smoothAccent.copy(alpha = 0.52f) else Color.Unspecified,
            contentColor = iconTint,
            contentAlignment = Alignment.Center,
            modifier = modifier
                .size(size)
                .tactileIconBounce(pressed = circlePressed)
                .clip(CircleShape)
                .clickable(
                    interactionSource = circleInteraction,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick
                )
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
        return
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = circleInteraction,
        shape = CircleShape,
        color = containerColor,
        modifier = modifier
            .size(size)
            .tactileIconBounce(pressed = circlePressed)
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}
