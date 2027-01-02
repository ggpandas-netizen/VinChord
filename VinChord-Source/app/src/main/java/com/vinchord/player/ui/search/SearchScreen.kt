package com.vinchord.player.ui.search

import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.FrostedAlertDialog
import androidx.compose.foundation.background
import com.vinchord.player.ui.components.VinylBackButton
import com.vinchord.player.ui.components.ToggleSquashSwitch
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vinchord.player.ui.theme.LocalVinylRailStartInset
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.components.FluidCursorBasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import com.vinchord.player.ui.components.VinylSpinLoader
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vinchord.player.cloud.CloudCellularQuality
import com.vinchord.player.cloud.CloudMusicManager
import com.vinchord.player.cloud.CloudProviderType
import com.vinchord.player.cloud.CloudSearchResult
import com.vinchord.player.cloud.CloudServerConfig
import com.vinchord.player.data.local.LibrarySort
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.MinimalDotScrollbar
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.SatoshiFontFamily
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.formatDurationMs
import coil3.compose.AsyncImage
import java.text.Normalizer
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.vinchord.player.ui.player.LocalSongBridgeController
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.components.QuietGlassDropdownPanel
import com.vinchord.player.ui.components.QuietGlassMenuRow
import androidx.compose.ui.draw.clipToBounds
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest
import androidx.compose.foundation.border
import androidx.compose.ui.platform.LocalContext
import com.vinchord.player.ui.components.prefetchVinylArt
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberAppleFling
import com.vinchord.player.data.repository.LibraryPagingProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

enum class SearchFilter(val label: String) {
    ALL("All"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    ALBUM_ARTISTS("Album Artists"),
    FOLDERS("Folders")
}

private data class SearchGroupEntry(
    val title: String,
    val subtitle: String,
    val artworkUri: String,
    val tracks: List<TrackEntity>
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SearchScreen(
    allTracks: List<TrackEntity>,
    playlists: List<PlaylistEntity>,
    currentTrackId: Long?,
    profileName: String,
    profileAvatarUri: String,
    onOpenProfile: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onAddTrackToPlaylist: (Long, Long) -> Unit,
    onToggleFavourite: (TrackEntity) -> Unit,
    onEditMetadata: (TrackEntity) -> Unit,
    onOpenLyricsForTrack: (TrackEntity) -> Unit,
    cloudServers: List<CloudServerConfig> = emptyList(),
    cloudCellularQuality: CloudCellularQuality = CloudCellularQuality.LOSSLESS,
    cloudMusicManager: CloudMusicManager? = null,
    downloadedCloudIds: Set<Long> = emptySet(),
    downloadingCloudIds: Set<Long> = emptySet(),
    onAddCloudTrackToPlaylist: (Long, TrackEntity, Boolean) -> Unit = { _, _, _ -> },
    onDownloadCloudTrack: (TrackEntity) -> Unit = {},
    onRemoveCloudDownload: (TrackEntity) -> Unit = {},
    libraryPagingProvider: LibraryPagingProvider? = null
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(SearchFilter.ALL) }
    var sortMode by remember { mutableStateOf(LibrarySort.TITLE) }
    var sortAsc by remember { mutableStateOf(true) }
    var showSortMenu by remember { mutableStateOf(false) }
    var selectMode by remember { mutableStateOf(false) }
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    var drillTitle by remember { mutableStateOf<String?>(null) }
    var drillTracks by remember { mutableStateOf<List<TrackEntity>>(emptyList()) }
    var playlistPickerTrackIds by remember { mutableStateOf<List<Long>?>(null) }
    var cloudPlaylistPickerTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var cloudDownloadWithPlaylist by remember { mutableStateOf(false) }
    val searchContext = LocalContext.current
    val searchScope = rememberCoroutineScope()
    val searchableCloudServers = remember(cloudServers) {
        cloudServers.filter { it.enabled && it.type != CloudProviderType.WEBDAV }
    }
    var includeCloud by remember(searchableCloudServers.size) { mutableStateOf(searchableCloudServers.isNotEmpty()) }
    var cloudSearching by remember { mutableStateOf(false) }
    var cloudResults by remember { mutableStateOf<List<Pair<CloudServerConfig, CloudSearchResult>>>(emptyList()) }

    LaunchedEffect(query, includeCloud, searchableCloudServers, cloudCellularQuality) {
        val trimmed = query.trim()
        if (!includeCloud || cloudMusicManager == null || searchableCloudServers.isEmpty() || trimmed.length < 2) {
            cloudResults = emptyList()
            cloudSearching = false
            return@LaunchedEffect
        }
        cloudSearching = true
        delay(350L)
        val collected = coroutineScope {
            searchableCloudServers.map { srv ->
                async {
                    val res = cloudMusicManager.search(srv, trimmed, cloudCellularQuality).getOrNull()
                    if (res != null && (res.albums.isNotEmpty() || res.tracks.isNotEmpty())) {
                        srv to res
                    } else null
                }
            }.awaitAll().filterNotNull()
        }
        cloudResults = collected
        cloudSearching = false
    }

    val normalizedTokens = remember(query) {
        normalizeForSearch(query).split(Regex("\\s+")).filter { it.isNotBlank() }
    }

    var ftsCandidates by remember { mutableStateOf<List<TrackEntity>?>(null) }
    LaunchedEffect(query, drillTitle, libraryPagingProvider) {
        val trimmed = query.trim()
        if (libraryPagingProvider == null || drillTitle != null || trimmed.isEmpty()) {
            ftsCandidates = null
            return@LaunchedEffect
        }
        delay(55L)
        val rows = withContext(Dispatchers.IO) {
            runCatching { libraryPagingProvider.searchFts(trimmed, limit = 300).first() }
                .getOrNull()
        }
        // Only engage FTS candidates when Room FTS4 returned hits; otherwise gracefully
        // fall back to normalized substring matching for mid-word/diacritic edge cases.
        ftsCandidates = rows?.takeIf { it.isNotEmpty() }
    }

    val matchedTracks = remember(allTracks, ftsCandidates, normalizedTokens, sortMode, sortAsc, drillTracks, drillTitle) {
        val base = when {
            drillTitle != null -> drillTracks
            ftsCandidates != null -> ftsCandidates.orEmpty()
            else -> allTracks
        }
        val filtered = if (normalizedTokens.isEmpty()) {
            base
        } else {
            base.mapNotNull { track ->
                val score = scoreTrackMatch(track, normalizedTokens)
                if (score > 0) track to score else null
            }.sortedByDescending { it.second }.map { it.first }
        }
        if (normalizedTokens.isNotEmpty() && drillTitle == null) {
            filtered
        } else {
            sortTrackList(filtered, sortMode, sortAsc)
        }
    }

    val groupedEntries = remember(allTracks, normalizedTokens, filter) {
        if (filter == SearchFilter.ALL) return@remember emptyList<SearchGroupEntry>()
        val groups: Map<String, List<TrackEntity>> = when (filter) {
            SearchFilter.ALBUMS -> allTracks.groupBy { it.album.ifBlank { "Unknown Album" } }
            SearchFilter.ARTISTS -> allTracks.groupBy { it.artist.ifBlank { "Unknown Artist" } }
            SearchFilter.ALBUM_ARTISTS -> allTracks.groupBy { it.albumArtist.ifBlank { it.artist }.ifBlank { "Unknown Artist" } }
            SearchFilter.FOLDERS -> allTracks.groupBy { it.folderPath.ifBlank { "Music" } }
            SearchFilter.ALL -> emptyMap()
        }
        groups.entries.mapNotNull { (key, list) ->
            val normKey = normalizeForSearch(key)
            val matches = normalizedTokens.isEmpty() || normalizedTokens.all { tok ->
                normKey.contains(tok) || list.any { scoreTrackMatch(it, listOf(tok)) > 0 }
            }
            if (!matches) null else SearchGroupEntry(
                title = key,
                subtitle = "${list.size} ${if (list.size == 1) "track" else "tracks"}",
                artworkUri = list.firstOrNull { it.displaySleeveUri.isNotBlank() }?.displaySleeveUri.orEmpty(),
                tracks = list
            )
        }.sortedBy { it.title.lowercase() }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        val railStartInset = LocalVinylRailStartInset.current
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = railStartInset, top = 12.dp)
        ) {
            // Top bar with optional Back + pill search bar + clear X + top-right Profile (pixel-locked 20.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (drillTitle != null) {
                    VinylBackButton(
                        onClick = {
                            drillTitle = null
                            drillTracks = emptyList()
                        },
                        size = 36.dp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }

                // Rounded pill search input balanced cleanly with 36.dp clear & profile circles
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = LocalVinylDynamicAccent.current,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (query.isEmpty()) {
                                Text(
                                    text = drillTitle ?: "Search",
                                    fontFamily = SatoshiFontFamily,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            FluidCursorBasicTextField(
                                value = query,
                                onValueChange = { query = it },
                                singleLine = true,
                                cursorBrush = SolidColor(LocalVinylDynamicAccent.current),
                                textStyle = TextStyle(
                                    fontFamily = SatoshiFontFamily,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onBackground
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Circular clear button matching Profile icon diameter (36.dp)
                Surface(
                    onClick = {
                        if (query.isNotEmpty()) query = ""
                        else if (selectMode) {
                            selectMode = false
                            selectedIds = emptySet()
                        } else if (drillTitle != null) {
                            drillTitle = null
                            drillTracks = emptyList()
                        }
                    },
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.size(36.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Clear search",
                            tint = LocalVinylDynamicAccent.current,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

            }

            Spacer(modifier = Modifier.height(12.dp))

            // Filter chips row: All, Albums, Artists, Album Artists, Folders
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SearchFilter.entries.forEach { chip ->
                    val selected = filter == chip && drillTitle == null
                    Surface(
                        onClick = {
                            filter = chip
                            drillTitle = null
                            drillTracks = emptyList()
                        },
                        shape = RoundedCornerShape(20.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = chip.label,
                            fontFamily = SatoshiFontFamily,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                        )
                    }
                }
                if (searchableCloudServers.isNotEmpty() && cloudMusicManager != null) {
                    Surface(
                        onClick = { includeCloud = !includeCloud },
                        shape = RoundedCornerShape(20.dp),
                        color = if (includeCloud) LocalVinylDynamicAccent.current.copy(alpha = 0.22f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Cloud,
                                contentDescription = null,
                                tint = if (includeCloud) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Cloud",
                                fontFamily = SatoshiFontFamily,
                                fontWeight = if (includeCloud) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp,
                                color = if (includeCloud) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onBackground
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Action row matching reference: Shuffle, Play, Select, Sort/Filter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val list = matchedTracks.shuffled()
                            if (list.isNotEmpty()) onPlayTracks(list, 0)
                        },
                        enabled = matchedTracks.isNotEmpty(), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shuffle,
                            contentDescription = "Shuffle results",
                            tint = if (matchedTracks.isNotEmpty()) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }

                    IconButton(
                        onClick = {
                            if (matchedTracks.isNotEmpty()) onPlayTracks(matchedTracks, 0)
                        },
                        enabled = matchedTracks.isNotEmpty(), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Play results",
                            tint = if (matchedTracks.isNotEmpty()) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    TextButton(
                        onClick = {
                            selectMode = !selectMode
                            if (!selectMode) selectedIds = emptySet()
                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Text(
                            text = if (selectMode) "Done (${selectedIds.size})" else "Select",
                            fontFamily = SatoshiFontFamily,
                            fontWeight = if (selectMode) FontWeight.Bold else FontWeight.Medium,
                            color = if (selectMode) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                var sortAnchorBounds by remember { mutableStateOf<Rect?>(null) }
                Box(
                    modifier = Modifier.onGloballyPositioned { coords ->
                        if (coords.isAttached) sortAnchorBounds = coords.boundsInRoot()
                    }
                ) {
                    IconButton(onClick = { showSortMenu = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Sort results",
                            tint = LocalVinylDynamicAccent.current
                        )
                    }
                    QuietGlassDropdownPanel(
                        expanded = showSortMenu,
                        anchorBounds = sortAnchorBounds,
                        onDismissRequest = { showSortMenu = false },
                        menuWidth = 200.dp,
                        alignEnd = true
                    ) {
                        LibrarySort.entries.forEach { option ->
                            QuietGlassMenuRow(
                                label = if (sortMode == option) "${option.label} ${if (sortAsc) "↑" else "↓"}" else option.label,
                                selected = sortMode == option,
                                onClick = {
                                    if (sortMode == option) sortAsc = !sortAsc else {
                                        sortMode = option
                                        sortAsc = true
                                    }
                                    showSortMenu = false
                                }
                            )
                        }
                    }
                }
            }

            // Multi-select action strip
            if (selectMode && selectedIds.isNotEmpty()) {
                val selectedTracks = matchedTracks.filter { it.id in selectedIds }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = {
                            if (selectedTracks.isNotEmpty()) onPlayTracks(selectedTracks, 0)
                            selectMode = false
                            selectedIds = emptySet()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "Play (${selectedTracks.size})",
                            color = MaterialTheme.colorScheme.onPrimary,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    Surface(
                        onClick = {
                            selectedTracks.forEach { onAddToQueue(it) }
                            selectMode = false
                            selectedIds = emptySet()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        Text(
                            text = "Add to Queue",
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                    if (playlists.isNotEmpty()) {
                        Surface(
                            onClick = { playlistPickerTrackIds = selectedTracks.map { it.id } },
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "Add to Playlist",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            // Results list clipped strictly below the action toolbar so items never bleed upward during typing/scroll
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
            ) {
            if (normalizedTokens.isEmpty() && drillTitle == null) {
                Box(modifier = Modifier.fillMaxSize())
            } else if (filter != SearchFilter.ALL && drillTitle == null) {
                if (groupedEntries.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize().padding(bottom = 140.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (query.isBlank()) "No items found" else "No matches for \"$query\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val groupListState = rememberLazyListState()
                    Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = groupListState,
                        flingBehavior = rememberAppleFling(),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 165.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize().appleBouncyOverscroll()
                    ) {
                        items(groupedEntries, key = { "${filter.name}_${it.title}" }) { group ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(
                                        fadeInSpec = Motion.smooth(),
                                        placementSpec = Motion.snappy(),
                                        fadeOutSpec = Motion.smooth()
                                    )
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        drillTitle = group.title
                                        drillTracks = group.tracks
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(VinylSleeveShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), VinylSleeveShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (group.artworkUri.isNotBlank()) {
                                        AsyncImage(
                                            model = rememberVinylArtRequest(group.artworkUri, VinylArtBucket.THUMB_160),
                                            contentDescription = group.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(
                                            imageVector = when (filter) {
                                                SearchFilter.FOLDERS -> Icons.Default.Folder
                                                SearchFilter.ALBUMS -> Icons.Default.Album
                                                else -> Icons.Default.Person
                                            },
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = group.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = group.subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (groupedEntries.size > 6) {
                        MinimalDotScrollbar(
                            listState = groupListState,
                            itemCount = groupedEntries.size,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(top = 8.dp, bottom = 148.dp, end = 4.dp)
                        )
                    }
                    }
                }
            } else {
                val hasCloudHits = includeCloud && (cloudSearching || cloudResults.isNotEmpty())
                if (matchedTracks.isEmpty() && !hasCloudHits) {
                    Box(modifier = Modifier.fillMaxSize().padding(bottom = 140.dp), contentAlignment = Alignment.Center) {
                        Text(
                            text = if (query.isBlank()) "Type to search songs, albums, artists, or folders" else "No matches for \"$query\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    val trackListState = rememberLazyListState()
                    Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        flingBehavior = rememberAppleFling(),
                        state = trackListState,
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 165.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        modifier = Modifier.fillMaxSize().appleBouncyOverscroll()
                    ) {
                        itemsIndexed(matchedTracks, key = { _, t -> "search_${t.id}" }) { idx, track ->
                            var menuExpanded by remember { mutableStateOf(false) }
                            val isSelected = track.id in selectedIds
                            val searchBridge = LocalSongBridgeController.current
                            var searchThumbBounds by remember(track.id) { mutableStateOf<Rect?>(null) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem(
                                        fadeInSpec = Motion.smooth(),
                                        placementSpec = Motion.snappy(),
                                        fadeOutSpec = Motion.smooth()
                                    )
                                    .clip(RoundedCornerShape(12.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (selectMode) {
                                                val next = if (isSelected) selectedIds - track.id else selectedIds + track.id
                                                selectedIds = next
                                                if (next.isEmpty()) selectMode = false
                                            } else {
                                                searchBridge?.prime(track.displaySleeveUri, searchThumbBounds, 6f)
                                                if (track.displaySleeveUri.isNotBlank()) {
                                                    prefetchVinylArt(searchContext, listOf(track.displaySleeveUri), VinylArtBucket.HERO_720)
                                                }
                                                onPlayTracks(matchedTracks, idx)
                                            }
                                        },
                                        onLongClick = {
                                            selectMode = true
                                            selectedIds = selectedIds + track.id
                                        }
                                    )
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (selectMode) {
                                    Icon(
                                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isSelected) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(end = 10.dp)
                                            .size(22.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(48.dp)
                                        .onGloballyPositioned { coords ->
                                            if (coords.isAttached) searchThumbBounds = coords.boundsInRoot()
                                        }
                                        .clip(VinylSleeveShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                        .border(0.6.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f), VinylSleeveShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (track.displaySleeveUri.isNotBlank()) {
                                        AsyncImage(
                                            model = rememberVinylArtRequest(track.displaySleeveUri, VinylArtBucket.THUMB_160),
                                            contentDescription = track.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = track.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (track.id == currentTrackId) FontWeight.Bold else FontWeight.Medium,
                                        color = if (track.id == currentTrackId) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onBackground,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${track.artist} · ${track.album}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    text = formatDurationMs(track.durationMs),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                var trackMenuBounds by remember(track.id) { mutableStateOf<Rect?>(null) }
                                Box(
                                    modifier = Modifier.onGloballyPositioned { coords ->
                                        if (coords.isAttached) trackMenuBounds = coords.boundsInRoot()
                                    }
                                ) {
                                    IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                        Icon(Icons.Default.MoreVert, contentDescription = "Track options", modifier = Modifier.size(18.dp))
                                    }
                                    QuietGlassDropdownPanel(
                                        expanded = menuExpanded,
                                        anchorBounds = trackMenuBounds,
                                        onDismissRequest = { menuExpanded = false },
                                        menuWidth = 196.dp,
                                        alignEnd = true
                                    ) {
                                        QuietGlassMenuRow(label = "Play Next", onClick = { menuExpanded = false; onPlayNext(track) })
                                        QuietGlassMenuRow(label = "Add to Queue", onClick = { menuExpanded = false; onAddToQueue(track) })
                                        QuietGlassMenuRow(
                                            label = if (track.isFavourite) "Remove Favourite" else "Add to Favourites",
                                            onClick = { menuExpanded = false; onToggleFavourite(track) }
                                        )
                                        QuietGlassMenuRow(label = "Edit Metadata", onClick = { menuExpanded = false; onEditMetadata(track) })
                                        QuietGlassMenuRow(label = "Lyrics", onClick = { menuExpanded = false; onOpenLyricsForTrack(track) })
                                    }
                                }
                            }
                        }
                        if (includeCloud && cloudSearching && drillTitle == null) {
                            item(key = "cloud_search_loading") {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.padding(vertical = 12.dp, horizontal = 4.dp)
                                ) {
                                    VinylSpinLoader(size = 18.dp)
                                    Text(
                                        text = "Searching cloud servers...",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        if (includeCloud && cloudResults.isNotEmpty() && drillTitle == null) {
                            cloudResults.forEach { (srv, res) ->
                                item(key = "cloud_hdr_${srv.id}") {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(top = 14.dp, bottom = 6.dp, start = 4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Cloud,
                                            contentDescription = null,
                                            tint = LocalVinylDynamicAccent.current,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = "Cloud · ${srv.name}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            color = LocalVinylDynamicAccent.current
                                        )
                                    }
                                }
                                if (res.albums.isNotEmpty()) {
                                    items(res.albums, key = { "cloud_alb_${srv.id}_${it.id}" }) { alb ->
                                        var albMenu by remember { mutableStateOf(false) }
                                        val loadAlb: ((List<TrackEntity>) -> Unit) -> Unit = { onLoaded ->
                                            if (cloudMusicManager != null) {
                                                searchScope.launch {
                                                    cloudMusicManager.loadAlbumTracks(srv, alb.id, cloudCellularQuality)
                                                        .onSuccess { list -> if (list.isNotEmpty()) onLoaded(list) }
                                                }
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable {
                                                    loadAlb { list ->
                                                        drillTitle = "${alb.title} · ${srv.name}"
                                                        drillTracks = list
                                                    }
                                                }
                                                .padding(vertical = 6.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(VinylSleeveShape)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (alb.artworkUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = alb.artworkUrl,
                                                        contentDescription = alb.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(Icons.Default.Album, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(alb.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(
                                                    text = "Album · ${alb.artist}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            var albBounds by remember { mutableStateOf<Rect?>(null) }
                                            Box(
                                                modifier = Modifier.onGloballyPositioned { coords ->
                                                    if (coords.isAttached) albBounds = coords.boundsInRoot()
                                                }
                                            ) {
                                                IconButton(onClick = { albMenu = true }, modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                    Icon(Icons.Default.MoreVert, contentDescription = "Cloud album options", modifier = Modifier.size(19.dp))
                                                }
                                                QuietGlassDropdownPanel(
                                                    expanded = albMenu,
                                                    anchorBounds = albBounds,
                                                    onDismissRequest = { albMenu = false },
                                                    menuWidth = 220.dp,
                                                    alignEnd = true
                                                ) {
                                                    QuietGlassMenuRow(label = "Play Album", onClick = { albMenu = false; loadAlb { onPlayTracks(it, 0) } })
                                                    QuietGlassMenuRow(label = "Add Album to Queue", onClick = { albMenu = false; loadAlb { list -> list.forEach(onAddToQueue) } })
                                                    QuietGlassMenuRow(label = "Add to Playlist...", onClick = { albMenu = false; loadAlb { cloudPlaylistPickerTracks = it } })
                                                    QuietGlassMenuRow(label = "Download Album", icon = Icons.Default.Download, onClick = { albMenu = false; loadAlb { list -> list.forEach(onDownloadCloudTrack) } })
                                                }
                                            }
                                        }
                                    }
                                }
                                if (res.tracks.isNotEmpty()) {
                                    itemsIndexed(res.tracks, key = { i, t -> "cloud_tr_${srv.id}_${t.id}_$i" }) { cIdx, cTrack ->
                                        var cMenu by remember { mutableStateOf(false) }
                                        val isDl = cTrack.id in downloadedCloudIds
                                        val isDling = cTrack.id in downloadingCloudIds
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { onPlayTracks(res.tracks, cIdx) }
                                                .padding(vertical = 7.dp, horizontal = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(VinylSleeveShape)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (cTrack.artworkUri.isNotBlank()) {
                                                    AsyncImage(
                                                        model = cTrack.artworkUri,
                                                        contentDescription = cTrack.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(Icons.Default.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                    Text(cTrack.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                                    if (isDl) {
                                                        Icon(Icons.Default.CheckCircle, contentDescription = "Downloaded", tint = Color(0xFF22C55E), modifier = Modifier.size(14.dp))
                                                    } else if (isDling) {
                                                        VinylSpinLoader(size = 14.dp)
                                                    }
                                                }
                                                Text(
                                                    text = "${cTrack.artist} · ${srv.name}",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            var cBounds by remember { mutableStateOf<Rect?>(null) }
                                            Box(
                                                modifier = Modifier.onGloballyPositioned { coords ->
                                                    if (coords.isAttached) cBounds = coords.boundsInRoot()
                                                }
                                            ) {
                                                IconButton(onClick = { cMenu = true }, modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                    Icon(Icons.Default.MoreVert, contentDescription = "Cloud song options", modifier = Modifier.size(19.dp))
                                                }
                                                QuietGlassDropdownPanel(
                                                    expanded = cMenu,
                                                    anchorBounds = cBounds,
                                                    onDismissRequest = { cMenu = false },
                                                    menuWidth = 224.dp,
                                                    alignEnd = true
                                                ) {
                                                    QuietGlassMenuRow(label = "Play Next", onClick = { cMenu = false; onPlayNext(cTrack) })
                                                    QuietGlassMenuRow(label = "Add to Queue", onClick = { cMenu = false; onAddToQueue(cTrack) })
                                                    QuietGlassMenuRow(label = "Add to Playlist...", onClick = { cMenu = false; cloudPlaylistPickerTracks = listOf(cTrack) })
                                                    QuietGlassMenuRow(
                                                        label = if (isDl) "Remove Offline Copy" else if (isDling) "Downloading..." else "Download for Offline",
                                                        icon = Icons.Default.Download,
                                                        onClick = {
                                                            if (!isDling) {
                                                                cMenu = false
                                                                if (isDl) onRemoveCloudDownload(cTrack) else onDownloadCloudTrack(cTrack)
                                                            }
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (matchedTracks.size > 6) {
                        MinimalDotScrollbar(
                            listState = trackListState,
                            itemCount = matchedTracks.size,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .padding(top = 8.dp, bottom = 148.dp, end = 4.dp)
                        )
                    }
                    }
                }
            }
            }
        }
    }

    playlistPickerTrackIds?.let { ids ->
        FrostedAlertDialog(
            onDismissRequest = { playlistPickerTrackIds = null },
            title = { Text("Add to Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    playlists.forEach { pl ->
                        Surface(
                            onClick = {
                                ids.forEach { tid -> onAddTrackToPlaylist(pl.id, tid) }
                                playlistPickerTrackIds = null
                                selectMode = false
                                selectedIds = emptySet()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = pl.name,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { playlistPickerTrackIds = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Close") }
            }
        )
    }

    cloudPlaylistPickerTracks?.let { pending ->
        FrostedGlassDialog(onDismissRequest = { cloudPlaylistPickerTracks = null }) {
            Text(
                text = if (pending.size == 1) "Add Cloud Track to Playlist" else "Add ${pending.size} Cloud Tracks",
                style = MaterialTheme.typography.titleLarge
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Also download for offline", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text("Keep off to stream from cloud", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                ToggleSquashSwitch(checked = cloudDownloadWithPlaylist, onCheckedChange = { cloudDownloadWithPlaylist = it })
            }
            if (playlists.isEmpty()) {
                Text("No playlists yet. Create one in Playlists first.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    playlists.forEach { pl ->
                        Surface(
                            onClick = {
                                val doDl = cloudDownloadWithPlaylist
                                pending.forEach { tr -> onAddCloudTrackToPlaylist(pl.id, tr, doDl) }
                                cloudPlaylistPickerTracks = null
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(pl.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(14.dp))
                        }
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { cloudPlaylistPickerTracks = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        }
    }
}

private fun normalizeForSearch(raw: String): String {
    if (raw.isBlank()) return ""
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
    return decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "").lowercase().trim()
}

private fun scoreTrackMatch(track: TrackEntity, tokens: List<String>): Int {
    val title = normalizeForSearch(track.title)
    val artist = normalizeForSearch(track.artist)
    val album = normalizeForSearch(track.album)
    val albumArtist = normalizeForSearch(track.albumArtist)
    val folder = normalizeForSearch(track.folderPath)
    val genre = normalizeForSearch(track.genre)
    val composer = normalizeForSearch(track.composer)

    var totalScore = 0
    for (tok in tokens) {
        val tokenScore = when {
            title.startsWith(tok) -> 100
            title.contains(" $tok") -> 80
            title.contains(tok) -> 60
            artist.startsWith(tok) -> 55
            artist.contains(tok) -> 40
            album.startsWith(tok) -> 35
            album.contains(tok) -> 25
            albumArtist.contains(tok) -> 20
            folder.contains(tok) -> 15
            genre.contains(tok) || composer.contains(tok) -> 10
            else -> 0
        }
        if (tokenScore == 0) return 0
        totalScore += tokenScore
    }
    return totalScore
}

private fun sortTrackList(tracks: List<TrackEntity>, sort: LibrarySort, ascending: Boolean): List<TrackEntity> {
    val sorted = when (sort) {
        LibrarySort.TITLE -> tracks.sortedBy { it.title.lowercase() }
        LibrarySort.ARTIST -> tracks.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
        LibrarySort.ALBUM -> tracks.sortedWith(compareBy({ it.album.lowercase() }, { it.trackNumber }, { it.title.lowercase() }))
        LibrarySort.RECENTLY_ADDED -> tracks.sortedByDescending { it.dateAdded }
        LibrarySort.MOST_PLAYED -> tracks.sortedWith(compareByDescending<TrackEntity> { it.playCount }.thenByDescending { it.lastPlayedAt })
        LibrarySort.RECENTLY_PLAYED -> tracks.sortedByDescending { it.lastPlayedAt }
        LibrarySort.DURATION -> tracks.sortedBy { it.durationMs }
    }
    return if (ascending) sorted else sorted.reversed()
}
