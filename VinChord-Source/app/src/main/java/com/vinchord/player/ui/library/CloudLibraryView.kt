package com.vinchord.player.ui.library

import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.components.ToggleSquashSwitch
import com.vinchord.player.ui.components.rememberAppleFling
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Tune
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.sp
import com.vinchord.player.ui.components.RevampSectionTopChrome
import androidx.compose.ui.zIndex
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import com.vinchord.player.ui.components.RevampGlassBackdropHost
import com.vinchord.player.ui.components.RevampSourceOption
import com.vinchord.player.ui.components.VinylPageHeaderSpec
import com.vinchord.player.ui.components.VinylTopBarCircleButton
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import com.vinchord.player.ui.theme.floatingAlbumShadow
import kotlinx.coroutines.delay
import kotlin.math.absoluteValue
import com.vinchord.player.ui.components.rememberVinylArtRequest

import com.vinchord.player.ui.components.VinylArtBucket

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import com.vinchord.player.ui.components.VinylSpinLoader
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.border
import android.os.Build
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vinchord.player.cloud.CloudAlbum
import com.vinchord.player.ui.components.UnifiedAlbumDetailScreen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import com.vinchord.player.cloud.CloudArtist
import com.vinchord.player.cloud.CloudCellularQuality
import com.vinchord.player.cloud.CloudFolderListing
import com.vinchord.player.cloud.CloudMusicManager
import com.vinchord.player.cloud.CloudPlaylist
import com.vinchord.player.cloud.CloudProviderType
import com.vinchord.player.cloud.CloudSearchResult
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.data.local.LibraryViewMode
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.components.QuietGlassDropdownPanel
import com.vinchord.player.ui.components.QuietGlassMenuRow
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.formatDurationMs
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream


/**
 * Process-lifetime Cloud navigation cache so playing a song, minimizing the Player,
 * switching tabs, or changing view modes NEVER resets the user back to the Cloud server list.
 */
private object CloudBrowseSessionCache {
    var openedServerId: String? = null
    val activeTabByServer = mutableMapOf<String, String>()
    val openedTitleByServer = mutableMapOf<String, String?>()
    val openedTracksByServer = mutableMapOf<String, List<TrackEntity>>()
    val openedArtistByServer = mutableMapOf<String, String?>()
    val openedArtistAlbumsByServer = mutableMapOf<String, List<CloudAlbum>>()
    val allSongsByServer = mutableMapOf<String, List<TrackEntity>>()
    val albumsByServer = mutableMapOf<String, List<CloudAlbum>>()
    val artistsByServer = mutableMapOf<String, List<CloudArtist>>()
    val playlistsByServer = mutableMapOf<String, List<CloudPlaylist>>()
}

private enum class CloudBrowseTab(val label: String) {
    ALL_SONGS("All Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    PLAYLISTS("Playlists")
}

private enum class CloudSortMode(val label: String) {
    DEFAULT("Default Order"),
    TITLE_ASC("Title A–Z"),
    ARTIST_ASC("Artist A–Z")
}

private fun cloudGridColumns(viewMode: LibraryViewMode, maxCols: Int = 4): Int = when (viewMode) {
    LibraryViewMode.GRID_4 -> minOf(4, maxCols)
    LibraryViewMode.GRID_3 -> minOf(3, maxCols)
    LibraryViewMode.GRID, LibraryViewMode.CARDS -> 2
    LibraryViewMode.LIST -> 1
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CloudLibraryView(
    servers: List<CloudServerConfig>,
    cellularQuality: CloudCellularQuality,
    cloudMusicManager: CloudMusicManager,
    isOverlayCovering: Boolean = false,
    viewMode: LibraryViewMode = LibraryViewMode.LIST,
    refreshNonce: Int = 0,
    playlists: List<PlaylistEntity> = emptyList(),
    downloadedIds: Set<Long> = emptySet(),
    downloadingIds: Set<Long> = emptySet(),
    cloudStorageLabel: String = "Cloud",
    onEditCloudLabel: () -> Unit = {},
    onBackToLibraryRoot: () -> Unit = {},
    onNavigateHome: () -> Unit = {},
    onOpenLocalFolders: () -> Unit = {},
    onSourcePillAnchorPositioned: ((Rect) -> Unit)? = null,
    onTriggerCloudRefresh: () -> Unit = {},
    onSaveCloudServers: (List<CloudServerConfig>) -> Unit = {},
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onPlayNext: (TrackEntity) -> Unit = {},
    onAddToQueue: (TrackEntity) -> Unit = {},
    onAddCloudTrackToPlaylist: (Long, TrackEntity, Boolean) -> Unit = { _, _, _ -> },
    onDownloadCloudTrack: (TrackEntity) -> Unit = {},
    onRemoveCloudDownload: (TrackEntity) -> Unit = {},
    onOpenCloudSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current

    val rootCloudSourceOptions = remember(onBackToLibraryRoot, onOpenLocalFolders) {
        listOf(
            RevampSourceOption(
                id = "local",
                label = "Local Storage",
                icon = Icons.Default.Folder,
                isSelected = false,
                onSelect = onBackToLibraryRoot,
                accessoryIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                accessoryContentDescription = "Folder view & filters",
                onAccessoryClick = onOpenLocalFolders
            ),
            RevampSourceOption(
                id = "cloud",
                label = "Cloud",
                icon = Icons.Default.Cloud,
                isSelected = true,
                onSelect = {}
            )
        )
    }

    if (servers.isEmpty()) {
        RevampGlassBackdropHost(
            modifier = modifier.fillMaxSize(),
            backdropContent = {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = "Connect Your Cloud Library",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Stream lossless FLAC & Hi-Res music from Navidrome, OpenSubsonic, Jellyfin, or WebDAV (Nextcloud / NAS) straight into VinChord.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(onClick = onOpenCloudSettings, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                                Text("Configure Cloud Server")
                            }
                        }
                    }
                }
            },
            overlayContent = {
                RevampSectionTopChrome(
                    title = "Cloud",
                    onBack = onNavigateHome,
                    sourceOptions = rootCloudSourceOptions,
                    onTitleAnchorPositioned = onSourcePillAnchorPositioned,
                    showSearch = false,
                    showActionRow = true,
                    showPlayShuffle = false,
                    leftPillText = "Manage servers",
                    hasTracks = false,
                    onPlayAll = {},
                    onShuffleAll = {},
                    showMoreButton = true,
                    moreContentDescription = "Manage cloud servers",
                    onMoreClick = onOpenCloudSettings,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .zIndex(4f)
                        .statusBarsPadding()
                        .padding(top = 8.dp)
                )
            }
        )
        return
    }

    // Persistent across playback, Player minimize, tab switches, and viewMode changes!
    var openedServerId by rememberSaveable { mutableStateOf(CloudBrowseSessionCache.openedServerId) }
    LaunchedEffect(openedServerId) { CloudBrowseSessionCache.openedServerId = openedServerId }
    val activeServer = servers.firstOrNull { it.id == openedServerId && it.enabled }

    // Server card long-press customization dialog state
    var customizingServerId by remember { mutableStateOf<String?>(null) }
    val serverOnlineMap = remember { mutableStateMapOf<String, Boolean>() }
    val serverStatusTextMap = remember { mutableStateMapOf<String, String>() }
    var checkingServerId by remember { mutableStateOf<String?>(null) }

    // Image picker for custom server cover image (copies into filesDir/cloud_server_art so it persists permanently)
    val serverImagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { pickedUri: Uri? ->
        val targetId = customizingServerId ?: return@rememberLauncherForActivityResult
        if (pickedUri == null) return@rememberLauncherForActivityResult
        scope.launch(Dispatchers.IO) {
            val savedPath = runCatching {
                val artDir = File(context.filesDir, "cloud_server_art").apply { mkdirs() }
                val dest = File(artDir, "srv_${targetId}_${System.currentTimeMillis()}.img")
                context.contentResolver.openInputStream(pickedUri)?.use { input ->
                    FileOutputStream(dest).use { output -> input.copyTo(output) }
                }
                Uri.fromFile(dest).toString()
            }.getOrNull()
            if (!savedPath.isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    onSaveCloudServers(servers.map {
                        if (it.id == targetId) it.copy(customImageUri = savedPath) else it
                    })
                }
            }
        }
    }

    // Root view: Server-Specific Folders with identical floating RevampSectionTopChrome
    if (activeServer == null) {
        val cloudStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        RevampGlassBackdropHost(
            modifier = modifier.fillMaxSize(),
            backdropContent = {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = cloudStatusTop + 108.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {

            if (viewMode == LibraryViewMode.LIST) {
                LazyColumn(
                    flingBehavior = rememberAppleFling(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(servers, key = { it.id }) { srv ->
                        CloudServerFolderRow(
                            server = srv,
                            onlineState = serverOnlineMap[srv.id],
                            accent = accent,
                            onClick = {
                                if (srv.enabled) openedServerId = srv.id
                                else customizingServerId = srv.id
                            },
                            onLongClick = {
                                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                customizingServerId = srv.id
                            }
                        )
                    }
                }
            } else {
                val columns = cloudGridColumns(viewMode, maxCols = 3)
                LazyVerticalGrid(
                    flingBehavior = rememberAppleFling(),
                    columns = GridCells.Fixed(columns),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 140.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(servers, key = { it.id }) { srv ->
                        CloudServerFolderTile(
                            server = srv,
                            onlineState = serverOnlineMap[srv.id],
                            accent = accent,
                            onClick = {
                                if (srv.enabled) openedServerId = srv.id
                                else customizingServerId = srv.id
                            },
                            onLongClick = {
                                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                customizingServerId = srv.id
                            }
                        )
                    }
                }
            }
            }
        }

        // Long-press Server Customization Frosted Dialog
        val targetSrv = servers.firstOrNull { it.id == customizingServerId }
        if (targetSrv != null) {
            var editName by remember(targetSrv.id) { mutableStateOf(targetSrv.name) }
            LaunchedEffect(targetSrv.id) {
                if (targetSrv.enabled) {
                    checkingServerId = targetSrv.id
                    val res = cloudMusicManager.testConnection(targetSrv)
                    serverOnlineMap[targetSrv.id] = res.success
                    serverStatusTextMap[targetSrv.id] = if (res.success) {
                        "Online · ${res.serverVersion.ifBlank { targetSrv.serverVersion.ifBlank { "Connected" } }}"
                    } else {
                        "Offline · ${res.message}"
                    }
                    checkingServerId = null
                } else {
                    serverOnlineMap[targetSrv.id] = false
                    serverStatusTextMap[targetSrv.id] = "Disconnected"
                }
            }
            val isOnline = serverOnlineMap[targetSrv.id]
            val statusColor = when {
                !targetSrv.enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                isOnline == true -> Color(0xFF22C55E)
                isOnline == false -> Color(0xFFEF4444)
                else -> Color(0xFFF59E0B)
            }
            val statusLabel = when {
                checkingServerId == targetSrv.id -> "Checking status..."
                !targetSrv.enabled -> "Disconnected"
                else -> serverStatusTextMap[targetSrv.id] ?: "Tap refresh to check"
            }

            FrostedGlassDialog(onDismissRequest = { customizingServerId = null }) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Customize Server",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            scope.launch {
                                checkingServerId = targetSrv.id
                                val res = cloudMusicManager.testConnection(targetSrv)
                                serverOnlineMap[targetSrv.id] = res.success
                                serverStatusTextMap[targetSrv.id] = if (res.success) {
                                    "Online · ${res.serverVersion.ifBlank { "Connected" }}"
                                } else {
                                    "Offline · ${res.message}"
                                }
                                checkingServerId = null
                            }
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Check status")
                    }
                }

                // Online / Offline Status Strip
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = statusColor.copy(alpha = 0.14f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(9.dp)
                                .clip(CircleShape)
                                .background(statusColor)
                        )
                        Text(
                            text = statusLabel,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = statusColor,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                FluidCursorOutlinedTextField(
                    value = editName,
                    onValueChange = { editName = it },
                    label = { Text("Server Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { serverImagePicker.launch("image/*") },
                        modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Server Image", maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
                    }
                    if (targetSrv.customImageUri.isNotBlank()) {
                        OutlinedButton(
                            onClick = {
                                onSaveCloudServers(servers.map {
                                    if (it.id == targetSrv.id) it.copy(customImageUri = "") else it
                                })
                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            Text("Reset", maxLines = 1, softWrap = false)
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        val nextEnabled = !targetSrv.enabled
                        onSaveCloudServers(servers.map {
                            if (it.id == targetSrv.id) it.copy(enabled = nextEnabled) else it
                        })
                        if (!nextEnabled && openedServerId == targetSrv.id) openedServerId = null
                        customizingServerId = null
                    },
                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Icon(
                        imageVector = if (targetSrv.enabled) Icons.Default.CloudOff else Icons.Default.Cloud,
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (targetSrv.enabled) "Disconnect Server" else "Connect Server")
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = { customizingServerId = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Close") }
                    TextButton(
                        enabled = editName.trim().isNotBlank() && editName.trim() != targetSrv.name,
                        onClick = {
                            val trimmed = editName.trim()
                            onSaveCloudServers(servers.map {
                                if (it.id == targetSrv.id) it.copy(name = trimmed) else it
                            })
                            customizingServerId = null
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) { Text("Save Name") }
                }
            }
            }
            },
            overlayContent = {
                RevampSectionTopChrome(
                    title = "Cloud",
                    onBack = onNavigateHome,
                    sourceOptions = rootCloudSourceOptions,
                    onTitleAnchorPositioned = onSourcePillAnchorPositioned,
                    showSearch = false,
                    showActionRow = true,
                    showPlayShuffle = false,
                    leftPillText = "${servers.size} servers",
                    hasTracks = false,
                    onPlayAll = {},
                    onShuffleAll = {},
                    showMoreButton = true,
                    moreContentDescription = "Manage cloud servers",
                    onMoreClick = onOpenCloudSettings,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .zIndex(4f)
                        .statusBarsPadding()
                        .padding(top = 8.dp)
                )
            }
        )
        return
    }

    // Inside a specific opened Cloud Server folder (hydrated from CloudBrowseSessionCache)
    var activeTabName by rememberSaveable(activeServer.id) {
        mutableStateOf(CloudBrowseSessionCache.activeTabByServer[activeServer.id] ?: CloudBrowseTab.ALL_SONGS.name)
    }
    val activeTab = runCatching { CloudBrowseTab.valueOf(activeTabName) }.getOrDefault(CloudBrowseTab.ALL_SONGS)
    var loading by remember(activeServer.id) { mutableStateOf(false) }
    var loadingMore by remember(activeServer.id) { mutableStateOf(false) }
    var errorMsg by remember(activeServer.id) { mutableStateOf<String?>(null) }

    var allSongs by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.allSongsByServer[activeServer.id].orEmpty()) }
    var hasMoreSongs by remember(activeServer.id) { mutableStateOf(false) }
    var albums by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.albumsByServer[activeServer.id].orEmpty()) }
    var hasMoreAlbums by remember(activeServer.id) { mutableStateOf(false) }
    var artists by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.artistsByServer[activeServer.id].orEmpty()) }
    var cloudPlaylists by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.playlistsByServer[activeServer.id].orEmpty()) }
    var searchExpanded by remember(activeServer.id) { mutableStateOf(false) }
    var searchQuery by remember(activeServer.id) { mutableStateOf("") }
    var searchResult by remember(activeServer.id) { mutableStateOf<CloudSearchResult?>(null) }
    var sortMode by rememberSaveable(activeServer.id) { mutableStateOf(CloudSortMode.DEFAULT) }
    var showCloudCategoryDropdown by remember { mutableStateOf(false) }
    var cloudCategoryAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    var showCloudSortDropdown by remember { mutableStateOf(false) }
    var showCloudFolderMenu by remember { mutableStateOf(false) }
    var cloudFolderAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    var cloudSortAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    val cloudPlaylistTracksCache = remember(activeServer.id) { mutableStateMapOf<String, List<TrackEntity>>() }
    var cloudPlaylistLoadingId by remember(activeServer.id) { mutableStateOf<String?>(null) }
    var showRenameActiveServerDialog by remember(activeServer.id) { mutableStateOf(false) }

    LaunchedEffect(activeServer.id, searchExpanded, searchQuery) {
        if (!searchExpanded || searchQuery.trim().length < 2) {
            if (searchQuery.isBlank()) searchResult = null
            return@LaunchedEffect
        }
        delay(260L)
        cloudMusicManager.search(activeServer, searchQuery.trim(), cellularQuality)
            .onSuccess { searchResult = it }
            .onFailure { errorMsg = it.message ?: "Search failed" }
    }

    // Direct tap-and-hold multi-select state for cloud songs
    var cloudSelectActive by remember(activeServer.id) { mutableStateOf(false) }
    var selectedCloudIds by remember(activeServer.id) { mutableStateOf<Set<Long>>(emptySet()) }

    // WebDAV folder navigation stack
    val webDavStack = remember(activeServer.id) { mutableStateListOf(activeServer.normalizedBaseUrl()) }
    var webDavListing by remember(activeServer.id) { mutableStateOf<CloudFolderListing?>(null) }

    // Drill-down states (persisted so playing a track & minimizing Player keeps exact position!)
    var openedTitle by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.openedTitleByServer[activeServer.id]) }
    var openedTracks by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.openedTracksByServer[activeServer.id].orEmpty()) }
    var openedAlbumMeta by remember(activeServer.id) { mutableStateOf<CloudAlbum?>(null) }
    var cloudAlbumListMode by rememberSaveable(activeServer.id) { mutableStateOf(false) }
    var openedArtistName by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.openedArtistByServer[activeServer.id]) }
    var openedArtistAlbums by remember(activeServer.id) { mutableStateOf(CloudBrowseSessionCache.openedArtistAlbumsByServer[activeServer.id].orEmpty()) }

    LaunchedEffect(activeServer.id, activeTabName, openedTitle, openedTracks, openedArtistName, openedArtistAlbums, allSongs, albums, artists, cloudPlaylists) {
        CloudBrowseSessionCache.activeTabByServer[activeServer.id] = activeTabName
        CloudBrowseSessionCache.openedTitleByServer[activeServer.id] = openedTitle
        CloudBrowseSessionCache.openedTracksByServer[activeServer.id] = openedTracks
        CloudBrowseSessionCache.openedArtistByServer[activeServer.id] = openedArtistName
        CloudBrowseSessionCache.openedArtistAlbumsByServer[activeServer.id] = openedArtistAlbums
        CloudBrowseSessionCache.allSongsByServer[activeServer.id] = allSongs
        CloudBrowseSessionCache.albumsByServer[activeServer.id] = albums
        CloudBrowseSessionCache.artistsByServer[activeServer.id] = artists
        CloudBrowseSessionCache.playlistsByServer[activeServer.id] = cloudPlaylists
    }

    // Eagerly prefetch Albums for Navidrome / Jellyfin so Albums are always ready and visible
    LaunchedEffect(activeServer.id) {
        if (albums.isEmpty() && activeServer.type != CloudProviderType.WEBDAV) {
            cloudMusicManager.loadAlbums(activeServer, offset = 0, size = 500)
                .onSuccess { list ->
                    albums = list
                    hasMoreAlbums = list.size >= 500
                }
        }
    }
    var playlistPickerTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var downloadWhenAddingToPlaylist by remember { mutableStateOf(false) }

    val toggleCloudTrackSelection: (TrackEntity) -> Unit = { tr ->
        val next = if (tr.id in selectedCloudIds) selectedCloudIds - tr.id else selectedCloudIds + tr.id
        selectedCloudIds = next
        if (next.isEmpty()) cloudSelectActive = false
    }

    val startCloudMultiSelect: (TrackEntity) -> Unit = { tr ->
        if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        cloudSelectActive = true
        selectedCloudIds = selectedCloudIds + tr.id
    }

    BackHandler(enabled = !isOverlayCovering) {
        if (searchExpanded) {
            searchExpanded = false
            searchQuery = ""
            searchResult = null
        } else if (cloudSelectActive) {
            cloudSelectActive = false
            selectedCloudIds = emptySet()
        } else if (activeServer.type == CloudProviderType.WEBDAV && webDavStack.size > 1) {
            webDavStack.removeAt(webDavStack.lastIndex)
        } else if (openedTitle != null) {
            openedTitle = null
            openedTracks = emptyList()
            openedAlbumMeta = null
        } else if (openedArtistName != null) {
            openedArtistName = null
            openedArtistAlbums = emptyList()
        } else {
            openedServerId = null
        }
    }

    val openAlbumAction: (CloudAlbum, (List<TrackEntity>) -> Unit) -> Unit = { alb, onLoaded ->
        scope.launch {
            loading = true
            errorMsg = null
            cloudMusicManager.loadAlbumTracks(activeServer, alb.id, cellularQuality)
                .onSuccess { list ->
                    if (list.isNotEmpty()) onLoaded(list)
                }
                .onFailure { errorMsg = it.message ?: "Failed to load album" }
            loading = false
        }
    }

    LaunchedEffect(activeServer.id, activeTab, webDavStack.lastOrNull(), refreshNonce) {
        if (activeServer.type == CloudProviderType.WEBDAV) {
            val curPath = webDavStack.lastOrNull() ?: activeServer.normalizedBaseUrl()
            loading = true
            errorMsg = null
            cloudMusicManager.listWebDavFolder(activeServer, curPath)
                .onSuccess { webDavListing = it }
                .onFailure { errorMsg = it.message ?: "Failed to open folder" }
            loading = false
            return@LaunchedEffect
        }

        openedTitle = null
        openedTracks = emptyList()
        openedAlbumMeta = null
        openedArtistName = null
        openedArtistAlbums = emptyList()
        errorMsg = null
        when (activeTab) {
            CloudBrowseTab.ALL_SONGS -> {
                if (allSongs.isEmpty() || refreshNonce > 0) {
                    loading = true
                    cloudMusicManager.loadAllSongs(activeServer, cellularQuality, offset = 0, limit = 500)
                        .onSuccess { list ->
                            allSongs = list
                            hasMoreSongs = list.size >= 500
                        }
                        .onFailure { errorMsg = it.message ?: "Failed to load songs" }
                    loading = false
                }
            }
            CloudBrowseTab.ALBUMS -> {
                if (albums.isEmpty() || refreshNonce > 0) {
                    loading = true
                    cloudMusicManager.loadAlbums(activeServer, offset = 0, size = 500)
                        .onSuccess { list ->
                            albums = list
                            hasMoreAlbums = list.size >= 500
                        }
                        .onFailure { errorMsg = it.message ?: "Failed to load albums" }
                    loading = false
                }
            }
            CloudBrowseTab.ARTISTS -> {
                if (artists.isEmpty() || refreshNonce > 0) {
                    loading = true
                    cloudMusicManager.loadArtists(activeServer)
                        .onSuccess { artists = it }
                        .onFailure { errorMsg = it.message ?: "Failed to load artists" }
                    loading = false
                }
            }
            CloudBrowseTab.PLAYLISTS -> {
                if (cloudPlaylists.isEmpty() || refreshNonce > 0) {
                    loading = true
                    cloudMusicManager.loadPlaylists(activeServer)
                        .onSuccess { cloudPlaylists = it }
                        .onFailure { errorMsg = it.message ?: "Failed to load playlists" }
                    loading = false
                }
            }
        }
    }

    val sortedAllSongs = remember(allSongs, sortMode) {
        when (sortMode) {
            CloudSortMode.DEFAULT -> allSongs
            CloudSortMode.TITLE_ASC -> allSongs.sortedBy { it.title.lowercase() }
            CloudSortMode.ARTIST_ASC -> allSongs.sortedBy { it.artist.lowercase() }
        }
    }
    val sortedAlbums = remember(albums, sortMode) {
        when (sortMode) {
            CloudSortMode.DEFAULT -> albums
            CloudSortMode.TITLE_ASC -> albums.sortedBy { it.title.lowercase() }
            CloudSortMode.ARTIST_ASC -> albums.sortedBy { it.artist.lowercase() }
        }
    }
    val sortedArtists = remember(artists, sortMode) {
        when (sortMode) {
            CloudSortMode.DEFAULT -> artists
            CloudSortMode.TITLE_ASC, CloudSortMode.ARTIST_ASC -> artists.sortedBy { it.name.lowercase() }
        }
    }
    val sortedOpenedTracks = remember(openedTracks, sortMode) {
        when (sortMode) {
            CloudSortMode.DEFAULT -> openedTracks
            CloudSortMode.TITLE_ASC -> openedTracks.sortedBy { it.title.lowercase() }
            CloudSortMode.ARTIST_ASC -> openedTracks.sortedBy { it.artist.lowercase() }
        }
    }
    val currentVisibleTracks: List<TrackEntity> = when {
        searchExpanded && searchQuery.trim().length >= 2 -> searchResult?.tracks.orEmpty()
        activeServer.type == CloudProviderType.WEBDAV -> webDavListing?.tracks.orEmpty()
        openedTitle != null -> sortedOpenedTracks
        activeTab == CloudBrowseTab.ALL_SONGS -> sortedAllSongs
        else -> emptyList()
    }

    val isShowingAlbumDetail = openedAlbumMeta != null && openedTitle != null
    val dynamicCloudTitle = when {
        cloudSelectActive -> "${selectedCloudIds.size} selected"
        openedTitle != null -> openedTitle.orEmpty()
        openedArtistName != null -> openedArtistName.orEmpty()
        activeServer.type != CloudProviderType.WEBDAV && activeTab != CloudBrowseTab.ALL_SONGS -> activeTab.label
        else -> activeServer.name
    }
    val dynamicCloudSubtitle = when {
        openedTitle != null -> "${sortedOpenedTracks.size} ${if (sortedOpenedTracks.size == 1) "track" else "tracks"} · ${activeServer.name}"
        openedArtistName != null -> "${openedArtistAlbums.size} ${if (openedArtistAlbums.size == 1) "album" else "albums"} · ${activeServer.name}"
        activeTab == CloudBrowseTab.ALL_SONGS -> "${sortedAllSongs.size} tracks · ${activeServer.type.shortBadge}"
        activeTab == CloudBrowseTab.ALBUMS -> "${sortedAlbums.size} ${if (sortedAlbums.size == 1) "album" else "albums"} · ${activeServer.name}"
        activeTab == CloudBrowseTab.ARTISTS -> "${sortedArtists.size} ${if (sortedArtists.size == 1) "artist" else "artists"} · ${activeServer.name}"
        activeTab == CloudBrowseTab.PLAYLISTS -> "${cloudPlaylists.size} ${if (cloudPlaylists.size == 1) "record sleeve" else "record sleeves"} · ${activeServer.name}"
        else -> "${activeServer.type.shortBadge} · ${activeServer.serverVersion.ifBlank { activeServer.normalizedBaseUrl() }}"
    }

    val activeCloudStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    RevampGlassBackdropHost(
        modifier = modifier.fillMaxSize(),
        backdropContent = {
    Column(
        modifier = Modifier.fillMaxSize().padding(top = if (isShowingAlbumDetail) 0.dp else activeCloudStatusTop + 108.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Direct Tap-Hold Multi-Select Action Bar
        if (cloudSelectActive && selectedCloudIds.isNotEmpty()) {
            val selectedList = currentVisibleTracks.filter { it.id in selectedCloudIds }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Button(
                        onClick = {
                            if (selectedList.isNotEmpty()) onPlayTracks(selectedList, 0)
                            cloudSelectActive = false
                            selectedCloudIds = emptySet()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Play (${selectedList.size})", style = MaterialTheme.typography.labelMedium)
                    }
                }
                item {
                    OutlinedButton(
                        onClick = {
                            selectedList.forEach(onAddToQueue)
                            cloudSelectActive = false
                            selectedCloudIds = emptySet()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Queue", style = MaterialTheme.typography.labelMedium)
                    }
                }
                item {
                    OutlinedButton(
                        onClick = {
                            if (selectedList.isNotEmpty()) playlistPickerTracks = selectedList
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Playlist", style = MaterialTheme.typography.labelMedium)
                    }
                }
                item {
                    OutlinedButton(
                        onClick = {
                            selectedList.forEach(onDownloadCloudTrack)
                            cloudSelectActive = false
                            selectedCloudIds = emptySet()
                        },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Download", style = MaterialTheme.typography.labelMedium)
                    }
                }
                item {
                    TextButton(
                        onClick = {
                            cloudSelectActive = false
                            selectedCloudIds = emptySet()
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text("Done")
                    }
                }
            }
        }



        if (loading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                VinylSpinLoader(size = 40.dp, accentColor = accent)
            }
            return@Column
        }

        if (errorMsg != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = errorMsg.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.padding(14.dp)
                )
            }
        }

        val cols = if (cloudAlbumListMode) 1 else cloudGridColumns(viewMode, maxCols = 4)

        // Inline Cloud Search Results when top-right Search pill is active
        if (searchExpanded && searchQuery.trim().length >= 2) {
            val res = searchResult
            if (res == null) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    VinylSpinLoader(size = 34.dp, accentColor = accent)
                }
            } else if (res.albums.isEmpty() && res.tracks.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No results for \"${searchQuery.trim()}\" in ${activeServer.name}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    flingBehavior = rememberAppleFling(),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding),
                    contentPadding = PaddingValues(bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (res.albums.isNotEmpty()) {
                        item {
                            Text("Albums", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        }
                        items(res.albums, key = { "sr_alb_${it.id}" }) { alb ->
                            CloudAlbumRow(
                                album = alb,
                                onClick = {
                                    searchExpanded = false
                                    openAlbumAction(alb) { list ->
                                        openedAlbumMeta = alb
                                        openedTitle = alb.title
                                        openedTracks = list
                                    }
                                },
                                onPlayAlbum = { openAlbumAction(alb) { list -> onPlayTracks(list, 0) } },
                                onAddAlbumToQueue = { openAlbumAction(alb) { list -> list.forEach(onAddToQueue) } },
                                onAddAlbumToPlaylist = { openAlbumAction(alb) { list -> playlistPickerTracks = list } },
                                onDownloadAlbum = { openAlbumAction(alb) { list -> list.forEach(onDownloadCloudTrack) } }
                            )
                        }
                    }
                    if (res.tracks.isNotEmpty()) {
                        item {
                            Text("Songs", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                        }
                        itemsIndexed(res.tracks, key = { i, t -> "sr_tr_${t.id}_$i" }) { idx, tr ->
                            CloudTrackRow(
                                track = tr,
                                isDownloaded = tr.id in downloadedIds,
                                isDownloading = tr.id in downloadingIds,
                                multiSelectActive = cloudSelectActive,
                                isSelected = tr.id in selectedCloudIds,
                                onClick = {
                                    if (cloudSelectActive) toggleCloudTrackSelection(tr)
                                    else onPlayTracks(res.tracks, idx)
                                },
                                onLongClick = { startCloudMultiSelect(tr) },
                                onPlayNext = { onPlayNext(tr) },
                                onAddToQueue = { onAddToQueue(tr) },
                                onAddToPlaylist = { playlistPickerTracks = listOf(tr) },
                                onToggleDownload = {
                                    if (tr.id in downloadedIds) onRemoveCloudDownload(tr) else onDownloadCloudTrack(tr)
                                }
                            )
                        }
                    }
                }
            }
            return@Column
        }

        // WebDAV Hierarchical Folder View
        if (activeServer.type == CloudProviderType.WEBDAV) {
            val listing = webDavListing
            if (listing != null) {
                if (listing.tracks.isNotEmpty()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { onPlayTracks(listing.tracks, 0) }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Play Folder")
                        }
                        Surface(
                            onClick = { onPlayTracks(listing.tracks.shuffled(), 0) },
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Shuffle, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Shuffle", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                LazyColumn(
                    flingBehavior = rememberAppleFling(),
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 140.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(listing.folders, key = { it.pathUrl }) { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { webDavStack.add(folder.pathUrl) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(Icons.Default.Folder, null, tint = accent, modifier = Modifier.size(22.dp))
                                }
                            }
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    itemsIndexed(listing.tracks, key = { i, t -> "dav_${t.id}_$i" }) { idx, tr ->
                        CloudTrackRow(
                            track = tr,
                            isDownloaded = tr.id in downloadedIds,
                            isDownloading = tr.id in downloadingIds,
                            multiSelectActive = cloudSelectActive,
                            isSelected = tr.id in selectedCloudIds,
                            onClick = {
                                if (cloudSelectActive) toggleCloudTrackSelection(tr)
                                else onPlayTracks(listing.tracks, idx)
                            },
                            onLongClick = { startCloudMultiSelect(tr) },
                            onPlayNext = { onPlayNext(tr) },
                            onAddToQueue = { onAddToQueue(tr) },
                            onAddToPlaylist = { playlistPickerTracks = listOf(tr) },
                            onToggleDownload = {
                                if (tr.id in downloadedIds) onRemoveCloudDownload(tr) else onDownloadCloudTrack(tr)
                            }
                        )
                    }
                }
            }
            return@Column
        }

        // Drill-down: Uniform Album Detail (identical to Home & Library, even for 1-song albums!)
        val activeCloudAlbum = openedAlbumMeta
        if (openedTitle != null && activeCloudAlbum != null) {
            UnifiedAlbumDetailScreen(
                albumTitle = activeCloudAlbum.title,
                artistName = activeCloudAlbum.artist,
                artworkUri = activeCloudAlbum.artworkUrl.ifBlank {
                    openedTracks.firstOrNull()?.displaySleeveUri.orEmpty()
                },
                tracks = openedTracks,
                yearLabel = activeCloudAlbum.year.takeIf { it > 0 }?.toString(),
                isCloudAlbum = true,
                onBack = {
                    openedAlbumMeta = null
                    openedTitle = null
                    openedTracks = emptyList()
                },
                onPlayTracks = onPlayTracks,
                onDownloadAlbum = { list -> list.forEach(onDownloadCloudTrack) },
                onAddAlbumToQueue = { list -> list.forEach(onAddToQueue) },
                onHoldTrack = { tr -> playlistPickerTracks = listOf(tr) },
                onHoldAlbum = { _, list -> playlistPickerTracks = list }
            )
            return@Column
        }

        // Drill-down: Playlist Tracklist (respects viewMode!)
        if (openedTitle != null) {
            if (openedTracks.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onPlayTracks(openedTracks, 0) },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Play All")
                    }
                    Surface(
                        onClick = { onPlayTracks(openedTracks.shuffled(), 0) },
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Shuffle, null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurface)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Shuffle", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
            CloudTracksAdaptiveList(
                tracks = openedTracks,
                cols = cols,
                downloadedIds = downloadedIds,
                downloadingIds = downloadingIds,
                multiSelectActive = cloudSelectActive,
                selectedIds = selectedCloudIds,
                onTrackClick = { idx, tr ->
                    if (cloudSelectActive) toggleCloudTrackSelection(tr)
                    else onPlayTracks(openedTracks, idx)
                },
                onTrackLongClick = startCloudMultiSelect,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = { tr -> playlistPickerTracks = listOf(tr) },
                onToggleDownload = { tr ->
                    if (tr.id in downloadedIds) onRemoveCloudDownload(tr) else onDownloadCloudTrack(tr)
                }
            )
            return@Column
        }

        // Drill-down: Artist Albums (respects viewMode!)
        if (openedArtistName != null) {
            CloudAlbumsAdaptiveList(
                albums = openedArtistAlbums,
                cols = cols,
                onAlbumClick = { alb ->
                    openAlbumAction(alb) { list ->
                        openedAlbumMeta = alb
                        openedTitle = alb.title
                        openedTracks = list
                    }
                },
                onPlayAlbum = { alb -> openAlbumAction(alb) { list -> onPlayTracks(list, 0) } },
                onAddAlbumToQueue = { alb -> openAlbumAction(alb) { list -> list.forEach(onAddToQueue) } },
                onAddAlbumToPlaylist = { alb -> openAlbumAction(alb) { list -> playlistPickerTracks = list } },
                onDownloadAlbum = { alb -> openAlbumAction(alb) { list -> list.forEach(onDownloadCloudTrack) } }
            )
            return@Column
        }

        // Main Tab Content (Subsonic & Jellyfin — ALL tabs respect viewMode!)
        when (activeTab) {
            CloudBrowseTab.ALL_SONGS -> {
                LocalFolderPlaylistActionBar(
                    folderKey = "cloud_${activeServer.id}",
                    defaultTitle = activeServer.name,
                    hasTracks = sortedAllSongs.isNotEmpty(),
                    onPlayAll = { if (sortedAllSongs.isNotEmpty()) onPlayTracks(sortedAllSongs, 0) },
                    onShuffleAll = { if (sortedAllSongs.isNotEmpty()) onPlayTracks(sortedAllSongs.shuffled(), 0) },
                    onLookUpdated = {}
                )
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)) {
                CloudTracksAdaptiveList(
                    tracks = sortedAllSongs,
                    cols = cols,
                    downloadedIds = downloadedIds,
                    downloadingIds = downloadingIds,
                    multiSelectActive = cloudSelectActive,
                    selectedIds = selectedCloudIds,
                    hasMore = hasMoreSongs,
                    loadingMore = loadingMore,
                    loadMoreLabel = "Load More Songs",
                    onLoadMore = {
                        scope.launch {
                            loadingMore = true
                            cloudMusicManager.loadAllSongs(
                                server = activeServer,
                                cellularQuality = cellularQuality,
                                offset = allSongs.size,
                                limit = 500
                            ).onSuccess { more ->
                                allSongs = (allSongs + more).distinctBy { it.id }
                                hasMoreSongs = more.size >= 500
                            }
                            loadingMore = false
                        }
                    },
                    onTrackClick = { idx, tr ->
                        if (cloudSelectActive) toggleCloudTrackSelection(tr)
                        else onPlayTracks(allSongs, idx)
                    },
                    onTrackLongClick = startCloudMultiSelect,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = { tr -> playlistPickerTracks = listOf(tr) },
                    onToggleDownload = { tr ->
                        if (tr.id in downloadedIds) onRemoveCloudDownload(tr) else onDownloadCloudTrack(tr)
                    }
                )
                }
            }
            CloudBrowseTab.ALBUMS -> {
                Box(modifier = Modifier.fillMaxSize().padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)) {
                CloudAlbumsAdaptiveList(
                    albums = sortedAlbums,
                    cols = if (cloudAlbumListMode) 1 else cols.coerceAtLeast(2),
                    hasMore = hasMoreAlbums,
                    loadingMore = loadingMore,
                    onLoadMore = {
                        scope.launch {
                            loadingMore = true
                            cloudMusicManager.loadAlbums(
                                server = activeServer,
                                offset = albums.size,
                                size = 500
                            ).onSuccess { more ->
                                albums = (albums + more).distinctBy { it.id }
                                hasMoreAlbums = more.size >= 500
                            }
                            loadingMore = false
                        }
                    },
                    onAlbumClick = { alb ->
                        openAlbumAction(alb) { list ->
                            openedAlbumMeta = alb
                            openedTitle = alb.title
                            openedTracks = list
                        }
                    },
                    onPlayAlbum = { alb -> openAlbumAction(alb) { list -> onPlayTracks(list, 0) } },
                    onAddAlbumToQueue = { alb -> openAlbumAction(alb) { list -> list.forEach(onAddToQueue) } },
                    onAddAlbumToPlaylist = { alb -> openAlbumAction(alb) { list -> playlistPickerTracks = list } },
                    onDownloadAlbum = { alb -> openAlbumAction(alb) { list -> list.forEach(onDownloadCloudTrack) } }
                )
                }
            }
            CloudBrowseTab.ARTISTS -> {
                val onOpenArtist: (CloudArtist) -> Unit = { art ->
                    scope.launch {
                        loading = true
                        errorMsg = null
                        cloudMusicManager.loadArtistAlbums(activeServer, art.id)
                            .onSuccess { list ->
                                openedArtistName = art.name
                                openedArtistAlbums = list
                            }
                            .onFailure { errorMsg = it.message ?: "Failed to load artist" }
                        loading = false
                    }
                }
                if (cols <= 1) {
                    LazyColumn(
                        flingBehavior = rememberAppleFling(),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 140.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(artists, key = { it.id }) { art ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onOpenArtist(art) }
                                    .padding(horizontal = 8.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.size(44.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Person, null, tint = accent, modifier = Modifier.size(22.dp))
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(art.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${art.albumCount} ${if (art.albumCount == 1) "album" else "albums"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        flingBehavior = rememberAppleFling(),
                        columns = GridCells.Fixed(cols),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 140.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(artists, key = { it.id }) { art ->
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onOpenArtist(art) }
                                    .padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier
                                        .fillMaxWidth(0.78f)
                                        .aspectRatio(1f)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Default.Person, null, tint = accent, modifier = Modifier.size(30.dp))
                                    }
                                }
                                Text(art.name, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            CloudBrowseTab.PLAYLISTS -> {
                if (cloudPlaylists.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No playlists found on ${activeServer.name}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val isDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
                    val pagerState = rememberPagerState(pageCount = { cloudPlaylists.size })
                    val settledIdx = pagerState.settledPage.coerceIn(0, (cloudPlaylists.size - 1).coerceAtLeast(0))
                    val activeCloudPl = cloudPlaylists.getOrNull(settledIdx)

                    LaunchedEffect(activeCloudPl?.id, refreshNonce) {
                        val pl = activeCloudPl ?: return@LaunchedEffect
                        if (cloudPlaylistTracksCache[pl.id] == null || refreshNonce > 0) {
                            cloudPlaylistLoadingId = pl.id
                            cloudMusicManager.loadPlaylistTracks(activeServer, pl.id, cellularQuality)
                                .onSuccess { list -> cloudPlaylistTracksCache[pl.id] = list }
                                .onFailure { errorMsg = it.message ?: "Failed to load playlist" }
                            if (cloudPlaylistLoadingId == pl.id) cloudPlaylistLoadingId = null
                        }
                    }

                    val activePlTracks = remember(activeCloudPl?.id, cloudPlaylistTracksCache[activeCloudPl?.id], sortMode) {
                        val raw = activeCloudPl?.let { cloudPlaylistTracksCache[it.id] }.orEmpty()
                        when (sortMode) {
                            CloudSortMode.DEFAULT -> raw
                            CloudSortMode.TITLE_ASC -> raw.sortedBy { it.title.lowercase() }
                            CloudSortMode.ARTIST_ASC -> raw.sortedBy { it.artist.lowercase() }
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = 68.dp),
                        pageSpacing = 18.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(248.dp)
                    ) { page ->
                        val pl = cloudPlaylists[page]
                        val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
                        val focus = (1f - pageOffset.coerceIn(0f, 1f))
                        val scale = 0.88f + 0.12f * focus
                        val firstTrackArt = cloudPlaylistTracksCache[pl.id]?.firstOrNull { it.displaySleeveUri.isNotBlank() }?.displaySleeveUri.orEmpty()
                        val coverUri = pl.artworkUrl.ifBlank { firstTrackArt }

                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = scale
                                    scaleY = scale
                                    alpha = 0.78f + 0.22f * focus
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .padding(horizontal = 4.dp, vertical = 8.dp)
                                    .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDarkTheme)
                                    .clip(VinylSleeveShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(accent.copy(alpha = 0.85f), accent.copy(alpha = 0.42f))
                                        )
                                    )
                            ) {
                                if (coverUri.isNotBlank()) {
                                    AsyncImage(
                                        model = rememberVinylArtRequest(coverUri, VinylArtBucket.GRID_320),
                                        contentDescription = pl.name,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(
                                                Brush.verticalGradient(
                                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                                                )
                                            )
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.QueueMusic,
                                        contentDescription = pl.name,
                                        tint = Color.White.copy(alpha = 0.90f),
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(64.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(14.dp)
                                ) {
                                    Text(
                                        text = pl.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val count = cloudPlaylistTracksCache[pl.id]?.size ?: pl.songCount
                                    Text(
                                        text = "$count ${if (count == 1) "track" else "tracks"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.84f)
                                    )
                                }
                            }
                        }
                    }

                    LocalFolderPlaylistActionBar(
                        folderKey = "cloud_pl_${activeCloudPl?.id.orEmpty()}",
                        defaultTitle = activeCloudPl?.name.orEmpty(),
                        hasTracks = activePlTracks.isNotEmpty(),
                        onPlayAll = { if (activePlTracks.isNotEmpty()) onPlayTracks(activePlTracks, 0) },
                        onShuffleAll = { if (activePlTracks.isNotEmpty()) onPlayTracks(activePlTracks.shuffled(), 0) },
                        onLookUpdated = {}
                    )

                    if (cloudPlaylistLoadingId == activeCloudPl?.id && activePlTracks.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            VinylSpinLoader(size = 34.dp, accentColor = accent)
                        }
                    } else {
                        Box(modifier = Modifier.fillMaxSize().padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)) {
                            CloudTracksAdaptiveList(
                                tracks = activePlTracks,
                                cols = 1,
                                downloadedIds = downloadedIds,
                                downloadingIds = downloadingIds,
                                multiSelectActive = cloudSelectActive,
                                selectedIds = selectedCloudIds,
                                onTrackClick = { idx, tr ->
                                    if (cloudSelectActive) toggleCloudTrackSelection(tr)
                                    else onPlayTracks(activePlTracks, idx)
                                },
                                onTrackLongClick = startCloudMultiSelect,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onAddToPlaylist = { tr -> playlistPickerTracks = listOf(tr) },
                                onToggleDownload = { tr ->
                                    if (tr.id in downloadedIds) onRemoveCloudDownload(tr) else onDownloadCloudTrack(tr)
                                }
                            )
                        }
                    }
                }
            }
        }
    }
        },
        overlayContent = {
        if (!isShowingAlbumDetail) {
            val cloudSourceOptions = if (openedTitle == null && openedArtistName == null) {
                listOf(
                    RevampSourceOption(
                        id = "local",
                        label = "Local Storage",
                        icon = Icons.Default.Folder,
                        isSelected = false,
                        onSelect = onBackToLibraryRoot,
                        accessoryIcon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                        accessoryContentDescription = "Folder view & filters",
                        onAccessoryClick = onOpenLocalFolders
                    ),
                    RevampSourceOption(
                        id = "cloud",
                        label = "Cloud",
                        icon = Icons.Default.Cloud,
                        isSelected = true,
                        onSelect = {}
                    )
                )
            } else {
                emptyList()
            }
            val isCloudArtistsRoot = openedTitle == null && openedArtistName == null && activeTab == CloudBrowseTab.ARTISTS
            val cloudSortShort = when (sortMode) {
                CloudSortMode.TITLE_ASC -> "A–Z"
                CloudSortMode.ARTIST_ASC -> "Artist"
                CloudSortMode.DEFAULT -> "Default"
            }
            val cloudLeftPillText = if (isCloudArtistsRoot) {
                "A–Z"
            } else {
                "${currentVisibleTracks.size} songs · $cloudSortShort"
            }
            RevampSectionTopChrome(
                title = dynamicCloudTitle,
                onBack = {
                    if (searchExpanded) {
                        searchExpanded = false
                        searchQuery = ""
                        searchResult = null
                    } else if (cloudSelectActive) {
                        cloudSelectActive = false
                        selectedCloudIds = emptySet()
                    } else if (activeServer.type == CloudProviderType.WEBDAV && webDavStack.size > 1) {
                        webDavStack.removeAt(webDavStack.lastIndex)
                    } else if (openedTitle != null) {
                        openedTitle = null
                        openedTracks = emptyList()
                        openedAlbumMeta = null
                    } else if (openedArtistName != null) {
                        openedArtistName = null
                        openedArtistAlbums = emptyList()
                    } else if (activeServer.type != CloudProviderType.WEBDAV && activeTab != CloudBrowseTab.ALL_SONGS) {
                        activeTabName = CloudBrowseTab.ALL_SONGS.name
                    } else {
                        openedServerId = null
                    }
                },
                sourceOptions = cloudSourceOptions,
                onTitleAnchorPositioned = onSourcePillAnchorPositioned,
                showSearch = activeServer.type != CloudProviderType.WEBDAV,
                searchExpanded = searchExpanded,
                searchQuery = searchQuery,
                searchPlaceholder = "Find in ${activeServer.name}...",
                onExpandSearch = { searchExpanded = true },
                onCollapseSearch = {
                    searchExpanded = false
                    searchQuery = ""
                    searchResult = null
                },
                onQueryChange = { searchQuery = it },
                showActionRow = true,
                showPlayShuffle = !isCloudArtistsRoot,
                leftPillText = cloudLeftPillText,
                hasTracks = currentVisibleTracks.isNotEmpty(),
                onPlayAll = { if (currentVisibleTracks.isNotEmpty()) onPlayTracks(currentVisibleTracks, 0) },
                onShuffleAll = { if (currentVisibleTracks.isNotEmpty()) onPlayTracks(currentVisibleTracks.shuffled(), 0) },
                showMoreButton = true,
                moreContentDescription = "Cloud view, sort, and server options",
                onMoreClick = { showCloudSortDropdown = true },
                onMoreLongClick = { cloudAlbumListMode = !cloudAlbumListMode },
                onMoreAnchorPositioned = { cloudSortAnchorBounds = it },
                modifier = Modifier.align(Alignment.TopCenter).zIndex(4f).statusBarsPadding().padding(top = 8.dp)
            )

            // Folder icon menu: Refresh library + Manage cloud servers (no standalone rescan outside!)
            QuietGlassDropdownPanel(
                expanded = showCloudFolderMenu,
                anchorBounds = cloudFolderAnchorBounds,
                onDismissRequest = { showCloudFolderMenu = false },
                menuWidth = 210.dp,
                alignEnd = true
            ) {
                QuietGlassMenuRow(
                    label = "Rescan / Refresh Server",
                    icon = Icons.Default.Refresh,
                    onClick = {
                        showCloudFolderMenu = false
                        onTriggerCloudRefresh()
                    }
                )
                QuietGlassMenuRow(
                    label = "Manage Cloud Servers",
                    icon = Icons.Default.Tune,
                    onClick = {
                        showCloudFolderMenu = false
                        onOpenCloudSettings()
                    }
                )
            }

            // Merged Sort + View Switch dropdown (1:1 identical to Local Storage)
            QuietGlassDropdownPanel(
                expanded = showCloudSortDropdown,
                anchorBounds = cloudSortAnchorBounds,
                onDismissRequest = { showCloudSortDropdown = false },
                menuWidth = 216.dp,
                alignEnd = false
            ) {
                if (activeServer.type != CloudProviderType.WEBDAV && openedTitle == null && openedArtistName == null) {
                    CloudBrowseTab.entries.forEach { tab ->
                        val isCur = activeTab == tab
                        QuietGlassMenuRow(
                            label = tab.label,
                            selected = isCur,
                            trailingText = if (isCur) "✓" else null,
                            onClick = {
                                activeTabName = tab.name
                                showCloudSortDropdown = false
                            }
                        )
                    }
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                    )
                }
                if (activeServer.type != CloudProviderType.WEBDAV && activeTab != CloudBrowseTab.PLAYLISTS) {
                    QuietGlassMenuRow(
                        label = if (cloudAlbumListMode) "Switch to Cards View" else "Switch to List View",
                        icon = if (cloudAlbumListMode) Icons.Default.GridView else Icons.AutoMirrored.Filled.FormatListBulleted,
                        onClick = {
                            cloudAlbumListMode = !cloudAlbumListMode
                            showCloudSortDropdown = false
                        }
                    )
                }
                CloudSortMode.entries.forEach { mode ->
                    QuietGlassMenuRow(
                        label = mode.label,
                        selected = sortMode == mode,
                        trailingText = if (sortMode == mode) "✓" else null,
                        onClick = {
                            sortMode = mode
                            showCloudSortDropdown = false
                        }
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                )
                QuietGlassMenuRow(
                    label = "Rescan / Refresh Server",
                    icon = Icons.Default.Refresh,
                    onClick = {
                        showCloudSortDropdown = false
                        onTriggerCloudRefresh()
                    }
                )
                QuietGlassMenuRow(
                    label = "Manage Cloud Servers",
                    icon = Icons.Default.Tune,
                    onClick = {
                        showCloudSortDropdown = false
                        onOpenCloudSettings()
                    }
                )
            }
        }

        }
    )

    if (showRenameActiveServerDialog) {
        var editServerName by remember(activeServer.id) { mutableStateOf(activeServer.name) }
        FrostedGlassDialog(onDismissRequest = { showRenameActiveServerDialog = false }) {
            Text("Rename Cloud Server", style = MaterialTheme.typography.titleLarge)
            FluidCursorOutlinedTextField(
                value = editServerName,
                onValueChange = { editServerName = it },
                label = { Text("Server display name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = { showRenameActiveServerDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
                TextButton(
                    enabled = editServerName.trim().isNotBlank(),
                    onClick = {
                        val trimmed = editServerName.trim()
                        onSaveCloudServers(servers.map {
                            if (it.id == activeServer.id) it.copy(name = trimmed) else it
                        })
                        showRenameActiveServerDialog = false
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) { Text("Save") }
            }
        }
    }

    // Frosted Glass Playlist Picker Dialog
    val pendingPicker = playlistPickerTracks
    if (pendingPicker != null) {
        FrostedGlassDialog(onDismissRequest = { playlistPickerTracks = null }) {
            Text(
                text = if (pendingPicker.size == 1) "Add to Playlist" else "Add ${pendingPicker.size} Tracks to Playlist",
                style = MaterialTheme.typography.titleLarge
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Also download for offline",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "Keep off to stream from cloud without saving locally",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ToggleSquashSwitch(
                    checked = downloadWhenAddingToPlaylist,
                    onCheckedChange = { downloadWhenAddingToPlaylist = it }
                )
            }
            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Create one in the Playlists tab first.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    playlists.forEach { pl ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    val doDownload = downloadWhenAddingToPlaylist
                                    pendingPicker.forEach { tr ->
                                        onAddCloudTrackToPlaylist(pl.id, tr, doDownload)
                                    }
                                    playlistPickerTracks = null
                                    cloudSelectActive = false
                                    selectedCloudIds = emptySet()
                                }
                        ) {
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                            )
                        }
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { playlistPickerTracks = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        }
    }
}

@Composable
private fun CloudTracksAdaptiveList(
    tracks: List<TrackEntity>,
    cols: Int,
    downloadedIds: Set<Long>,
    downloadingIds: Set<Long>,
    multiSelectActive: Boolean,
    selectedIds: Set<Long>,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    loadMoreLabel: String = "Load More",
    onLoadMore: () -> Unit = {},
    onTrackClick: (Int, TrackEntity) -> Unit,
    onTrackLongClick: (TrackEntity) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onAddToPlaylist: (TrackEntity) -> Unit,
    onToggleDownload: (TrackEntity) -> Unit
) {
    if (cols <= 1) {
        LazyColumn(
            flingBehavior = rememberAppleFling(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            itemsIndexed(tracks, key = { i, t -> "tr_${t.id}_$i" }) { idx, tr ->
                CloudTrackRow(
                    track = tr,
                    isDownloaded = tr.id in downloadedIds,
                    isDownloading = tr.id in downloadingIds,
                    multiSelectActive = multiSelectActive,
                    isSelected = tr.id in selectedIds,
                    onClick = { onTrackClick(idx, tr) },
                    onLongClick = { onTrackLongClick(tr) },
                    onPlayNext = { onPlayNext(tr) },
                    onAddToQueue = { onAddToQueue(tr) },
                    onAddToPlaylist = { onAddToPlaylist(tr) },
                    onToggleDownload = { onToggleDownload(tr) }
                )
            }
            if (hasMore) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(enabled = !loadingMore, onClick = onLoadMore, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                            Text(if (loadingMore) "Loading..." else loadMoreLabel)
                        }
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            flingBehavior = rememberAppleFling(),
            columns = GridCells.Fixed(cols),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 140.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(tracks, key = { i, t -> "tr_${t.id}_$i" }) { idx, tr ->
                CloudTrackGridTile(
                    track = tr,
                    isDownloaded = tr.id in downloadedIds,
                    isDownloading = tr.id in downloadingIds,
                    multiSelectActive = multiSelectActive,
                    isSelected = tr.id in selectedIds,
                    onClick = { onTrackClick(idx, tr) },
                    onLongClick = { onTrackLongClick(tr) },
                    onPlayNext = { onPlayNext(tr) },
                    onAddToQueue = { onAddToQueue(tr) },
                    onAddToPlaylist = { onAddToPlaylist(tr) },
                    onToggleDownload = { onToggleDownload(tr) }
                )
            }
        }
    }
}

@Composable
private fun CloudAlbumsAdaptiveList(
    albums: List<CloudAlbum>,
    cols: Int,
    hasMore: Boolean = false,
    loadingMore: Boolean = false,
    onLoadMore: () -> Unit = {},
    onAlbumClick: (CloudAlbum) -> Unit,
    onPlayAlbum: (CloudAlbum) -> Unit,
    onAddAlbumToQueue: (CloudAlbum) -> Unit,
    onAddAlbumToPlaylist: (CloudAlbum) -> Unit,
    onDownloadAlbum: (CloudAlbum) -> Unit
) {
    if (cols <= 1) {
        LazyColumn(
            flingBehavior = rememberAppleFling(),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 140.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            itemsIndexed(albums, key = { i, a -> "alb_${a.id}_$i" }) { _, alb ->
                CloudAlbumRow(
                    album = alb,
                    onClick = { onAlbumClick(alb) },
                    onPlayAlbum = { onPlayAlbum(alb) },
                    onAddAlbumToQueue = { onAddAlbumToQueue(alb) },
                    onAddAlbumToPlaylist = { onAddAlbumToPlaylist(alb) },
                    onDownloadAlbum = { onDownloadAlbum(alb) }
                )
            }
            if (hasMore) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        OutlinedButton(enabled = !loadingMore, onClick = onLoadMore, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                            Text(if (loadingMore) "Loading..." else "Load More Albums")
                        }
                    }
                }
            }
        }
    } else {
        LazyVerticalGrid(
            flingBehavior = rememberAppleFling(),
            columns = GridCells.Fixed(cols),
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 140.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(albums, key = { i, a -> "alb_${a.id}_$i" }) { _, alb ->
                CloudAlbumGridTile(
                    album = alb,
                    onClick = { onAlbumClick(alb) },
                    onPlayAlbum = { onPlayAlbum(alb) },
                    onAddAlbumToQueue = { onAddAlbumToQueue(alb) },
                    onAddAlbumToPlaylist = { onAddAlbumToPlaylist(alb) },
                    onDownloadAlbum = { onDownloadAlbum(alb) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudServerFolderRow(
    server: CloudServerConfig,
    onlineState: Boolean?,
    accent: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val dotColor = when {
        !server.enabled -> MaterialTheme.colorScheme.outline
        onlineState == false -> Color(0xFFEF4444)
        else -> Color(0xFF22C55E)
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (server.enabled) 1f else 0.62f)
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (server.customImageUri.isNotBlank()) {
                        AsyncImage(
                            model = rememberVinylArtRequest(server.customImageUri, VinylArtBucket.THUMB_160),
                            contentDescription = server.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (!server.enabled) Icons.Default.CloudOff
                            else if (server.type == CloudProviderType.WEBDAV) Icons.Default.Folder
                            else Icons.Default.Cloud,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = server.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
                Text(
                    text = if (!server.enabled) "${server.type.shortBadge} · Disconnected (hold to connect)"
                    else "${server.type.shortBadge} · ${server.serverVersion.ifBlank { server.normalizedBaseUrl() }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudServerFolderTile(
    server: CloudServerConfig,
    onlineState: Boolean?,
    accent: Color,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val dotColor = when {
        !server.enabled -> MaterialTheme.colorScheme.outline
        onlineState == false -> Color(0xFFEF4444)
        else -> Color(0xFF22C55E)
    }
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (server.enabled) 1f else 0.62f)
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.14f),
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.3f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    if (server.customImageUri.isNotBlank()) {
                        AsyncImage(
                            model = rememberVinylArtRequest(server.customImageUri, VinylArtBucket.THUMB_160),
                            contentDescription = server.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (!server.enabled) Icons.Default.CloudOff
                            else if (server.type == CloudProviderType.WEBDAV) Icons.Default.Folder
                            else Icons.Default.Cloud,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(dotColor)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = server.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (!server.enabled) "Disconnected" else server.type.shortBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (!server.enabled) MaterialTheme.colorScheme.onSurfaceVariant else accent,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CloudAlbumRow(
    album: CloudAlbum,
    onClick: () -> Unit,
    onPlayAlbum: () -> Unit = {},
    onAddAlbumToQueue: () -> Unit = {},
    onAddAlbumToPlaylist: () -> Unit = {},
    onDownloadAlbum: () -> Unit = {}
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (album.artworkUrl.isNotBlank()) {
            AsyncImage(
                model = rememberVinylArtRequest(album.artworkUrl, VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160),
                contentDescription = album.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(52.dp)
                    .clip(VinylSleeveShape)
            )
        } else {
            Surface(
                shape = VinylSleeveShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Album, null, modifier = Modifier.size(24.dp))
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(album.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = buildString {
                    append(album.artist)
                    if (album.year > 0) append(" · ${album.year}")
                    if (album.songCount > 0) append(" · ${album.songCount} tracks")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Box(
            modifier = Modifier.onGloballyPositioned { coords ->
                if (coords.isAttached) anchorBounds = coords.boundsInRoot()
            }
        ) {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                Icon(Icons.Default.MoreVert, contentDescription = "Album options")
            }
            QuietGlassDropdownPanel(
                expanded = menuExpanded,
                anchorBounds = anchorBounds,
                onDismissRequest = { menuExpanded = false },
                menuWidth = 220.dp,
                alignEnd = true
            ) {
                QuietGlassMenuRow(label = "Play Album", icon = Icons.Default.PlayArrow, onClick = { menuExpanded = false; onPlayAlbum() })
                QuietGlassMenuRow(label = "Add Album to Queue", icon = Icons.Default.QueueMusic, onClick = { menuExpanded = false; onAddAlbumToQueue() })
                QuietGlassMenuRow(label = "Add to Playlist...", onClick = { menuExpanded = false; onAddAlbumToPlaylist() })
                QuietGlassMenuRow(label = "Download Album", icon = Icons.Default.Download, onClick = { menuExpanded = false; onDownloadAlbum() })
            }
        }
    }
}

@Composable
private fun CloudAlbumGridTile(
    album: CloudAlbum,
    onClick: () -> Unit,
    onPlayAlbum: () -> Unit,
    onAddAlbumToQueue: () -> Unit,
    onAddAlbumToPlaylist: () -> Unit,
    onDownloadAlbum: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(VinylSleeveShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            if (album.artworkUrl.isNotBlank()) {
                AsyncImage(
                    model = rememberVinylArtRequest(album.artworkUrl, VinylArtBucket.GRID_320, VinylArtBucket.THUMB_160),
                    contentDescription = album.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Album, null, modifier = Modifier.size(32.dp))
                }
            }
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .onGloballyPositioned { coords ->
                        if (coords.isAttached) anchorBounds = coords.boundsInRoot()
                    }
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color.Black.copy(alpha = 0.45f),
                    modifier = Modifier.size(28.dp)
                ) {
                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.fillMaxSize().vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Album options", tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
                QuietGlassDropdownPanel(
                    expanded = menuExpanded,
                    anchorBounds = anchorBounds,
                    onDismissRequest = { menuExpanded = false },
                    menuWidth = 220.dp,
                    alignEnd = true
                ) {
                    QuietGlassMenuRow(label = "Play Album", icon = Icons.Default.PlayArrow, onClick = { menuExpanded = false; onPlayAlbum() })
                    QuietGlassMenuRow(label = "Add Album to Queue", icon = Icons.Default.QueueMusic, onClick = { menuExpanded = false; onAddAlbumToQueue() })
                    QuietGlassMenuRow(label = "Add to Playlist...", onClick = { menuExpanded = false; onAddAlbumToPlaylist() })
                    QuietGlassMenuRow(label = "Download Album", icon = Icons.Default.Download, onClick = { menuExpanded = false; onDownloadAlbum() })
                }
            }
        }
        Text(album.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(album.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudTrackRow(
    track: TrackEntity,
    isDownloaded: Boolean = false,
    isDownloading: Boolean = false,
    multiSelectActive: Boolean = false,
    isSelected: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onPlayNext: () -> Unit = {},
    onAddToQueue: () -> Unit = {},
    onAddToPlaylist: () -> Unit = {},
    onToggleDownload: () -> Unit = {}
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }
    val rowSelected = multiSelectActive && isSelected
    val rowAccent = LocalVinylDynamicAccent.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (rowSelected) {
                    Modifier
                        .background(rowAccent.copy(alpha = 0.14f))
                        .border(1.25.dp, rowAccent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                } else Modifier
            )
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (multiSelectActive) {
            Icon(
                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (isSelected) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
        if (track.artworkUri.isNotBlank()) {
            AsyncImage(
                model = rememberVinylArtRequest(track.artworkUri, VinylArtBucket.GRID_320),
                contentDescription = track.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(44.dp)
                    .clip(VinylSleeveShape)
            )
        } else {
            Surface(
                shape = VinylSleeveShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(20.dp))
                }
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isDownloaded) {
                    Icon(
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = "Downloaded offline",
                        tint = Color(0xFF22C55E),
                        modifier = Modifier.size(14.dp)
                    )
                } else if (isDownloading) {
                    VinylSpinLoader(size = 14.dp)
                }
            }
            Text(
                text = buildString {
                    append(track.artist)
                    if (track.codec.isNotBlank()) append(" · ${track.codec}")
                    if (track.bitrateKbps > 0) append(" ${track.bitrateKbps}k")
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (track.durationMs > 0L) {
            Text(
                text = formatDurationMs(track.durationMs),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!multiSelectActive) {
            Box(
                modifier = Modifier.onGloballyPositioned { coords ->
                    if (coords.isAttached) anchorBounds = coords.boundsInRoot()
                }
            ) {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                ) {
                    Icon(Icons.Default.MoreVert, contentDescription = "Song options", modifier = Modifier.size(19.dp))
                }
                QuietGlassDropdownPanel(
                    expanded = menuExpanded,
                    anchorBounds = anchorBounds,
                    onDismissRequest = { menuExpanded = false },
                    menuWidth = 224.dp,
                    alignEnd = true
                ) {
                    QuietGlassMenuRow(label = "Play Next", icon = Icons.Default.PlayArrow, onClick = { menuExpanded = false; onPlayNext() })
                    QuietGlassMenuRow(label = "Add to Queue", icon = Icons.Default.QueueMusic, onClick = { menuExpanded = false; onAddToQueue() })
                    QuietGlassMenuRow(label = "Add to Playlist...", onClick = { menuExpanded = false; onAddToPlaylist() })
                    QuietGlassMenuRow(
                        label = if (isDownloaded) "Remove Offline Copy" else if (isDownloading) "Downloading..." else "Download for Offline",
                        icon = Icons.Default.Download,
                        onClick = {
                            if (!isDownloading) {
                                menuExpanded = false
                                onToggleDownload()
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CloudTrackGridTile(
    track: TrackEntity,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    multiSelectActive: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleDownload: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var anchorBounds by remember { mutableStateOf<Rect?>(null) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            ),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        val tileSelected = multiSelectActive && isSelected
        val tileAccent = LocalVinylDynamicAccent.current
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(VinylSleeveShape)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .then(
                    if (tileSelected) Modifier.border(2.2.dp, tileAccent, VinylSleeveShape)
                    else Modifier
                )
        ) {
            val artMod = if (tileSelected && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Modifier.fillMaxSize().blur(5.dp)
            } else Modifier.fillMaxSize()
            if (track.artworkUri.isNotBlank()) {
                AsyncImage(
                    model = rememberVinylArtRequest(track.artworkUri, VinylArtBucket.THUMB_160),
                    contentDescription = track.title,
                    contentScale = ContentScale.Crop,
                    modifier = artMod
                )
            } else {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(30.dp))
                }
            }
            if (tileSelected) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.44f)),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = CircleShape,
                        color = tileAccent,
                        shadowElevation = 6.dp,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(22.dp))
                        }
                    }
                }
            } else if (multiSelectActive) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.35f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.RadioButtonUnchecked,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) anchorBounds = coords.boundsInRoot()
                        }
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.45f),
                        modifier = Modifier.size(26.dp)
                    ) {
                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.fillMaxSize().vinylBouncyTouch(pressedScale = 0.88f)) {
                            Icon(Icons.Default.MoreVert, contentDescription = "Song options", tint = Color.White, modifier = Modifier.size(15.dp))
                        }
                    }
                    QuietGlassDropdownPanel(
                        expanded = menuExpanded,
                        anchorBounds = anchorBounds,
                        onDismissRequest = { menuExpanded = false },
                        menuWidth = 224.dp,
                        alignEnd = true
                    ) {
                        QuietGlassMenuRow(label = "Play Next", icon = Icons.Default.PlayArrow, onClick = { menuExpanded = false; onPlayNext() })
                        QuietGlassMenuRow(label = "Add to Queue", icon = Icons.Default.QueueMusic, onClick = { menuExpanded = false; onAddToQueue() })
                        QuietGlassMenuRow(label = "Add to Playlist...", onClick = { menuExpanded = false; onAddToPlaylist() })
                        QuietGlassMenuRow(
                            label = if (isDownloaded) "Remove Offline Copy" else if (isDownloading) "Downloading..." else "Download for Offline",
                            icon = Icons.Default.Download,
                            onClick = {
                                if (!isDownloading) {
                                    menuExpanded = false
                                    onToggleDownload()
                                }
                            }
                        )
                    }
                }
            }
            if (isDownloaded) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Downloaded",
                    tint = Color(0xFF22C55E),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(16.dp)
                )
            }
        }
        Text(track.title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(track.artist, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
