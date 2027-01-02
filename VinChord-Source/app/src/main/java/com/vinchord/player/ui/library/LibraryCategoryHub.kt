package com.vinchord.player.ui.library

import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.ui.layout.onGloballyPositioned
import com.vinchord.player.ui.components.VinylBackButton
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberAppleFling

import androidx.compose.ui.layout.boundsInRoot

import androidx.compose.ui.geometry.Rect

import android.content.Context
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import com.vinchord.player.ui.theme.tactileIconBounce
import com.vinchord.player.ui.theme.rememberSmoothReadableAccent
import androidx.compose.material.icons.outlined.Info
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import com.vinchord.player.ui.components.FluidCursorBasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.QuietGlassSurface
import com.vinchord.player.ui.components.VinylPageHeaderSpec
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.readableAccentOn
import com.vinchord.player.ui.theme.readableAccentOnGlass
import com.vinchord.player.ui.theme.LocalVinylFontRoles

enum class LibraryRootCategory {
    LOCAL_STORAGE,
    PLAYLISTS,
    CLOUD
}

/**
 * Keeps the active Library root category across playback, Player minimize, and tab switches.
 */
object LibraryRootSessionCache {
    var activeCategory: LibraryRootCategory? = null
}

private val FOLDER_ACCENT_PRESETS = listOf(
    Color(0xFF2E7D5B), // Studio Emerald
    Color(0xFFC84B31), // Vinyl Terracotta
    Color(0xFF4F5BD5), // Indigo Press
    Color(0xFF9C528B), // Velvet Plum
    Color(0xFF3E6B89), // Slate Blue
    Color(0xFFB37D2B)  // Warm Amber
)

private const val FOLDER_PREFS_NAME = "vinchord_folder_looks"

fun loadCustomFolderLabel(context: Context, key: String, defaultLabel: String): String {
    val prefs = context.getSharedPreferences(FOLDER_PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getString("label_$key", null)?.takeIf { it.isNotBlank() } ?: defaultLabel
}

fun loadCustomFolderColorIndex(context: Context, key: String, defaultIdx: Int = 0): Int {
    val prefs = context.getSharedPreferences(FOLDER_PREFS_NAME, Context.MODE_PRIVATE)
    return prefs.getInt("color_$key", defaultIdx).coerceIn(0, FOLDER_ACCENT_PRESETS.lastIndex)
}

fun saveCustomFolderLook(context: Context, key: String, label: String, colorIdx: Int) {
    val prefs = context.getSharedPreferences(FOLDER_PREFS_NAME, Context.MODE_PRIVATE)
    prefs.edit()
        .putString("label_$key", label.trim())
        .putInt("color_$key", colorIdx.coerceIn(0, FOLDER_ACCENT_PRESETS.lastIndex))
        .apply()
}

/**
 * Default 3-Category Library Hub:
 * 1. Local Storage
 * 2. Playlists (with quick-access Liked Songs & user playlists right below)
 * 3. Cloud (Navidrome, Jellyfin, WebDAV)
 */
@Composable
fun LibraryCategoryHubView(
    localTrackCount: Int,
    favouritesCount: Int,
    playlists: List<PlaylistEntity>,
    cloudServers: List<CloudServerConfig>,
    onOpenLocalStorage: () -> Unit,
    onOpenPlaylists: () -> Unit,
    onOpenCloud: () -> Unit,
    onPlayFavourites: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val customLocalName = remember { loadCustomFolderLabel(context, "local_storage", "Local Storage") }
    val customCloudName = remember { loadCustomFolderLabel(context, "cloud_storage", "Cloud") }
    val customLocalColor = remember { FOLDER_ACCENT_PRESETS[loadCustomFolderColorIndex(context, "local_storage", 0)] }
    val enabledCloudCount = remember(cloudServers) { cloudServers.count { it.enabled } }

    LazyColumn(
        flingBehavior = rememberAppleFling(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 165.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = modifier.fillMaxSize()
    ) {
        item(key = "cat_local") {
            LibraryRootCategoryRow(
                title = customLocalName,
                subtitle = "$localTrackCount ${if (localTrackCount == 1) "song" else "songs"} · On device",
                icon = Icons.Default.Folder,
                gradient = listOf(customLocalColor, customLocalColor.copy(alpha = 0.72f)),
                onClick = onOpenLocalStorage
            )
        }
        item(key = "cat_playlists") {
            LibraryRootCategoryRow(
                title = "Playlists",
                subtitle = "${playlists.size} ${if (playlists.size == 1) "playlist" else "playlists"} · $favouritesCount liked",
                icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                gradient = listOf(Color(0xFF5B6AF0), Color(0xFF9E8CF8)),
                onClick = onOpenPlaylists
            )
        }
        item(key = "cat_cloud") {
            LibraryRootCategoryRow(
                title = customCloudName,
                subtitle = if (enabledCloudCount > 0) {
                    "$enabledCloudCount ${if (enabledCloudCount == 1) "server" else "servers"} · Navidrome, Jellyfin & WebDAV"
                } else {
                    "Connect Navidrome, Jellyfin or WebDAV"
                },
                icon = Icons.Default.Cloud,
                gradient = listOf(Color(0xFF1E7898), Color(0xFF3DA5C4)),
                onClick = onOpenCloud
            )
        }

        if (favouritesCount > 0) {
            item(key = "quick_liked") {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Quick Access",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 2.dp)
                )
                LibraryRootCategoryRow(
                    title = "Liked Songs",
                    subtitle = "Playlist · $favouritesCount ${if (favouritesCount == 1) "song" else "songs"}",
                    icon = Icons.Default.Favorite,
                    gradient = listOf(Color(0xFF635BFF), Color(0xFFA9B7FF)),
                    onClick = onPlayFavourites
                )
            }
        }
    }
}

@Composable
private fun LibraryRootCategoryRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    gradient: List<Color>,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(58.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Brush.linearGradient(gradient)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = LocalVinylFontRoles.current.title,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Icon(
            imageVector = Icons.Default.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.size(20.dp)
        )
    }
}

/**
 * Dedicated Sub-Page Top Bar (Local Storage, Opened Folders, Playlists, Cloud):
 * Left: clean 36.dp circular ‹ back button.
 * Right: smooth leftward-stretching search pill + optional contextual circular action buttons.
 */
@Composable
fun VinylSubPageTopBar(
    onBack: () -> Unit,
    searchExpanded: Boolean,
    searchQuery: String,
    searchPlaceholder: String,
    onExpandSearch: () -> Unit,
    onCollapseSearch: () -> Unit,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    showSearch: Boolean = true,
    trailingActions: @Composable () -> Unit = {}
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

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(VinylPageHeaderSpec.RowHeight)
            .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)
    ) {
        val pillSize = VinylPageHeaderSpec.PillSize
        val expandedW = (maxWidth - pillSize - 10.dp).coerceAtLeast(pillSize)
        val searchW by animateDpAsState(
            targetValue = if (showSearch && searchExpanded) expandedW else pillSize,
            animationSpec = spring(dampingRatio = 0.68f, stiffness = 360f),
            label = "subPageSearchWidth"
        )

        // Left: unified 36.dp circular back chevron button (Liquid Glass in Glassmorphism mode)
        VinylBackButton(
            onClick = onBack,
            size = pillSize,
            modifier = Modifier.align(Alignment.CenterStart)
        )

        // Right: leftward-stretching search pill + contextual trailing pills
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (showSearch) {
                val isSubGlassmorphism = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM
                val searchBarInner: @Composable () -> Unit = {
                    Row(
                        modifier = Modifier.fillMaxSize().appleBouncyOverscroll(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(pillSize)
                                .clip(CircleShape)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = LocalIndication.current,
                                    onClick = { if (!searchExpanded) onExpandSearch() }
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        if (searchW > pillSize + 32.dp) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight(),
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
                if (isSubGlassmorphism) {
                    QuietGlassSurface(
                        shape = RoundedCornerShape(999.dp),
                        shadowElevation = 4.dp,
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .width(searchW)
                            .height(pillSize)
                    ) { searchBarInner() }
                } else {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .width(searchW)
                            .height(pillSize)
                    ) {
                        Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.fillMaxSize()) {
                            searchBarInner()
                        }
                    }
                }
            }
            if (!searchExpanded) {
                trailingActions()
            }
        }
    }
}

/**
 * Clean 50/50 split flushed Play & Shuffle pills + Edit Look dialog for Local Storage & opened folders.
 */
@Composable
fun LocalFolderPlaylistActionBar(
    folderKey: String,
    defaultTitle: String,
    hasTracks: Boolean,
    onPlayAll: () -> Unit,
    onShuffleAll: () -> Unit,
    onOpenSort: () -> Unit = {},
    onLookUpdated: (String) -> Unit,
    onSortAnchorBounds: (Rect) -> Unit = {},
    showBioButton: Boolean = false,
    onOpenBio: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val isGlassmorphism = LocalGlassSurfaceStyle.current == GlassSurfaceStyle.GLASSMORPHISM
    val isDarkSurface = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val playAccentFg = rememberSmoothReadableAccent(
        accent = accent,
        surface = MaterialTheme.colorScheme.background,
        isGlass = isGlassmorphism
    )

    val playInteraction = remember { MutableInteractionSource() }
    val shuffleInteraction = remember { MutableInteractionSource() }
    val bioInteraction = remember { MutableInteractionSource() }
    val playPressed by playInteraction.collectIsPressedAsState()
    val shufflePressed by shuffleInteraction.collectIsPressedAsState()
    val bioPressed by bioInteraction.collectIsPressedAsState()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (isGlassmorphism) {
            QuietGlassSurface(
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 3.dp,
                borderWidth = 0.85.dp,
                contentColor = playAccentFg,
                modifier = Modifier
                    .height(44.dp)
                    .weight(1f)
                    .tactileIconBounce(pressed = playPressed, pressScale = 0.94f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = playInteraction,
                        indication = LocalIndication.current,
                        enabled = hasTracks,
                        onClick = onPlayAll
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = playAccentFg, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = playAccentFg)
                }
            }
            QuietGlassSurface(
                shape = RoundedCornerShape(14.dp),
                shadowElevation = 3.dp,
                borderWidth = 0.85.dp,
                contentColor = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier
                    .height(44.dp)
                    .weight(1f)
                    .tactileIconBounce(pressed = shufflePressed, pressScale = 0.94f)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable(
                        interactionSource = shuffleInteraction,
                        indication = LocalIndication.current,
                        enabled = hasTracks,
                        onClick = onShuffleAll
                    )
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Shuffle", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                }
            }
            if (showBioButton) {
                QuietGlassSurface(
                    shape = RoundedCornerShape(14.dp),
                    shadowElevation = 3.dp,
                    borderWidth = 0.85.dp,
                    contentColor = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier
                        .height(44.dp)
                        .tactileIconBounce(pressed = bioPressed, pressScale = 0.93f)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(
                            interactionSource = bioInteraction,
                            indication = LocalIndication.current,
                            onClick = onOpenBio
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = "Artist bio", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bio", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        } else {
            Surface(
                onClick = onPlayAll,
                enabled = hasTracks,
                interactionSource = playInteraction,
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.16f),
                modifier = Modifier
                    .height(44.dp)
                    .weight(1f)
                    .tactileIconBounce(pressed = playPressed, pressScale = 0.94f)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = playAccentFg, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = playAccentFg)
                }
            }

            Surface(
                onClick = onShuffleAll,
                enabled = hasTracks,
                interactionSource = shuffleInteraction,
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .height(44.dp)
                    .weight(1f)
                    .tactileIconBounce(pressed = shufflePressed, pressScale = 0.94f)
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    Icon(Icons.Default.Shuffle, contentDescription = null, tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(17.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Shuffle", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                }
            }

            if (showBioButton) {
                Surface(
                    onClick = onOpenBio,
                    interactionSource = bioInteraction,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .height(44.dp)
                        .tactileIconBounce(pressed = bioPressed, pressScale = 0.93f)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Outlined.Info, contentDescription = "Artist bio", tint = MaterialTheme.colorScheme.onBackground, modifier = Modifier.size(17.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bio", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
                    }
                }
            }
        }
    }
}

/**
 * Storage & Folder Rename / Look Dialog with one-tap "Revert to Original" reset.
 */
@Composable
fun CustomizeStorageLookDialog(
    folderKey: String,
    originalTitle: String,
    onLookUpdated: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var nameInput by remember(folderKey) {
        mutableStateOf(loadCustomFolderLabel(context, folderKey, originalTitle))
    }
    var colorIdx by remember(folderKey) {
        mutableIntStateOf(loadCustomFolderColorIndex(context, folderKey, 0))
    }
    val isModified = nameInput.trim() != originalTitle

    FrostedGlassDialog(onDismissRequest = onDismiss) {
        Text(
            text = "Edit Storage Name",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        FluidCursorOutlinedTextField(
            value = nameInput,
            onValueChange = { if (it.length <= 28) nameInput = it },
            label = { Text("Storage name") },
            placeholder = { Text(originalTitle) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = "Accent Color",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FOLDER_ACCENT_PRESETS.forEachIndexed { idx, col ->
                val picked = idx == colorIdx
                Box(
                    modifier = Modifier
                        .size(if (picked) 34.dp else 28.dp)
                        .clip(CircleShape)
                        .background(col)
                        .clickable { colorIdx = idx }
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(
                onClick = {
                    nameInput = originalTitle
                    saveCustomFolderLook(context, folderKey, originalTitle, 0)
                    onLookUpdated(originalTitle)
                    onDismiss()
                },
                enabled = isModified || loadCustomFolderLabel(context, folderKey, originalTitle) != originalTitle, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
            ) {
                Icon(
                    imageVector = Icons.Default.RestartAlt,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text("Revert")
            }
            Row {
                TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
                Spacer(modifier = Modifier.width(4.dp))
                Button(onClick = {
                    val finalLabel = nameInput.trim().ifBlank { originalTitle }
                    saveCustomFolderLook(context, folderKey, finalLabel, colorIdx)
                    onLookUpdated(finalLabel)
                    onDismiss()
                }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                    Text("Save")
                }
            }
        }
    }
}

/**
 * Smooth 360-degree spinning Rescan icon while scanning (plus instant spin feedback on tap).
 */
@Composable
fun SpinningRescanIcon(
    isScanning: Boolean,
    tint: Color,
    size: androidx.compose.ui.unit.Dp = 21.dp,
    spinTrigger: Int = 0
) {
    val infiniteAngleState = if (isScanning) {
        val infiniteTransition = rememberInfiniteTransition(label = "rescanSpinInfinite")
        infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "rescanSpinAngle"
        )
    } else {
        null
    }
    val tapSpin = remember { androidx.compose.animation.core.Animatable(0f) }
    androidx.compose.runtime.LaunchedEffect(spinTrigger) {
        if (spinTrigger > 0) {
            tapSpin.snapTo(0f)
            tapSpin.animateTo(360f, animationSpec = tween(durationMillis = 600, easing = LinearEasing))
        }
    }
    Icon(
        imageVector = Icons.Default.Refresh,
        contentDescription = "Scan library",
        tint = tint,
        modifier = Modifier
            .size(size)
            .graphicsLayer {
                rotationZ = if (isScanning) (infiniteAngleState?.value ?: 0f) else tapSpin.value
            }
    )
}


data class LibraryCategoryPillItem(
    val id: String,
    val label: String,
    val count: Int? = null
)

/**
 * Shared scrollable category pill strip with live counts used identically across
 * Local Storage and Cloud Library, matching dynamic accent fill on the active pill.
 */
@Composable
fun LibraryCategoryPillStrip(
    items: List<LibraryCategoryPillItem>,
    selectedId: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    LazyRow(
        flingBehavior = rememberAppleFling(),
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = VinylPageHeaderSpec.HorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(items, key = { it.id }) { item ->
            val selected = item.id == selectedId
            Surface(
                onClick = { onSelect(item.id) },
                shape = RoundedCornerShape(999.dp),
                color = if (selected) accent else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = item.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                        color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                    if (item.count != null) {
                        Text(
                            text = item.count.toString(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = if (selected) Color.White.copy(alpha = 0.84f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}
