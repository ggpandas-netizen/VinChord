package com.vinchord.player.ui.playlists

import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.FrostedAlertDialog
import com.vinchord.player.ui.player.StageShadowTextures
import com.vinchord.player.ui.components.appleBouncyOverscroll
import com.vinchord.player.ui.components.rememberAppleFling
import com.vinchord.player.ui.player.drawCachedSleeveShadow
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.rememberCoroutineScope
import com.vinchord.player.audio.blend.BeatWeaveAutoMixEngine
import com.vinchord.player.audio.blend.BlendSettings
import com.vinchord.player.audio.blend.PlaylistMixProgress
import com.vinchord.player.audio.blend.TransitionStyle
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import com.vinchord.player.ui.theme.LocalVinylRailStartInset
import com.vinchord.player.ui.theme.VinylSleeveShape
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.ui.draw.alpha
import com.vinchord.player.cloud.CloudTrackHelper
import androidx.compose.material.icons.filled.AutoAwesome
import com.vinchord.player.ui.components.RevampSectionTopChrome
import com.vinchord.player.ui.components.EditorialHeroScrollContainer
import com.vinchord.player.ui.components.QuietGlassSurface
import com.vinchord.player.ui.components.RevampGlassBackdropHost
import com.vinchord.player.ui.components.RevampSourceOption
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.ui.zIndex
import com.vinchord.player.ui.components.VinylPageHeaderSpec
import com.vinchord.player.ui.components.VinylTopBarCircleButton
import com.vinchord.player.ui.library.VinylSubPageTopBar
import com.vinchord.player.ui.theme.VinylSleeveCornerRadius
import com.vinchord.player.ui.theme.floatingAlbumShadow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.text.style.TextAlign
import com.vinchord.player.data.local.PlaylistDao
import com.vinchord.player.data.local.PlaylistEntity
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import com.vinchord.player.ui.components.VinylDragHandle
import com.vinchord.player.ui.components.rememberVinylReorderState
import com.vinchord.player.ui.components.vinylReorderableRow
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.ui.components.MinimalDotScrollbar
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.VinylCardboard
import com.vinchord.player.ui.theme.formatDurationMs
import coil3.compose.AsyncImage
import kotlin.math.absoluteValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import com.vinchord.player.ui.player.LocalSongBridgeController
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.rememberVinylArtRequest

@Composable
fun PlaylistsScreen(
    playlists: List<PlaylistEntity>,
    favouriteTracks: List<TrackEntity>,
    allTracks: List<TrackEntity>,
    playlistDao: PlaylistDao,
    onCreatePlaylist: (String) -> Unit,
    onRenamePlaylist: (PlaylistEntity, String) -> Unit,
    onDeletePlaylist: (PlaylistEntity) -> Unit,
    onPickPlaylistCover: (PlaylistEntity) -> Unit,
    onAddTracksToPlaylist: (Long, List<Long>) -> Unit,
    onRemoveTrackFromPlaylist: (Long, Long) -> Unit,
    onReorderTrack: (Long, List<TrackEntity>, Int, Int) -> Unit,
    profileName: String,
    profileAvatarUri: String,
    onOpenProfile: () -> Unit,
    onPlayTracks: (List<TrackEntity>, Int) -> Unit,
    onShuffleTracks: (List<TrackEntity>) -> Unit,
    onSmartDjPlayTracks: (List<TrackEntity>) -> Unit = {},
    blendSettings: BlendSettings = BlendSettings(),
    autoMixEngine: BeatWeaveAutoMixEngine? = null,
    onUpdateBlendSettings: (BlendSettings) -> Unit = {},
    onApplyPlaylistDjOrder: (Long, List<TrackEntity>) -> Unit = { _, _ -> },
    onBack: (() -> Unit)? = null,
    downloadedCloudIds: Set<Long> = emptySet(),
    enabledCloudServerNames: Set<String> = emptySet(),
    isCloudNetworkAvailable: Boolean = true
) {
    val mixScope = rememberCoroutineScope()
    var showMixDropdown by remember { mutableStateOf(false) }
    var mixScanJob by remember { mutableStateOf<Job?>(null) }
    var mixProgress by remember { mutableStateOf<PlaylistMixProgress?>(null) }
    var partyStatusMessage by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showSmartPlaylistsDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<PlaylistEntity?>(null) }
    var addSongsTarget by remember { mutableStateOf<PlaylistEntity?>(null) }

    val totalSleeves = 1 + playlists.size
    val pagerState = rememberPagerState(pageCount = { totalSleeves })
    val settledPage = pagerState.settledPage.coerceIn(0, (totalSleeves - 1).coerceAtLeast(0))
    val isFavouritesSelected = settledPage == 0
    val selectedUserPlaylist = if (!isFavouritesSelected) {
        playlists.getOrNull(settledPage - 1)
    } else {
        null
    }

    val userPlaylistTracks by (selectedUserPlaylist?.let {
        playlistDao.observeTracksForPlaylist(it.id)
    } ?: remember { kotlinx.coroutines.flow.flowOf(emptyList()) }).collectAsStateWithLifecycle(initialValue = emptyList())

    val activeTracks = if (isFavouritesSelected) favouriteTracks else userPlaylistTracks
    LaunchedEffect(settledPage) {
        mixScanJob?.cancel()
        mixScanJob = null
        mixProgress = null
        partyStatusMessage = null
    }
    val listState = rememberLazyListState()
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val density = LocalDensity.current
    val playlistsAdaptive = LocalVinylAdaptiveLayout.current

    val stageShadows = remember { StageShadowTextures.obtain() }

    val sleeveCarouselContent: @Composable (Modifier) -> Unit = { carouselMod ->
        val isDualPane = playlistsAdaptive.useDualPanePlaylists
        val maxSleeveDp = if (playlistsAdaptive.isShortLandscape) 168.dp else 234.dp
        Box(
            modifier = carouselMod,
            contentAlignment = Alignment.BottomCenter
        ) {


            HorizontalPager(
                state = pagerState,
                contentPadding = if (isDualPane) PaddingValues(start = 0.dp, end = 12.dp) else PaddingValues(horizontal = 68.dp),
                pageSpacing = if (isDualPane) 12.dp else 18.dp,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (isDualPane) 4.dp else 18.dp)
            ) { page ->
                val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
                val focus = (1f - pageOffset.coerceIn(0f, 1f))
                val scale = 0.88f + 0.12f * focus

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            alpha = 0.78f + 0.22f * focus
                        },
                    contentAlignment = if (isDualPane) Alignment.CenterStart else Alignment.Center
                ) {
                    val cardModifier = if (isDualPane) {
                        Modifier
                            .sizeIn(maxWidth = maxSleeveDp, maxHeight = maxSleeveDp)
                            .aspectRatio(1f)
                            .padding(4.dp)
                    } else {
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 4.dp, vertical = 10.dp)
                    }

                    if (!isDualPane) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val sleeveSide = minOf(size.width, size.height) - 20.dp.toPx()
                            drawCachedSleeveShadow(
                                shadows = stageShadows,
                                centerX = size.width * 0.5f,
                                centerY = size.height * 0.5f,
                                sleeveSidePx = sleeveSide.coerceAtLeast(1f),
                                lift = focus * 0.55f,
                                strength = 0.55f + 0.45f * focus,
                                tintedShadow = Color.Black,
                                isDark = isDark
                            )
                        }
                    }

                    if (page == 0) {
                        Box(
                            modifier = cardModifier
                                .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDark)
                                .clip(VinylSleeveShape)
                                .background(
                                    Brush.linearGradient(
                                        colors = listOf(Color(0xFF8E2B25), Color(0xFF421515))
                                    )
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = "Favourites",
                                tint = Color.White.copy(alpha = 0.92f),
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(if (playlistsAdaptive.isShortLandscape) 52.dp else 72.dp)
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(if (playlistsAdaptive.isShortLandscape) 10.dp else 14.dp)
                            ) {
                                Text("Favourites", style = if (playlistsAdaptive.isShortLandscape) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge, color = Color.White)
                                Text("${favouriteTracks.size} liked tracks", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.82f))
                            }
                        }
                    } else {
                        val playlist = playlists[page - 1]
                        val tracksForCover by playlistDao.observeTracksForPlaylist(playlist.id).collectAsStateWithLifecycle(initialValue = emptyList())
                        val coverUri = playlist.customCoverUri.ifBlank {
                            tracksForCover.firstOrNull { it.displaySleeveUri.isNotBlank() }?.displaySleeveUri.orEmpty()
                        }

                        Box(
                            modifier = cardModifier
                                .floatingAlbumShadow(cornerRadius = VinylSleeveCornerRadius, isDark = isDark)
                                .clip(VinylSleeveShape)
                                .background(VinylCardboard)
                        ) {
                            if (coverUri.isNotBlank()) {
                                AsyncImage(
                                    model = rememberVinylArtRequest(coverUri, VinylArtBucket.GRID_320),
                                    contentDescription = playlist.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.68f))
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(if (playlistsAdaptive.isShortLandscape) 10.dp else 14.dp)
                            ) {
                                Text(
                                    text = playlist.name,
                                    style = if (playlistsAdaptive.isShortLandscape) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${tracksForCover.size} tracks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color.White.copy(alpha = 0.8f)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val sleeveActionsRow: @Composable (Modifier) -> Unit = { rowMod ->
        val isDual = playlistsAdaptive.useDualPanePlaylists
        Column(
            modifier = rowMod,
            horizontalAlignment = Alignment.Start
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.Start),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val playableActiveTracks = remember(activeTracks, enabledCloudServerNames, downloadedCloudIds, isCloudNetworkAvailable) {
                    activeTracks.filter {
                        CloudTrackHelper.isTrackPlayable(it, enabledCloudServerNames, downloadedCloudIds, isCloudNetworkAvailable)
                    }
                }

                if (activeTracks.size >= 2) {
                    val accent = LocalVinylDynamicAccent.current
                    val mixChipLabel = when {
                        mixProgress != null -> "Mixing..."
                        blendSettings.enabled && blendSettings.style == TransitionStyle.DJ_SEAMLESS_BLEND -> "DJ Mix"
                        blendSettings.enabled && blendSettings.style == TransitionStyle.CROSSFADE -> "Crossfade"
                        else -> "Mix"
                    }
                    Box {
                        OutlinedButton(
                            onClick = { showMixDropdown = true },
                            contentPadding = if (isDual) PaddingValues(horizontal = 10.dp, vertical = 6.dp) else PaddingValues(horizontal = 12.dp, vertical = 10.dp), modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                        ) {
                            Icon(
                                Icons.Default.GraphicEq,
                                contentDescription = "DJ Mix & Crossfade",
                                tint = if (blendSettings.enabled) accent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = mixChipLabel,
                                color = if (blendSettings.enabled) accent else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                softWrap = false
                            )
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = if (blendSettings.enabled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        DropdownMenu(
                            expanded = showMixDropdown,
                            onDismissRequest = { showMixDropdown = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("AutoMix DJ (Party Sort)", fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "Reads every song, matches BPM & Key, sorts for smooth party flow",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.GraphicEq,
                                        contentDescription = null,
                                        tint = accent
                                    )
                                },
                                trailingIcon = if (blendSettings.enabled && blendSettings.style == TransitionStyle.DJ_SEAMLESS_BLEND) {
                                    { Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = {
                                    showMixDropdown = false
                                    onUpdateBlendSettings(
                                        blendSettings.copy(enabled = true, style = TransitionStyle.DJ_SEAMLESS_BLEND)
                                    )
                                    val engine = autoMixEngine
                                    val snapshotTracks = activeTracks.toList()
                                    val plId = selectedUserPlaylist?.id
                                    if (engine != null && snapshotTracks.size >= 2) {
                                        mixScanJob?.cancel()
                                        partyStatusMessage = null
                                        mixProgress = PlaylistMixProgress(completed = 0, total = snapshotTracks.size)
                                        mixScanJob = mixScope.launch {
                                            val result = engine.analyzeAndSortPlaylistForParty(
                                                tracks = snapshotTracks
                                            ) { prog ->
                                                mixProgress = prog
                                            }
                                            mixProgress = null
                                            if (plId != null) {
                                                onApplyPlaylistDjOrder(plId, result.orderedTracks)
                                            }
                                            partyStatusMessage = "Party Mix ready · ${result.orderedTracks.size} songs sorted (${result.beatMatchedTransitions}/${result.totalTransitions} beat-locked)"
                                            onPlayTracks(result.orderedTracks, 0)
                                        }
                                    } else {
                                        onSmartDjPlayTracks(snapshotTracks)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Crossfade", fontWeight = FontWeight.Medium)
                                        Text(
                                            "Smooth overlap in original playlist order",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                trailingIcon = if (blendSettings.enabled && blendSettings.style == TransitionStyle.CROSSFADE) {
                                    { Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = {
                                    showMixDropdown = false
                                    mixScanJob?.cancel()
                                    mixProgress = null
                                    partyStatusMessage = null
                                    onUpdateBlendSettings(
                                        blendSettings.copy(enabled = true, style = TransitionStyle.CROSSFADE)
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Column {
                                        Text("Off (Gapless)", fontWeight = FontWeight.Medium)
                                        Text(
                                            "Standard gapless playback",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                },
                                trailingIcon = if (!blendSettings.enabled) {
                                    { Icon(Icons.Default.Check, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp)) }
                                } else null,
                                onClick = {
                                    showMixDropdown = false
                                    mixScanJob?.cancel()
                                    mixProgress = null
                                    partyStatusMessage = null
                                    onUpdateBlendSettings(blendSettings.copy(enabled = false))
                                }
                            )
                        }
                    }
                }
            }
            if (!isDual && selectedUserPlaylist != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = { addSongsTarget = selectedUserPlaylist },
                        modifier = Modifier.size(40.dp).vinylBouncyTouch(pressedScale = 0.88f)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Add songs to playlist")
                    }
                    IconButton(
                        onClick = { editTarget = selectedUserPlaylist },
                        modifier = Modifier.size(40.dp).vinylBouncyTouch(pressedScale = 0.88f)
                    ) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit playlist")
                    }
                    IconButton(
                        onClick = { onDeletePlaylist(selectedUserPlaylist) },
                        modifier = Modifier.size(40.dp).vinylBouncyTouch(pressedScale = 0.88f)
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete playlist")
                    }
                }
            }
            AnimatedVisibility(visible = mixProgress != null || partyStatusMessage != null) {
                val accent = LocalVinylDynamicAccent.current
                val prog = mixProgress
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    if (prog != null) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val detail = buildString {
                                    append("Analyzing party flow · ${prog.completed}/${prog.total}")
                                    if (prog.lastBpm > 0) append(" · ${prog.lastBpm} BPM")
                                    if (prog.lastKey.isNotEmpty()) append(" · ${prog.lastKey}")
                                }
                                Text(
                                    text = detail,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        mixScanJob?.cancel()
                                        mixScanJob = null
                                        mixProgress = null
                                    },
                                    modifier = Modifier.size(22.dp).vinylBouncyTouch(pressedScale = 0.88f)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "Cancel analysis", modifier = Modifier.size(16.dp))
                                }
                            }
                            if (prog.currentTitle.isNotBlank()) {
                                Text(
                                    text = prog.currentTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val frac = if (prog.total > 0) (prog.completed.toFloat() / prog.total.toFloat()).coerceIn(0f, 1f) else 0f
                            LinearProgressIndicator(
                                progress = { frac },
                                color = accent,
                                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(4.dp))
                            )
                        }
                    } else if (partyStatusMessage != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.GraphicEq, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                            Text(
                                text = partyStatusMessage.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
            if (isDual && selectedUserPlaylist != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    IconButton(onClick = { addSongsTarget = selectedUserPlaylist }, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(Icons.Default.Add, contentDescription = "Add songs to playlist", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { editTarget = selectedUserPlaylist }, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit playlist", modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onDeletePlaylist(selectedUserPlaylist) }, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete playlist", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }

    val trackListContent: @Composable (Modifier, (@Composable () -> Unit)?) -> Unit = { listBoxMod, heroHeader ->
        Box(modifier = listBoxMod) {
            val livePlaylistTracks = remember { mutableStateListOf<TrackEntity>() }
            val plReorderState = rememberVinylReorderState(
                listState = listState,
                itemCount = livePlaylistTracks.size,
                indexOffset = if (heroHeader != null) 1 else 0,
                onMove = { from, to ->
                    if (from in livePlaylistTracks.indices && to in livePlaylistTracks.indices && from != to) {
                        val moved = livePlaylistTracks.removeAt(from)
                        livePlaylistTracks.add(to, moved)
                    }
                },
                onDragEnd = { startIdx, endIdx ->
                    if (startIdx != endIdx) {
                        selectedUserPlaylist?.let { sp ->
                            onReorderTrack(sp.id, activeTracks, startIdx, endIdx)
                        }
                    }
                }
            )
            LaunchedEffect(activeTracks, plReorderState.draggingItemKey) {
                if (plReorderState.draggingItemKey == null) {
                    livePlaylistTracks.clear()
                    livePlaylistTracks.addAll(activeTracks)
                }
            }
            LazyColumn(
                flingBehavior = rememberAppleFling(),
                state = listState,
                contentPadding = PaddingValues(
                    start = if (playlistsAdaptive.useDualPanePlaylists) 4.dp else 14.dp,
                    end = 14.dp,
                    bottom = if (playlistsAdaptive.useNavRail) 124.dp else 165.dp
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .appleBouncyOverscroll()
            ) {
                if (heroHeader != null) {
                    item(key = "pl_hero_header_$settledPage") {
                        heroHeader()
                    }
                }
                if (livePlaylistTracks.isEmpty()) {
                    item(key = "pl_empty_$settledPage") {
                        Text(
                            text = if (isFavouritesSelected) {
                                "Tap the heart icon on any song to automatically collect it in your Favourites sleeve."
                            } else {
                                "This sleeve is empty. Tap + to add songs right away."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 16.dp)
                        )
                    }
                } else {
                    itemsIndexed(livePlaylistTracks, key = { idx, t -> "pl_${settledPage}_${idx}_${t.id}" }) { idx, track ->
                        val itemKey = "pl_${settledPage}_${track.id}"
                        val isBeingDragged = plReorderState.isDragging(itemKey)
                        val plSongBridge = LocalSongBridgeController.current
                        val plRowBoundsRef = remember(track.id) { arrayOfNulls<Rect>(1) }
                        val isCloudTrack = CloudTrackHelper.isCloudTrack(track)
                        val isCachedCloud = isCloudTrack && track.id in downloadedCloudIds
                        val isRowPlayable = CloudTrackHelper.isTrackPlayable(
                            track = track,
                            enabledServerNames = enabledCloudServerNames,
                            downloadedIds = downloadedCloudIds,
                            isNetworkAvailable = isCloudNetworkAvailable
                        )
                        Row(
                            modifier = Modifier
                                .then(
                                    if (!isBeingDragged) {
                                        Modifier.animateItem(
                                            fadeInSpec = null,
                                            placementSpec = spring(
                                                dampingRatio = Spring.DampingRatioNoBouncy,
                                                stiffness = Spring.StiffnessMediumLow
                                            ),
                                            fadeOutSpec = null
                                        )
                                    } else {
                                        Modifier
                                    }
                                )
                                .fillMaxWidth()
                                .alpha(if (isRowPlayable) 1f else 0.42f)
                                .vinylReorderableRow(plReorderState, itemKey)
                                .onGloballyPositioned { coords ->
                                    if (coords.isAttached) {
                                        val b = coords.boundsInRoot()
                                        val sq = b.height.coerceAtLeast(48f)
                                        plRowBoundsRef[0] = Rect(b.left, b.top, b.left + sq, b.top + sq)
                                    }
                                }
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(enabled = isRowPlayable) {
                                    val filtered = CloudTrackHelper.filterPlayableQueue(
                                        tracks = livePlaylistTracks.toList(),
                                        startIndex = idx,
                                        enabledServerNames = enabledCloudServerNames,
                                        downloadedIds = downloadedCloudIds,
                                        isNetworkAvailable = isCloudNetworkAvailable
                                    )
                                    if (filtered != null) {
                                        plSongBridge?.prime(track.displaySleeveUri, plRowBoundsRef[0], 6f)
                                        onPlayTracks(filtered.first, filtered.second)
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val subSuffix = when {
                                    !isRowPlayable -> " · Cloud disconnected"
                                    isCachedCloud -> " · Cached"
                                    else -> ""
                                }
                                Text(
                                    text = "${track.artist} · ${formatDurationMs(track.durationMs)}$subSuffix",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isRowPlayable) {
                                Icon(
                                    imageVector = Icons.Default.CloudOff,
                                    contentDescription = "Cloud disconnected",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 6.dp).size(16.dp)
                                )
                            } else if (isCachedCloud) {
                                Icon(
                                    imageVector = Icons.Default.CloudDone,
                                    contentDescription = "Downloaded for offline",
                                    tint = LocalVinylDynamicAccent.current,
                                    modifier = Modifier.padding(end = 6.dp).size(16.dp)
                                )
                            }
                            if (selectedUserPlaylist != null) {
                                IconButton(onClick = { onRemoveTrackFromPlaylist(selectedUserPlaylist.id, track.id) }, modifier = Modifier.size(32.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Remove from playlist", modifier = Modifier.size(18.dp))
                                }
                                VinylDragHandle(
                                    state = plReorderState,
                                    itemKey = itemKey,
                                    currentIndex = idx,
                                    rowHeightPx = with(density) { 60.dp.toPx() }
                                )
                            } else {
                                Icon(Icons.Default.Favorite, contentDescription = null, tint = LocalVinylDynamicAccent.current, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            if (activeTracks.size > 5) {
                MinimalDotScrollbar(
                    listState = listState,
                    itemCount = activeTracks.size,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(top = 8.dp, bottom = if (playlistsAdaptive.useNavRail) 100.dp else 148.dp, end = 4.dp)
                )
            }
        }
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.fillMaxSize()
    ) {
        val railStartInset = LocalVinylRailStartInset.current
        val statusBarTopDp = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        val activePlaylistTitle = if (isFavouritesSelected) "Favourites" else selectedUserPlaylist?.name?.ifBlank { "Playlists" } ?: "Playlists"
        val playlistHeroArtworkUri = remember(isFavouritesSelected, selectedUserPlaylist?.customCoverUri, activeTracks) {
            if (selectedUserPlaylist != null) {
                selectedUserPlaylist.customCoverUri.ifBlank {
                    activeTracks.firstOrNull { it.displaySleeveUri.isNotBlank() }?.displaySleeveUri.orEmpty()
                }
            } else {
                activeTracks.firstOrNull { it.displaySleeveUri.isNotBlank() }?.displaySleeveUri.orEmpty()
            }
        }
        val playlistSourceOptions = remember(playlists, settledPage) {
            buildList {
                add(
                    RevampSourceOption(
                        id = "fav_0",
                        label = "Favourites",
                        icon = Icons.Default.Favorite,
                        isSelected = settledPage == 0,
                        onSelect = { mixScope.launch { pagerState.animateScrollToPage(0) } }
                    )
                )
                playlists.forEachIndexed { idx, pl ->
                    val pageIdx = idx + 1
                    add(
                        RevampSourceOption(
                            id = "pl_${pl.id}",
                            label = pl.name.ifBlank { "Playlist ${idx + 1}" },
                            icon = Icons.Default.QueueMusic,
                            isSelected = settledPage == pageIdx,
                            onSelect = { mixScope.launch { pagerState.animateScrollToPage(pageIdx) } }
                        )
                    )
                }
            }
        }
        val usePhoneHeroView = !playlistsAdaptive.isTabletPortrait && !playlistsAdaptive.useDualPanePlaylists
        if (usePhoneHeroView) {
            val heroSurfaceBg = MaterialTheme.colorScheme.background
            val heroAccent = LocalVinylDynamicAccent.current
            val playIconOnAccent = if (heroAccent.luminance() > 0.48f) Color(0xFF101014) else Color.White
            EditorialHeroScrollContainer(
                listState = listState,
                heroArtworkUri = playlistHeroArtworkUri,
                heroContentDescription = activePlaylistTitle,
                heroAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = railStartInset),
                heroFallbackContent = {
                    if (isFavouritesSelected) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color(0xFF8C2528),
                                            Color(0xFF471216),
                                            heroSurfaceBg
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.86f),
                                modifier = Modifier
                                    .padding(top = 152.dp)
                                    .size(76.dp)
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            heroAccent.copy(alpha = 0.30f),
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                            heroSurfaceBg
                                        )
                                    )
                                ),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = heroAccent.copy(alpha = 0.78f),
                                modifier = Modifier
                                    .padding(top = 152.dp)
                                    .size(76.dp)
                            )
                        }
                    }
                },
                overlayTopChrome = {
                    // Only Back + centered Playlist Name switcher pill at the top
                    RevampSectionTopChrome(
                        title = activePlaylistTitle,
                        onBack = onBack,
                        sourceOptions = playlistSourceOptions,
                        showSearch = false,
                        showActionRow = false,
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .zIndex(4f)
                            .statusBarsPadding()
                            .padding(top = 8.dp)
                    )
                },
                scrollingContent = {
                    trackListContent(
                        Modifier.fillMaxSize(),
                        {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Spacer(modifier = Modifier.height(312.dp))
                                Text(
                                    text = activePlaylistTitle,
                                    fontFamily = LocalVinylFontRoles.current.title,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 26.sp,
                                    lineHeight = 31.sp,
                                    textAlign = TextAlign.Center,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.padding(horizontal = 16.dp)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "${activeTracks.size} ${if (activeTracks.size == 1) "song" else "songs"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(16.dp))
                                // Center-aligned playlist action buttons directly under the hero in live glass
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    QuietGlassSurface(
                                        shape = CircleShape,
                                        shadowElevation = 5.dp,
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .vinylBouncyTouch(pressedScale = 0.90f)
                                            .clickable { showSmartPlaylistsDialog = true }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = "Smart Playlists",
                                            tint = heroAccent,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    QuietGlassSurface(
                                        shape = CircleShape,
                                        shadowElevation = 5.dp,
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .vinylBouncyTouch(pressedScale = 0.90f)
                                            .clickable { showCreateDialog = true }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Add,
                                            contentDescription = "New Playlist",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(21.dp)
                                        )
                                    }
                                    QuietGlassSurface(
                                        shape = CircleShape,
                                        shadowElevation = 5.dp,
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .vinylBouncyTouch(pressedScale = 0.90f)
                                            .clickable(enabled = activeTracks.isNotEmpty()) {
                                                if (activeTracks.isNotEmpty()) onShuffleTracks(activeTracks)
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Shuffle,
                                            contentDescription = "Shuffle playlist",
                                            tint = if (activeTracks.isNotEmpty()) heroAccent else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    QuietGlassSurface(
                                        shape = CircleShape,
                                        shadowElevation = 6.dp,
                                        tintColor = heroAccent.copy(alpha = if (activeTracks.isNotEmpty()) 0.84f else 0.34f),
                                        fallbackColor = heroAccent.copy(alpha = if (activeTracks.isNotEmpty()) 0.92f else 0.38f),
                                        borderColor = Color.White.copy(alpha = if (activeTracks.isNotEmpty()) 0.32f else 0.14f),
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .vinylBouncyTouch(pressedScale = 0.90f)
                                            .clickable(enabled = activeTracks.isNotEmpty()) {
                                                if (activeTracks.isNotEmpty()) onPlayTracks(activeTracks, 0)
                                            }
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Play playlist",
                                            tint = playIconOnAccent.copy(alpha = if (activeTracks.isNotEmpty()) 1f else 0.5f),
                                            modifier = Modifier.size(23.dp)
                                        )
                                    }
                                }
                                if (selectedUserPlaylist != null || activeTracks.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(10.dp))
                                    sleeveActionsRow(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 4.dp)
                                    )
                                }
                            }
                        }
                    )
                }
            )
        } else RevampGlassBackdropHost(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = railStartInset),
            backdropContent = {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = statusBarTopDp + if (playlistsAdaptive.isShortLandscape) 96.dp else 108.dp)
        ) {

            if (playlistsAdaptive.isTabletPortrait) {
                // Dedicated Tablet Portrait Playlists: 1:1 square sleeve left + title/actions right, and 2-col track grid on 720dp+
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(if (playlistsAdaptive.isLargeTabletPortrait) 216.dp else 188.dp)
                    ) {
                        sleeveCarouselContent(Modifier.fillMaxSize())
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = if (isFavouritesSelected) "Favourites" else selectedUserPlaylist?.name.orEmpty(),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${activeTracks.size} ${if (activeTracks.size == 1) "track" else "tracks"}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        sleeveActionsRow(Modifier.fillMaxWidth())
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
                if (playlistsAdaptive.isLargeTabletPortrait && activeTracks.isNotEmpty()) {
                    LazyVerticalGrid(
                        flingBehavior = rememberAppleFling(),
                        columns = GridCells.Fixed(2),
                        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 168.dp),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f).fillMaxWidth().appleBouncyOverscroll()
                    ) {
                        gridItemsIndexed(activeTracks, key = { idx, t -> "tp_${settledPage}_${idx}_${t.id}" }) { idx, track ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPlayTracks(activeTracks, idx) }
                                    .padding(vertical = 8.dp, horizontal = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("${track.artist} · ${formatDurationMs(track.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                if (selectedUserPlaylist != null) {
                                    IconButton(onClick = { onRemoveTrackFromPlaylist(selectedUserPlaylist.id, track.id) }, modifier = Modifier.size(30.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                        Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Remove from playlist", modifier = Modifier.size(18.dp))
                                    }
                                } else {
                                    Icon(Icons.Default.Favorite, contentDescription = null, tint = LocalVinylDynamicAccent.current, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                } else {
                    trackListContent(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        null
                    )
                }
            } else if (playlistsAdaptive.useDualPanePlaylists) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(
                        if (playlistsAdaptive.isHorizontalFoldable) playlistsAdaptive.effectiveHingeGapDp else 20.dp
                    )
                ) {
                    Column(
                        modifier = Modifier
                            .weight(if (playlistsAdaptive.isHorizontalFoldable) 0.44f else 0.36f)
                            .fillMaxHeight()
                            .padding(top = 4.dp, bottom = if (playlistsAdaptive.isShortLandscape) 64.dp else 84.dp),
                        horizontalAlignment = Alignment.Start,
                        verticalArrangement = Arrangement.Top
                    ) {
                        sleeveCarouselContent(
                            Modifier
                                .fillMaxWidth()
                                .weight(1f, fill = false)
                                .height(if (playlistsAdaptive.isShortLandscape) 172.dp else 232.dp)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        sleeveActionsRow(Modifier.fillMaxWidth())
                    }
                    if (playlistsAdaptive.isUltraTabletLandscape && activeTracks.isNotEmpty()) {
                        LazyVerticalGrid(
                            flingBehavior = rememberAppleFling(),
                            columns = GridCells.Fixed(2),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 128.dp),
                            horizontalArrangement = Arrangement.spacedBy(20.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier
                                .weight(0.64f)
                                .fillMaxHeight()
                        ) {
                            gridItemsIndexed(activeTracks, key = { idx, t -> "ut_pl_${settledPage}_${idx}_${t.id}" }) { idx, track ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onPlayTracks(activeTracks, idx) }
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${track.artist} · ${formatDurationMs(track.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    if (selectedUserPlaylist != null) {
                                        IconButton(onClick = { onRemoveTrackFromPlaylist(selectedUserPlaylist.id, track.id) }, modifier = Modifier.size(30.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                            Icon(Icons.Default.RemoveCircleOutline, contentDescription = "Remove from playlist", modifier = Modifier.size(18.dp))
                                        }
                                    } else {
                                        Icon(Icons.Default.Favorite, contentDescription = null, tint = LocalVinylDynamicAccent.current, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    } else {
                        trackListContent(
                            Modifier
                                .weight(if (playlistsAdaptive.isHorizontalFoldable) 0.56f else 0.64f)
                                .fillMaxHeight(),
                            null
                        )
                    }
                }
            } else {
                sleeveCarouselContent(
                    Modifier
                        .fillMaxWidth()
                        .height(254.dp)
                )
                sleeveActionsRow(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                )
                trackListContent(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    null
                )
            }
        }
            },
            overlayContent = {
        // Pure floating transparent header overlay: compact Playlist name pill + Play/Shuffle + Smart/New Sleeve
        RevampSectionTopChrome(
            title = if (isFavouritesSelected) "Favourites" else selectedUserPlaylist?.name?.ifBlank { "Playlists" } ?: "Playlists",
            onBack = onBack,
            onTitlePillClick = { showSmartPlaylistsDialog = true },
            showSearch = false,
            showActionRow = true,
            showPlayShuffle = true,
            leftPillText = "${activeTracks.size} songs",
            hasTracks = activeTracks.isNotEmpty(),
            onPlayAll = { if (activeTracks.isNotEmpty()) onPlayTracks(activeTracks, 0) },
            onShuffleAll = { if (activeTracks.isNotEmpty()) onShuffleTracks(activeTracks) },
            showMoreButton = true,
            moreContentDescription = "Smart Playlists",
            onMoreClick = { showSmartPlaylistsDialog = true },
            extraRowActions = {
                VinylTopBarCircleButton(
                    onClick = { showSmartPlaylistsDialog = true },
                    icon = Icons.Default.AutoAwesome,
                    contentDescription = "Smart Playlists",
                    highlighted = true,
                    size = 42.dp
                )
                VinylTopBarCircleButton(
                    onClick = { showCreateDialog = true },
                    icon = Icons.Default.Add,
                    contentDescription = "New Sleeve",
                    iconSize = 20.dp,
                    size = 42.dp
                )
            },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(4f)
                .statusBarsPadding()
                .padding(top = if (playlistsAdaptive.isShortLandscape) 6.dp else 8.dp)
        )
            }
        )
    }

    if (showSmartPlaylistsDialog) {
        SmartPlaylistsSheetDialog(
            allTracks = allTracks,
            onPlayTracks = onPlayTracks,
            onShuffleTracks = onShuffleTracks,
            onDismiss = { showSmartPlaylistsDialog = false }
        )
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        FrostedAlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("New Playlist Sleeve") },
            text = {
                FluidCursorOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist title") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreatePlaylist(name.trim())
                            showCreateDialog = false
                        }
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        )
    }

    if (editTarget != null) {
        val target = editTarget!!
        var name by remember(target.id) { mutableStateOf(target.name) }
        FrostedAlertDialog(
            onDismissRequest = { editTarget = null },
            title = { Text("Edit Playlist") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FluidCursorOutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Playlist title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            onPickPlaylistCover(target)
                            editTarget = null
                        },
                        modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                    ) {
                        Icon(Icons.Default.Image, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Change Sleeve Artwork")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            onRenamePlaylist(target, name.trim())
                            editTarget = null
                        }
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editTarget = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        )
    }

    if (addSongsTarget != null) {
        val target = addSongsTarget!!
        var query by remember { mutableStateOf("") }
        val existingIds = remember(activeTracks) { activeTracks.map { it.id }.toSet() }
        val selectedIds = remember(target.id) { mutableStateListOf<Long>() }
        val candidates = remember(allTracks, query, existingIds) {
            val q = query.trim().lowercase()
            allTracks.filter { t ->
                t.id !in existingIds && (q.isBlank() || t.title.lowercase().contains(q) || t.artist.lowercase().contains(q))
            }
        }
        FrostedAlertDialog(
            onDismissRequest = { addSongsTarget = null },
            title = { Text("Add Songs to ${target.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    FluidCursorOutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("Search songs") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (candidates.isEmpty()) {
                        Text(
                            text = "No matching tracks left to add.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 8.dp)
                        )
                    } else {
                        LazyColumn(
                            flingBehavior = rememberAppleFling(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            itemsIndexed(candidates, key = { _, t -> "pick_${t.id}" }) { _, track ->
                                val isChecked = track.id in selectedIds
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(VinylSleeveShape)
                                        .clickable {
                                            if (isChecked) selectedIds.remove(track.id) else selectedIds.add(track.id)
                                        }
                                        .padding(vertical = 8.dp, horizontal = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = if (isChecked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                        contentDescription = null,
                                        tint = if (isChecked) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selectedIds.isNotEmpty(),
                    onClick = {
                        onAddTracksToPlaylist(target.id, selectedIds.toList())
                        addSongsTarget = null
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text(if (selectedIds.isEmpty()) "Add" else "Add (${selectedIds.size})")
                }
            },
            dismissButton = {
                TextButton(onClick = { addSongsTarget = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
            }
        )
    }
}
