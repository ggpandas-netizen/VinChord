package com.vinchord.player.ui.library

import com.vinchord.player.ui.components.DistortionWaveTransitionHost
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import com.vinchord.player.ui.theme.vinylBouncyTouch
import androidx.compose.ui.graphics.luminance
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.library.ArtistEnrichmentRepository
import androidx.compose.ui.graphics.Brush
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState

import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import com.vinchord.player.ui.theme.VinylSleeveShape
import com.vinchord.player.ui.theme.floatingAlbumShadow

import androidx.activity.compose.BackHandler
import com.vinchord.player.ui.components.PushPopPageHost
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.border
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.geometry.Offset
import com.vinchord.player.ui.theme.vinylSelectionRipple
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.core.view.WindowCompat
import androidx.compose.ui.platform.LocalView
import androidx.compose.foundation.layout.statusBarsPadding
import android.content.ContextWrapper
import android.app.Activity
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material.icons.filled.ViewList
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.draw.clip
import android.os.Build
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material.icons.filled.Apps
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.gestures.awaitEachGesture
import com.vinchord.player.ui.components.AddToPlaylistDialog
import com.vinchord.player.ui.components.TrackDeleteConfirmDialog
import com.vinchord.player.ui.components.TrackHoldMenuDialog
import com.vinchord.player.ui.components.QuietGlassSurface
import com.vinchord.player.ui.components.RevampSectionTopChrome
import com.vinchord.player.ui.components.RevampGlassBackdropHost
import com.vinchord.player.ui.components.RevampSourceOption
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.material.icons.filled.Cloud
import com.vinchord.player.ui.components.VinylPageHeaderSpec
import com.vinchord.player.ui.components.VinylTopBarCircleButton
import com.vinchord.player.ui.components.VinylUnifiedPageHeader
import com.vinchord.player.ui.components.QuietGlassMenuRow
import com.vinchord.player.ui.components.QuietGlassDropdownPanel
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Rect
import androidx.compose.material.icons.filled.KeyboardArrowDown
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.data.local.AlbumSummary
import com.vinchord.player.data.local.ArtistArtworkRecordEntity
import com.vinchord.player.data.local.ArtistProfileEntity
import com.vinchord.player.data.local.ArtistSummary
import com.vinchord.player.library.ArtistMetadataParser
import com.vinchord.player.library.GenreMetadataParser
import com.vinchord.player.data.local.LibrarySort
import com.vinchord.player.data.local.LibraryViewMode
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.MinimalDotScrollbar
import com.vinchord.player.ui.player.AudioInfoDialog
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberAppleFling
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import com.vinchord.player.data.repository.LibraryPagingProvider
import kotlinx.coroutines.flow.flowOf
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.VinylHaptic
import com.vinchord.player.ui.theme.playVinyl
import com.vinchord.player.ui.theme.vinylViewWaveIn
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.formatDurationMs
import coil3.compose.AsyncImage
import com.vinchord.player.ui.player.LocalSongBridgeController
import com.vinchord.player.ui.components.LocalSleeveSpotlightController
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.snapshotFlow
import com.vinchord.player.ui.components.UnifiedAlbumDetailScreen
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.prefetchVinylArt
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.components.adaptiveGridArtBucket
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import com.vinchord.player.ui.theme.LocalVinylRailStartInset

enum class LibrarySection(val label: String) {
    ALL_SONGS("All Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    GENRES("Genres"),
    FOLDERS("Folders"),
    RECENTLY_ADDED("Recent"),
    RECENTLY_PLAYED("Played"),
    FAVOURITES("Favourites"),
    CLOUD("Cloud")
}

private fun formatQualityLine(track: TrackEntity?): String {
    if (track == null) return "Local Audio"
    return buildList {
        val fmt = track.container.ifBlank { track.codec }.uppercase()
        if (fmt.isNotBlank()) add(fmt)
        if (track.sampleRateHz > 0) {
            val khz = if (track.sampleRateHz % 1000 == 0) "${track.sampleRateHz / 1000} kHz" else "%.1f kHz".format(track.sampleRateHz / 1000f)
            add(khz)
        }
        if (track.bitrateKbps > 0) add("${track.bitrateKbps} kbps")
    }.joinToString(" · ").ifBlank { "Local Audio" }
}

private fun firstIndexChar(text: String): String {
    val ch = text.trim().firstOrNull()?.uppercaseChar() ?: '#'
    return if (ch.isLetter()) ch.toString() else "#"
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalSharedTransitionApi::class)
@Composable
fun LibraryScreen(
    allTracks: List<TrackEntity>,
    isOverlayCovering: Boolean = false,
    albums: List<AlbumSummary>,
    artists: List<ArtistSummary>,
    artistProfiles: Map<String, ArtistProfileEntity> = emptyMap(),
    artistArtworks: Map<String, ArtistArtworkRecordEntity> = emptyMap(),
    onEnsureArtistEnriched: (String, List<String>, List<String>, Boolean) -> Unit = { _, _, _, _ -> },
    pendingNavigation: Triple<Long, String, String>? = null,
    onConsumePendingNavigation: () -> Unit = {},
    recentlyAdded: List<TrackEntity>,
    recentlyPlayed: List<TrackEntity>,
    favourites: List<TrackEntity>,
    playlists: List<PlaylistEntity>,
    currentTrackId: Long?,
    isPlaying: Boolean = false,
    currentSort: LibrarySort,
    currentSortAscending: Boolean,
    viewMode: LibraryViewMode,
    reducedMotion: Boolean,
    isScanning: Boolean,
    hasStoragePermission: Boolean,
    hasSelectedFolders: Boolean = false,
    safFolderUris: List<String> = emptyList(),
    skipShortTracks: Boolean = false,
    onToggleSkipShortTracks: (Boolean) -> Unit = {},
    libraryGridHideText: Boolean = false,
    onToggleLibraryGridHideText: (Boolean) -> Unit = {},
    onAddSafFolder: (String) -> Unit = {},
    onRemoveSafFolder: (String) -> Unit = {},
    profileName: String,
    profileAvatarUri: String,
    initialSection: LibrarySection = LibrarySection.ALL_SONGS,
    cloudServers: List<com.vinchord.player.cloud.CloudServerConfig> = emptyList(),
    cloudCellularQuality: com.vinchord.player.cloud.CloudCellularQuality = com.vinchord.player.cloud.CloudCellularQuality.LOSSLESS,
    cloudMusicManager: com.vinchord.player.cloud.CloudMusicManager? = null,
    downloadedCloudIds: Set<Long> = emptySet(),
    downloadingCloudIds: Set<Long> = emptySet(),
    onAddCloudTrackToPlaylist: (Long, TrackEntity, Boolean) -> Unit = { _, _, _ -> },
    onDownloadCloudTrack: (TrackEntity) -> Unit = {},
    onRemoveCloudDownload: (TrackEntity) -> Unit = {},
    onSaveCloudServers: (List<com.vinchord.player.cloud.CloudServerConfig>) -> Unit = {},
    onOpenCloudSettings: () -> Unit = {},
    onOpenProfile: () -> Unit,
    onRequestPermission: () -> Unit,
    onScanLibrary: () -> Unit,
    onSortChanged: (LibrarySort) -> Unit,
    onSortAscendingChanged: (Boolean) -> Unit,
    onViewModeChanged: (LibraryViewMode) -> Unit,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onPlayNext: (TrackEntity) -> Unit,
    onAddToQueue: (TrackEntity) -> Unit,
    onAddToPlaylist: (Long, Long) -> Unit,
    onCreatePlaylistAndAdd: (String, List<TrackEntity>) -> Unit = { _, _ -> },
    onToggleFavourite: (TrackEntity) -> Unit,
    onEditArtwork: (TrackEntity) -> Unit,
    onEditMetadata: (TrackEntity) -> Unit,
    onOpenLyricsForTrack: (TrackEntity) -> Unit,
    onSpotlightProgressChanged: (Float) -> Unit = {},
    onMultiSelectActiveChanged: (Boolean) -> Unit = {},
    onScrollAutoHideChanged: (Boolean) -> Unit = {},
    onDeleteFromLibrary: (List<TrackEntity>) -> Unit = {},
    onDeletePermanently: (List<TrackEntity>) -> Unit = {},
    playlistsContent: (@Composable (onBack: () -> Unit) -> Unit)? = null,
    onNavigateHome: () -> Unit = {},
    libraryPagingProvider: LibraryPagingProvider? = null
) {
    var selectedSectionName by rememberSaveable(initialSection) { mutableStateOf(initialSection.name) }
    val selectedSection = runCatching { LibrarySection.valueOf(selectedSectionName) }.getOrDefault(initialSection)
    var activeFilterTitle by remember(initialSection) { mutableStateOf<String?>(null) }
    var activeArtistFilter by remember(initialSection) { mutableStateOf<String?>(null) }
    var artistShowAllSongs by remember(activeArtistFilter) { mutableStateOf(false) }
    var filteredSubset by remember(initialSection) { mutableStateOf<List<TrackEntity>?>(null) }
    var openedAlbumDetail by remember(initialSection) { mutableStateOf<AlbumSummary?>(null) }
    var addToPlaylistTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    var audioInfoTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var holdMenuTitle by remember { mutableStateOf<String?>(null) }
    var holdMenuTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    val hubContext = LocalContext.current
    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                hubContext.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            onAddSafFolder(treeUri.toString())
        }
    }
    var rootCategory by remember(initialSection) {
        mutableStateOf<LibraryRootCategory?>(
            when (initialSection) {
                LibrarySection.CLOUD -> LibraryRootCategory.CLOUD
                else -> LibraryRootSessionCache.activeCategory ?: LibraryRootCategory.LOCAL_STORAGE
            }
        )
    }
    LaunchedEffect(rootCategory) { LibraryRootSessionCache.activeCategory = rootCategory }
    var localFolderLabel by remember { mutableStateOf(loadCustomFolderLabel(hubContext, "local_storage", "Local Storage")) }
    var cloudStorageLabel by remember { mutableStateOf(loadCustomFolderLabel(hubContext, "cloud_storage", "Cloud")) }
    var editStorageKey by remember { mutableStateOf<Pair<String, String>?>(null) }
    var rescanSpinTrigger by remember { mutableIntStateOf(0) }
    var multiSelectActive by remember { mutableStateOf(false) }
    var selectedTrackIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var selectionRippleEpoch by remember { mutableIntStateOf(0) }
    var selectionOriginCenter by remember { mutableStateOf<Offset?>(null) }
    fun enterSelectionMode(trackId: Long, origin: Offset?) {
        if (!multiSelectActive) {
            selectionOriginCenter = origin
            selectionRippleEpoch++
            multiSelectActive = true
        }
        selectedTrackIds = selectedTrackIds + trackId
    }
    fun toggleTrackBatchSelection(tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        val ids = tracks.mapTo(HashSet()) { it.id }
        if (!multiSelectActive) {
            selectionOriginCenter = null
            selectionRippleEpoch++
            multiSelectActive = true
            selectedTrackIds = selectedTrackIds + ids
        } else if (selectedTrackIds.containsAll(ids)) {
            val next = selectedTrackIds - ids
            selectedTrackIds = next
            if (next.isEmpty()) multiSelectActive = false
        } else {
            selectedTrackIds = selectedTrackIds + ids
        }
    }
    LaunchedEffect(multiSelectActive) { onMultiSelectActiveChanged(multiSelectActive) }
    DisposableEffect(Unit) {
        onDispose { onMultiSelectActiveChanged(false) }
    }
    var deleteConfirmTitle by remember { mutableStateOf<String?>(null) }
    var deleteConfirmTracks by remember { mutableStateOf<List<TrackEntity>?>(null) }
    var cloudRefreshNonce by remember { mutableStateOf(0) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var hiddenFolders by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showFolderFilterSheet by remember { mutableStateOf(false) }


    BackHandler(enabled = !isOverlayCovering && searchExpanded) {
        searchExpanded = false
        searchQuery = ""
    }

    BackHandler(enabled = !isOverlayCovering && openedAlbumDetail != null) {
        openedAlbumDetail = null
    }
    BackHandler(enabled = !isOverlayCovering && openedAlbumDetail == null && filteredSubset != null) {
        filteredSubset = null
        activeFilterTitle = null
        activeArtistFilter = null
    }
    BackHandler(enabled = !isOverlayCovering && multiSelectActive) {
        multiSelectActive = false
        selectedTrackIds = emptySet()
    }

    val songsListState = rememberLazyListState()
    val albumsListState = rememberLazyListState()
    val artistsListState = rememberLazyListState()
    val genresListState = rememberLazyListState()
    val foldersListState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    var listScrubVelocity by remember { mutableFloatStateOf(0f) }

    val displayedTracks = remember(selectedSection, allTracks, recentlyAdded, recentlyPlayed, favourites, filteredSubset, currentSort, currentSortAscending, hiddenFolders) {
        val base = when {
            filteredSubset != null -> filteredSubset.orEmpty()
            selectedSection == LibrarySection.RECENTLY_ADDED -> recentlyAdded
            selectedSection == LibrarySection.RECENTLY_PLAYED -> recentlyPlayed
            selectedSection == LibrarySection.FAVOURITES -> favourites
            else -> allTracks
        }
        val folderFiltered = if (hiddenFolders.isEmpty()) base else base.filter {
            it.folderPath.ifBlank { "Music" } !in hiddenFolders
        }
        val sorted = when (currentSort) {
            LibrarySort.TITLE -> folderFiltered.sortedBy { it.title.lowercase() }
            LibrarySort.ARTIST -> folderFiltered.sortedWith(compareBy({ it.artist.lowercase() }, { it.title.lowercase() }))
            LibrarySort.ALBUM -> folderFiltered.sortedWith(compareBy({ it.album.lowercase() }, { it.trackNumber }, { it.title.lowercase() }))
            LibrarySort.RECENTLY_ADDED -> folderFiltered.sortedByDescending { it.dateAdded }
            LibrarySort.MOST_PLAYED -> folderFiltered.sortedWith(compareByDescending<TrackEntity> { it.playCount }.thenByDescending { it.lastPlayedAt })
            LibrarySort.RECENTLY_PLAYED -> folderFiltered.sortedByDescending { it.lastPlayedAt }
            LibrarySort.DURATION -> folderFiltered.sortedBy { it.durationMs }
        }
        if (currentSortAscending) sorted else sorted.reversed()
    }

    val usePagedAllSongs = libraryPagingProvider != null &&
        filteredSubset == null &&
        selectedSection == LibrarySection.ALL_SONGS &&
        hiddenFolders.isEmpty()
    val pagedAllSongsFlow = remember(libraryPagingProvider, currentSort, currentSortAscending, usePagedAllSongs) {
        if (usePagedAllSongs && libraryPagingProvider != null) {
            libraryPagingProvider.pagedTracks(currentSort, currentSortAscending)
        } else {
            flowOf(PagingData.empty())
        }
    }
    val pagedTracks = pagedAllSongsFlow.collectAsLazyPagingItems()
    val usePagedList = usePagedAllSongs && pagedTracks.itemCount > 0

    LaunchedEffect(currentSort, currentSortAscending, selectedSection, activeFilterTitle) {
        if (displayedTracks.isNotEmpty()) {
            songsListState.scrollToItem(0)
        }
    }

    val canonicalArtists = remember(allTracks) {
        ArtistMetadataParser.buildCanonicalArtists(allTracks)
    }


    val canonicalGenres = remember(allTracks) {
        GenreMetadataParser.buildCanonicalGenres(allTracks)
    }

    val genresCrateItems = remember(canonicalGenres) {
        canonicalGenres.map { bucket ->
            val sample = bucket.tracks.firstOrNull()
            val yearStr = bucket.tracks.firstOrNull { it.year > 0 }?.year?.toString() ?: "—"
            CrateRecordItem(
                id = "gen_${bucket.name}",
                title = bucket.name,
                subtitle = "${bucket.artistCount} ${if (bucket.artistCount == 1) "artist" else "artists"} · ${bucket.tracks.size} tracks",
                artworkUri = bucket.collageArtUris.firstOrNull().orEmpty(),
                secondaryArtUris = bucket.collageArtUris.drop(1).take(2),
                isFolderStyle = true,
                year = yearStr,
                albumOrCollection = "${bucket.tracks.size} ${if (bucket.tracks.size == 1) "Track" else "Tracks"}",
                audioQuality = formatQualityLine(sample),
                durationLabel = formatDurationMs(bucket.totalDurationMs),
                badgeText = "GENRE",
                primaryActionLabel = "Play Genre",
                secondaryActionLabel = "Open Tracks",
                indexLetter = firstIndexChar(bucket.name)
            )
        }
    }

    val folders = remember(allTracks) {
        allTracks.groupBy { it.folderPath.ifBlank { "Music" } }
            .entries
            .sortedBy { it.key.lowercase() }
    }

    val albumCrateItems = remember(albums, allTracks) {
        albums.map { alb ->
            val tracksInAlbum = allTracks.filter { it.album == alb.album }
            val sample = tracksInAlbum.firstOrNull()
            val totalDur = tracksInAlbum.sumOf { it.durationMs }
            val yearStr = tracksInAlbum.firstOrNull { it.year > 0 }?.year?.toString() ?: "—"
            CrateRecordItem(
                id = "alb_${alb.album}",
                title = alb.album,
                subtitle = alb.artist,
                artworkUri = alb.sampleArtworkUri,
                year = yearStr,
                albumOrCollection = "${alb.trackCount} ${if (alb.trackCount == 1) "track" else "tracks"}",
                audioQuality = formatQualityLine(sample),
                durationLabel = formatDurationMs(totalDur),
                badgeText = "${alb.trackCount} TRK",
                primaryActionLabel = "Play Album",
                secondaryActionLabel = "Open Tracks",
                indexLetter = firstIndexChar(alb.album)
            )
        }
    }

    LaunchedEffect(pendingNavigation?.first, allTracks.size, albums.size, canonicalArtists.size) {
        val nav = pendingNavigation ?: return@LaunchedEffect
        val (_, kind, target) = nav
        if (target.isBlank()) {
            onConsumePendingNavigation()
            return@LaunchedEffect
        }
        if (allTracks.isEmpty()) return@LaunchedEffect
        searchExpanded = false
        searchQuery = ""
        rootCategory = LibraryRootCategory.LOCAL_STORAGE
        artistShowAllSongs = false
        if (kind == "ALBUM") {
            val existingAlbum = albums.firstOrNull { it.album.equals(target, ignoreCase = true) }
            val matched = allTracks.filter { it.album.equals(target, ignoreCase = true) }
            val resolvedAlbum = existingAlbum ?: matched.firstOrNull()?.let { first ->
                AlbumSummary(
                    album = first.album,
                    artist = first.artist,
                    trackCount = matched.size,
                    sampleArtworkUri = first.displaySleeveUri
                )
            }
            if (resolvedAlbum != null) {
                selectedSectionName = LibrarySection.ALBUMS.name
                filteredSubset = null
                activeFilterTitle = null
                activeArtistFilter = null
                openedAlbumDetail = resolvedAlbum
            }
        } else if (kind == "ARTIST") {
            val primaryRaw = ArtistMetadataParser.parseArtists(target).firstOrNull()?.ifBlank { target } ?: target
            val primaryKey = ArtistMetadataParser.normalizeKey(primaryRaw)
            val fullKey = ArtistMetadataParser.normalizeKey(target)
            val bucket = canonicalArtists.firstOrNull { it.normalizedKey == primaryKey }
                ?: canonicalArtists.firstOrNull { it.normalizedKey == fullKey }
                ?: canonicalArtists.firstOrNull { it.name.equals(primaryRaw, ignoreCase = true) }
            if (bucket != null) {
                openedAlbumDetail = null
                selectedSectionName = LibrarySection.ARTISTS.name
                filteredSubset = bucket.primaryTracks + bucket.collaborationTracks
                activeFilterTitle = bucket.name
                activeArtistFilter = bucket.name
            }
        }
        onConsumePendingNavigation()
    }

    val artistCrateItems = remember(canonicalArtists, artistArtworks) {
        canonicalArtists.map { bucket ->
            val sample = bucket.tracks.firstOrNull()
            val yearRange = bucket.tracks.mapNotNull { it.year.takeIf { y -> y > 0 } }
                .let { ys -> if (ys.isEmpty()) "—" else if (ys.min() == ys.max()) "${ys.min()}" else "${ys.min()}–${ys.max()}" }
            val enrichedArt = ArtistEnrichmentRepository.resolvePortraitUri(artistArtworks[bucket.normalizedKey])
            CrateRecordItem(
                id = "art_${bucket.name}",
                title = bucket.name,
                subtitle = "${bucket.albumCount} ${if (bucket.albumCount == 1) "album" else "albums"} · ${bucket.tracks.size} tracks",
                artworkUri = enrichedArt,
                year = yearRange,
                albumOrCollection = "${bucket.albumCount} ${if (bucket.albumCount == 1) "Album" else "Albums"}",
                audioQuality = formatQualityLine(sample),
                durationLabel = formatDurationMs(bucket.totalDurationMs),
                badgeText = "ARTIST",
                primaryActionLabel = "Play Artist",
                secondaryActionLabel = "Open Tracks",
                indexLetter = firstIndexChar(bucket.name)
            )
        }
    }

    val folderCrateItems = remember(folders) {
        folders.map { (folderName, tracksInFolder) ->
            val arts = tracksInFolder.map { it.displaySleeveUri }.filter { it.isNotBlank() }.distinct()
            val sample = tracksInFolder.firstOrNull()
            val totalDur = tracksInFolder.sumOf { it.durationMs }
            val yearStr = tracksInFolder.firstOrNull { it.year > 0 }?.year?.toString() ?: "—"
            CrateRecordItem(
                id = "fld_$folderName",
                title = folderName.substringAfterLast('/').ifBlank { folderName },
                subtitle = "${tracksInFolder.size} ${if (tracksInFolder.size == 1) "song" else "songs"} · Local Folder",
                artworkUri = arts.firstOrNull().orEmpty(),
                secondaryArtUris = arts.drop(1).take(2),
                isFolderStyle = true,
                year = yearStr,
                albumOrCollection = folderName,
                audioQuality = formatQualityLine(sample),
                durationLabel = formatDurationMs(totalDur),
                badgeText = "${tracksInFolder.size} FILES",
                primaryActionLabel = "Play Folder",
                secondaryActionLabel = "Open Tracks",
                indexLetter = firstIndexChar(folderName.substringAfterLast('/').ifBlank { folderName })
            )
        }
    }

    val songCrateItems = remember(displayedTracks) {
        displayedTracks.map { track ->
            CrateRecordItem(
                id = "trk_${track.id}",
                title = track.title,
                subtitle = track.artist,
                artworkUri = track.displaySleeveUri,
                year = if (track.year > 0) track.year.toString() else "—",
                albumOrCollection = track.album.ifBlank { "Single" },
                audioQuality = formatQualityLine(track),
                durationLabel = formatDurationMs(track.durationMs),
                badgeText = track.container.ifBlank { track.codec }.uppercase(),
                primaryActionLabel = "Play Song",
                secondaryActionLabel = null,
                indexLetter = firstIndexChar(track.title)
            )
        }
    }


    val pinchScope = rememberCoroutineScope()
    val latestOnViewModeChanged by rememberUpdatedState(onViewModeChanged)
    val latestHapticsEnabled by rememberUpdatedState(hapticsEnabled)


    // Same-frame focal-point scroll anchoring: finds the item under the user's fingers and calls
    // non-suspending requestScrollToItem() before the next measure pass (zero 1-frame jump).
    fun anchorScrollForModeSwitch(fromMode: LibraryViewMode, toMode: LibraryViewMode, focal: Offset) {
        var anchorIdx = 0
        var anchorEstHeightPx = 180f
        if (fromMode == LibraryViewMode.LIST) {
            val visible = songsListState.layoutInfo.visibleItemsInfo
            val hit = if (focal.isSpecified) {
                visible.firstOrNull { item ->
                    val top = item.offset.toFloat()
                    focal.y >= top && focal.y <= top + item.size.toFloat()
                }
            } else null
            val chosen = hit ?: visible.firstOrNull()
            if (chosen != null) {
                anchorIdx = chosen.index
                anchorEstHeightPx = chosen.size.toFloat().coerceAtLeast(64f)
            } else {
                anchorIdx = songsListState.firstVisibleItemIndex
            }
        } else if (PinchGridState.isGridFamily(fromMode)) {
            val visible = gridState.layoutInfo.visibleItemsInfo
            val hit = if (focal.isSpecified) {
                visible.firstOrNull { item ->
                    val x = item.offset.x.toFloat()
                    val y = item.offset.y.toFloat()
                    focal.x >= x && focal.x <= x + item.size.width &&
                        focal.y >= y && focal.y <= y + item.size.height
                }
            } else null
            val chosen = hit ?: visible.firstOrNull()
            if (chosen != null) {
                anchorIdx = chosen.index
                val fromCols = PinchGridState.colsFor(fromMode)
                val toCols = PinchGridState.colsFor(toMode).coerceAtLeast(1f)
                anchorEstHeightPx = (chosen.size.height * (fromCols / toCols)).coerceIn(80f, 700f)
            } else {
                anchorIdx = gridState.firstVisibleItemIndex
            }
        } else {
            return
        }

        val safeIdx = anchorIdx.coerceAtLeast(0)
        val scrollOffset = if (focal.isSpecified) {
            -(focal.y - anchorEstHeightPx * 0.5f).toInt().coerceAtLeast(0)
        } else {
            0
        }
        when {
            toMode == LibraryViewMode.LIST -> runCatching {
                songsListState.requestScrollToItem(safeIdx, scrollOffset)
            }
            PinchGridState.isGridFamily(toMode) -> runCatching {
                gridState.requestScrollToItem(safeIdx, scrollOffset)
            }
        }
    }

    val pinch = remember {
        PinchGridState(
            initialMode = viewMode,
            scope = pinchScope,
            onAnchor = { from, to, focal -> anchorScrollForModeSwitch(from, to, focal) },
            onStep = {
                haptic.playVinyl(VinylHaptic.Step, enabled = latestHapticsEnabled)
            },
            onCommit = { committed -> latestOnViewModeChanged(committed) }
        )
    }
    LaunchedEffect(viewMode) {
        pinch.syncFromExternal(viewMode)
    }
    val activeViewMode = pinch.mode

    val libPrefetchCtx = LocalContext.current
    LaunchedEffect(songsListState, displayedTracks, activeViewMode) {
        if (activeViewMode == LibraryViewMode.LIST && displayedTracks.isNotEmpty()) {
            snapshotFlow {
                val info = songsListState.layoutInfo.visibleItemsInfo
                (info.firstOrNull()?.index ?: 0) to (info.lastOrNull()?.index ?: 0)
            }.collect { (firstIdx, lastIdx) ->
                val start = (firstIdx - 8).coerceAtLeast(0)
                val end = (lastIdx + 12).coerceAtMost(displayedTracks.size)
                if (start < end) {
                    prefetchVinylArt(
                        libPrefetchCtx,
                        displayedTracks.subList(start, end).map { it.displaySleeveUri },
                        VinylArtBucket.THUMB_160,
                        scopeKey = "library_list"
                    )
                }
            }
        }
    }
    LaunchedEffect(gridState, displayedTracks, activeViewMode) {
        if ((activeViewMode == LibraryViewMode.GRID || activeViewMode == LibraryViewMode.GRID_3 || activeViewMode == LibraryViewMode.GRID_4) && displayedTracks.isNotEmpty()) {
            snapshotFlow {
                val info = gridState.layoutInfo.visibleItemsInfo
                (info.firstOrNull()?.index ?: 0) to (info.lastOrNull()?.index ?: 0)
            }.collect { (firstIdx, lastIdx) ->
                val start = (firstIdx - 10).coerceAtLeast(0)
                val end = (lastIdx + 14).coerceAtMost(displayedTracks.size)
                if (start < end) {
                    val gridPrefetchCols = when (activeViewMode) {
                        LibraryViewMode.GRID_4 -> 4
                        LibraryViewMode.GRID_3 -> 3
                        else -> 2
                    }
                    prefetchVinylArt(
                        libPrefetchCtx,
                        displayedTracks.subList(start, end).map { it.displaySleeveUri },
                        adaptiveGridArtBucket(gridPrefetchCols),
                        scopeKey = "library_grid"
                    )
                }
            }
        }
    }

    val isCollectionSection = filteredSubset == null && (
        selectedSection == LibrarySection.ALBUMS ||
        selectedSection == LibrarySection.ARTISTS ||
        selectedSection == LibrarySection.GENRES ||
        selectedSection == LibrarySection.FOLDERS ||
        selectedSection == LibrarySection.CLOUD
    )
    val currentCollectionNonEmpty = when {
        filteredSubset != null -> displayedTracks.isNotEmpty()
        selectedSection == LibrarySection.ALBUMS -> albumCrateItems.isNotEmpty()
        selectedSection == LibrarySection.ARTISTS -> canonicalArtists.isNotEmpty()
        selectedSection == LibrarySection.GENRES -> canonicalGenres.isNotEmpty()
        selectedSection == LibrarySection.FOLDERS -> folderCrateItems.isNotEmpty()
        selectedSection == LibrarySection.CLOUD -> cloudServers.isNotEmpty()
        else -> displayedTracks.isNotEmpty()
    }
    val isScrollableTrackView = !isCollectionSection && displayedTracks.isNotEmpty() && activeViewMode != LibraryViewMode.CARDS
    val headerInsideScrollableList = false

    var showCategoryDropdown by remember { mutableStateOf(false) }
    var categoryAnchorBounds by remember { mutableStateOf<Rect?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var sourcePillAnchorCenter by remember { mutableStateOf<Offset?>(null) }
    var overflowAnchorBounds by remember { mutableStateOf<Rect?>(null) }

    val libraryHeaderBlock: @Composable (LibraryRootCategory?, Boolean) -> Unit = { activeRootCategory, useSeamlessHeroBackdrop ->
        val headerAdaptive = LocalVinylAdaptiveLayout.current
        val headerTitle = activeFilterTitle ?: when (activeRootCategory) {
            LibraryRootCategory.LOCAL_STORAGE -> localFolderLabel
            LibraryRootCategory.CLOUD -> cloudStorageLabel
            LibraryRootCategory.PLAYLISTS -> "Playlists"
            null -> when (initialSection) {
                LibrarySection.ALBUMS -> "Albums"
                LibrarySection.FOLDERS -> "Folders"
                LibrarySection.ARTISTS -> "Artists"
                LibrarySection.GENRES -> "Genres"
                else -> "Library"
            }
        }
        val isFullBleedArtistHero = activeRootCategory == LibraryRootCategory.LOCAL_STORAGE &&
            !headerAdaptive.isShortLandscape &&
            activeArtistFilter != null
        Column(modifier = Modifier.fillMaxWidth().padding(top = if (isFullBleedArtistHero) 0.dp else if (headerAdaptive.isShortLandscape) 6.dp else 12.dp)) {
            if (headerAdaptive.isShortLandscape) {
                // Single-row compact Phone Landscape toolbar (+48dp vertical space for grids & lists)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = headerTitle,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                text = "${if (filteredSubset != null) displayedTracks.size else allTracks.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        QuietGlassSurface(
                            shape = RoundedCornerShape(999.dp),
                            shadowElevation = 3.dp,
                            blurEnabled = false,
                            modifier = Modifier
                                .onGloballyPositioned { coords -> categoryAnchorBounds = coords.boundsInRoot() }
                                .clip(RoundedCornerShape(999.dp))
                                .clickable { showCategoryDropdown = true }
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 8.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = selectedSection.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Choose library category",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (filteredSubset != null) {
                            TextButton(onClick = {
                                filteredSubset = null
                                activeFilterTitle = null
                                activeArtistFilter = null
                            }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Back") }
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        IconButton(
                            onClick = {
                                rescanSpinTrigger++
                                if (selectedSection == LibrarySection.CLOUD) cloudRefreshNonce++ else onScanLibrary()
                            },
                            enabled = !isScanning,
                            modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            SpinningRescanIcon(
                                isScanning = isScanning,
                                tint = MaterialTheme.colorScheme.onBackground,
                                size = 20.dp,
                                spinTrigger = rescanSpinTrigger
                            )
                        }
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier
                                .size(34.dp)
                                .onGloballyPositioned { coords -> overflowAnchorBounds = coords.boundsInRoot() }.vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = "Library options",
                                tint = MaterialTheme.colorScheme.onBackground,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            } else {
                BackHandler(enabled = !isOverlayCovering && searchExpanded) {
                    searchExpanded = false
                    searchQuery = ""
                }
                if (activeRootCategory == null) {
                    // Library Root Hub header (identical alignment to Home & Settings)
                    VinylUnifiedPageHeader(
                        title = headerTitle,
                        profileName = profileName,
                        profileAvatarUri = profileAvatarUri,
                        onOpenProfile = onOpenProfile,
                        showSearch = true,
                        searchExpanded = searchExpanded,
                        searchQuery = searchQuery,
                        searchPlaceholder = "Search songs, artists, folders...",
                        onExpandSearch = { searchExpanded = true },
                        onCollapseSearch = {
                            searchExpanded = false
                            searchQuery = ""
                        },
                        onQueryChange = { searchQuery = it },
                        showAddButton = true,
                        onAddAction = {
                            if (allTracks.isNotEmpty()) {
                                addToPlaylistTracks = listOf(allTracks.first())
                            } else {
                                onScanLibrary()
                            }
                        },
                        modifier = Modifier.padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)
                    )
                    Text(
                        text = "${allTracks.size} records on device",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = VinylPageHeaderSpec.HorizontalPadding)
                    )
                } else if (activeRootCategory == LibraryRootCategory.PLAYLISTS) {
                    // PlaylistsScreen owns its unified VinylSubPageTopBar ([<] ... [✨] [+])
                } else if (activeRootCategory == LibraryRootCategory.CLOUD) {
                    // CloudLibraryView owns its unified VinylSubPageTopBar + dynamic breadcrumb title (Phase B)
                } else {
                    val localTitleDisplay = activeFilterTitle ?: "Local Storage"
                    val activeBucket = remember(activeArtistFilter, canonicalArtists) {
                        activeArtistFilter?.let { name ->
                            val key = ArtistMetadataParser.normalizeKey(name)
                            canonicalArtists.firstOrNull { it.normalizedKey == key }
                        }
                    }
                    val activeArtistProfile = activeBucket?.let { artistProfiles[it.normalizedKey] }
                    val activeArtistArtwork = activeBucket?.let { artistArtworks[it.normalizedKey] }
                    var showArtistBioDialog by remember(activeBucket?.normalizedKey) { mutableStateOf(false) }

                    LaunchedEffect(activeBucket?.normalizedKey) {
                        val b = activeBucket ?: return@LaunchedEffect
                        val trackTitles = b.tracks.map { it.title }.distinct().take(40)
                        val albumTitles = b.tracks.map { it.album }.filter { it.isNotBlank() }.distinct().take(20)
                        onEnsureArtistEnriched(b.name, trackTitles, albumTitles, false)
                    }

                    val countLabel = if (filteredSubset != null) {
                        val base = "${displayedTracks.size} ${if (displayedTracks.size == 1) "track" else "tracks"}"
                        if (activeBucket != null && activeBucket.primaryTracks.isNotEmpty() && activeBucket.collaborationTracks.isNotEmpty()) {
                            "$base · ${activeBucket.primaryTracks.size} primary · ${activeBucket.collaborationTracks.size} features"
                        } else base
                    } else {
                        "${allTracks.size} tracks"
                    }

                    if (activeBucket != null) {
                        // Full-bleed Artist Landing Page Hero (edge-to-edge backdrop + VinChord fonts & tactile controls)
                        val heroCtx = LocalContext.current
                        val heroBackdropUri = remember(activeArtistArtwork) {
                            ArtistEnrichmentRepository.resolveBackdropUri(heroCtx, activeArtistArtwork)
                        }
                        val heroPortraitUri = remember(activeArtistArtwork) {
                            ArtistEnrichmentRepository.resolvePortraitUri(activeArtistArtwork)
                        }
                        val surfaceBg = MaterialTheme.colorScheme.background
                        val isDarkSurface = surfaceBg.luminance() < 0.5f
                        val heroAccent = LocalVinylDynamicAccent.current
                        val heroDisplayName = activeArtistProfile?.displayName?.ifBlank { activeBucket.name } ?: activeBucket.name
                        val hasHeroPhoto = heroBackdropUri.isNotBlank()
                        val heroView = LocalView.current

                        // Keep status bar icons crisp across both light & dark themes when bleeding a photo behind the status bar
                        val heroCovered = isOverlayCovering || openedAlbumDetail != null
                        DisposableEffect(hasHeroPhoto, isDarkSurface, heroCovered) {
                            val activity = generateSequence(heroView.context) { (it as? ContextWrapper)?.baseContext }
                                .filterIsInstance<Activity>()
                                .firstOrNull()
                            val window = activity?.window
                            if (window != null) {
                                val controller = WindowCompat.getInsetsController(window, heroView)
                                if (!heroCovered) {
                                    // Dark top scrim over hero photo -> white status bar icons; monogram -> follow active theme
                                    controller.isAppearanceLightStatusBars = if (hasHeroPhoto) false else !isDarkSurface
                                } else {
                                    // Restore default theme status bar icons immediately when an overlay or album detail opens on top
                                    controller.isAppearanceLightStatusBars = !isDarkSurface
                                }
                            }
                            onDispose {
                                if (window != null) {
                                    WindowCompat.getInsetsController(window, heroView).isAppearanceLightStatusBars = !isDarkSurface
                                }
                            }
                        }

                        if (useSeamlessHeroBackdrop) {
                            Spacer(modifier = Modifier.height(312.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(VinylPageHeaderSpec.ActionGap)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = heroDisplayName,
                                        fontFamily = LocalVinylFontRoles.current.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 28.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = countLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                VinylTopBarCircleButton(
                                    onClick = { showOverflowMenu = true },
                                    icon = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "Sort and view options",
                                    modifier = Modifier.onGloballyPositioned { coords -> overflowAnchorBounds = coords.boundsInRoot() }
                                )
                            }
                        } else Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(390.dp)
                        ) {
                            if (hasHeroPhoto) {
                                AsyncImage(
                                    model = rememberVinylArtRequest(heroBackdropUri, VinylArtBucket.HERO_720),
                                    contentDescription = heroDisplayName,
                                    contentScale = ContentScale.Crop,
                                    alignment = Alignment.TopCenter,
                                    modifier = Modifier.fillMaxSize()
                                )
                                // Adaptive top scrim behind status bar & floating circular glass buttons so white icons stay readable on any image
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(124.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Black.copy(alpha = 0.56f),
                                                0.52f to Color.Black.copy(alpha = 0.24f),
                                                1.0f to Color.Transparent
                                            )
                                        )
                                )
                                // Smooth bottom melt into VinChord's active light/dark surface
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.48f to Color.Transparent,
                                                0.74f to surfaceBg.copy(alpha = 0.68f),
                                                0.90f to surfaceBg.copy(alpha = 0.94f),
                                                1.0f to surfaceBg
                                            )
                                        )
                                )
                            } else {
                                // Clean tonal monogram hero while artist artwork is fetching or unavailable
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                colors = listOf(
                                                    heroAccent.copy(alpha = 0.16f),
                                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                                    surfaceBg
                                                )
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val initials = heroDisplayName
                                        .split(" ", "-", "&", ",")
                                        .filter { it.isNotBlank() }
                                        .take(2)
                                        .joinToString("") { it.first().uppercase() }
                                        .ifBlank { heroDisplayName.take(2).uppercase() }
                                    Text(
                                        text = initials,
                                        fontFamily = LocalVinylFontRoles.current.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 80.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.24f)
                                    )
                                }
                            }

                            // Floating transparent Artist Name pill + Back + stretching Search over full-bleed hero
                            RevampSectionTopChrome(
                                title = heroDisplayName,
                                onBack = {
                                    if (artistShowAllSongs) {
                                        artistShowAllSongs = false
                                    } else {
                                        filteredSubset = null
                                        activeFilterTitle = null
                                        activeArtistFilter = null
                                    }
                                },
                                showSearch = true,
                                searchExpanded = searchExpanded,
                                searchQuery = searchQuery,
                                searchPlaceholder = "Find in $heroDisplayName...",
                                onExpandSearch = { searchExpanded = true },
                                onCollapseSearch = {
                                    searchExpanded = false
                                    searchQuery = ""
                                },
                                onQueryChange = { searchQuery = it },
                                showActionRow = false,
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .statusBarsPadding()
                                    .padding(top = 8.dp)
                            )

                            // Title Row anchored to bottom of hero — VinChord typography + Sort button (no folder icon)
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .fillMaxWidth()
                                    .padding(horizontal = VinylPageHeaderSpec.HorizontalPadding, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(VinylPageHeaderSpec.ActionGap)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = heroDisplayName,
                                        fontFamily = LocalVinylFontRoles.current.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 28.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = countLabel,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                VinylTopBarCircleButton(
                                    onClick = { showOverflowMenu = true },
                                    icon = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "Sort and view options",
                                    modifier = Modifier.onGloballyPositioned { coords -> overflowAnchorBounds = coords.boundsInRoot() }
                                )
                            }
                        }

                        if (showArtistBioDialog) {
                            val bioFullText = activeArtistProfile?.fullBio?.ifBlank { activeArtistProfile.shortBio }.orEmpty()
                            val bioAttribution = activeArtistProfile?.bioAttribution.orEmpty()
                            FrostedGlassDialog(onDismissRequest = { showArtistBioDialog = false }) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (heroPortraitUri.isNotBlank()) {
                                        AsyncImage(
                                            model = rememberVinylArtRequest(heroPortraitUri, VinylArtBucket.THUMB_160),
                                            contentDescription = heroDisplayName,
                                            contentScale = ContentScale.Crop,
                                            alignment = Alignment.TopCenter,
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(CircleShape)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = heroDisplayName,
                                            fontFamily = LocalVinylFontRoles.current.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 20.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "${activeBucket.albumCount} ${if (activeBucket.albumCount == 1) "album" else "albums"} · ${activeBucket.tracks.size} ${if (activeBucket.tracks.size == 1) "track" else "tracks"}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                if (bioFullText.isNotBlank()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 260.dp)
                                            .verticalScroll(rememberScrollState())
                                    ) {
                                        Text(
                                            text = bioFullText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.90f)
                                        )
                                    }
                                    if (bioAttribution.isNotBlank()) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = bioAttribution,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                } else {
                                    Text(
                                        text = if (activeArtistProfile == null) {
                                            "Looking up verified artist bio and studio artwork…"
                                        } else {
                                            "No verified artist biography was found yet. Tap Refresh while online to try again."
                                        },
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    TextButton(
                                        onClick = {
                                            val trackTitles = activeBucket.tracks.map { it.title }.distinct().take(40)
                                            val albumTitles = activeBucket.tracks.map { it.album }.filter { it.isNotBlank() }.distinct().take(20)
                                            onEnsureArtistEnriched(activeBucket.name, trackTitles, albumTitles, true)
                                        }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Refresh")
                                    }
                                    Spacer(modifier = Modifier.width(8.dp))
                                    TextButton(onClick = { showArtistBioDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                                        Text("Close")
                                    }
                                }
                            }
                        }
                    } else {
                        // Phase 3 Revamp: Unified 2-row floating glass header (replaces old 3-row header + in-page pills)
                        val sectionHeaderTitle = activeFilterTitle ?: when (selectedSection) {
                            LibrarySection.ALBUMS -> "Albums"
                            LibrarySection.ARTISTS -> "Artists"
                            LibrarySection.FOLDERS -> "Folders"
                            LibrarySection.GENRES -> "Genres"
                            LibrarySection.RECENTLY_ADDED -> "Recent"
                            LibrarySection.FAVOURITES -> "Liked"
                            else -> localTitleDisplay
                        }
                        val nextLayoutMode = when (activeViewMode) {
                            LibraryViewMode.LIST -> LibraryViewMode.GRID
                            LibraryViewMode.GRID -> LibraryViewMode.GRID_3
                            LibraryViewMode.GRID_3 -> LibraryViewMode.GRID_4
                            LibraryViewMode.GRID_4 -> LibraryViewMode.CARDS
                            LibraryViewMode.CARDS -> LibraryViewMode.LIST
                        }
                        val isLocalSongsRoot = filteredSubset == null && selectedSection == LibrarySection.ALL_SONGS
                        val isArtistsRoot = filteredSubset == null && selectedSection == LibrarySection.ARTISTS
                        val totalFolderCount = folders.size
                        val activeFolderCount = folders.count { (path, _) -> path !in hiddenFolders }
                        val folderPeekLabel = if (isLocalSongsRoot && totalFolderCount > 0) {
                            "$activeFolderCount/$totalFolderCount folders"
                        } else {
                            null
                        }
                        val sortShortLabel = when (currentSort) {
                            LibrarySort.TITLE, LibrarySort.ARTIST, LibrarySort.ALBUM ->
                                if (currentSortAscending) "A–Z" else "Z–A"
                            else -> currentSort.label
                        }
                        val leftPillSummary = when {
                            isArtistsRoot -> if (currentSortAscending) "A–Z" else "Z–A"
                            filteredSubset == null && selectedSection == LibrarySection.ALBUMS ->
                                "${albums.size} albums · $sortShortLabel"
                            filteredSubset == null && selectedSection == LibrarySection.FOLDERS ->
                                "${folders.size} folders · $sortShortLabel"
                            filteredSubset == null && selectedSection == LibrarySection.GENRES ->
                                "${canonicalGenres.size} genres · $sortShortLabel"
                            else -> "${displayedTracks.size} songs · $sortShortLabel"
                        }
                        val sourcePickerOptions = if (isLocalSongsRoot) {
                            listOf(
                                RevampSourceOption(
                                    id = "local",
                                    label = "Local Storage",
                                    icon = Icons.Default.Folder,
                                    isSelected = activeRootCategory == LibraryRootCategory.LOCAL_STORAGE,
                                    onSelect = {
                                        if (selectedSection == LibrarySection.CLOUD) {
                                            selectedSectionName = LibrarySection.ALL_SONGS.name
                                        }
                                        rootCategory = LibraryRootCategory.LOCAL_STORAGE
                                    }
                                ),
                                RevampSourceOption(
                                    id = "cloud",
                                    label = "Cloud",
                                    icon = Icons.Default.Cloud,
                                    isSelected = activeRootCategory == LibraryRootCategory.CLOUD,
                                    onSelect = {
                                        selectedSectionName = LibrarySection.CLOUD.name
                                        rootCategory = LibraryRootCategory.CLOUD
                                    }
                                )
                            )
                        } else {
                            emptyList()
                        }
                        RevampSectionTopChrome(
                            title = sectionHeaderTitle,
                            onBack = {
                                when {
                                    searchExpanded -> {
                                        searchExpanded = false
                                        searchQuery = ""
                                    }
                                    multiSelectActive -> {
                                        multiSelectActive = false
                                        selectedTrackIds = emptySet()
                                    }
                                    filteredSubset != null -> {
                                        filteredSubset = null
                                        activeFilterTitle = null
                                        activeArtistFilter = null
                                    }
                                    else -> onNavigateHome()
                                }
                            },
                            onTitleAccessoryClick = null,
                            peekSubtitle = folderPeekLabel,
                            sourceOptions = sourcePickerOptions,
                            onTitleAnchorPositioned = { sourcePillAnchorCenter = it.center },
                            showSearch = true,
                            searchExpanded = searchExpanded,
                            searchQuery = searchQuery,
                            searchPlaceholder = "Find in $sectionHeaderTitle...",
                            onExpandSearch = { searchExpanded = true },
                            onCollapseSearch = {
                                searchExpanded = false
                                searchQuery = ""
                            },
                            onQueryChange = { searchQuery = it },
                            showActionRow = true,
                            showPlayShuffle = !isArtistsRoot,
                            leftPillText = leftPillSummary,
                            hasTracks = displayedTracks.isNotEmpty(),
                            onPlayAll = { if (displayedTracks.isNotEmpty()) onPlayTracks(displayedTracks, 0) },
                            onShuffleAll = { if (displayedTracks.isNotEmpty()) onPlayTracks(displayedTracks.shuffled(), 0) },
                            showMoreButton = true,
                            moreHighlighted = hiddenFolders.isNotEmpty() || safFolderUris.isNotEmpty(),
                            moreContentDescription = "View mode, sort, and folders",
                            onMoreClick = { showOverflowMenu = true },
                            onMoreLongClick = {
                                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                pinch.jumpTo(nextLayoutMode, reducedMotion = reducedMotion)
                            },
                            onMoreAnchorPositioned = { overflowAnchorBounds = it },
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                    if (activeBucket != null) {
                        Spacer(modifier = Modifier.height(10.dp))
                        LocalFolderPlaylistActionBar(
                            folderKey = activeFilterTitle?.lowercase()?.replace(" ", "_") ?: "local_storage",
                            defaultTitle = localTitleDisplay,
                            hasTracks = displayedTracks.isNotEmpty(),
                            onPlayAll = { if (displayedTracks.isNotEmpty()) onPlayTracks(displayedTracks, 0) },
                            onShuffleAll = { if (displayedTracks.isNotEmpty()) onPlayTracks(displayedTracks.shuffled(), 0) },
                            onLookUpdated = {},
                            showBioButton = true,
                            onOpenBio = { showArtistBioDialog = true }
                        )
                    }
                }
            }

            // Frosted Category Dropdown Panel
            QuietGlassDropdownPanel(
                expanded = showCategoryDropdown,
                anchorBounds = categoryAnchorBounds,
                onDismissRequest = { showCategoryDropdown = false },
                menuWidth = 210.dp,
                alignEnd = false
            ) {
                LibrarySection.entries.filter { it != LibrarySection.CLOUD }.forEach { section ->
                    val isCurrent = selectedSection == section && filteredSubset == null
                    QuietGlassMenuRow(
                        label = section.label,
                        selected = isCurrent,
                        trailingText = if (isCurrent) "✓" else null,
                        onClick = {
                            selectedSectionName = section.name
                            filteredSubset = null
                            activeFilterTitle = null
                            activeArtistFilter = null
                            showCategoryDropdown = false
                        }
                    )
                }
            }

            // Floating Glass Menu anchored to Left Sort/Count Pill (Folders, View Modes, Multi-Select, Sort)
            QuietGlassDropdownPanel(
                expanded = showOverflowMenu,
                anchorBounds = overflowAnchorBounds,
                onDismissRequest = { showOverflowMenu = false },
                menuWidth = 236.dp,
                alignEnd = false
            ) {
                QuietGlassMenuRow(
                    label = "Folders & Filters",
                    icon = Icons.Default.Folder,
                    selected = hiddenFolders.isNotEmpty() || safFolderUris.isNotEmpty(),
                    onClick = {
                        showOverflowMenu = false
                        showFolderFilterSheet = true
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                )
                Text(
                    text = "VIEW MODE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                listOf(
                    Triple(LibraryViewMode.CARDS, "3D Crate", Icons.Default.ViewAgenda),
                    Triple(LibraryViewMode.GRID, "2-Column Grid", Icons.Default.GridView),
                    Triple(LibraryViewMode.GRID_3, "3-Column Grid", Icons.Default.Apps),
                    Triple(LibraryViewMode.GRID_4, "4-Column Grid", Icons.Default.Apps),
                    Triple(LibraryViewMode.LIST, "List View", Icons.Default.ViewList)
                ).forEach { (mode, label, icon) ->
                    val active = activeViewMode == mode
                    QuietGlassMenuRow(
                        label = label,
                        icon = icon,
                        selected = active,
                        trailingText = if (active) "✓" else null,
                        onClick = {
                            pinch.jumpTo(mode, reducedMotion = reducedMotion)
                            showOverflowMenu = false
                        }
                    )
                }
                if (displayedTracks.isNotEmpty() && isScrollableTrackView) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                    )
                    QuietGlassMenuRow(
                        label = if (multiSelectActive) "Exit Multi-Select" else "Select Multiple",
                        icon = Icons.Default.Checklist,
                        selected = multiSelectActive,
                        onClick = {
                            multiSelectActive = !multiSelectActive
                            if (!multiSelectActive) selectedTrackIds = emptySet()
                            showOverflowMenu = false
                        }
                    )
                }
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.20f)
                )
                Text(
                    text = "SORT BY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                )
                LibrarySort.entries.forEach { sort ->
                    val isCurrent = currentSort == sort
                    QuietGlassMenuRow(
                        label = sort.label,
                        selected = isCurrent,
                        trailingText = if (isCurrent) (if (currentSortAscending) "↑" else "↓") else null,
                        onClick = {
                            if (isCurrent) {
                                onSortAscendingChanged(!currentSortAscending)
                            } else {
                                onSortChanged(sort)
                                onSortAscendingChanged(true)
                            }
                            showOverflowMenu = false
                        }
                    )
                }
            }

            if (!hasStoragePermission && !hasSelectedFolders && allTracks.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Allow audio access to discover your local music.",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = onRequestPermission, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Allow") }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
        }
    }

    val density = LocalDensity.current
    var crateHeaderHeightPx by remember { mutableFloatStateOf(0f) }
    var crateHeaderOffsetPx by remember(selectedSection, activeViewMode, filteredSubset) { mutableFloatStateOf(0f) }
    var localSpotlightProgress by remember { mutableFloatStateOf(0f) }
    val handleSpotlightProgress: (Float) -> Unit = { p ->
        localSpotlightProgress = p
        onSpotlightProgressChanged(p)
    }
    val crateHeaderNestedScroll = remember(isScrollableTrackView) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = Offset.Zero
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        val railStartInset = LocalVinylRailStartInset.current
        Box(modifier = Modifier.fillMaxSize()) {
        DistortionWaveTransitionHost(
            targetState = rootCategory ?: LibraryRootCategory.LOCAL_STORAGE,
            waveOriginInRoot = sourcePillAnchorCenter,
            modifier = Modifier.fillMaxSize()
        ) { activeRootCategory ->
        val outerAdaptive = LocalVinylAdaptiveLayout.current
        val isArtistHeroFullBleed = activeRootCategory == LibraryRootCategory.LOCAL_STORAGE &&
            !outerAdaptive.isShortLandscape &&
            activeArtistFilter != null
        val showArtistOverviewScroll = isArtistHeroFullBleed &&
            !artistShowAllSongs &&
            !(searchExpanded && searchQuery.isNotBlank()) &&
            displayedTracks.isNotEmpty()

        BackHandler(enabled = !isOverlayCovering && artistShowAllSongs) {
            artistShowAllSongs = false
        }

        if (showArtistOverviewScroll) {
            val artistCtx = LocalContext.current
            val overviewArtistBucket = remember(activeArtistFilter, canonicalArtists) {
                activeArtistFilter?.let { name ->
                    val key = ArtistMetadataParser.normalizeKey(name)
                    canonicalArtists.firstOrNull { it.normalizedKey == key }
                }
            }
            val overviewArtistArtwork = overviewArtistBucket?.let { artistArtworks[it.normalizedKey] }
            val overviewArtistProfile = overviewArtistBucket?.let { artistProfiles[it.normalizedKey] }
            val overviewBackdropUri = remember(overviewArtistArtwork) {
                ArtistEnrichmentRepository.resolveBackdropUri(artistCtx, overviewArtistArtwork)
            }
            val overviewDisplayName = overviewArtistProfile?.displayName?.ifBlank { overviewArtistBucket?.name.orEmpty() }
                ?: overviewArtistBucket?.name
                ?: activeFilterTitle.orEmpty()
            ArtistLandingPageScrollView(
                artistKey = activeArtistFilter.orEmpty(),
                songs = displayedTracks,
                currentTrackId = currentTrackId,
                isPlaying = isPlaying,
                headerContent = { libraryHeaderBlock(activeRootCategory, true) },
                heroBackdropUri = overviewBackdropUri,
                heroDisplayName = overviewDisplayName,
                overlayTopChrome = {
                    RevampSectionTopChrome(
                        title = overviewDisplayName,
                        onBack = {
                            if (artistShowAllSongs) {
                                artistShowAllSongs = false
                            } else {
                                filteredSubset = null
                                activeFilterTitle = null
                                activeArtistFilter = null
                            }
                        },
                        showSearch = true,
                        searchExpanded = searchExpanded,
                        searchQuery = searchQuery,
                        searchPlaceholder = "Find in $overviewDisplayName...",
                        onExpandSearch = { searchExpanded = true },
                        onCollapseSearch = {
                            searchExpanded = false
                            searchQuery = ""
                        },
                        onQueryChange = { searchQuery = it },
                        showActionRow = false,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .zIndex(4f)
                            .statusBarsPadding()
                            .padding(top = 8.dp)
                    )
                },
                onPlaySongs = { list, idx -> onPlayTracks(list, idx) },
                onHoldTrack = { track ->
                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    holdMenuTitle = track.title
                    holdMenuTracks = listOf(track)
                },
                onSeeMoreSongs = { artistShowAllSongs = true },
                onOpenAlbum = { albumName, albumTracks ->
                    val existing = albums.firstOrNull { it.album.equals(albumName, ignoreCase = true) }
                    val resolved = existing ?: AlbumSummary(
                        album = albumName,
                        artist = activeArtistFilter ?: albumTracks.firstOrNull()?.artist.orEmpty(),
                        trackCount = albumTracks.size,
                        sampleArtworkUri = albumTracks.firstOrNull()?.displaySleeveUri.orEmpty()
                    )
                    openedAlbumDetail = resolved
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = railStartInset)
            )
        } else {
        val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val isFloatingOverlayHeader = activeRootCategory == LibraryRootCategory.LOCAL_STORAGE && !isArtistHeroFullBleed
        val floatingHeaderTopPadding = if (isFloatingOverlayHeader) {
            val measuredDp = if (crateHeaderHeightPx > 0f) with(density) { crateHeaderHeightPx.toDp() } else 108.dp
            statusBarTopDp + measuredDp.coerceAtLeast(104.dp)
        } else if (activeRootCategory == null) {
            statusBarTopDp + 88.dp
        } else {
            0.dp
        }
        RevampGlassBackdropHost(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = railStartInset),
            backdropContent = {
            // Full-bleed songs/albums/artists viewport: scrolls right underneath the floating glass pills
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        if (!reducedMotion) {
                            val s = pinch.previewScale
                            scaleX = s
                            scaleY = s
                            val f = pinch.focal
                            if (f.isSpecified && size.width > 0f && size.height > 0f) {
                                transformOrigin = TransformOrigin(
                                    (f.x / size.width).coerceIn(0.12f, 0.88f),
                                    (f.y / size.height).coerceIn(0.12f, 0.88f)
                                )
                            } else {
                                transformOrigin = TransformOrigin.Center
                            }
                        }
                    }
            ) {
                val libSearchAdaptive = LocalVinylAdaptiveLayout.current
                if (searchExpanded && searchQuery.isNotBlank()) {
                    LibraryDirectorySearchResults(
                        query = searchQuery,
                        allTracks = allTracks,
                        bottomPaddingDp = libSearchAdaptive.contentBottomPaddingDp,
                        topPaddingDp = floatingHeaderTopPadding,
                        onPlayTracks = onPlayTracks,
                        onHoldTrack = { track ->
                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            holdMenuTitle = track.title
                            holdMenuTracks = listOf(track)
                        },
                        currentTrackId = currentTrackId,
                        isPlaying = isPlaying
                    )
                } else if (activeRootCategory == null) {
                    LibraryCategoryHubView(
                        localTrackCount = allTracks.size,
                        favouritesCount = favourites.size,
                        playlists = playlists,
                        cloudServers = cloudServers,
                        onOpenLocalStorage = {
                            if (selectedSection == LibrarySection.CLOUD) selectedSectionName = LibrarySection.ALL_SONGS.name
                            rootCategory = LibraryRootCategory.LOCAL_STORAGE
                        },
                        onOpenPlaylists = {
                            rootCategory = LibraryRootCategory.PLAYLISTS
                        },
                        onOpenCloud = {
                            selectedSectionName = LibrarySection.CLOUD.name
                            rootCategory = LibraryRootCategory.CLOUD
                        },
                        onPlayFavourites = {
                            if (favourites.isNotEmpty()) {
                                onPlayTracks(favourites, 0)
                            } else {
                                rootCategory = LibraryRootCategory.PLAYLISTS
                            }
                        }
                    )
                } else if (activeRootCategory == LibraryRootCategory.PLAYLISTS && playlistsContent != null) {
                    playlistsContent { rootCategory = null }
                } else {
                val effectiveMode = if (selectedSection == LibrarySection.CLOUD) LibraryViewMode.LIST else activeViewMode
                val layoutFamily = when (effectiveMode) {
                    LibraryViewMode.LIST -> 0
                    LibraryViewMode.CARDS -> 2
                    else -> 1 // GRID, GRID_3, GRID_4 share ONE persistent LazyVerticalGrid so columns reorganize in place!
                }
                AnimatedContent(
                    targetState = Pair(selectedSection, layoutFamily),
                    transitionSpec = {
                        if (reducedMotion) {
                            (fadeIn(tween(80)) togetherWith fadeOut(tween(80))).using(SizeTransform(clip = false))
                        } else {
                            // Overlapped directional depth crossfade (zero empty-frame dip between List <-> Grid <-> Crate)
                            val zoomingIn = targetState.second >= initialState.second
                            val enterScale = if (targetState.second != initialState.second) {
                                if (zoomingIn) 0.94f else 1.06f
                            } else {
                                0.97f
                            }
                            (fadeIn(Motion.smooth()) +
                                scaleIn(initialScale = enterScale, animationSpec = Motion.viewModeSpring()))
                                .togetherWith(
                                    fadeOut(tween(150, easing = Motion.appleEase)) +
                                        scaleOut(targetScale = 1f / enterScale, animationSpec = Motion.viewModeSpring())
                                )
                                .using(SizeTransform(clip = false))
                        }
                    },
                    label = "libraryLayoutTransition",
                    modifier = Modifier.fillMaxSize()
                ) { (_, targetFamily) ->
                val targetMode = when (targetFamily) {
                    0 -> LibraryViewMode.LIST
                    2 -> LibraryViewMode.CARDS
                    else -> if (effectiveMode == LibraryViewMode.GRID || effectiveMode == LibraryViewMode.GRID_3 || effectiveMode == LibraryViewMode.GRID_4) effectiveMode else LibraryViewMode.GRID_3
                }
                when {
                    activeRootCategory == LibraryRootCategory.CLOUD -> {
                        if (cloudMusicManager != null) {
                            CloudLibraryView(
                                servers = cloudServers,
                                cellularQuality = cloudCellularQuality,
                                cloudMusicManager = cloudMusicManager,
                                isOverlayCovering = isOverlayCovering,
                                viewMode = activeViewMode,
                                refreshNonce = cloudRefreshNonce,
                                playlists = playlists,
                                downloadedIds = downloadedCloudIds,
                                downloadingIds = downloadingCloudIds,
                                cloudStorageLabel = cloudStorageLabel,
                                onEditCloudLabel = { editStorageKey = "cloud_storage" to "Cloud" },
                                onBackToLibraryRoot = {
                                    selectedSectionName = LibrarySection.ALL_SONGS.name
                                    rootCategory = LibraryRootCategory.LOCAL_STORAGE
                                },
                                onNavigateHome = onNavigateHome,
                                onOpenLocalFolders = {
                                    selectedSectionName = LibrarySection.ALL_SONGS.name
                                    rootCategory = LibraryRootCategory.LOCAL_STORAGE
                                    showFolderFilterSheet = true
                                },
                                onSourcePillAnchorPositioned = { sourcePillAnchorCenter = it.center },
                                onTriggerCloudRefresh = { cloudRefreshNonce++ },
                                onSaveCloudServers = onSaveCloudServers,
                                onPlayTracks = onPlayTracks,
                                onPlayNext = onPlayNext,
                                onAddToQueue = onAddToQueue,
                                onAddCloudTrackToPlaylist = onAddCloudTrackToPlaylist,
                                onDownloadCloudTrack = onDownloadCloudTrack,
                                onRemoveCloudDownload = onRemoveCloudDownload,
                                onOpenCloudSettings = onOpenCloudSettings,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    // ALBUMS — respects shared viewMode (CARDS = 3D Crate, LIST / GRID_4 / GRID_3 / GRID)
                    filteredSubset == null && selectedSection == LibrarySection.ALBUMS -> {
                        if (albumCrateItems.isEmpty()) {
                            LibraryEmptyState(isScanning = isScanning, isListeningCategory = false)
                        } else if (targetMode == LibraryViewMode.CARDS) {
                            VinylCrateView(
                                items = albumCrateItems,
                                listState = albumsListState,
                                activeItemId = null,
                                reducedMotion = reducedMotion,
                                showAlphabetBubble = true,
                                onPlayItem = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    val subset = allTracks.filter { it.album == alb.album }
                                    if (subset.isNotEmpty()) onPlayTracks(subset, 0)
                                },
                                onOpenItemTracks = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    openedAlbumDetail = alb
                                },
                                onAddToPlaylist = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    addToPlaylistTracks = allTracks.filter { it.album == alb.album }
                                },
                                onPlayNext = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    allTracks.filter { it.album == alb.album }.asReversed().forEach { onPlayNext(it) }
                                },
                                onAddToQueue = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    allTracks.filter { it.album == alb.album }.forEach { onAddToQueue(it) }
                                },
                                onLongPressItem = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    val subset = allTracks.filter { it.album == alb.album }
                                    if (subset.isNotEmpty()) {
                                        holdMenuTitle = alb.album
                                        holdMenuTracks = subset
                                    }
                                },
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = remember(albumCrateItems, albums, allTracks, selectedTrackIds, multiSelectActive) {
                                    if (!multiSelectActive) emptySet()
                                    else albumCrateItems.mapIndexedNotNull { i, c ->
                                        val alb = albums.getOrNull(i) ?: return@mapIndexedNotNull null
                                        val subset = allTracks.filter { it.album == alb.album }
                                        if (subset.isNotEmpty() && subset.all { it.id in selectedTrackIds }) c.id else null
                                    }.toSet()
                                },
                                onToggleSelectItem = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    toggleTrackBatchSelection(allTracks.filter { it.album == alb.album })
                                },
                                onEditMetadataItem = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@VinylCrateView
                                    allTracks.firstOrNull { it.album == alb.album }?.let { onEditMetadata(it) }
                                },
                                onScrollAutoHideChanged = onScrollAutoHideChanged,
                                onSpotlightProgressChanged = handleSpotlightProgress
                            )
                        } else {
                            val selectedAlbumIds = remember(albumCrateItems, albums, allTracks, selectedTrackIds, multiSelectActive) {
                                if (!multiSelectActive) emptySet()
                                else albumCrateItems.mapIndexedNotNull { i, c ->
                                    val alb = albums.getOrNull(i) ?: return@mapIndexedNotNull null
                                    val subset = allTracks.filter { it.album == alb.album }
                                    if (subset.isNotEmpty() && subset.all { it.id in selectedTrackIds }) c.id else null
                                }.toSet()
                            }
                            LibraryCollectionGridOrListView(
                                topContentPadding = floatingHeaderTopPadding,
                                artTileWall = libraryGridHideText,
                                items = albumCrateItems,
                                viewMode = targetMode,
                                header = {},
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = selectedAlbumIds,
                                onItemClick = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    if (multiSelectActive) {
                                        toggleTrackBatchSelection(allTracks.filter { it.album == alb.album })
                                    } else {
                                        openedAlbumDetail = alb
                                    }
                                },
                                onItemLongClick = { idx ->
                                    val alb = albums.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    val subset = allTracks.filter { it.album == alb.album }
                                    if (subset.isNotEmpty()) {
                                        holdMenuTitle = alb.album
                                        holdMenuTracks = subset
                                    }
                                }
                            )
                        }
                    }

                    // ARTISTS — respects shared viewMode (CARDS = 3D Crate, LIST / GRID_4 / GRID_3 / GRID)
                    filteredSubset == null && selectedSection == LibrarySection.ARTISTS -> {
                        if (canonicalArtists.isEmpty()) {
                            LibraryEmptyState(isScanning = isScanning, isListeningCategory = false)
                        } else if (targetMode == LibraryViewMode.CARDS) {
                            LaunchedEffect(artistsListState, canonicalArtists) {
                                if (canonicalArtists.isNotEmpty()) {
                                    snapshotFlow {
                                        val info = artistsListState.layoutInfo.visibleItemsInfo
                                        (info.firstOrNull()?.index ?: 0) to (info.lastOrNull()?.index ?: 0)
                                    }.collect { (firstIdx, lastIdx) ->
                                        val start = firstIdx.coerceAtLeast(0)
                                        val end = (lastIdx + 3).coerceAtMost(canonicalArtists.lastIndex)
                                        for (i in start..end) {
                                            val bucket = canonicalArtists.getOrNull(i) ?: continue
                                            if (ArtistEnrichmentRepository.isIgnoredArtistName(bucket.name)) continue
                                            if (ArtistEnrichmentRepository.resolvePortraitUri(artistArtworks[bucket.normalizedKey]).isBlank()) {
                                                val trackTitles = bucket.tracks.map { it.title }.distinct().take(25)
                                                val albumTitles = bucket.tracks.map { it.album }.filter { it.isNotBlank() }.distinct().take(12)
                                                onEnsureArtistEnriched(bucket.name, trackTitles, albumTitles, false)
                                            }
                                        }
                                    }
                                }
                            }
                            VinylCrateView(
                                items = artistCrateItems,
                                listState = artistsListState,
                                activeItemId = null,
                                reducedMotion = reducedMotion,
                                showAlphabetBubble = true,
                                onPlayItem = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@VinylCrateView
                                    if (bucket.tracks.isNotEmpty()) onPlayTracks(bucket.tracks, 0)
                                },
                                onOpenItemTracks = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@VinylCrateView
                                    filteredSubset = bucket.tracks
                                    activeFilterTitle = bucket.name
                                    activeArtistFilter = bucket.name
                                },
                                onAddToPlaylist = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@VinylCrateView
                                    addToPlaylistTracks = bucket.tracks
                                },
                                onPlayNext = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@VinylCrateView
                                    bucket.tracks.asReversed().forEach { onPlayNext(it) }
                                },
                                onAddToQueue = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@VinylCrateView
                                    bucket.tracks.forEach { onAddToQueue(it) }
                                },
                                onLongPressItem = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@VinylCrateView
                                    if (bucket.tracks.isNotEmpty()) {
                                        holdMenuTitle = bucket.name
                                        holdMenuTracks = bucket.tracks
                                    }
                                },
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = remember(artistCrateItems, canonicalArtists, selectedTrackIds, multiSelectActive) {
                                    if (!multiSelectActive) emptySet()
                                    else artistCrateItems.mapIndexedNotNull { i, c ->
                                        val b = canonicalArtists.getOrNull(i) ?: return@mapIndexedNotNull null
                                        if (b.tracks.isNotEmpty() && b.tracks.all { it.id in selectedTrackIds }) c.id else null
                                    }.toSet()
                                },
                                onToggleSelectItem = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@VinylCrateView
                                    toggleTrackBatchSelection(bucket.tracks)
                                },
                                onEditMetadataItem = { idx ->
                                    canonicalArtists.getOrNull(idx)?.tracks?.firstOrNull()?.let { onEditMetadata(it) }
                                },
                                onScrollAutoHideChanged = onScrollAutoHideChanged,
                                onSpotlightProgressChanged = handleSpotlightProgress
                            )
                        } else {
                            val selectedArtistIds = remember(artistCrateItems, canonicalArtists, selectedTrackIds, multiSelectActive) {
                                if (!multiSelectActive) emptySet()
                                else artistCrateItems.mapIndexedNotNull { i, c ->
                                    val b = canonicalArtists.getOrNull(i) ?: return@mapIndexedNotNull null
                                    if (b.tracks.isNotEmpty() && b.tracks.all { it.id in selectedTrackIds }) c.id else null
                                }.toSet()
                            }
                            LibraryCollectionGridOrListView(
                                topContentPadding = floatingHeaderTopPadding,
                                artTileWall = libraryGridHideText,
                                items = artistCrateItems,
                                viewMode = targetMode,
                                header = {},
                                useMonogramFallback = true,
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = selectedArtistIds,
                                onVisibleRangeChanged = { firstIdx, lastIdx ->
                                    val start = firstIdx.coerceAtLeast(0)
                                    val end = (lastIdx + 4).coerceAtMost(canonicalArtists.lastIndex)
                                    for (i in start..end) {
                                        val bucket = canonicalArtists.getOrNull(i) ?: continue
                                        if (ArtistEnrichmentRepository.isIgnoredArtistName(bucket.name)) continue
                                        val existing = artistArtworks[bucket.normalizedKey]
                                        if (ArtistEnrichmentRepository.resolvePortraitUri(existing).isBlank()) {
                                            val trackTitles = bucket.tracks.map { it.title }.distinct().take(25)
                                            val albumTitles = bucket.tracks.map { it.album }.filter { it.isNotBlank() }.distinct().take(12)
                                            onEnsureArtistEnriched(bucket.name, trackTitles, albumTitles, false)
                                        }
                                    }
                                },
                                onItemClick = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    if (multiSelectActive) {
                                        toggleTrackBatchSelection(bucket.tracks)
                                    } else {
                                        filteredSubset = bucket.primaryTracks + bucket.collaborationTracks
                                        activeFilterTitle = bucket.name
                                        activeArtistFilter = bucket.name
                                    }
                                },
                                onItemLongClick = { idx ->
                                    val bucket = canonicalArtists.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    if (bucket.tracks.isNotEmpty()) {
                                        holdMenuTitle = bucket.name
                                        holdMenuTracks = bucket.tracks
                                    }
                                }
                            )
                        }
                    }

                    // GENRES — respects shared viewMode (CARDS = 3D Crate, LIST / GRID_4 / GRID_3 / GRID)
                    filteredSubset == null && selectedSection == LibrarySection.GENRES -> {
                        if (canonicalGenres.isEmpty()) {
                            LibraryEmptyState(isScanning = isScanning, isListeningCategory = false)
                        } else if (targetMode == LibraryViewMode.CARDS) {
                            VinylCrateView(
                                items = genresCrateItems,
                                listState = genresListState,
                                activeItemId = null,
                                reducedMotion = reducedMotion,
                                showAlphabetBubble = true,
                                onPlayItem = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@VinylCrateView
                                    if (bucket.tracks.isNotEmpty()) onPlayTracks(bucket.tracks, 0)
                                },
                                onOpenItemTracks = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@VinylCrateView
                                    filteredSubset = bucket.tracks
                                    activeFilterTitle = bucket.name
                                    activeArtistFilter = null
                                },
                                onAddToPlaylist = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@VinylCrateView
                                    addToPlaylistTracks = bucket.tracks
                                },
                                onPlayNext = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@VinylCrateView
                                    bucket.tracks.asReversed().forEach { onPlayNext(it) }
                                },
                                onAddToQueue = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@VinylCrateView
                                    bucket.tracks.forEach { onAddToQueue(it) }
                                },
                                onLongPressItem = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@VinylCrateView
                                    if (bucket.tracks.isNotEmpty()) {
                                        holdMenuTitle = bucket.name
                                        holdMenuTracks = bucket.tracks
                                    }
                                },
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = remember(genresCrateItems, canonicalGenres, selectedTrackIds, multiSelectActive) {
                                    if (!multiSelectActive) emptySet()
                                    else genresCrateItems.mapIndexedNotNull { i, c ->
                                        val b = canonicalGenres.getOrNull(i) ?: return@mapIndexedNotNull null
                                        if (b.tracks.isNotEmpty() && b.tracks.all { it.id in selectedTrackIds }) c.id else null
                                    }.toSet()
                                },
                                onToggleSelectItem = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@VinylCrateView
                                    toggleTrackBatchSelection(bucket.tracks)
                                },
                                onEditMetadataItem = { idx ->
                                    canonicalGenres.getOrNull(idx)?.tracks?.firstOrNull()?.let { onEditMetadata(it) }
                                },
                                onScrollAutoHideChanged = onScrollAutoHideChanged,
                                onSpotlightProgressChanged = handleSpotlightProgress
                            )
                        } else {
                            val selectedGenreIds = remember(genresCrateItems, canonicalGenres, selectedTrackIds, multiSelectActive) {
                                if (!multiSelectActive) emptySet()
                                else genresCrateItems.mapIndexedNotNull { i, c ->
                                    val b = canonicalGenres.getOrNull(i) ?: return@mapIndexedNotNull null
                                    if (b.tracks.isNotEmpty() && b.tracks.all { it.id in selectedTrackIds }) c.id else null
                                }.toSet()
                            }
                            LibraryCollectionGridOrListView(
                                topContentPadding = floatingHeaderTopPadding,
                                artTileWall = libraryGridHideText,
                                items = genresCrateItems,
                                viewMode = targetMode,
                                header = {},
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = selectedGenreIds,
                                onItemClick = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    if (multiSelectActive) {
                                        toggleTrackBatchSelection(bucket.tracks)
                                    } else {
                                        filteredSubset = bucket.tracks
                                        activeFilterTitle = bucket.name
                                        activeArtistFilter = null
                                    }
                                },
                                onItemLongClick = { idx ->
                                    val bucket = canonicalGenres.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    if (bucket.tracks.isNotEmpty()) {
                                        holdMenuTitle = bucket.name
                                        holdMenuTracks = bucket.tracks
                                    }
                                }
                            )
                        }
                    }

                    // FOLDERS — respects shared viewMode (CARDS = 3D Crate, LIST / GRID_4 / GRID_3 / GRID)
                    filteredSubset == null && selectedSection == LibrarySection.FOLDERS -> {
                        if (folderCrateItems.isEmpty()) {
                            LibraryEmptyState(isScanning = isScanning, isListeningCategory = false)
                        } else if (targetMode == LibraryViewMode.CARDS) {
                            VinylCrateView(
                                items = folderCrateItems,
                                listState = foldersListState,
                                activeItemId = null,
                                reducedMotion = reducedMotion,
                                showAlphabetBubble = true,
                                onPlayItem = { idx ->
                                    val tracksInFolder = folders.getOrNull(idx)?.value ?: return@VinylCrateView
                                    if (tracksInFolder.isNotEmpty()) onPlayTracks(tracksInFolder, 0)
                                },
                                onOpenItemTracks = { idx ->
                                    val entry = folders.getOrNull(idx) ?: return@VinylCrateView
                                    filteredSubset = entry.value
                                    activeFilterTitle = entry.key.substringAfterLast('/').ifBlank { entry.key }
                                },
                                onAddToPlaylist = { idx ->
                                    val tracksInFolder = folders.getOrNull(idx)?.value ?: return@VinylCrateView
                                    addToPlaylistTracks = tracksInFolder
                                },
                                onPlayNext = { idx ->
                                    val tracksInFolder = folders.getOrNull(idx)?.value ?: return@VinylCrateView
                                    tracksInFolder.asReversed().forEach { onPlayNext(it) }
                                },
                                onAddToQueue = { idx ->
                                    val tracksInFolder = folders.getOrNull(idx)?.value ?: return@VinylCrateView
                                    tracksInFolder.forEach { onAddToQueue(it) }
                                },
                                onLongPressItem = { idx ->
                                    val entry = folders.getOrNull(idx) ?: return@VinylCrateView
                                    if (entry.value.isNotEmpty()) {
                                        holdMenuTitle = entry.key.substringAfterLast('/').ifBlank { entry.key }
                                        holdMenuTracks = entry.value
                                    }
                                },
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = remember(folderCrateItems, folders, selectedTrackIds, multiSelectActive) {
                                    if (!multiSelectActive) emptySet()
                                    else folderCrateItems.mapIndexedNotNull { i, c ->
                                        val entry = folders.getOrNull(i) ?: return@mapIndexedNotNull null
                                        if (entry.value.isNotEmpty() && entry.value.all { it.id in selectedTrackIds }) c.id else null
                                    }.toSet()
                                },
                                onToggleSelectItem = { idx ->
                                    val entry = folders.getOrNull(idx) ?: return@VinylCrateView
                                    toggleTrackBatchSelection(entry.value)
                                },
                                onEditMetadataItem = { idx ->
                                    folders.getOrNull(idx)?.value?.firstOrNull()?.let { onEditMetadata(it) }
                                },
                                onScrollAutoHideChanged = onScrollAutoHideChanged,
                                onSpotlightProgressChanged = handleSpotlightProgress
                            )
                        } else {
                            val selectedFolderIds = remember(folderCrateItems, folders, selectedTrackIds, multiSelectActive) {
                                if (!multiSelectActive) emptySet()
                                else folderCrateItems.mapIndexedNotNull { i, c ->
                                    val entry = folders.getOrNull(i) ?: return@mapIndexedNotNull null
                                    if (entry.value.isNotEmpty() && entry.value.all { it.id in selectedTrackIds }) c.id else null
                                }.toSet()
                            }
                            LibraryCollectionGridOrListView(
                                topContentPadding = floatingHeaderTopPadding,
                                artTileWall = libraryGridHideText,
                                items = folderCrateItems,
                                viewMode = targetMode,
                                header = {},
                                multiSelectActive = multiSelectActive,
                                selectedItemIds = selectedFolderIds,
                                onItemClick = { idx ->
                                    val entry = folders.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    if (multiSelectActive) {
                                        toggleTrackBatchSelection(entry.value)
                                    } else {
                                        filteredSubset = entry.value
                                        activeFilterTitle = entry.key.substringAfterLast('/').ifBlank { entry.key }
                                        activeArtistFilter = null
                                    }
                                },
                                onItemLongClick = { idx ->
                                    val entry = folders.getOrNull(idx) ?: return@LibraryCollectionGridOrListView
                                    if (entry.value.isNotEmpty()) {
                                        holdMenuTitle = entry.key.substringAfterLast('/').ifBlank { entry.key }
                                        holdMenuTracks = entry.value
                                    }
                                }
                            )
                        }
                    }

                    displayedTracks.isEmpty() -> {
                        val isListeningCategory = selectedSection == LibrarySection.RECENTLY_PLAYED || selectedSection == LibrarySection.FAVOURITES
                        LibraryEmptyState(isScanning = isScanning, isListeningCategory = isListeningCategory)
                    }

                    else -> {
                                when (targetMode) {
                                    // 3D VINYL CRATE VIEW — smooth sharedBounds flight into/out of Crate sleeves
                                    LibraryViewMode.CARDS -> {
                                        VinylCrateView(
                                            items = songCrateItems,
                                            listState = songsListState,
                                            activeItemId = currentTrackId?.let { "trk_$it" },
                                            reducedMotion = reducedMotion,
                                            showAlphabetBubble = currentSort == LibrarySort.TITLE,
                                            onPlayItem = { idx -> onPlayTracks(displayedTracks, idx) },
                                            onOpenItemTracks = null,
                                            onAddToPlaylist = { idx ->
                                                displayedTracks.getOrNull(idx)?.let { addToPlaylistTracks = listOf(it) }
                                            },
                                            onPlayNext = { idx ->
                                                displayedTracks.getOrNull(idx)?.let { onPlayNext(it) }
                                            },
                                            onAddToQueue = { idx ->
                                                displayedTracks.getOrNull(idx)?.let { onAddToQueue(it) }
                                            },
                                            onLongPressItem = { idx ->
                                                displayedTracks.getOrNull(idx)?.let { t ->
                                                    holdMenuTitle = t.title
                                                    holdMenuTracks = listOf(t)
                                                }
                                            },
                                            multiSelectActive = multiSelectActive,
                                            selectedItemIds = remember(selectedTrackIds, multiSelectActive) {
                                                if (!multiSelectActive) emptySet()
                                                else selectedTrackIds.mapTo(HashSet()) { "trk_$it" }
                                            },
                                            onToggleSelectItem = { idx ->
                                                displayedTracks.getOrNull(idx)?.let { t ->
                                                    toggleTrackBatchSelection(listOf(t))
                                                }
                                            },
                                            onEditMetadataItem = { idx ->
                                                displayedTracks.getOrNull(idx)?.let { t -> onEditMetadata(t) }
                                            },
                                            onScrollAutoHideChanged = onScrollAutoHideChanged,
                                            onSpotlightProgressChanged = handleSpotlightProgress,
                                            sharedArtModifier = { Modifier }
                                        )
                                    }

                                    // UNIFORM ALIGNED GRID VIEW — 2-col, 3-col, or 4-col with identical square tiles & smooth sharedBounds morph
                                    LibraryViewMode.GRID, LibraryViewMode.GRID_3, LibraryViewMode.GRID_4 -> {
                                        val adaptive = LocalVinylAdaptiveLayout.current
                                        val colCount = when (targetMode) {
                                            LibraryViewMode.GRID_4 -> when {
                                                adaptive.isFlipCover -> 2
                                                adaptive.isHorizontalFoldable -> 4
                                                adaptive.isTabletExpanded -> 7
                                                adaptive.isShortLandscape -> 6
                                                adaptive.isLargeTabletPortrait -> 6
                                                adaptive.isTabletPortrait -> 5
                                                adaptive.useNavRail -> 5
                                                else -> 4
                                            }
                                            LibraryViewMode.GRID_3 -> when {
                                                adaptive.isFlipCover -> 2
                                                adaptive.isHorizontalFoldable -> 4
                                                adaptive.isTabletExpanded -> 5
                                                adaptive.isShortLandscape -> 5
                                                adaptive.isTabletPortrait && adaptive.widthDp >= 840 -> 5
                                                adaptive.isTabletPortrait -> 4
                                                adaptive.useNavRail -> 4
                                                else -> 3
                                            }
                                            else -> when {
                                                adaptive.isFlipCover -> 2
                                                adaptive.isHorizontalFoldable -> 2
                                                adaptive.isTabletExpanded -> 4
                                                adaptive.isShortLandscape -> 4
                                                adaptive.isTabletPortrait && adaptive.widthDp >= 840 -> 4
                                                adaptive.isTabletPortrait -> 3
                                                adaptive.useNavRail -> 3
                                                else -> 2
                                            }
                                        }
                                        val artCorner = VinylSleeveCornerRadius
                                        val hGap = when (colCount) {
                                            4, 5, 6, 7 -> 10.dp
                                            3, 5 -> 10.dp
                                            else -> 12.dp
                                        }
                                        val vGap = when (colCount) {
                                            4, 5, 6, 7 -> 12.dp
                                            3, 5 -> 12.dp
                                            else -> 14.dp
                                        }
                                        val isArtTileWall = libraryGridHideText
                                        val tileCorner = if (isArtTileWall) 0.dp else artCorner
                                        val tileHGap = if (isArtTileWall) 1.dp else hGap
                                        val tileVGap = if (isArtTileWall) 1.dp else vGap
                                        val gridPadStart = if (isArtTileWall) 1.dp else 14.dp
                                        val gridPadEnd = if (isArtTileWall) 1.dp else 14.dp
                                        val gridRootPosRef = remember { arrayOf(Offset.Zero) }
                                        fun resolveGridTileBounds(trackId: Long): Rect? {
                                            val info = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == trackId } ?: return null
                                            val side = info.size.width.toFloat()
                                            if (side < 8f || info.size.height <= 0) return null
                                            val origin = gridRootPosRef[0]
                                            val left = origin.x + info.offset.x
                                            val top = origin.y + info.offset.y
                                            return Rect(left, top, left + side, top + side)
                                        }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .onGloballyPositioned { coords ->
                                                    gridRootPosRef[0] = coords.positionInRoot()
                                                }
                                        ) {
                                            LazyVerticalGrid(
                                                state = gridState,
                                                flingBehavior = rememberAppleFling(),
                                                columns = GridCells.Fixed(colCount),
                                                contentPadding = PaddingValues(start = gridPadStart, end = gridPadEnd, top = floatingHeaderTopPadding, bottom = if (LocalVinylAdaptiveLayout.current.useNavRail) 124.dp else 165.dp),
                                                horizontalArrangement = Arrangement.spacedBy(tileHGap),
                                                verticalArrangement = Arrangement.spacedBy(tileVGap),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .appleBouncyOverscroll()
                                            ) {
                                                val gridCount = if (usePagedList) pagedTracks.itemCount else displayedTracks.size
                                                val gridKey: (Int) -> Any = if (usePagedList) {
                                                    pagedTracks.itemKey { it.id }
                                                } else {
                                                    { i -> displayedTracks[i].id }
                                                }
                                                items(
                                                    count = gridCount,
                                                    key = gridKey,
                                                    contentType = { "track_grid_tile" }
                                                ) { idx ->
                                                    val track = (if (usePagedList) pagedTracks[idx] else displayedTracks.getOrNull(idx)) ?: return@items
                                                    val songBridge = LocalSongBridgeController.current
                                                    val sleeveSpotlight = LocalSleeveSpotlightController.current
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .combinedClickable(
                                                                interactionSource = remember { MutableInteractionSource() },
                                                                indication = null,
                                                                onClick = {
                                                                    if (multiSelectActive) {
                                                                        val next = if (track.id in selectedTrackIds) selectedTrackIds - track.id else selectedTrackIds + track.id
                                                                        selectedTrackIds = next
                                                                        if (next.isEmpty()) multiSelectActive = false
                                                                    } else {
                                                                        if (track.displaySleeveUri.isNotBlank()) {
                                                                            prefetchVinylArt(hubContext, listOf(track.displaySleeveUri), VinylArtBucket.HERO_720)
                                                                        }
                                                                        val bounds = resolveGridTileBounds(track.id)
                                                                        val safeQueue = if (displayedTracks.isNotEmpty()) displayedTracks else listOf(track)
                                                                        val playIdx = if (displayedTracks.isNotEmpty()) {
                                                                            if (usePagedList) {
                                                                                displayedTracks.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: idx.coerceIn(0, displayedTracks.lastIndex)
                                                                            } else idx.coerceIn(0, displayedTracks.lastIndex)
                                                                        } else 0
                                                                        if (sleeveSpotlight != null) {
                                                                            sleeveSpotlight.open(
                                                                                track = track,
                                                                                queue = safeQueue,
                                                                                index = playIdx,
                                                                                sourceRect = bounds,
                                                                                sourceCornerDp = tileCorner.value,
                                                                                reducedMotion = reducedMotion
                                                                            )
                                                                        } else {
                                                                            songBridge?.prime(track.displaySleeveUri, bounds, artCorner.value)
                                                                            onPlayTracks(safeQueue, playIdx)
                                                                        }
                                                                    }
                                                                },
                                                                onLongClick = {
                                                                    if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                                    val bounds = resolveGridTileBounds(track.id)
                                                                    enterSelectionMode(track.id, bounds?.center)
                                                                }
                                                            )
                                                    ) {
                                                        val tileSelected = multiSelectActive && (track.id in selectedTrackIds)
                                                        val tileAccent = LocalVinylDynamicAccent.current
                                                        val tileScale = if (multiSelectActive) {
                                                            animateFloatAsState(
                                                                targetValue = if (tileSelected) 0.955f else 1f,
                                                                animationSpec = Motion.selectionPopSpring(),
                                                                label = "gridSelectScale"
                                                            ).value
                                                        } else 1f
                                                        val tileAlpha = if (multiSelectActive) {
                                                            animateFloatAsState(
                                                                targetValue = if (!tileSelected) 0.68f else 1f,
                                                                animationSpec = tween(220, easing = FastOutSlowInEasing),
                                                                label = "gridSelectAlpha"
                                                            ).value
                                                        } else 1f
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .aspectRatio(1f)
                                                                .then(
                                                                    if (multiSelectActive && selectionRippleEpoch > 0) {
                                                                        Modifier.vinylSelectionRipple(
                                                                            itemBounds = resolveGridTileBounds(track.id),
                                                                            originCenter = selectionOriginCenter,
                                                                            rippleEpoch = selectionRippleEpoch,
                                                                            reducedMotion = reducedMotion
                                                                        )
                                                                    } else Modifier
                                                                )
                                                                .then(
                                                                    if (multiSelectActive) {
                                                                        Modifier.graphicsLayer {
                                                                            scaleX = tileScale
                                                                            scaleY = tileScale
                                                                            alpha = tileAlpha
                                                                        }
                                                                    } else Modifier
                                                                )
                                                                .then(
                                                                    if (!isArtTileWall) {
                                                                        Modifier.floatingAlbumShadow(
                                                                            cornerRadius = tileCorner,
                                                                            isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f,
                                                                            elevationScale = if (colCount >= 3) 0.62f else 0.78f
                                                                        )
                                                                    } else Modifier
                                                                )
                                                                .clip(RoundedCornerShape(tileCorner))
                                                                .background(MaterialTheme.colorScheme.surfaceVariant)
                                                                .then(
                                                                    if (tileSelected) Modifier.border(2.2.dp, tileAccent, RoundedCornerShape(tileCorner))
                                                                    else Modifier
                                                                ),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            val artMod = if (tileSelected && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                                                Modifier.fillMaxSize().blur(5.dp)
                                                            } else {
                                                                Modifier.fillMaxSize()
                                                            }
                                                            if (track.displaySleeveUri.isNotBlank()) {
                                                                val gridReq = rememberVinylArtRequest(track.displaySleeveUri, adaptiveGridArtBucket(colCount, LocalVinylAdaptiveLayout.current.widthDp), VinylArtBucket.THUMB_160)
                                                                AsyncImage(
                                                                    model = gridReq,
                                                                    contentDescription = track.title,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = artMod
                                                                )
                                                            } else {
                                                                Icon(
                                                                    Icons.Default.MusicNote,
                                                                    contentDescription = null,
                                                                    tint = tileAccent,
                                                                    modifier = Modifier.size(if (colCount >= 4) 22.dp else if (colCount == 3) 26.dp else 32.dp)
                                                                )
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
                                                                        modifier = Modifier.size(if (colCount >= 4) 30.dp else 36.dp)
                                                                    ) {
                                                                        Box(contentAlignment = Alignment.Center) {
                                                                            Icon(
                                                                                imageVector = Icons.Default.CheckCircle,
                                                                                contentDescription = "Selected",
                                                                                tint = Color.White,
                                                                                modifier = Modifier.size(if (colCount >= 4) 20.dp else 24.dp)
                                                                            )
                                                                        }
                                                                    }
                                                                }
                                                            } else if (multiSelectActive) {
                                                                Box(
                                                                    modifier = Modifier
                                                                        .align(Alignment.TopEnd)
                                                                        .padding(5.dp)
                                                                        .size(20.dp)
                                                                        .clip(CircleShape)
                                                                        .background(Color.Black.copy(alpha = 0.35f)),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.RadioButtonUnchecked,
                                                                        contentDescription = "Not selected",
                                                                        tint = Color.White.copy(alpha = 0.85f),
                                                                        modifier = Modifier.size(16.dp)
                                                                    )
                                                                }
                                                            } else if (track.id == currentTrackId) {
                                                                val badgeSize = if (isArtTileWall) {
                                                                    if (colCount >= 4) 18.dp else 22.dp
                                                                } else {
                                                                    if (colCount >= 4) 22.dp else if (colCount == 3) 26.dp else 28.dp
                                                                }
                                                                val iconSize = if (isArtTileWall) {
                                                                    if (colCount >= 4) 11.dp else 13.dp
                                                                } else {
                                                                    if (colCount >= 4) 13.dp else if (colCount == 3) 15.dp else 17.dp
                                                                }
                                                                Box(
                                                                    modifier = Modifier
                                                                        .align(Alignment.BottomEnd)
                                                                        .padding(if (isArtTileWall) 4.dp else 5.dp)
                                                                        .size(badgeSize)
                                                                        .clip(CircleShape)
                                                                        .background(tileAccent)
                                                                        .then(
                                                                            if (isArtTileWall) Modifier.border(1.dp, Color.Black.copy(alpha = 0.35f), CircleShape)
                                                                            else Modifier
                                                                        ),
                                                                    contentAlignment = Alignment.Center
                                                                ) {
                                                                    Icon(
                                                                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                                                        contentDescription = if (isPlaying) "Playing" else "Paused",
                                                                        tint = Color.White,
                                                                        modifier = Modifier.size(iconSize)
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        if (!isArtTileWall) {
                                                            Spacer(modifier = Modifier.height(if (colCount >= 4) 4.dp else 6.dp))
                                                            Text(
                                                                text = track.title,
                                                                style = when {
                                                                    colCount >= 4 -> MaterialTheme.typography.labelMedium
                                                                    colCount == 3 -> MaterialTheme.typography.bodyMedium
                                                                    else -> MaterialTheme.typography.titleMedium
                                                                },
                                                                fontWeight = if (track.id == currentTrackId) FontWeight.Bold else FontWeight.Medium,
                                                                color = if (track.id == currentTrackId) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onBackground,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                            Text(
                                                                text = track.artist,
                                                                style = if (colCount >= 4) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (displayedTracks.size > 6) {
                                                MinimalDotScrollbar(
                                                    gridState = gridState,
                                                    itemCount = displayedTracks.size,
                                                    labelForIndex = if (currentSort == LibrarySort.TITLE) { idx ->
                                                        displayedTracks.getOrNull(idx)?.let { firstIndexChar(it.title) } ?: "#"
                                                    } else null,
                                                    modifier = Modifier
                                                        .align(Alignment.CenterEnd)
                                                        .padding(top = floatingHeaderTopPadding + 8.dp, bottom = 148.dp, end = 4.dp)
                                                )
                                            }
                                        }
                                    }

                                    // LIST VIEW — Classic list with sharedBounds artwork morph & MinimalDotScrollbar
                                    LibraryViewMode.LIST -> {
                                        val artistListPartition = remember(activeArtistFilter, canonicalArtists, displayedTracks) {
                                            val bucket = activeArtistFilter?.let { name ->
                                                val key = ArtistMetadataParser.normalizeKey(name)
                                                canonicalArtists.firstOrNull { it.normalizedKey == key }
                                            }
                                            val shouldSplit = bucket != null &&
                                                bucket.primaryTracks.isNotEmpty() &&
                                                bucket.collaborationTracks.isNotEmpty()
                                            if (!shouldSplit) {
                                                Triple(false, displayedTracks, -1)
                                            } else {
                                                val primaryIds = bucket?.primaryTracks.orEmpty().mapTo(HashSet()) { it.id }
                                                val prim = displayedTracks.filter { it.id in primaryIds }
                                                val collab = displayedTracks.filter { it.id !in primaryIds }
                                                val combined = prim + collab
                                                val collabIdx = if (prim.isNotEmpty() && collab.isNotEmpty()) prim.size else -1
                                                Triple(collabIdx > 0, combined, collabIdx)
                                            }
                                        }
                                        val splitArtistSections = artistListPartition.first
                                        val orderedListTracks = artistListPartition.second
                                        val firstCollabIndex = artistListPartition.third

                                        Box(modifier = Modifier.fillMaxSize()) {
                                            LazyColumn(
                                                state = songsListState,
                                                flingBehavior = rememberAppleFling(),
                                                userScrollEnabled = !pinch.isPinching,
                                                contentPadding = PaddingValues(
                                                    start = 0.dp,
                                                    end = 0.dp,
                                                    top = floatingHeaderTopPadding,
                                                    bottom = 165.dp
                                                ),
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .appleBouncyOverscroll()
                                            ) {

                                                if (splitArtistSections && firstCollabIndex > 0) {
                                                    item(key = "artist_primary_hdr", contentType = "section_header") {
                                                        Text(
                                                            text = "Primary Songs",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 4.dp)
                                                        )
                                                    }
                                                }

                                                val usePagedListRows = usePagedList && !splitArtistSections
                                                val listRowCount = if (usePagedListRows) pagedTracks.itemCount else orderedListTracks.size
                                                val listRowKey: (Int) -> Any = if (usePagedListRows) {
                                                    pagedTracks.itemKey { it.id }
                                                } else {
                                                    { i -> orderedListTracks[i].id }
                                                }
                                                val listRowContentType: (Int) -> Any? = if (usePagedListRows) {
                                                    pagedTracks.itemContentType { "track_row" }
                                                } else {
                                                    { "track_row" }
                                                }
                                                items(
                                                    count = listRowCount,
                                                    key = listRowKey,
                                                    contentType = listRowContentType
                                                ) { idx ->
                                                    val track = (if (usePagedListRows) pagedTracks[idx] else orderedListTracks.getOrNull(idx)) ?: return@items
                                                    if (splitArtistSections && idx == firstCollabIndex) {
                                                        Text(
                                                            text = "Collaborations & Features",
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 16.dp, bottom = 4.dp)
                                                        )
                                                    }
                                                    val listSleeveSpotlight = LocalSleeveSpotlightController.current
                                                    TrackRowItem(
                                                        track = track,
                                                        isPlayingThis = track.id == currentTrackId,
                                                        isPlaybackActive = isPlaying,
                                                        multiSelectActive = multiSelectActive,
                                                        isSelected = track.id in selectedTrackIds,
                                                        rummageOffset = 0f,
                                                        rummageRotProvider = { if (reducedMotion) 0f else (listScrubVelocity * 0.0022f).coerceIn(-6f, 6f) },
                                                        onClick = {
                                                            if (multiSelectActive) {
                                                                val next = if (track.id in selectedTrackIds) selectedTrackIds - track.id else selectedTrackIds + track.id
                                                                selectedTrackIds = next
                                                                if (next.isEmpty()) multiSelectActive = false
                                                            } else {
                                                                val safeListQueue = if (orderedListTracks.isNotEmpty()) orderedListTracks else listOf(track)
                                                                val playIdx = if (orderedListTracks.isNotEmpty()) {
                                                                    if (usePagedListRows) {
                                                                        orderedListTracks.indexOfFirst { it.id == track.id }.takeIf { it >= 0 } ?: idx.coerceIn(0, orderedListTracks.lastIndex)
                                                                    } else idx.coerceIn(0, orderedListTracks.lastIndex)
                                                                } else 0
                                                                if (listSleeveSpotlight != null) {
                                                                    if (track.displaySleeveUri.isNotBlank()) {
                                                                        prefetchVinylArt(hubContext, listOf(track.displaySleeveUri), VinylArtBucket.HERO_720)
                                                                    }
                                                                    listSleeveSpotlight.open(
                                                                        track = track,
                                                                        queue = safeListQueue,
                                                                        index = playIdx,
                                                                        sourceRect = null,
                                                                        sourceCornerDp = 10f,
                                                                        reducedMotion = reducedMotion
                                                                    )
                                                                } else {
                                                                    onPlayTracks(safeListQueue, playIdx)
                                                                }
                                                            }
                                                        },
                                                        onLongClick = {
                                                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            enterSelectionMode(track.id, null)
                                                        },
                                                        onLongClickWithCenter = { originCenter ->
                                                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                            enterSelectionMode(track.id, originCenter)
                                                        },
                                                        selectionOriginCenter = selectionOriginCenter,
                                                        selectionRippleEpoch = selectionRippleEpoch,
                                                        reducedMotion = reducedMotion,
                                                        onPlayNext = { onPlayNext(track) },
                                                        onAddToQueue = { onAddToQueue(track) },
                                                        onAddToPlaylist = { addToPlaylistTracks = listOf(track) },
                                                        onToggleFavourite = { onToggleFavourite(track) },
                                                        onEditArtwork = { onEditArtwork(track) },
                                                        onEditMetadata = { onEditMetadata(track) },
                                                        onViewInfo = { audioInfoTrack = track },
                                                        onViewLyrics = { onOpenLyricsForTrack(track) },
                                                        onDelete = {
                                                            deleteConfirmTitle = track.title
                                                            deleteConfirmTracks = listOf(track)
                                                        },
                                                        modifier = Modifier
                                                            .padding(start = 14.dp, end = 14.dp)
,
                                                        artModifier = Modifier
                                                    )
                                                }
                                            }
                                            val listScrollCount = if (usePagedList) pagedTracks.itemCount else displayedTracks.size
                                            if (listScrollCount > 6) {
                                                MinimalDotScrollbar(
                                                    listState = songsListState,
                                                    itemCount = listScrollCount,
                                                    labelForIndex = if (currentSort == LibrarySort.TITLE) { idx ->
                                                        val item = if (usePagedList) pagedTracks.peek(idx) else displayedTracks.getOrNull(idx)
                                                        item?.let { firstIndexChar(it.title) } ?: "#"
                                                    } else null,
                                                    onScrubVelocityChanged = { v -> listScrubVelocity = v },
                                                    modifier = Modifier
                                                        .align(Alignment.CenterEnd)
                                                        .padding(top = floatingHeaderTopPadding + 8.dp, bottom = 148.dp, end = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                        }
                    }
                }
                }
            }
            },
            overlayContent = {
            // Pure floating transparent header overlay (live Kyant0 Liquid Glass / Haze Frosted Glass)
            if (activeRootCategory != LibraryRootCategory.PLAYLISTS && activeRootCategory != LibraryRootCategory.CLOUD) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .zIndex(4f)
                        .then(if (!isArtistHeroFullBleed) Modifier.statusBarsPadding() else Modifier)
                        .onSizeChanged { sz ->
                            if (sz.height > 0 && localSpotlightProgress <= 0.001f) {
                                crateHeaderHeightPx = sz.height.toFloat()
                            }
                        }
                        .graphicsLayer {
                            translationY = -localSpotlightProgress * 24.dp.toPx()
                            alpha = (1f - localSpotlightProgress * 1.45f).coerceIn(0f, 1f)
                        }
                ) {
                    libraryHeaderBlock(activeRootCategory, false)
                }
            }

        // Floating Glass Multi-Select Action Pill cleanly lifted above the floating Mini-Player dock (Haze & Kyant0 compatible)
        val selectAllPool = if (filteredSubset == null && selectedSection in setOf(
                LibrarySection.ALBUMS, LibrarySection.ARTISTS, LibrarySection.GENRES, LibrarySection.FOLDERS
            )
        ) allTracks else displayedTracks
        val allDisplayedIds = remember(selectAllPool) { selectAllPool.mapTo(HashSet()) { it.id } }
        val allSelected = allDisplayedIds.isNotEmpty() && selectedTrackIds.containsAll(allDisplayedIds)
        val selectedList = remember(allTracks, selectedTrackIds) {
            allTracks.filter { it.id in selectedTrackIds }
        }
        val selAdaptive = LocalVinylAdaptiveLayout.current
        AnimatedVisibility(
            visible = multiSelectActive,
            enter = slideInVertically(animationSpec = Motion.viewModeSpring()) { it / 2 } +
                fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                scaleIn(initialScale = 0.93f, animationSpec = Motion.viewModeSpring()),
            exit = slideOutVertically(animationSpec = tween(210, easing = FastOutSlowInEasing)) { it / 2 } +
                fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                scaleOut(targetScale = 0.94f, animationSpec = tween(190, easing = FastOutSlowInEasing)),
            modifier = Modifier
                .align(if (selAdaptive.useNavRail) Alignment.BottomStart else Alignment.BottomCenter)
                .zIndex(300f)
                .navigationBarsPadding()
                .padding(
                    start = 14.dp + railStartInset,
                    end = 14.dp,
                    bottom = if (selAdaptive.isShortLandscape) 72.dp else 82.dp
                )
        ) {
            QuietGlassSurface(
                shape = RoundedCornerShape(999.dp),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .then(
                        when {
                            selAdaptive.isShortLandscape -> Modifier.widthIn(max = 340.dp).fillMaxWidth()
                            selAdaptive.useNavRail -> Modifier.widthIn(max = 440.dp).fillMaxWidth()
                            selAdaptive.isTabletPortrait -> Modifier.widthIn(max = 520.dp).fillMaxWidth()
                            else -> Modifier.fillMaxWidth()
                        }
                    )
                    .height(58.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                multiSelectActive = false
                                selectedTrackIds = emptySet()
                            },
                            modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Exit selection", modifier = Modifier.size(18.dp))
                        }
                        Text(
                            text = "${selectedList.size}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = LocalVinylDynamicAccent.current,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                        Text(
                            text = "selected",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                selectedTrackIds = if (allSelected) emptySet() else allDisplayedIds
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            Text(if (allSelected) "Clear" else "All", style = MaterialTheme.typography.labelLarge)
                        }
                        IconButton(
                            onClick = {
                                selectedList.asReversed().forEach { onPlayNext(it) }
                                multiSelectActive = false
                                selectedTrackIds = emptySet()
                            },
                            enabled = selectedList.isNotEmpty(),
                            modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(Icons.Default.PlaylistPlay, contentDescription = "Play selected next", modifier = Modifier.size(20.dp))
                        }
                        IconButton(
                            onClick = {
                                selectedList.forEach { onAddToQueue(it) }
                                multiSelectActive = false
                                selectedTrackIds = emptySet()
                            },
                            enabled = selectedList.isNotEmpty(),
                            modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = "Add selected to queue", modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = {
                                selectedList.firstOrNull()?.let { target ->
                                    multiSelectActive = false
                                    selectedTrackIds = emptySet()
                                    onEditMetadata(target)
                                }
                            },
                            enabled = selectedList.isNotEmpty(),
                            modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit metadata and artwork", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = { addToPlaylistTracks = selectedList },
                            enabled = selectedList.isNotEmpty(),
                            modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add selected to playlist", modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = {
                                deleteConfirmTitle = "${selectedList.size} selected tracks"
                                deleteConfirmTracks = selectedList
                            },
                            enabled = selectedList.isNotEmpty(),
                            modifier = Modifier.size(34.dp).vinylBouncyTouch(pressedScale = 0.88f)
                        ) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete selected", tint = Color(0xFFC44536), modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

        }
            }
        )
        }
        }
        }
    }

    addToPlaylistTracks?.let { targets ->
        AddToPlaylistDialog(
            tracks = targets,
            playlists = playlists,
            onSelectPlaylist = { plId ->
                targets.forEach { t -> onAddToPlaylist(plId, t.id) }
                multiSelectActive = false
                selectedTrackIds = emptySet()
            },
            onCreatePlaylistAndAdd = { name, trks ->
                onCreatePlaylistAndAdd(name, trks)
                multiSelectActive = false
                selectedTrackIds = emptySet()
            },
            onDismiss = { addToPlaylistTracks = null }
        )
    }

    val activeAlbumObj = openedAlbumDetail
    if (activeAlbumObj != null) {
        val albTracks = remember(allTracks, activeAlbumObj.album) {
            allTracks.filter { it.album == activeAlbumObj.album }
        }
        UnifiedAlbumDetailScreen(
            albumTitle = activeAlbumObj.album,
            artistName = activeAlbumObj.artist,
            artworkUri = activeAlbumObj.sampleArtworkUri.ifBlank {
                albTracks.firstOrNull()?.displaySleeveUri.orEmpty()
            },
            tracks = albTracks,
            currentTrackId = currentTrackId,
            onBack = { openedAlbumDetail = null },
            onPlayTracks = onPlayTracks,
            onToggleFavouriteAlbum = { list ->
                list.forEach { onToggleFavourite(it) }
            },
            onAddAlbumToQueue = { list ->
                list.forEach { onAddToQueue(it) }
            },
            onHoldTrack = { tr ->
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                holdMenuTitle = tr.title
                holdMenuTracks = listOf(tr)
            },
            onHoldAlbum = { title, list ->
                if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                holdMenuTitle = title
                holdMenuTracks = list
            }
        )
    }

    editStorageKey?.let { (storageKey, originalTitle) ->
        CustomizeStorageLookDialog(
            folderKey = storageKey,
            originalTitle = originalTitle,
            onLookUpdated = { newName ->
                when (storageKey) {
                    "local_storage" -> localFolderLabel = newName
                    "cloud_storage" -> cloudStorageLabel = newName
                    else -> activeFilterTitle = newName
                }
            },
            onDismiss = { editStorageKey = null }
        )
    }

    if (showFolderFilterSheet) {
        val totalLocalBytes = remember(allTracks) { allTracks.sumOf { it.fileSizeBytes } }
        LiveFolderFilterSheet(
            folders = folders.map { (path, list) -> path to list.size },
            hiddenFolders = hiddenFolders,
            onToggleFolder = { path ->
                hiddenFolders = if (path in hiddenFolders) hiddenFolders - path else hiddenFolders + path
            },
            onShowAll = { hiddenFolders = emptySet() },
            onDismiss = { showFolderFilterSheet = false },
            skipShortTracks = skipShortTracks,
            onToggleSkipShortTracks = onToggleSkipShortTracks,
            showGridHideTextOption = activeViewMode == LibraryViewMode.GRID || activeViewMode == LibraryViewMode.GRID_3 || activeViewMode == LibraryViewMode.GRID_4,
            libraryGridHideText = libraryGridHideText,
            onToggleLibraryGridHideText = onToggleLibraryGridHideText,
            safFolderUris = safFolderUris,
            onChooseFolder = { safFolderLauncher.launch(null) },
            onRemoveSafFolder = onRemoveSafFolder,
            onRescan = {
                rescanSpinTrigger++
                onScanLibrary()
            },
            isScanning = isScanning,
            totalLocalBytes = totalLocalBytes
        )
    }

    audioInfoTrack?.let { infoTrack ->
        AudioInfoDialog(track = infoTrack, onDismiss = { audioInfoTrack = null })
    }

    holdMenuTracks?.let { targets ->
        val title = holdMenuTitle ?: targets.firstOrNull()?.title.orEmpty()
        TrackHoldMenuDialog(
            title = title,
            tracks = targets,
            onDismiss = {
                holdMenuTracks = null
                holdMenuTitle = null
            },
            onPlayNext = { targets.asReversed().forEach { onPlayNext(it) } },
            onAddToQueue = { targets.forEach { onAddToQueue(it) } },
            onAddToPlaylist = { addToPlaylistTracks = targets },
            onEditMetadata = { firstTrack -> onEditMetadata(firstTrack) },
            onEditArtwork = { firstTrack -> onEditArtwork(firstTrack) },
            onStartMultiSelect = {
                multiSelectActive = true
                selectedTrackIds = targets.mapTo(HashSet()) { it.id }
            },
            onDeleteRequest = {
                deleteConfirmTitle = title
                deleteConfirmTracks = targets
            }
        )
    }

    deleteConfirmTracks?.let { targets ->
        val label = deleteConfirmTitle ?: targets.firstOrNull()?.title.orEmpty()
        TrackDeleteConfirmDialog(
            label = label,
            tracks = targets,
            onDeleteFromLibrary = onDeleteFromLibrary,
            onDeletePermanently = onDeletePermanently,
            onDismiss = {
                deleteConfirmTracks = null
                deleteConfirmTitle = null
            }
        )
    }
}

@Composable
private fun LibraryEmptyState(
    isScanning: Boolean,
    isListeningCategory: Boolean
) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
            Text(
                text = when {
                    isScanning -> "Indexing local music..."
                    isListeningCategory -> "Play songs to update this category"
                    else -> "No songs found yet"
                },
                style = MaterialTheme.typography.titleLarge
            )
            if (!isListeningCategory) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Tap refresh above or add a folder in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun TrackRowItem(
    track: TrackEntity,
    isPlayingThis: Boolean,
    isPlaybackActive: Boolean = false,
    multiSelectActive: Boolean = false,
    isSelected: Boolean = false,
    rummageOffset: Float,
    rummageRotProvider: () -> Float = { 0f },
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onLongClickWithCenter: ((Offset?) -> Unit)? = null,
    selectionOriginCenter: Offset? = null,
    selectionRippleEpoch: Int = 0,
    reducedMotion: Boolean = false,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onToggleFavourite: () -> Unit,
    onEditArtwork: () -> Unit,
    onEditMetadata: () -> Unit,
    onViewInfo: () -> Unit,
    onViewLyrics: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    artModifier: Modifier = Modifier
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var menuMounted by remember(track.id) { mutableStateOf(false) }
    val rowContext = LocalContext.current
    val songBridge = LocalSongBridgeController.current
    val thumbCoordsRef = remember(track.id) { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }

    val rowAccent = LocalVinylDynamicAccent.current
    val rowSelected = multiSelectActive && isSelected
    val rowScale = if (multiSelectActive) {
        animateFloatAsState(
            targetValue = if (rowSelected) 0.97f else 1f,
            animationSpec = Motion.selectionPopSpring(),
            label = "rowSelectScale"
        ).value
    } else 1f
    val rowAlpha = if (multiSelectActive) {
        animateFloatAsState(
            targetValue = if (!rowSelected) 0.68f else 1f,
            animationSpec = tween(220, easing = FastOutSlowInEasing),
            label = "rowSelectAlpha"
        ).value
    } else 1f
    val checkScale = if (multiSelectActive) {
        animateFloatAsState(
            targetValue = if (rowSelected) 1f else 0.88f,
            animationSpec = Motion.selectionPopSpring(),
            label = "rowCheckScale"
        ).value
    } else 0.6f
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (multiSelectActive && selectionRippleEpoch > 0) {
                    Modifier.vinylSelectionRipple(
                        itemBounds = thumbCoordsRef[0]?.takeIf { it.isAttached }?.boundsInRoot(),
                        originCenter = selectionOriginCenter,
                        rippleEpoch = selectionRippleEpoch,
                        reducedMotion = reducedMotion
                    )
                } else Modifier
            )
            .then(
                if (multiSelectActive) {
                    Modifier.graphicsLayer {
                        scaleX = rowScale
                        scaleY = rowScale
                        alpha = rowAlpha
                    }
                } else Modifier
            )
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (rowSelected) {
                    Modifier
                        .background(rowAccent.copy(alpha = 0.14f))
                        .border(1.25.dp, rowAccent.copy(alpha = 0.65f), RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .combinedClickable(
                onClick = {
                    if (!multiSelectActive) {
                        if (track.displaySleeveUri.isNotBlank()) {
                            prefetchVinylArt(rowContext, listOf(track.displaySleeveUri), VinylArtBucket.HERO_720)
                        }
                        val bounds = thumbCoordsRef[0]?.takeIf { it.isAttached }?.boundsInRoot()
                        songBridge?.prime(track.displaySleeveUri, bounds, 6f)
                    }
                    onClick()
                },
                onLongClick = {
                    if (onLongClickWithCenter != null) {
                        val bounds = thumbCoordsRef[0]?.takeIf { it.isAttached }?.boundsInRoot()
                        onLongClickWithCenter(bounds?.center)
                    } else {
                        onLongClick()
                    }
                }
            )
            .padding(horizontal = if (rowSelected) 8.dp else 0.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SleeveThumbnail(
            uri = track.displaySleeveUri,
            rummageOffset = rummageOffset,
            rummageRotProvider = rummageRotProvider,
            isCurrentTrack = isPlayingThis && !multiSelectActive,
            isPlaying = isPlaybackActive,
            modifier = artModifier.onGloballyPositioned { coords ->
                thumbCoordsRef[0] = coords
            }
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isPlayingThis) FontWeight.Bold else FontWeight.Medium,
                color = if (isPlayingThis) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${track.artist} · ${track.album}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (multiSelectActive) {
            Icon(
                imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                contentDescription = if (isSelected) "Selected" else "Not selected",
                tint = if (isSelected) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer {
                        scaleX = checkScale
                        scaleY = checkScale
                    }
            )
        } else if (track.isFavourite) {
            Icon(
                imageVector = Icons.Default.Favorite,
                contentDescription = "Favourite",
                tint = LocalVinylDynamicAccent.current,
                modifier = Modifier
                    .padding(end = 4.dp)
                    .size(16.dp)
            )
        }
        Text(
            text = formatDurationMs(track.durationMs),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val menuCoordsRef = remember(track.id) { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
        var trackMenuAnchor by remember { mutableStateOf<Rect?>(null) }
        Box {
            IconButton(
                onClick = {
                    trackMenuAnchor = menuCoordsRef[0]?.takeIf { it.isAttached }?.boundsInRoot()
                    menuMounted = true
                    menuExpanded = true
                },
                modifier = Modifier
                    .size(34.dp)
                    .onGloballyPositioned { coords -> menuCoordsRef[0] = coords }
            ) {
                Icon(Icons.Default.MoreVert, contentDescription = "Track options", modifier = Modifier.size(18.dp))
            }
            if (menuMounted || menuExpanded) {
                QuietGlassDropdownPanel(
                    expanded = menuExpanded,
                    anchorBounds = trackMenuAnchor,
                    onDismissRequest = { menuExpanded = false },
                    menuWidth = 212.dp,
                    alignEnd = true
                ) {
                    QuietGlassMenuRow(label = "Play", onClick = { menuExpanded = false; onClick() })
                    QuietGlassMenuRow(label = "Play Next", onClick = { menuExpanded = false; onPlayNext() })
                    QuietGlassMenuRow(label = "Add to Queue", onClick = { menuExpanded = false; onAddToQueue() })
                    QuietGlassMenuRow(label = "Add to Playlist", onClick = { menuExpanded = false; onAddToPlaylist() })
                    QuietGlassMenuRow(
                        label = if (track.isFavourite) "Remove Favourite" else "Favourite",
                        onClick = { menuExpanded = false; onToggleFavourite() }
                    )
                    QuietGlassMenuRow(label = "Edit Sleeve Artwork", onClick = { menuExpanded = false; onEditArtwork() })
                    QuietGlassMenuRow(label = "Edit Metadata", onClick = { menuExpanded = false; onEditMetadata() })
                    QuietGlassMenuRow(label = "Audio Info", onClick = { menuExpanded = false; onViewInfo() })
                    QuietGlassMenuRow(label = "View Lyrics", onClick = { menuExpanded = false; onViewLyrics() })
                    QuietGlassMenuRow(
                        label = "Delete",
                        textColor = Color(0xFFC44536),
                        onClick = { menuExpanded = false; onDelete() }
                    )
                }
            }
        }
    }
}

@Composable
private fun SleeveThumbnail(
    uri: String,
    rummageOffset: Float,
    rummageRotProvider: () -> Float = { 0f },
    isCurrentTrack: Boolean = false,
    isPlaying: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .graphicsLayer {
                translationX = rummageOffset
                rotationZ = rummageRotProvider()
            }
            .floatingAlbumShadow(
                cornerRadius = VinylSleeveCornerRadius,
                isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f,
                elevationScale = 0.72f
            )
            .clip(VinylSleeveShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (uri.isNotBlank()) {
            AsyncImage(
                model = rememberVinylArtRequest(uri, VinylArtBucket.THUMB_160),
                contentDescription = "Track artwork",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        if (isCurrentTrack) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.40f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(22.dp)
                        .clip(CircleShape)
                        .background(LocalVinylDynamicAccent.current),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = if (isPlaying) "Playing" else "Paused",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}


@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LibraryCollectionGridOrListView(
    items: List<CrateRecordItem>,
    viewMode: LibraryViewMode,
    header: @Composable () -> Unit,
    topContentPadding: Dp = 0.dp,
    artTileWall: Boolean = false,
    useMonogramFallback: Boolean = false,
    multiSelectActive: Boolean = false,
    selectedItemIds: Set<String> = emptySet(),
    onVisibleRangeChanged: ((Int, Int) -> Unit)? = null,
    onItemClick: (Int) -> Unit,
    onItemLongClick: (Int) -> Unit
) {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colCtx = LocalContext.current
    if (viewMode == LibraryViewMode.LIST) {
        val colListState = rememberLazyListState()
        LaunchedEffect(colListState, items) {
            if (items.isNotEmpty()) {
                snapshotFlow {
                    val info = colListState.layoutInfo.visibleItemsInfo
                    (info.firstOrNull()?.index ?: 0) to (info.lastOrNull()?.index ?: 0)
                }.collect { (firstIdx, lastIdx) ->
                    onVisibleRangeChanged?.invoke((firstIdx - 1).coerceAtLeast(0), (lastIdx - 1).coerceAtLeast(0))
                    val start = (firstIdx - 8).coerceAtLeast(0)
                    val end = (lastIdx + 12).coerceAtMost(items.size)
                    if (start < end) {
                        prefetchVinylArt(
                            colCtx,
                            items.subList(start, end).map { it.artworkUri },
                            VinylArtBucket.THUMB_160,
                            scopeKey = "library_collection"
                        )
                    }
                }
            }
        }
        LazyColumn(
            state = colListState,
            flingBehavior = rememberAppleFling(),
            contentPadding = PaddingValues(top = topContentPadding, bottom = 165.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "col_list_header") { header() }
            itemsIndexed(items, key = { _, item -> "col_list_${item.id}" }) { idx, item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .combinedClickable(
                            onClick = { onItemClick(idx) },
                            onLongClick = { onItemLongClick(idx) }
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CollectionArtworkThumb(
                        item = item,
                        useMonogramFallback = useMonogramFallback,
                        isDark = isDark,
                        multiSelectActive = multiSelectActive,
                        isSelected = item.id in selectedItemIds,
                        artBucket = VinylArtBucket.THUMB_160,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.title,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    } else {
        val screenWidthDp = LocalConfiguration.current.screenWidthDp
        val isWideScreen = screenWidthDp >= 600
        val colCount = when (viewMode) {
            LibraryViewMode.GRID_4 -> if (isWideScreen) 6 else 4
            LibraryViewMode.GRID_3 -> if (isWideScreen) 5 else 3
            else -> if (isWideScreen) 3 else 2
        }
        val hGap = when (colCount) {
            4, 5, 6, 7 -> 10.dp
            3, 5 -> 10.dp
            else -> 12.dp
        }
        val vGap = when (colCount) {
            4, 5, 6, 7 -> 12.dp
            3, 5 -> 12.dp
            else -> 14.dp
        }
        val colGridState = rememberLazyGridState()
        val colGridBucket = adaptiveGridArtBucket(colCount, LocalVinylAdaptiveLayout.current.widthDp)
        LaunchedEffect(colGridState, items, colGridBucket) {
            if (items.isNotEmpty()) {
                snapshotFlow {
                    val info = colGridState.layoutInfo.visibleItemsInfo
                    (info.firstOrNull()?.index ?: 0) to (info.lastOrNull()?.index ?: 0)
                }.collect { (firstIdx, lastIdx) ->
                    onVisibleRangeChanged?.invoke((firstIdx - 1).coerceAtLeast(0), (lastIdx - 1).coerceAtLeast(0))
                    val start = (firstIdx - 10).coerceAtLeast(0)
                    val end = (lastIdx + 14).coerceAtMost(items.size)
                    if (start < end) {
                        prefetchVinylArt(
                            colCtx,
                            items.subList(start, end).map { it.artworkUri },
                            colGridBucket,
                            scopeKey = "library_collection"
                        )
                    }
                }
            }
        }
        val colPadStart = if (artTileWall) 1.dp else 18.dp
        val colPadEnd = if (artTileWall) 1.dp else 24.dp
        val colHGap = if (artTileWall) 1.dp else hGap
        val colVGap = if (artTileWall) 1.dp else vGap
        LazyVerticalGrid(
            state = colGridState,
            flingBehavior = rememberAppleFling(),
            columns = GridCells.Fixed(colCount),
            contentPadding = PaddingValues(start = colPadStart, end = colPadEnd, top = topContentPadding, bottom = if (LocalVinylAdaptiveLayout.current.useNavRail) 124.dp else 165.dp),
            horizontalArrangement = Arrangement.spacedBy(colHGap),
            verticalArrangement = Arrangement.spacedBy(colVGap),
            modifier = Modifier.fillMaxSize()
        ) {
            item(key = "col_grid_header", span = { GridItemSpan(maxLineSpan) }) { header() }
            itemsIndexed(items, key = { _, item -> "col_grid_${item.id}" }) { idx, item ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { onItemClick(idx) },
                            onLongClick = { onItemLongClick(idx) }
                        )
                ) {
                    CollectionArtworkThumb(
                        item = item,
                        useMonogramFallback = useMonogramFallback,
                        isDark = isDark,
                        multiSelectActive = multiSelectActive,
                        isSelected = item.id in selectedItemIds,
                        sharpCorners = artTileWall,
                        artBucket = colGridBucket,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                    )
                    if (!artTileWall) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = item.title,
                            style = if (colCount >= 4) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CollectionArtworkThumb(
    item: CrateRecordItem,
    useMonogramFallback: Boolean,
    isDark: Boolean,
    multiSelectActive: Boolean = false,
    isSelected: Boolean = false,
    sharpCorners: Boolean = false,
    artBucket: VinylArtBucket = VinylArtBucket.GRID_320,
    modifier: Modifier = Modifier
) {
    val accent = LocalVinylDynamicAccent.current
    val thumbShape = if (sharpCorners) RoundedCornerShape(0.dp) else VinylSleeveShape
    Box(
        modifier = modifier
            .then(
                if (!sharpCorners) {
                    Modifier.floatingAlbumShadow(
                        cornerRadius = VinylSleeveCornerRadius,
                        isDark = isDark,
                        elevationScale = 0.72f
                    )
                } else Modifier
            )
            .clip(thumbShape)
            .then(
                if (multiSelectActive && isSelected) {
                    Modifier.border(2.dp, accent, thumbShape)
                } else Modifier
            )
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (item.artworkUri.isNotBlank()) {
            AsyncImage(
                model = rememberVinylArtRequest(item.artworkUri, artBucket, VinylArtBucket.THUMB_160),
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                modifier = Modifier.fillMaxSize()
            )
        } else if (useMonogramFallback) {
            val initials = item.title
                .split(" ", "-", "&", ",")
                .filter { it.isNotBlank() }
                .take(2)
                .joinToString("") { it.first().uppercase() }
                .ifBlank { item.title.take(2).uppercase() }
            Text(
                text = initials,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Icon(
                imageVector = if (item.isFolderStyle) Icons.Default.Folder else Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
        }
        if (multiSelectActive) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (isSelected) accent else Color.Black.copy(alpha = 0.45f))
                    .border(
                        width = 1.5.dp,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.75f),
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Default.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }
    }
}
