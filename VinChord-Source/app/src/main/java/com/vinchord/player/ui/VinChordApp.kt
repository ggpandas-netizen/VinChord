package com.vinchord.player.ui
import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.FrostedAlertDialog
import androidx.core.view.WindowCompat

import androidx.compose.ui.graphics.TransformOrigin
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import com.vinchord.player.ui.components.VinylBackButton
import com.vinchord.player.ui.components.LocalLiquidGlassBackdrop
import com.vinchord.player.ui.components.FloatingSleeveSpotlightOverlay
import com.vinchord.player.ui.components.LocalSleeveSpotlightController
import com.vinchord.player.ui.components.SleeveSpotlightController
import com.vinchord.player.data.local.GlassSurfaceStyle
import android.os.Build
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.vinchord.player.ui.components.UpdateAvailableDialog

import android.app.Activity
import android.net.Uri
import android.provider.MediaStore
import android.os.Looper
import android.os.Handler
import android.database.ContentObserver
import android.net.ConnectivityManager
import android.net.Network
import android.widget.Toast
import com.vinchord.player.cloud.CloudTrackHelper
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.zIndex
import com.vinchord.player.ui.components.PushPopOverlayLayer
import com.vinchord.player.ui.theme.LocalMotionPrefs
import com.vinchord.player.ui.theme.MotionPrefs
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import com.vinchord.player.analytics.ListeningStatsSnapshot
import com.vinchord.player.data.local.PlaylistEntity
import com.vinchord.player.data.local.PlaylistTrackCrossRef
import com.vinchord.player.data.local.ThemeMode
import com.vinchord.player.data.local.VinChordSettings
import com.vinchord.player.playback.ExternalAudioIntentResolver
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.VinChordShortcutAction
import com.vinchord.player.playback.ExternalAudioRequest
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.di.AppContainer
import com.vinchord.player.library.ScanResult
import com.vinchord.player.lyrics.FingerprintResult
import com.vinchord.player.lyrics.LrcParser
import com.vinchord.player.lyrics.LyricsCandidate
import com.vinchord.player.lyrics.LyricsProviderSettings
import com.vinchord.player.lyrics.LyricsSourceType
import com.vinchord.player.lyrics.LyricsSyncType
import com.vinchord.player.lyrics.AiTranslationConfig
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.vinchord.player.lyrics.LyricsExportFormat
import com.vinchord.player.lyrics.LyricsExporter
import com.vinchord.player.lyrics.LyricsRepository
import com.vinchord.player.lyrics.LyricsSaveResult
import com.vinchord.player.lyrics.ParsedLyrics
import com.vinchord.player.ui.components.BouncyFloatingNavBar
import com.vinchord.player.ui.components.rememberTrackAccentColor
import com.vinchord.player.ui.components.LocalAudioIdentities
import com.vinchord.player.ui.components.FrostedOverlayHost
import com.vinchord.player.ui.components.LinerCurtainHost
import com.vinchord.player.ui.components.FrostedOverlayHostLayer
import com.vinchord.player.ui.components.LocalFrostedOverlayHost
import com.vinchord.player.ui.components.LocalParallaxTilt
import androidx.compose.ui.layout.layout
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.ui.components.LocalQuietGlassHazeState
import kotlin.math.roundToInt
import com.vinchord.player.ui.components.rememberDepthParallaxState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.vinchord.player.ui.components.FloatingNavOrb
import com.vinchord.player.ui.components.UsbDacWarmupOverlay
import com.vinchord.player.playback.UsbWarmupUiState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import com.vinchord.player.playback.CloudNoticeKind
import com.vinchord.player.ui.components.DistortionWaveTransitionHost
import com.vinchord.player.ui.components.GooeyMeltOrbStack
import com.vinchord.player.ui.components.GooeyOrbItem
import com.vinchord.player.ui.components.NavTabItem
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import com.vinchord.player.data.local.NavTabType
import com.vinchord.player.library.AudioTagPayload
import com.vinchord.player.library.AudioTagWriter
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.playback.AudioOutputMode
import com.vinchord.player.ui.components.AddToPlaylistDialog
import com.vinchord.player.ui.components.TrackDeleteConfirmDialog
import com.vinchord.player.ui.components.TrackHoldMenuDialog
import com.vinchord.player.ui.components.TrackMetadataEditorDialog
import com.vinchord.player.ui.components.TrackStudioTab
import com.vinchord.player.ui.library.LibrarySection
import com.vinchord.player.ui.search.SearchScreen
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.util.lerp
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.vinchord.player.data.local.StartupScreen
import com.vinchord.player.ui.player.SongBridgeController
import com.vinchord.player.ui.player.SleeveFlightBridgeOverlay
import com.vinchord.player.ui.player.ScrubbableSleeveToDiscOverlay
import com.vinchord.player.ui.player.LocalSongBridgeController
import com.vinchord.player.data.local.TrackEntity
import coil3.imageLoader
import coil3.request.ImageRequest
import com.vinchord.player.ui.home.HomeScreen
import com.vinchord.player.ui.library.LibraryScreen
import com.vinchord.player.ui.lyrics.LyricsScreen
import com.vinchord.player.ui.onboarding.FirstLaunchVinylSplash
import com.vinchord.player.ui.onboarding.OnboardingFlow
import com.vinchord.player.ui.onboarding.VinChordRegularSplash
import com.vinchord.player.ui.player.DiscAnchors
import com.vinchord.player.ui.player.MiniPlayerBar
import com.vinchord.player.ui.player.PlayerScreen
import com.vinchord.player.ui.player.rememberDiscSpin
import com.vinchord.player.ui.player.rememberPlayerTransition
import com.vinchord.player.ui.playlists.PlaylistsScreen
import com.vinchord.player.ui.profile.ProfileScreen
import com.vinchord.player.ui.settings.AudioSettingsCallbacks
import com.vinchord.player.ui.settings.SettingsScreen
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.LocalPowerRenderPolicy
import com.vinchord.player.ui.theme.RefreshRateManager
import com.vinchord.player.ui.theme.rememberPowerRenderPolicy
import com.vinchord.player.ui.theme.VinChordTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.platform.LocalView
import kotlinx.coroutines.Job
import kotlinx.coroutines.CoroutineStart
import com.vinchord.player.ui.components.LocalQuietGlassInteractiveMotion
import androidx.compose.runtime.State
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.prefetchVinylArt
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.widthIn
import com.vinchord.player.ui.components.QuietGlassNavRail
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import androidx.compose.animation.animateColorAsState
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.LocalVinylBackdropAccent
import com.vinchord.player.ui.theme.LocalVinylRailStartInset
import com.vinchord.player.ui.theme.VinylAccent
import com.vinchord.player.ui.theme.rememberVinylAdaptiveLayout
import android.content.ContextWrapper
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.vinchord.player.ui.theme.VinylFoldPosture
import androidx.compose.animation.core.spring


@Composable
fun VinChordApp(
    container: AppContainer,
    initialSettings: VinChordSettings = VinChordSettings(),
    hasStoragePermission: Boolean,
    onRequestPermission: () -> Unit,
    onPickSafFolder: ((Uri) -> Unit) -> Unit,
    onPickImage: ((Uri) -> Unit) -> Unit,
    onPickLrcFile: ((Uri) -> Unit) -> Unit,
    onDeleteMediaUrisPermanently: (List<Uri>, (Boolean) -> Unit) -> Unit = { _, cb -> cb(false) },
    onRequestMediaWritePermission: (List<Uri>, (Boolean) -> Unit) -> Unit = { _, cb -> cb(true) },
    externalAudioRequest: ExternalAudioRequest? = null,
    onExternalAudioRequestConsumed: () -> Unit = {},
    shortcutAction: VinChordShortcutAction? = null,
    onShortcutActionConsumed: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { container.updateManager.checkOnAppLaunch() }
    val appLifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(appLifecycleOwner, container.updateManager) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                container.updateManager.checkOnForegroundResume()
            }
        }
        appLifecycleOwner.lifecycle.addObserver(observer)
        onDispose { appLifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val haptic = LocalHapticFeedback.current

    val settings by container.preferencesRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = initialSettings)
    val playbackState by container.playbackController.uiState.collectAsStateWithLifecycle()
    val eqState by container.equalizerEngine.state.collectAsStateWithLifecycle()
    val audioOutputStatus by container.audioOutputMonitor.status.collectAsStateWithLifecycle()
    val castState by container.castManager.uiState.collectAsStateWithLifecycle()
    val updateUiState by container.updateManager.uiState.collectAsStateWithLifecycle()
    var dismissedUpdateBannerCode by rememberSaveable { mutableIntStateOf(-1) }
    val audioSettingsCallbacks = remember(container, scope) {
        AudioSettingsCallbacks(
            onPerRouteProfilesChanged = { scope.launch { container.preferencesRepository.setPerRouteProfilesEnabled(it) } },
            onRouteOutputModeChanged = { route, mode -> scope.launch { container.preferencesRepository.setRouteOutputMode(route, mode) } },
            onReplayGainModeChanged = { scope.launch { container.preferencesRepository.setReplayGainMode(it) } },
            onReplayGainPreampChanged = { scope.launch { container.preferencesRepository.setReplayGainPreampDb(it) } },
            onReplayGainFallbackChanged = { scope.launch { container.preferencesRepository.setReplayGainFallbackDb(it) } },
            onDspPreampChanged = { scope.launch { container.preferencesRepository.setDspPreampDb(it) } },
            onLimiterEnabledChanged = { scope.launch { container.preferencesRepository.setLimiterEnabled(it) } },
            onBalanceChanged = { scope.launch { container.preferencesRepository.setBalance(it) } },
            onMonoDownmixChanged = { scope.launch { container.preferencesRepository.setMonoDownmix(it) } },
            onSwapChannelsChanged = { scope.launch { container.preferencesRepository.setSwapChannels(it) } },
            onCrossfeedEnabledChanged = { scope.launch { container.preferencesRepository.setCrossfeedEnabled(it) } },
            onCrossfeedStrengthChanged = { scope.launch { container.preferencesRepository.setCrossfeedStrength(it) } },
            onFadePlayPauseMsChanged = { scope.launch { container.preferencesRepository.setFadePlayPauseMs(it) } },
            onDuckShortFocusChanged = { scope.launch { container.preferencesRepository.setDuckOnShortFocusLoss(it) } },
            onRestoreSoundShapingDefaults = { scope.launch { container.preferencesRepository.restoreSoundShapingDefaults() } },
            onRestoreLoudnessDefaults = { scope.launch { container.preferencesRepository.restoreLoudnessDefaults() } },
            onRestoreInterruptionDefaults = { scope.launch { container.preferencesRepository.restoreInterruptionDefaults() } },
            onRestoreFidelityDefaults = { scope.launch { container.preferencesRepository.restoreFidelityDefaults() } },
            onRequestUsbPermission = { container.usbDacManager.requestPermissionForActiveDac() },
            onGlobalPipeline64BitChanged = { scope.launch { container.preferencesRepository.setGlobalPipeline64Bit(it) } },
            onGlobalFollowTrackRateChanged = { scope.launch { container.preferencesRepository.setGlobalFollowTrackRate(it) } },
            onGlobalStrictBitPerfectChanged = { enabled ->
                scope.launch {
                    container.preferencesRepository.setGlobalStrictBitPerfect(enabled)
                    if (enabled) {
                        container.equalizerEngine.setEnabled(false)
                        container.playbackController.setPlaybackSpeed(1.0f)
                        container.usbDacManager.requestPermissionForActiveDac()
                    }
                }
            },
            onSpatialAudioEnabledChanged = { enabled -> scope.launch { container.preferencesRepository.setSpatialAudioEnabled(enabled) } },
            onRestoreBitPerfectDefaults = { scope.launch { container.preferencesRepository.restoreBitPerfectDefaults() } },
            onRouteDriverChanged = { route, driver ->
                scope.launch {
                    container.driverWatchdog.markStartAttempt(driver, isUsbRoute = route == com.vinchord.player.playback.AudioRouteKind.USB_DAC)
                    container.preferencesRepository.setRouteDriver(route, driver)
                    if (driver == AudioOutputDriver.USB_EXCLUSIVE) {
                        container.usbDacManager.requestPermissionForActiveDac()
                    }
                }
            },
            onSaveDriverProfile = { profile -> scope.launch { container.preferencesRepository.saveDriverProfile(profile) } },
            onRestoreDriverDefaults = { driver -> scope.launch { container.preferencesRepository.restoreDriverProfileDefaults(driver) } },
            onHoldSkipActionChanged = { action -> scope.launch { container.preferencesRepository.setHoldSkipAction(action) } },
            onBlendSettingsChanged = { b -> scope.launch { container.preferencesRepository.setBlendSettings(b) } }
        )
    }
    val rawTracks by container.database.trackDao().observeAllByTitle().collectAsStateWithLifecycle(initialValue = emptyList())
    val audioIdentities by container.audioIdentityRepository.observeAllIdentities().collectAsStateWithLifecycle(initialValue = emptyMap())
    val albums by container.database.trackDao().observeAlbums().collectAsStateWithLifecycle(initialValue = emptyList())
    val artists by container.database.trackDao().observeArtists().collectAsStateWithLifecycle(initialValue = emptyList())
    val artistProfilesList by container.database.artistProfileDao().observeAllProfiles().collectAsStateWithLifecycle(initialValue = emptyList())
    val artistArtworksList by container.database.artistProfileDao().observeAllArtworkRecords().collectAsStateWithLifecycle(initialValue = emptyList())
    val artistProfilesMap = remember(artistProfilesList) { artistProfilesList.associateBy { it.canonicalKey } }
    val artistArtworksMap = remember(artistArtworksList) { artistArtworksList.associateBy { it.canonicalKey } }
    val rawRecentlyAdded by container.database.trackDao().observeRecentlyAdded().collectAsStateWithLifecycle(initialValue = emptyList())
    val rawRecentlyPlayed by container.database.trackDao().observeRecentlyPlayed().collectAsStateWithLifecycle(initialValue = emptyList())
    val rawFavourites by container.database.trackDao().observeFavourites().collectAsStateWithLifecycle(initialValue = emptyList())
    val playlists by container.database.playlistDao().observePlaylists().collectAsStateWithLifecycle(initialValue = emptyList())
    val stats by container.analyticsEngine.observeStats().collectAsStateWithLifecycle(initialValue = ListeningStatsSnapshot())

    val allTracks = remember(rawTracks, settings.skipShortTracks) {
        if (!settings.skipShortTracks) rawTracks else rawTracks.filter { it.durationMs == 0L || it.durationMs >= 60_000L }
    }

    // Asynchronous header-only AudioIdentity inspection (skips unchanged files, zero playback impact)
    LaunchedEffect(allTracks) {
        if (allTracks.isNotEmpty()) {
            container.audioIdentityRepository.inspectBatchAsync(allTracks)
        }
    }
    val recentlyAdded = remember(rawRecentlyAdded, settings.skipShortTracks) {
        if (!settings.skipShortTracks) rawRecentlyAdded else rawRecentlyAdded.filter { it.durationMs == 0L || it.durationMs >= 60_000L }
    }
    val recentlyPlayed = remember(rawRecentlyPlayed, settings.skipShortTracks) {
        if (!settings.skipShortTracks) rawRecentlyPlayed else rawRecentlyPlayed.filter { it.durationMs == 0L || it.durationMs >= 60_000L }
    }
    val favourites = remember(rawFavourites, settings.skipShortTracks) {
        if (!settings.skipShortTracks) rawFavourites else rawFavourites.filter { it.durationMs == 0L || it.durationMs >= 60_000L }
    }

    var pendingNavNonce by remember { mutableLongStateOf(0L) }
    var pendingLibraryNavigation by remember { mutableStateOf<Triple<Long, String, String>?>(null) }

    var activeTab by remember {
        mutableStateOf(
            when (initialSettings.startupScreen) {
                StartupScreen.LIBRARY -> NavTabType.LIBRARY
                StartupScreen.ALBUMS -> NavTabType.ALBUMS
                StartupScreen.PLAYLISTS -> NavTabType.PLAYLISTS
                StartupScreen.SEARCH -> NavTabType.LIBRARY
                else -> NavTabType.HOME
            }
        )
    }
    var navBarHidden by remember { mutableStateOf(false) }
    var libraryMultiSelectActive by remember { mutableStateOf(false) }
    val crateSpotlightProgress = remember { mutableFloatStateOf(0f) }
    var showProfileOverlay by remember { mutableStateOf(false) }
    val downloadedCloudIds by container.cloudOfflineCache.downloadedIds.collectAsStateWithLifecycle()
    val downloadingCloudIds by container.cloudOfflineCache.downloadingIds.collectAsStateWithLifecycle()
    val enabledCloudServerNames = remember(settings.cloudServers) {
        settings.cloudServers.filter { it.enabled }.map { it.name }.toSet()
    }
    var isCloudNetworkAvailable by remember { mutableStateOf(CloudTrackHelper.isNetworkConnected(context)) }
    androidx.compose.runtime.DisposableEffect(context) {
        val cm = context.getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                isCloudNetworkAvailable = true
            }
            override fun onLost(network: Network) {
                isCloudNetworkAvailable = CloudTrackHelper.isNetworkConnected(context)
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
    }
    val handleAddCloudTrackToPlaylist: (Long, com.vinchord.player.data.local.TrackEntity, Boolean) -> Unit = { plId, cloudTrack, alsoDownload ->
        scope.launch(Dispatchers.IO) {
            container.database.trackDao().insertTrack(cloudTrack)
            val nextPos = container.database.playlistDao().getMaxPosition(plId) + 1
            container.database.playlistDao().addTrackToPlaylist(
                PlaylistTrackCrossRef(plId, cloudTrack.id, nextPos)
            )
            if (alsoDownload) {
                container.cloudOfflineCache.downloadTrack(cloudTrack, container.cloudMusicManager)
            }
        }
        Toast.makeText(
            context,
            if (alsoDownload) "Added to playlist & downloading..." else "Added cloud song to playlist",
            Toast.LENGTH_SHORT
        ).show()
    }
    val handleDownloadCloudTrack: (com.vinchord.player.data.local.TrackEntity) -> Unit = { cloudTrack ->
        Toast.makeText(context, "Downloading ${cloudTrack.title}...", Toast.LENGTH_SHORT).show()
        scope.launch(Dispatchers.IO) {
            val res = container.cloudOfflineCache.downloadTrack(cloudTrack, container.cloudMusicManager)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    context,
                    if (res.isSuccess) "Downloaded ${cloudTrack.title} for offline"
                    else "Download failed: ${res.exceptionOrNull()?.message ?: "network error"}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    val handleRemoveCloudDownload: (com.vinchord.player.data.local.TrackEntity) -> Unit = { cloudTrack ->
        container.cloudOfflineCache.removeDownload(cloudTrack.id)
        Toast.makeText(context, "Removed offline copy of ${cloudTrack.title}", Toast.LENGTH_SHORT).show()
    }
    var editingMetadataTrack by remember { mutableStateOf<com.vinchord.player.data.local.TrackEntity?>(null) }
    var editingMetadataInitialTab by remember { mutableStateOf(TrackStudioTab.METADATA) }
    var homeHoldTitle by remember { mutableStateOf<String?>(null) }
    var homeHoldTracks by remember { mutableStateOf<List<com.vinchord.player.data.local.TrackEntity>?>(null) }
    var homeAddToPlaylistTracks by remember { mutableStateOf<List<com.vinchord.player.data.local.TrackEntity>?>(null) }
    var homeDeleteTitle by remember { mutableStateOf<String?>(null) }
    var homeDeleteTracks by remember { mutableStateOf<List<com.vinchord.player.data.local.TrackEntity>?>(null) }
    var pendingEmbedLrcPrompt by remember { mutableStateOf<Pair<com.vinchord.player.data.local.TrackEntity, String>?>(null) }
    var showDownloadLyricsDialog by remember { mutableStateOf(false) }
    var isResolvingExportLyrics by remember { mutableStateOf(false) }
    var exportLyricsPayload by remember { mutableStateOf<LyricsRepository.ExportableLyricsPayload?>(null) }
    var exportLyricsError by remember { mutableStateOf<String?>(null) }
    var pendingSaveDocumentContent by remember { mutableStateOf<String?>(null) }
    val createLyricsFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val contentToWrite = pendingSaveDocumentContent
        pendingSaveDocumentContent = null
        if (uri != null && contentToWrite != null) {
            scope.launch(Dispatchers.IO) {
                val ok = runCatching {
                    context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                        out.write(contentToWrite.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
                withContext(Dispatchers.Main) {
                    Toast.makeText(
                        context,
                        if (ok) "Lyrics file saved." else "Could not write lyrics file.",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }
    }
    var showRegularSplash by remember { mutableStateOf(true) }
    var onboardingExitOverlayActive by remember { mutableStateOf(false) }
    var showPreviewFirstBootSplash by remember { mutableStateOf(false) }
    var showLyricsOverlay by remember { mutableStateOf(false) }
    val lyricsProgress = remember { Animatable(0f) }
    var lyricsBoxRect by remember { mutableStateOf<Rect?>(null) }
    val isLyricsVisible by remember { derivedStateOf { showLyricsOverlay || lyricsProgress.value > 0.01f } }
    var showSettingsOverlay by remember { mutableStateOf(false) }
    var isScanning by remember { mutableStateOf(false) }
    var lastScanResult by remember { mutableStateOf<ScanResult?>(null) }
    var parsedLyrics by remember { mutableStateOf(ParsedLyrics(LyricsSyncType.NONE, emptyList())) }
    var lyricsCandidates by remember { mutableStateOf<List<LyricsCandidate>>(emptyList()) }
    var isLoadingLyrics by remember { mutableStateOf(false) }
    var isSearchingLyrics by remember { mutableStateOf(false) }
    var betterSyncedCandidate by remember { mutableStateOf<LyricsCandidate?>(null) }
    var fingerprintStatus by remember { mutableStateOf<String?>(null) }
    var exportMessage by remember { mutableStateOf<String?>(null) }

    val powerRenderPolicy = rememberPowerRenderPolicy()

    LaunchedEffect(settings.highRefreshRate, powerRenderPolicy.allowHighRefreshRate) {
        (context as? Activity)?.let { act ->
            RefreshRateManager.applyRefreshRate(act, settings.highRefreshRate && powerRenderPolicy.allowHighRefreshRate)
        }
    }

    LaunchedEffect(Unit) {
        container.playbackController.connect()
    }

    val currentTrack = playbackState.currentTrack

    // Recently Played is recorded by ListeningAnalyticsEngine strictly after >30% continuous unseeked playback.
    val nextTrackTitle = remember(playbackState.queue, playbackState.currentIndex) {
        val nextIdx = playbackState.currentIndex + 1
        if (nextIdx in playbackState.queue.indices) playbackState.queue[nextIdx].title else ""
    }
    LaunchedEffect(playbackState.queue, playbackState.currentIndex) {
        val loader = context.imageLoader
        listOf(playbackState.currentIndex - 1, playbackState.currentIndex + 1).forEach { i ->
            val uri = playbackState.queue.getOrNull(i)?.displaySleeveUri.orEmpty()
            if (uri.isNotBlank()) {
                loader.enqueue(ImageRequest.Builder(context).data(uri).size(512).build())
            }
        }
    }
    LaunchedEffect(currentTrack?.id, currentTrack?.displaySleeveUri) {
        val t = currentTrack ?: return@LaunchedEffect
        scope.launch(Dispatchers.IO) {
            container.preferencesRepository.saveLastTrackSnapshot(
                trackId = t.id,
                title = t.title,
                artist = t.artist,
                artworkUri = t.displaySleeveUri,
                positionMs = container.playbackController.clockTick.value.positionMs
            )
            val probed = container.localMusicScanner.probeTrackIfNeeded(t)
            if (probed != t) {
                container.playbackController.refreshTrackMetadataInQueue(probed)
            }
        }
    }

    // Frame-0 cached Mini-Player track (always PAUSED until user taps Play — never auto-plays!)
    val cachedMiniTrack = remember(
        currentTrack?.id,
        settings.lastTrackId,
        settings.lastTrackTitle,
        settings.lastTrackArtist,
        settings.lastTrackArtworkUri,
        allTracks
    ) {
        if (currentTrack != null || settings.lastTrackId <= 0L) {
            null
        } else {
            allTracks.firstOrNull { it.id == settings.lastTrackId }
                ?: if (settings.lastTrackTitle.isNotBlank()) {
                    TrackEntity(
                        id = settings.lastTrackId,
                        contentUri = "",
                        title = settings.lastTrackTitle,
                        artist = settings.lastTrackArtist.ifBlank { "Unknown Artist" },
                        artworkUri = settings.lastTrackArtworkUri
                    )
                } else {
                    null
                }
        }
    }
    // Proactively prefetch prev 2 + current + next 4 tracks in Up Next so forward/back skips & Player opens render on Frame 0
    LaunchedEffect(playbackState.currentIndex, playbackState.queue.size) {
        val q = playbackState.queue
        val idx = playbackState.currentIndex
        if (q.isNotEmpty() && idx >= 0) {
            val windowUris = (-2..4).mapNotNull { step -> q.getOrNull(idx + step)?.displaySleeveUri }
            if (windowUris.isNotEmpty()) {
                prefetchVinylArt(context, windowUris, VinylArtBucket.HERO_720)
                prefetchVinylArt(context, windowUris, VinylArtBucket.GRID_320)
                prefetchVinylArt(context, windowUris, VinylArtBucket.THUMB_160)
            }
        }
    }

    val effectiveMiniPlaybackState = remember(playbackState, cachedMiniTrack, settings.lastPositionMs) {
        if (playbackState.currentTrack != null || cachedMiniTrack == null) {
            playbackState
        } else {
            playbackState.copy(
                currentTrack = cachedMiniTrack,
                isPlaying = false,
                playWhenReady = false,
                positionMs = settings.lastPositionMs
            )
        }
    }

    val activeLyricsProviderSettings = remember(
        settings.onlineLyricsEnabled,
        settings.lyricsProviderOrder,
        settings.disabledLyricsProviders
    ) {
        LyricsProviderSettings(
            onlineLyricsEnabled = settings.onlineLyricsEnabled,
            enabledOrder = settings.lyricsProviderOrder,
            disabledIds = settings.disabledLyricsProviders
        ).reconciled()
    }

    LaunchedEffect(currentTrack?.id, activeLyricsProviderSettings) {
        fingerprintStatus = null
        lyricsCandidates = emptyList()
        betterSyncedCandidate = null
        parsedLyrics = ParsedLyrics(LyricsSyncType.NONE, emptyList())
        val trackSnap = currentTrack
        isLoadingLyrics = trackSnap != null
        val loaded = try {
            if (trackSnap != null) {
                container.lyricsRepository.loadLyricsForTrack(
                    track = trackSnap,
                    allowOnline = activeLyricsProviderSettings.onlineLyricsEnabled,
                    providerSettings = activeLyricsProviderSettings
                )
            } else {
                ParsedLyrics(LyricsSyncType.NONE, emptyList())
            }
        } finally {
            isLoadingLyrics = false
        }
        parsedLyrics = loaded
        // P0.1: Plain embedded lyrics display immediately; check non-blocking for a better synced online match
        if (trackSnap != null && activeLyricsProviderSettings.onlineLyricsEnabled && loaded.sourceType == LyricsSourceType.EMBEDDED_PLAIN) {
            val better = container.lyricsRepository.findBetterSyncedCandidate(trackSnap, activeLyricsProviderSettings)
            if (better != null && currentTrack?.id == trackSnap.id) {
                betterSyncedCandidate = better
            }
        }
    }

    var currentLyricLine by remember(parsedLyrics) { mutableStateOf("") }
    LaunchedEffect(parsedLyrics) {
        if (parsedLyrics.lines.isEmpty()) {
            currentLyricLine = ""
            return@LaunchedEffect
        }
        container.playbackController.clockTick.collect { tick ->
            val idx = LrcParser.activeLineIndex(parsedLyrics, tick.positionMs)
            val line = if (idx in parsedLyrics.lines.indices) parsedLyrics.lines[idx].text else ""
            if (line != currentLyricLine) currentLyricLine = line
        }
    }

    val isDark = when (settings.themeMode) {
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val activeNavTabs = settings.navBarTabs.ifEmpty {
        listOf(NavTabType.HOME, NavTabType.LIBRARY, NavTabType.SETTINGS)
    }
    // Phase 2 Revamp: Vertically expanding Gooey Melt left nav orb + Distortion Wave live page switch
    var navOrbMenuExpanded by remember { mutableStateOf(false) }
    var leftNavOrbCenterInRoot by remember { mutableStateOf(Offset.Unspecified) }
    var rightSettingsOrbCenterInRoot by remember { mutableStateOf(Offset.Unspecified) }
    var waveOriginInRoot by remember { mutableStateOf<Offset?>(null) }

    fun switchTabWithWave(target: NavTabType, origin: Offset? = null) {
        waveOriginInRoot = origin ?: if (target == NavTabType.SETTINGS) {
            rightSettingsOrbCenterInRoot.takeIf { it != Offset.Unspecified }
        } else {
            leftNavOrbCenterInRoot.takeIf { it != Offset.Unspecified }
        }
        navOrbMenuExpanded = false
        activeTab = target
    }

    val alwaysAllowedOrbTabs = remember {
        setOf(
            NavTabType.HOME,
            NavTabType.LIBRARY,
            NavTabType.ALBUMS,
            NavTabType.ARTISTS,
            NavTabType.PLAYLISTS,
            NavTabType.SETTINGS,
            NavTabType.FOLDERS,
            NavTabType.SEARCH
        )
    }
    LaunchedEffect(activeNavTabs) {
        if (activeTab !in activeNavTabs && activeTab !in alwaysAllowedOrbTabs) {
            activeTab = NavTabType.HOME
        }
    }
    LaunchedEffect(activeTab, settings.autoHideNavBar) {
        navBarHidden = false
        navOrbMenuExpanded = false
        libraryMultiSelectActive = false
        crateSpotlightProgress.floatValue = 0f
    }
    LaunchedEffect(libraryMultiSelectActive) {
        if (libraryMultiSelectActive) {
            navBarHidden = false
            navOrbMenuExpanded = false
        }
    }
    val navHideProgressState = animateFloatAsState(
        targetValue = if (settings.autoHideNavBar && navBarHidden && !libraryMultiSelectActive) 1f else 0f,
        animationSpec = Motion.smooth(),
        label = "navAutoHide"
    )
    val autoHideScrollConnection = remember(settings.autoHideNavBar) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (settings.autoHideNavBar && !libraryMultiSelectActive) {
                    if (available.y < -14f) navBarHidden = true
                    else if (available.y > 14f) navBarHidden = false
                }
                return Offset.Zero
            }
        }
    }
    val navItems = remember(activeNavTabs) {
        activeNavTabs.map { tab ->
            val icon = when (tab) {
                NavTabType.HOME -> Icons.Default.Home
                NavTabType.LIBRARY -> Icons.Default.LibraryMusic
                NavTabType.SEARCH -> Icons.Default.Search
                NavTabType.PLAYLISTS -> Icons.Default.QueueMusic
                NavTabType.SETTINGS -> Icons.Default.Settings
                NavTabType.ALBUMS -> Icons.Default.Album
                NavTabType.FOLDERS -> Icons.Default.Folder
                NavTabType.ARTISTS -> Icons.Default.Person
            }
            NavTabItem(tab.name.lowercase(), tab.title, icon)
        }
    }
    val habitRankedTracks = remember(allTracks, stats.recentEvents) {
        container.analyticsEngine.rankByListeningHabits(allTracks, stats.recentEvents)
    }

    VinChordTheme(
        themeMode = settings.themeMode,
        hapticsEnabled = settings.hapticsEnabled,
        titleFont = settings.titleFont,
        subtitleFont = settings.subtitleFont,
        songTitleFont = settings.songTitleFont,
        uiTextFont = settings.uiTextFont,
        lyricsFont = settings.lyricsFont
    ) {
        val quietGlassHazeState = remember { HazeState() }
        val liquidGlassBackdrop = rememberLayerBackdrop()
        val frostedOverlayHost = remember { FrostedOverlayHost() }
        val songBridgeController = remember(scope, context) { SongBridgeController(scope, context.applicationContext) }
        val sleeveSpotlightController = remember(scope) { SleeveSpotlightController(scope) }
        var playerActiveForParallax by remember { mutableStateOf(false) }
        val parallaxState = rememberDepthParallaxState(
            enabled = settings.parallaxDepthEnabled && !settings.reducedMotion && playerActiveForParallax
        )
        val motionPrefs = remember(settings.reducedMotion, settings.animationIntensity, powerRenderPolicy.isLowBatteryMode) {
            MotionPrefs(
                reduced = settings.reducedMotion,
                intensity = settings.animationIntensity,
                lowPower = powerRenderPolicy.isLowBatteryMode
            )
        }
        CompositionLocalProvider(
            LocalMotionPrefs provides motionPrefs,
            LocalParallaxTilt provides parallaxState,
            LocalQuietGlassHazeState provides quietGlassHazeState,
            LocalLiquidGlassBackdrop provides liquidGlassBackdrop,
            LocalOverscrollFactory provides null,
            LocalGlassSurfaceStyle provides settings.glassSurfaceStyle,
            LocalFrostedOverlayHost provides frostedOverlayHost,
            LocalSongBridgeController provides songBridgeController,
            LocalSleeveSpotlightController provides sleeveSpotlightController,
            LocalPowerRenderPolicy provides powerRenderPolicy,
            LocalAudioIdentities provides audioIdentities
        ) {
        // One shared lifecycle-aware, FPS-capped (60fps normal / 30fps low battery) disc spin state
        val discSpin = rememberDiscSpin(
            isPlaying = playbackState.isPlaying,
            playbackSpeed = playbackState.playbackSpeed,
            positionMs = playbackState.positionMs,
            clockTickFlow = container.playbackController.clockTick,
            reducedMotion = settings.reducedMotion,
            intensity = settings.animationIntensity,
            active = currentTrack != null && !showLyricsOverlay
        )
        Surface(
            color = MaterialTheme.colorScheme.background,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.fillMaxSize()
        ) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val foldContext = LocalContext.current
                val foldDensity = LocalDensity.current
                var foldPosture by remember { mutableStateOf(VinylFoldPosture.FLAT) }
                var hingeGapDp by remember { mutableStateOf(0.dp) }
                LaunchedEffect(foldContext) {
                    var ctx = foldContext
                    var hostActivity: Activity? = null
                    while (ctx is ContextWrapper) {
                        if (ctx is Activity) {
                            hostActivity = ctx
                            break
                        }
                        ctx = ctx.baseContext
                    }
                    val act = hostActivity ?: return@LaunchedEffect
                    runCatching {
                        WindowInfoTracker.getOrCreate(act).windowLayoutInfo(act).collect { layoutInfo ->
                            val feature = layoutInfo.displayFeatures
                                .filterIsInstance<FoldingFeature>()
                                .firstOrNull()
                            if (feature != null && feature.state == FoldingFeature.State.HALF_OPENED) {
                                foldPosture = when (feature.orientation) {
                                    FoldingFeature.Orientation.HORIZONTAL -> VinylFoldPosture.TABLETOP_HORIZONTAL
                                    FoldingFeature.Orientation.VERTICAL -> VinylFoldPosture.BOOK_VERTICAL
                                    else -> VinylFoldPosture.FLAT
                                }
                                val gapPx = if (feature.orientation == FoldingFeature.Orientation.VERTICAL) {
                                    feature.bounds.width()
                                } else {
                                    feature.bounds.height()
                                }
                                hingeGapDp = with(foldDensity) { gapPx.toDp() }
                            } else {
                                foldPosture = VinylFoldPosture.FLAT
                                hingeGapDp = 0.dp
                            }
                        }
                    }
                }
                val adaptiveLayout = rememberVinylAdaptiveLayout(
                    widthDp = maxWidth.value.toInt(),
                    heightDp = maxHeight.value.toInt(),
                    foldPosture = foldPosture,
                    hingeGapDp = hingeGapDp
                )
                val targetRailInset = if (adaptiveLayout.useNavRail && !(settings.autoHideNavBar && navBarHidden && !libraryMultiSelectActive)) {
                    adaptiveLayout.railReservedStartDp
                } else {
                    0.dp
                }
                val animatedRailStartPad by animateDpAsState(
                    targetValue = targetRailInset,
                    animationSpec = tween(
                        durationMillis = if (settings.reducedMotion) 100 else 240,
                        easing = FastOutSlowInEasing
                    ),
                    label = "adaptiveRailStartPad"
                )
                val screenHeightPx = with(LocalDensity.current) { maxHeight.toPx() }.coerceAtLeast(1f)
                val rawGlobalAccent = rememberTrackAccentColor(
                    artworkUri = (playbackState.currentTrack ?: cachedMiniTrack)?.displaySleeveUri.orEmpty(),
                    fallback = VinylAccent
                )
                val globalDynamicAccent by animateColorAsState(
                    targetValue = if (playbackState.currentTrack != null || cachedMiniTrack != null) rawGlobalAccent else VinylAccent,
                    animationSpec = tween(
                        durationMillis = if (settings.reducedMotion) 0 else 850,
                        easing = FastOutSlowInEasing
                    ),
                    label = "globalDynamicAccent"
                )
                val monochromeAccent = MaterialTheme.colorScheme.onBackground
                CompositionLocalProvider(
                    LocalVinylAdaptiveLayout provides adaptiveLayout,
                    LocalVinylRailStartInset provides animatedRailStartPad.coerceAtLeast(0.dp),
                    LocalVinylDynamicAccent provides monochromeAccent,
                    LocalVinylBackdropAccent provides globalDynamicAccent
                ) {
                val transition = rememberPlayerTransition(screenHeightPx)
                val isInteractiveMotionActive by remember {
                    derivedStateOf {
                        songBridgeController.ownsVisualTransition ||
                            (transition.progress.value > 0.01f && transition.progress.value < 0.99f) ||
                            (lyricsProgress.value > 0.01f && lyricsProgress.value < 0.99f)
                    }
                }
                val hostView = LocalView.current
                LaunchedEffect(settings.highRefreshRate, isInteractiveMotionActive, powerRenderPolicy.allowHighRefreshRate) {
                    RefreshRateManager.voteInteractiveFrameRate(
                        view = hostView,
                        highPriority = (settings.highRefreshRate || isInteractiveMotionActive) && powerRenderPolicy.allowHighRefreshRate
                    )
                }
                val anchors = remember { DiscAnchors() }
                val saveable = rememberSaveableStateHolder()
                val multiSelectDockHideState = animateFloatAsState(
                    targetValue = if (libraryMultiSelectActive && activeTab != NavTabType.HOME) 1f else 0f,
                    animationSpec = Motion.snappy(),
                    label = "multiSelectDockHide"
                )

                var miniLandingPulse by remember { mutableStateOf(0) }

                fun effectivePlayerVisualProgress(): Float =
                    if (songBridgeController.ownsVisualTransition) {
                        songBridgeController.surfaceAlpha.value.coerceIn(0f, 1f)
                    } else {
                        transition.progress.value.coerceIn(0f, 1f)
                    }

                fun expandPlayer(fallbackArtworkUri: String = "") {
                    val artUri = (playbackState.currentTrack ?: cachedMiniTrack)?.displaySleeveUri
                        ?.takeIf { it.isNotBlank() }
                        ?: fallbackArtworkUri
                    if (artUri.isNotBlank()) {
                        prefetchVinylArt(context, listOf(artUri), VinylArtBucket.HERO_720)
                    }
                    val liveMiniRect = anchors.resolveMiniRect()
                    val tookBridge = !settings.reducedMotion &&
                        (songBridgeController.hasPrimedFlight() || liveMiniRect != null) &&
                        songBridgeController.launchOpen(
                            fallbackArtworkUri = artUri,
                            fallbackMiniRect = liveMiniRect,
                            reducedMotion = false
                        )
                    if (tookBridge) {
                        transition.snapOpen()
                    } else {
                        transition.open(settings.reducedMotion)
                    }
                }
                fun minimizePlayer() {
                    if (songBridgeController.isClosing) return
                    val artUri = (playbackState.currentTrack ?: cachedMiniTrack)?.displaySleeveUri.orEmpty()
                    val liveMiniRect = anchors.resolveMiniRect()
                    val liveStageRect = anchors.resolveStageRect()
                    if (!settings.reducedMotion && liveMiniRect != null && liveStageRect != null && transition.progress.value > 0.7f) {
                        songBridgeController.launchCloseToMini(
                            artworkUri = artUri,
                            miniRect = liveMiniRect,
                            reducedMotion = false,
                            skipDiscTuck = settings.playerStageTheme != com.vinchord.player.data.local.PlayerStageTheme.VINYL_SLEEVE,
                            onFinished = {
                                transition.snapClosed()
                                miniLandingPulse++
                            }
                        )
                    } else {
                        songBridgeController.cancelFlightOnly()
                        transition.close(settings.reducedMotion)
                    }
                }
                val lyricsAnimJob = remember { arrayOfNulls<Job>(1) }
                fun openLyrics() {
                    val wasHidden = !showLyricsOverlay && lyricsProgress.value <= 0.01f
                    showLyricsOverlay = true
                    lyricsAnimJob[0]?.cancel()
                    lyricsAnimJob[0] = scope.launch {
                        if (wasHidden) {
                            // Let LyricsScreen complete initial composition & layout before frame 0 of the slide
                            withFrameNanos { }
                        }
                        lyricsProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = if (settings.reducedMotion) Motion.reduced() else spring(dampingRatio = 1f, stiffness = 420f),
                            initialVelocity = lyricsProgress.velocity
                        )
                    }
                }
                fun closeLyrics(initialVelocity: Float = lyricsProgress.velocity) {
                    lyricsAnimJob[0]?.cancel()
                    lyricsAnimJob[0] = scope.launch {
                        lyricsProgress.animateTo(
                            targetValue = 0f,
                            animationSpec = if (settings.reducedMotion) Motion.reduced() else spring(dampingRatio = 1f, stiffness = 460f),
                            initialVelocity = initialVelocity.coerceIn(-6.5f, 6.5f)
                        )
                        showLyricsOverlay = false
                    }
                }

                // Capture rest anchors strictly when sheet is settled (identity transform)
                LaunchedEffect(Unit) {
                    snapshotFlow { transition.progress.value }.collect { p ->
                        if (p <= 0.001f) anchors.captureMini()
                        if (p >= Motion.SHEET_DONE) anchors.captureStage()
                    }
                }

                // Subtle haptic tick when the flying disc lands at the sleeve boundary
                LaunchedEffect(Unit) {
                    snapshotFlow { transition.progress.value >= Motion.SHEET_DONE }
                        .distinctUntilChanged()
                        .collect { landed ->
                            if (landed && !settings.reducedMotion && settings.hapticsEnabled && !songBridgeController.isOpening) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                        }
                }

                // Trigger restrained weighted landing settle on MiniPlayerBar after interactive swipe-down
                // and restore discReveal whenever an interactive drag settles back to Full Player.
                LaunchedEffect(Unit) {
                    var wasOpenForLanding = false
                    snapshotFlow { transition.progress.value }.collect { p ->
                        if (p > 0.18f) {
                            wasOpenForLanding = true
                        } else if (wasOpenForLanding && p <= 0.015f) {
                            wasOpenForLanding = false
                            if (!settings.reducedMotion && !songBridgeController.isClosing) {
                                miniLandingPulse++
                            }
                            if (!songBridgeController.ownsVisualTransition) {
                                songBridgeController.scrubDiscReveal(1f)
                            }
                        }
                        if (p >= 0.995f && !songBridgeController.ownsVisualTransition && songBridgeController.discReveal.value < 0.99f) {
                            songBridgeController.restoreDiscReveal(settings.reducedMotion)
                        }
                    }
                }

                // Always restore the last played track in PAUSED state on cold start (never auto-play!)
                // so the Mini-Player is immediately ready for one-tap resume and regular splash can glide into it.
                var lastTrackRestored by remember { mutableStateOf(false) }
                LaunchedEffect(settings.onboardingCompleted, settings.lastTrackId, allTracks.size) {
                    if (!lastTrackRestored && settings.onboardingCompleted && settings.lastTrackId > 0L && allTracks.isNotEmpty()) {
                        lastTrackRestored = true
                        if (playbackState.currentTrack == null) {
                            val idx = allTracks.indexOfFirst { it.id == settings.lastTrackId }
                            if (idx >= 0) {
                                container.playbackController.playQueue(allTracks, idx, false)
                                if (settings.lastPositionMs > 0L) {
                                    container.playbackController.seekTo(settings.lastPositionMs)
                                }
                            }
                        }
                    }
                }

                var startupHandled by remember { mutableStateOf(false) }
                LaunchedEffect(settings.onboardingCompleted, showRegularSplash, allTracks.size) {
                    if (!startupHandled && settings.onboardingCompleted && !showRegularSplash &&
                        settings.startupScreen == StartupScreen.PLAYER_LAST_PLAYED && allTracks.isNotEmpty()
                    ) {
                        startupHandled = true
                        if (playbackState.currentTrack == null) {
                            val idx = allTracks.indexOfFirst { it.id == settings.lastTrackId }.takeIf { it >= 0 } ?: 0
                            container.playbackController.playQueue(allTracks, idx, false)
                            if (settings.lastPositionMs > 0L) {
                                container.playbackController.seekTo(settings.lastPositionMs)
                            }
                        }
                        expandPlayer()
                    }
                }

                // One-time invisible warm-up so the very first open already has an exact stage anchor
                var anchorWarmup by remember { mutableStateOf(false) }
                LaunchedEffect(currentTrack != null) {
                    if (currentTrack != null && anchors.stage == null) {
                        anchorWarmup = true
                        withFrameNanos { }
                        withFrameNanos { }
                        anchors.captureStage()
                        anchorWarmup = false
                    }
                }

                // Zero-recomposition derived gates
                val isPlayerVisible by remember { derivedStateOf { transition.progress.value > 0.02f } }
                LaunchedEffect(isPlayerVisible, isLyricsVisible) {
                    playerActiveForParallax = isPlayerVisible && !isLyricsVisible
                    if (isPlayerVisible) navOrbMenuExpanded = false
                }
                val isPlayerOpen by remember { derivedStateOf { transition.progress.value > 0.5f } }
                val dockVisible by remember { derivedStateOf { transition.progress.value < 0.55f } }
                val flightReady = !settings.reducedMotion && anchors.stage != null && anchors.mini != null

                // Authoritative app-wide status & navigation bar icon visibility guard:
                // Ensures status bar icons always match the active light/dark theme across tab switches,
                // Player expand/collapse, Settings, and Profile overlays (Lyrics & Artist Hero override locally while visible).
                val rootView = LocalView.current
                DisposableEffect(isDark, isPlayerVisible, showLyricsOverlay, showSettingsOverlay, showProfileOverlay, activeTab) {
                    if (!showLyricsOverlay) {
                        val activity = generateSequence(rootView.context) { (it as? ContextWrapper)?.baseContext }
                            .filterIsInstance<Activity>()
                            .firstOrNull()
                        val window = activity?.window
                        if (window != null) {
                            val controller = WindowCompat.getInsetsController(window, rootView)
                            controller.isAppearanceLightStatusBars = !isDark
                            controller.isAppearanceLightNavigationBars = !isDark
                        }
                    }
                    onDispose {}
                }

                // Base BackHandler for Gooey Melt orb menu, Settings, Lyrics, Player, and non-Home tabs
                BackHandler(
                    enabled = settings.onboardingCompleted && (
                        navOrbMenuExpanded ||
                            showProfileOverlay ||
                            showSettingsOverlay ||
                            showLyricsOverlay ||
                            isPlayerVisible ||
                            activeTab != NavTabType.HOME
                        )
                ) {
                    when {
                        navOrbMenuExpanded -> navOrbMenuExpanded = false
                        showProfileOverlay -> showProfileOverlay = false
                        showSettingsOverlay -> showSettingsOverlay = false
                        showLyricsOverlay -> closeLyrics()
                        isPlayerVisible -> minimizePlayer()
                        activeTab != NavTabType.HOME -> switchTabWithWave(NavTabType.HOME)
                    }
                }

                // GPU-driven push/pop progress for Settings & Profile overlays (single animation owner, zero double-launch race)
                val settingsOverlayP = remember { Animatable(0f) }
                val profileOverlayP = remember { Animatable(0f) }
                var settingsPendingCloseVel by remember { mutableFloatStateOf(0f) }
                var profilePendingCloseVel by remember { mutableFloatStateOf(0f) }
                val isSettingsOverlayVisible by remember { derivedStateOf { showSettingsOverlay || settingsOverlayP.value > 0.005f } }
                val isProfileOverlayVisible by remember { derivedStateOf { showProfileOverlay || profileOverlayP.value > 0.005f } }
                val effectiveOverlayReduced = settings.reducedMotion || motionPrefs.reduced || motionPrefs.lowPower

                fun closeProfileOverlay(initialVelocity: Float = 0f) {
                    profilePendingCloseVel = initialVelocity
                    showProfileOverlay = false
                }

                fun closeSettingsOverlay(initialVelocity: Float = 0f) {
                    settingsPendingCloseVel = initialVelocity
                    showSettingsOverlay = false
                }

                LaunchedEffect(showSettingsOverlay, effectiveOverlayReduced) {
                    val target = if (showSettingsOverlay) 1f else 0f
                    val carryVel = if (!showSettingsOverlay) {
                        settingsPendingCloseVel.also { settingsPendingCloseVel = 0f }
                    } else 0f
                    if (kotlin.math.abs(settingsOverlayP.value - target) > 0.001f) {
                        settingsOverlayP.animateTo(
                            targetValue = target,
                            animationSpec = if (effectiveOverlayReduced) Motion.reduced() else Motion.sheet(),
                            initialVelocity = carryVel
                        )
                    }
                }
                LaunchedEffect(showProfileOverlay, effectiveOverlayReduced) {
                    val target = if (showProfileOverlay) 1f else 0f
                    val carryVel = if (!showProfileOverlay) {
                        profilePendingCloseVel.also { profilePendingCloseVel = 0f }
                    } else 0f
                    if (kotlin.math.abs(profileOverlayP.value - target) > 0.001f) {
                        profileOverlayP.animateTo(
                            targetValue = target,
                            animationSpec = if (effectiveOverlayReduced) Motion.reduced() else Motion.sheet(),
                            initialVelocity = carryVel
                        )
                    }
                }

                // Settings & Profile PredictiveBackHandlers are registered inside their respective overlay blocks below so they always sit atop child-screen BackHandlers in LIFO order.

                // Full-travel velocity-carrying Predictive Back for Player sheet
                PredictiveBackHandler(
                    enabled = settings.onboardingCompleted && isPlayerOpen && !showLyricsOverlay && !showSettingsOverlay && !showProfileOverlay
                ) { events ->
                    songBridgeController.cancelFlightOnly()
                    var lastP = transition.progress.value.coerceIn(0f, 1f)
                    var lastT = System.nanoTime()
                    var vel = 0f
                    try {
                        events.collect { e ->
                            val p = (1f - e.progress).coerceIn(0f, 1f)
                            val now = System.nanoTime()
                            val dt = (now - lastT) / 1_000_000_000f
                            if (dt > 0.0005f) vel = ((p - lastP) / dt).coerceIn(-6.5f, 6.5f)
                            lastP = p
                            lastT = now
                            transition.snapToProgress(p)
                        }
                        transition.close(settings.reducedMotion, normalizedVelocity = vel)
                    } catch (_: CancellationException) {
                        transition.open(settings.reducedMotion, normalizedVelocity = vel)
                    }
                }

                // Live MediaStore change observer: runs a fast GENERATION_MODIFIED delta sync (debounced 2.5s)
                DisposableEffect(hasStoragePermission, settings.safFolderUris, settings.skipShortTracks) {
                    if (!hasStoragePermission || settings.safFolderUris.isNotEmpty()) {
                        onDispose { }
                    } else {
                        var debounceJob: kotlinx.coroutines.Job? = null
                        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                            override fun onChange(selfChange: Boolean) {
                                debounceJob?.cancel()
                                debounceJob = scope.launch {
                                    delay(2_500L)
                                    runCatching {
                                        container.localMusicScanner.scanMediaStoreDelta(
                                            skipShortTracks = settings.skipShortTracks
                                        )
                                    }
                                }
                            }
                        }
                        runCatching {
                            context.contentResolver.registerContentObserver(
                                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                                true,
                                observer
                            )
                        }
                        onDispose {
                            debounceJob?.cancel()
                            runCatching { context.contentResolver.unregisterContentObserver(observer) }
                        }
                    }
                }

                var pendingExternalTracks by remember { mutableStateOf<List<TrackEntity>>(emptyList()) }

                LaunchedEffect(externalAudioRequest) {
                    val req = externalAudioRequest ?: return@LaunchedEffect
                    onExternalAudioRequestConsumed()
                    val resolved = withContext(Dispatchers.IO) {
                        ExternalAudioIntentResolver.resolveTracks(context, req)
                    }
                    if (resolved.isNotEmpty()) {
                        if (playbackState.currentTrack != null && playbackState.isPlaying) {
                            pendingExternalTracks = resolved
                        } else {
                            container.playbackController.playQueue(resolved, 0, true)
                            expandPlayer()
                        }
                    }
                }

                LaunchedEffect(shortcutAction, allTracks.size, playbackState.currentTrack?.id) {
                    val action = shortcutAction ?: return@LaunchedEffect
                    when (action) {
                        VinChordShortcutAction.SHUFFLE_ALL -> {
                            if (allTracks.isNotEmpty()) {
                                onShortcutActionConsumed()
                                container.playbackController.playQueue(allTracks.shuffled(), 0, true)
                                expandPlayer()
                            }
                        }

                        VinChordShortcutAction.RESUME_LAST -> {
                            if (playbackState.currentTrack != null) {
                                onShortcutActionConsumed()
                                container.playbackController.play()
                                expandPlayer()
                            } else if (allTracks.isNotEmpty()) {
                                onShortcutActionConsumed()
                                val matchedIdx = allTracks.indexOfFirst { it.id == settings.lastTrackId }
                                val targetIdx = if (matchedIdx >= 0) matchedIdx else 0
                                container.playbackController.playQueue(allTracks, targetIdx, true)
                                if (matchedIdx >= 0 && settings.lastPositionMs > 0L) {
                                    container.playbackController.seekTo(settings.lastPositionMs)
                                }
                                expandPlayer()
                            }
                        }
                    }
                }

                if (pendingExternalTracks.isNotEmpty()) {
                    val tracksToHandle = pendingExternalTracks
                    val firstTrack = tracksToHandle.first()
                    val headline = if (tracksToHandle.size == 1) {
                        firstTrack.title
                    } else {
                        "${tracksToHandle.size} Audio Tracks"
                    }
                    val subtitle = if (tracksToHandle.size == 1) {
                        "${firstTrack.artist} · ${firstTrack.codec.ifBlank { "Audio" }}"
                    } else {
                        "Starting with ${firstTrack.title}"
                    }
                    FrostedGlassDialog(onDismissRequest = { pendingExternalTracks = emptyList() }) {
                        Text(
                            text = "Open External Audio",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = headline,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 2
                        )
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    tracksToHandle.forEach { container.playbackController.addToQueue(it) }
                                    pendingExternalTracks = emptyList()
                                },
                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Text("Add to Queue")
                            }
                            Button(
                                onClick = {
                                    container.playbackController.playQueue(tracksToHandle, 0, true)
                                    pendingExternalTracks = emptyList()
                                    expandPlayer()
                                },
                                modifier = Modifier.weight(1f).vinylBouncyTouch(pressedScale = 0.94f)
                            ) {
                                Text("Play Now")
                            }
                        }
                    }
                }

                if (settings.onboardingCompleted || onboardingExitOverlayActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        // Main app surface: recedes 30% left with a gentle dim whenever Settings or Profile slides in
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (!effectiveOverlayReduced) {
                                        val overlayP = maxOf(settingsOverlayP.value, profileOverlayP.value).coerceIn(0f, 1f)
                                        if (overlayP > 0.001f) {
                                            translationX = -size.width * 0.30f * overlayP
                                        }
                                    }
                                }
                                .drawWithContent {
                                    drawContent()
                                    val overlayP = maxOf(settingsOverlayP.value, profileOverlayP.value).coerceIn(0f, 1f)
                                    if (overlayP > 0.002f) {
                                        val dimMax = if (isDark) 0.28f else 0.14f
                                        drawRect(Color.Black.copy(alpha = dimMax * overlayP))
                                    }
                                }
                        ) {

                            // Direction-aware tab transition preserving per-tab scroll state (Step 5a)
                            // Single shared Haze backdrop source (strictly sibling to Dock & overlays)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        if (!settings.reducedMotion) {
                                            val p = effectivePlayerVisualProgress()
                                            if (p > 0.001f) {
                                                val s = lerp(1f, 0.945f, p)
                                                scaleX = s
                                                scaleY = s
                                                alpha = lerp(1f, 0.50f, p)
                                            }
                                        }
                                    }
                                    .then(
                                        if (settings.glassSurfaceStyle == GlassSurfaceStyle.FROSTED &&
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                        ) {
                                            Modifier.hazeSource(state = quietGlassHazeState)
                                        } else Modifier
                                    )
                                    .then(
                                        if (settings.glassSurfaceStyle == GlassSurfaceStyle.GLASSMORPHISM &&
                                            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
                                        ) {
                                            Modifier.layerBackdrop(liquidGlassBackdrop)
                                        } else Modifier
                                    )
                                    .nestedScroll(autoHideScrollConnection)
                            ) {
                                CompositionLocalProvider(
                                    LocalQuietGlassHazeState provides null,
                                    LocalLiquidGlassBackdrop provides null
                                ) {
                                DistortionWaveTransitionHost(
                                    targetState = activeTab,
                                    waveOriginInRoot = waveOriginInRoot,
                                    modifier = Modifier.fillMaxSize()
                                ) { tab ->
                                    saveable.SaveableStateProvider(tab.name) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .then(
                                                    if (tab != NavTabType.HOME &&
                                                        tab != NavTabType.LIBRARY &&
                                                        tab != NavTabType.ALBUMS &&
                                                        tab != NavTabType.FOLDERS &&
                                                        tab != NavTabType.ARTISTS &&
                                                        tab != NavTabType.PLAYLISTS &&
                                                        tab != NavTabType.SETTINGS
                                                    ) Modifier.statusBarsPadding() else Modifier
                                                )
                                        ) {
                                        when (tab) {
                                            NavTabType.HOME -> HomeScreen(
                                                allTracks = allTracks,
                                                recentlyPlayed = recentlyPlayed,
                                                habitRankedTracks = habitRankedTracks,
                                                recentlyAdded = recentlyAdded,
                                                favourites = favourites,
                                                albums = albums,
                                                playlists = playlists,
                                                homeCategories = settings.homeCategories,
                                                profileName = settings.profileName,
                                                profileAvatarUri = settings.profileAvatarUri,
                                                reducedMotion = settings.reducedMotion,
                                                onPlayTracks = { list, idx ->
                                                    container.playbackController.playQueue(list, idx, true)
                                                    expandPlayer()
                                                },
                                                onOpenPlaylists = {
                                                    switchTabWithWave(NavTabType.PLAYLISTS)
                                                },
                                                onOpenAlbums = {
                                                    switchTabWithWave(NavTabType.ALBUMS)
                                                },
                                                onOpenProfile = { showProfileOverlay = true },
                                                onOpenSettings = { origin ->
                                                    navOrbMenuExpanded = false
                                                    switchTabWithWave(NavTabType.SETTINGS, origin)
                                                },
                                                onHoldTracks = { holdTitle, tracks ->
                                                    homeHoldTitle = holdTitle
                                                    homeHoldTracks = tracks
                                                },
                                                currentTrack = currentTrack,
                                                heroCarouselMode = settings.heroCarouselMode,
                                                heroCarouselStyle = settings.heroCarouselStyle,
                                                heroCarouselAutoSlide = settings.heroCarouselAutoSlide,
                                                heroPinnedPlaylistId = settings.heroPinnedPlaylistId,
                                                showListeningJourneyBanners = settings.showListeningJourneyBanners,
                                                listeningStats = stats,
                                                bpmProvider = { trackId -> container.autoMixEngine.getSummary(trackId)?.bpm ?: 0.0 },
                                                playlistDao = container.database.playlistDao(),
                                                onHeroCarouselModeChanged = { mode ->
                                                    scope.launch { container.preferencesRepository.setHeroCarouselMode(mode) }
                                                },
                                                onHeroPinnedPlaylistChanged = { plId ->
                                                    scope.launch { container.preferencesRepository.setHeroPinnedPlaylistId(plId) }
                                                },
                                                onShowListeningJourneyBannersChanged = { show ->
                                                    scope.launch { container.preferencesRepository.setShowListeningJourneyBanners(show) }
                                                }
                                            )

                                            NavTabType.LIBRARY,
                                            NavTabType.ALBUMS,
                                            NavTabType.FOLDERS,
                                            NavTabType.ARTISTS -> LibraryScreen(
                                                libraryPagingProvider = container.libraryPagingProvider,
                                                onNavigateHome = { switchTabWithWave(NavTabType.HOME) },
                                                allTracks = allTracks,
                                                isOverlayCovering = isPlayerVisible || showLyricsOverlay || showSettingsOverlay || showProfileOverlay,
                                                albums = albums,
                                                artists = artists,
                                                artistProfiles = artistProfilesMap,
                                                artistArtworks = artistArtworksMap,
                                                pendingNavigation = pendingLibraryNavigation,
                                                onConsumePendingNavigation = { pendingLibraryNavigation = null },
                                                onEnsureArtistEnriched = { name, trackTitles, albumTitles, forceRefresh ->
                                                    scope.launch {
                                                        container.artistEnrichmentRepository.ensureArtistEnriched(
                                                            artistName = name,
                                                            localTrackTitles = trackTitles,
                                                            localAlbumTitles = albumTitles,
                                                            forceRefresh = forceRefresh
                                                        )
                                                    }
                                                },
                                                recentlyAdded = recentlyAdded,
                                                recentlyPlayed = recentlyPlayed,
                                                favourites = favourites,
                                                playlists = playlists,
                                                currentTrackId = currentTrack?.id,
                                                isPlaying = playbackState.playWhenReady,
                                                currentSort = settings.librarySort,
                                                currentSortAscending = settings.librarySortAscending,
                                                viewMode = settings.libraryViewMode,
                                                reducedMotion = settings.reducedMotion,
                                                isScanning = isScanning,
                                                hasStoragePermission = hasStoragePermission,
                                                hasSelectedFolders = settings.safFolderUris.isNotEmpty(),
                                                safFolderUris = settings.safFolderUris.toList(),
                                                skipShortTracks = settings.skipShortTracks,
                                                onToggleSkipShortTracks = { enabled ->
                                                    scope.launch { container.preferencesRepository.setSkipShortTracks(enabled) }
                                                },
                                                libraryGridHideText = settings.libraryGridHideText,
                                                onToggleLibraryGridHideText = { enabled ->
                                                    scope.launch { container.preferencesRepository.setLibraryGridHideText(enabled) }
                                                },
                                                onAddSafFolder = { uriStr ->
                                                    scope.launch {
                                                        container.preferencesRepository.addSafFolder(uriStr)
                                                        isScanning = true
                                                        lastScanResult = container.localMusicScanner.scanLibrary(
                                                            safFolderUris = settings.safFolderUris + uriStr,
                                                            skipShortTracks = settings.skipShortTracks,
                                                            includeWholeStorage = false
                                                        )
                                                        isScanning = false
                                                    }
                                                },
                                                onRemoveSafFolder = { uriStr ->
                                                    scope.launch {
                                                        container.preferencesRepository.removeSafFolder(uriStr)
                                                        isScanning = true
                                                        lastScanResult = container.localMusicScanner.scanLibrary(
                                                            safFolderUris = settings.safFolderUris - uriStr,
                                                            skipShortTracks = settings.skipShortTracks,
                                                            includeWholeStorage = false
                                                        )
                                                        isScanning = false
                                                    }
                                                },
                                                profileName = settings.profileName,
                                                profileAvatarUri = settings.profileAvatarUri,
                                                initialSection = when (tab) {
                                                    NavTabType.ALBUMS -> LibrarySection.ALBUMS
                                                    NavTabType.FOLDERS -> LibrarySection.FOLDERS
                                                    NavTabType.ARTISTS -> LibrarySection.ARTISTS
                                                    else -> LibrarySection.ALL_SONGS
                                                },
                                                cloudServers = settings.cloudServers,
                                                cloudCellularQuality = settings.cloudCellularQuality,
                                                cloudMusicManager = container.cloudMusicManager,
                                                downloadedCloudIds = downloadedCloudIds,
                                                downloadingCloudIds = downloadingCloudIds,
                                                onAddCloudTrackToPlaylist = handleAddCloudTrackToPlaylist,
                                                onDownloadCloudTrack = handleDownloadCloudTrack,
                                                onRemoveCloudDownload = handleRemoveCloudDownload,
                                                onSaveCloudServers = { updated ->
                                                    scope.launch { container.preferencesRepository.setCloudServers(updated) }
                                                },
                                                onOpenCloudSettings = { switchTabWithWave(NavTabType.SETTINGS) },
                                                onOpenProfile = { showProfileOverlay = true },
                                                onRequestPermission = onRequestPermission,
                                                onScanLibrary = {
                                                    scope.launch {
                                                        isScanning = true
                                                        lastScanResult = container.localMusicScanner.scanLibrary(
                                                            safFolderUris = settings.safFolderUris,
                                                            skipShortTracks = settings.skipShortTracks,
                                                            includeWholeStorage = false
                                                        )
                                                        isScanning = false
                                                    }
                                                },
                                                onSortChanged = { scope.launch { container.preferencesRepository.setLibrarySort(it) } },
                                                onSortAscendingChanged = { scope.launch { container.preferencesRepository.setLibrarySortAscending(it) } },
                                                onViewModeChanged = { scope.launch { container.preferencesRepository.setLibraryViewMode(it) } },
                                                onPlayTracks = { list, idx ->
                                                    container.playbackController.playQueue(list, idx, true)
                                                    expandPlayer()
                                                },
                                                onPlayNext = { container.playbackController.playNext(it) },
                                                onAddToQueue = { container.playbackController.addToQueue(it) },
                                                onAddToPlaylist = { plId, trackId ->
                                                    scope.launch(Dispatchers.IO) {
                                                        val nextPos = container.database.playlistDao().getMaxPosition(plId) + 1
                                                        container.database.playlistDao().addTrackToPlaylist(
                                                            PlaylistTrackCrossRef(plId, trackId, nextPos)
                                                        )
                                                    }
                                                },
                                                onCreatePlaylistAndAdd = { name, tracks ->
                                                    scope.launch(Dispatchers.IO) {
                                                        val newId = container.database.playlistDao().insertPlaylist(PlaylistEntity(name = name))
                                                        tracks.forEachIndexed { i, t ->
                                                            container.database.playlistDao().addTrackToPlaylist(
                                                                PlaylistTrackCrossRef(newId, t.id, i)
                                                            )
                                                        }
                                                    }
                                                },
                                                onToggleFavourite = { track ->
                                                    scope.launch(Dispatchers.IO) {
                                                        val next = !track.isFavourite
                                                        container.database.trackDao().setFavourite(track.id, next)
                                                        container.playbackController.refreshTrackMetadataInQueue(track.copy(isFavourite = next))
                                                    }
                                                },
                                                onEditArtwork = { track ->
                                                    editingMetadataInitialTab = TrackStudioTab.ARTWORK
                                                    editingMetadataTrack = track
                                                },
                                                onEditMetadata = { track ->
                                                    editingMetadataInitialTab = TrackStudioTab.METADATA
                                                    editingMetadataTrack = track
                                                },
                                                onOpenLyricsForTrack = { track ->
                                                    container.playbackController.playSingle(track)
                                                    expandPlayer()
                                                    openLyrics()
                                                },
                                                onSpotlightProgressChanged = { crateSpotlightProgress.floatValue = it },
                                                onMultiSelectActiveChanged = { libraryMultiSelectActive = it },
                                                onScrollAutoHideChanged = { hidden ->
                                                    if (settings.autoHideNavBar && !libraryMultiSelectActive) {
                                                        navBarHidden = hidden
                                                    }
                                                },
                                                onDeleteFromLibrary = { tracksToRemove ->
                                                    val ids = tracksToRemove.map { it.id }
                                                    if (ids.isNotEmpty()) {
                                                        scope.launch(Dispatchers.IO) {
                                                            container.database.trackDao().deleteByIds(ids)
                                                        }
                                                    }
                                                },
                                                onDeletePermanently = { tracksToDelete ->
                                                    val uris = tracksToDelete.mapNotNull { t ->
                                                        runCatching { Uri.parse(t.contentUri) }.getOrNull()
                                                    }
                                                    val ids = tracksToDelete.map { it.id }
                                                    onDeleteMediaUrisPermanently(uris) { deleted ->
                                                        if (deleted && ids.isNotEmpty()) {
                                                            scope.launch(Dispatchers.IO) {
                                                                container.database.trackDao().deleteByIds(ids)
                                                            }
                                                        }
                                                    }
                                                },
                                                playlistsContent = { onBackFromPlaylists ->
                                                    Column(modifier = Modifier.fillMaxSize()) {
                                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                                            PlaylistsScreen(
                                                                onBack = onBackFromPlaylists,
                                                                downloadedCloudIds = downloadedCloudIds,
                                                                enabledCloudServerNames = enabledCloudServerNames,
                                                                isCloudNetworkAvailable = isCloudNetworkAvailable,
                                                                playlists = playlists,
                                                                favouriteTracks = favourites,
                                                                allTracks = allTracks,
                                                                playlistDao = container.database.playlistDao(),
                                                                onCreatePlaylist = { name ->
                                                                    scope.launch(Dispatchers.IO) {
                                                                        container.database.playlistDao().insertPlaylist(PlaylistEntity(name = name))
                                                                    }
                                                                },
                                                                onRenamePlaylist = { pl, newName ->
                                                                    scope.launch(Dispatchers.IO) {
                                                                        container.database.playlistDao().updatePlaylist(
                                                                            pl.copy(name = newName, updatedAt = System.currentTimeMillis())
                                                                        )
                                                                    }
                                                                },
                                                                onDeletePlaylist = { pl ->
                                                                    scope.launch(Dispatchers.IO) {
                                                                        container.database.playlistDao().deletePlaylist(pl)
                                                                    }
                                                                },
                                                                onPickPlaylistCover = { pl ->
                                                                    onPickImage { uri ->
                                                                        scope.launch {
                                                                            val saved = container.artworkRepository.saveCustomImage(uri, "playlist", pl.id)
                                                                            if (saved != null) {
                                                                                container.database.playlistDao().updatePlaylist(
                                                                                    pl.copy(customCoverUri = saved, updatedAt = System.currentTimeMillis())
                                                                                )
                                                                            }
                                                                        }
                                                                    }
                                                                },
                                                                onAddTracksToPlaylist = { plId, trackIds ->
                                                                    scope.launch(Dispatchers.IO) {
                                                                        var nextPos = container.database.playlistDao().getMaxPosition(plId) + 1
                                                                        trackIds.forEach { tid ->
                                                                            container.database.playlistDao().addTrackToPlaylist(
                                                                                PlaylistTrackCrossRef(plId, tid, nextPos++)
                                                                            )
                                                                        }
                                                                    }
                                                                },
                                                                onRemoveTrackFromPlaylist = { plId, trackId ->
                                                                    scope.launch(Dispatchers.IO) {
                                                                        container.database.playlistDao().removeTrackFromPlaylist(plId, trackId)
                                                                    }
                                                                },
                                                                onReorderTrack = { plId, tracks, fromIdx, toIdx ->
                                                                    scope.launch(Dispatchers.IO) {
                                                                        val mutable = tracks.toMutableList()
                                                                        val moved = mutable.removeAt(fromIdx)
                                                                        mutable.add(toIdx, moved)
                                                                        mutable.forEachIndexed { pos, t ->
                                                                            container.database.playlistDao().updateTrackPosition(plId, t.id, pos)
                                                                        }
                                                                    }
                                                                },
                                                                profileName = settings.profileName,
                                                                profileAvatarUri = settings.profileAvatarUri,
                                                                onOpenProfile = { showProfileOverlay = true },
                                                                onPlayTracks = { list, idx ->
                                                                    container.playbackController.playQueue(list, idx, true)
                                                                    expandPlayer()
                                                                },
                                                                onShuffleTracks = { list ->
                                                                    container.playbackController.playQueue(list.shuffled(), 0, true)
                                                                    expandPlayer()
                                                                },
                                                                onSmartDjPlayTracks = { list -> container.playbackController.playSmartDjQueue(list) },
                                                                blendSettings = settings.blendSettings,
                                                                autoMixEngine = container.autoMixEngine,
                                                                onUpdateBlendSettings = { nextBlend ->
                                                                    scope.launch { container.preferencesRepository.setBlendSettings(nextBlend) }
                                                                },
                                                                onApplyPlaylistDjOrder = { plId, sorted ->
                                                                    scope.launch(Dispatchers.IO) {
                                                                        sorted.forEachIndexed { pos, t ->
                                                                            container.database.playlistDao().updateTrackPosition(plId, t.id, pos)
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            )

                                            NavTabType.SEARCH -> SearchScreen(
                                                allTracks = allTracks,
                                                playlists = playlists,
                                                currentTrackId = currentTrack?.id,
                                                profileName = settings.profileName,
                                                profileAvatarUri = settings.profileAvatarUri,
                                                onOpenProfile = { showProfileOverlay = true },
                                                onPlayTracks = { list, idx ->
                                                    container.playbackController.playQueue(list, idx, true)
                                                    expandPlayer()
                                                },
                                                onPlayNext = { container.playbackController.playNext(it) },
                                                onAddToQueue = { container.playbackController.addToQueue(it) },
                                                onAddTrackToPlaylist = { plId, trackId ->
                                                    scope.launch(Dispatchers.IO) {
                                                        val nextPos = container.database.playlistDao().getMaxPosition(plId) + 1
                                                        container.database.playlistDao().addTrackToPlaylist(
                                                            PlaylistTrackCrossRef(plId, trackId, nextPos)
                                                        )
                                                    }
                                                },
                                                onToggleFavourite = { track ->
                                                    scope.launch(Dispatchers.IO) {
                                                        val next = !track.isFavourite
                                                        container.database.trackDao().setFavourite(track.id, next)
                                                        container.playbackController.refreshTrackMetadataInQueue(track.copy(isFavourite = next))
                                                    }
                                                },
                                                onEditMetadata = { track ->
                                                    editingMetadataInitialTab = TrackStudioTab.METADATA
                                                    editingMetadataTrack = track
                                                },
                                                onOpenLyricsForTrack = { track ->
                                                    container.playbackController.playSingle(track)
                                                    expandPlayer()
                                                    openLyrics()
                                                },
                                                cloudServers = settings.cloudServers,
                                                cloudCellularQuality = settings.cloudCellularQuality,
                                                cloudMusicManager = container.cloudMusicManager,
                                                downloadedCloudIds = downloadedCloudIds,
                                                downloadingCloudIds = downloadingCloudIds,
                                                onAddCloudTrackToPlaylist = handleAddCloudTrackToPlaylist,
                                                onDownloadCloudTrack = handleDownloadCloudTrack,
                                                onRemoveCloudDownload = handleRemoveCloudDownload,
                                                libraryPagingProvider = container.libraryPagingProvider
                                            )

                                            NavTabType.PLAYLISTS -> PlaylistsScreen(
                                                downloadedCloudIds = downloadedCloudIds,
                                                enabledCloudServerNames = enabledCloudServerNames,
                                                isCloudNetworkAvailable = isCloudNetworkAvailable,
                                                playlists = playlists,
                                                favouriteTracks = favourites,
                                                allTracks = allTracks,
                                                playlistDao = container.database.playlistDao(),
                                                onCreatePlaylist = { name ->
                                                    scope.launch(Dispatchers.IO) {
                                                        container.database.playlistDao().insertPlaylist(PlaylistEntity(name = name))
                                                    }
                                                },
                                                onRenamePlaylist = { pl, newName ->
                                                    scope.launch(Dispatchers.IO) {
                                                        container.database.playlistDao().updatePlaylist(
                                                            pl.copy(name = newName, updatedAt = System.currentTimeMillis())
                                                        )
                                                    }
                                                },
                                                onDeletePlaylist = { pl ->
                                                    scope.launch(Dispatchers.IO) {
                                                        container.database.playlistDao().deletePlaylist(pl)
                                                    }
                                                },
                                                onPickPlaylistCover = { pl ->
                                                    onPickImage { uri ->
                                                        scope.launch {
                                                            val saved = container.artworkRepository.saveCustomImage(uri, "playlist", pl.id)
                                                            if (saved != null) {
                                                                container.database.playlistDao().updatePlaylist(
                                                                    pl.copy(customCoverUri = saved, updatedAt = System.currentTimeMillis())
                                                                )
                                                            }
                                                        }
                                                    }
                                                },
                                                onAddTracksToPlaylist = { plId, trackIds ->
                                                    scope.launch(Dispatchers.IO) {
                                                        var nextPos = container.database.playlistDao().getMaxPosition(plId) + 1
                                                        trackIds.forEach { tid ->
                                                            container.database.playlistDao().addTrackToPlaylist(
                                                                PlaylistTrackCrossRef(plId, tid, nextPos++)
                                                            )
                                                        }
                                                    }
                                                },
                                                onRemoveTrackFromPlaylist = { plId, trackId ->
                                                    scope.launch(Dispatchers.IO) {
                                                        container.database.playlistDao().removeTrackFromPlaylist(plId, trackId)
                                                    }
                                                },
                                                onReorderTrack = { plId, tracks, fromIdx, toIdx ->
                                                    scope.launch(Dispatchers.IO) {
                                                        val mutable = tracks.toMutableList()
                                                        val moved = mutable.removeAt(fromIdx)
                                                        mutable.add(toIdx, moved)
                                                        mutable.forEachIndexed { pos, t ->
                                                            container.database.playlistDao().updateTrackPosition(plId, t.id, pos)
                                                        }
                                                    }
                                                },
                                                profileName = settings.profileName,
                                                profileAvatarUri = settings.profileAvatarUri,
                                                onOpenProfile = { showProfileOverlay = true },
                                                onBack = { switchTabWithWave(NavTabType.HOME) },
                                                onPlayTracks = { list, idx ->
                                                    container.playbackController.playQueue(list, idx, true)
                                                    expandPlayer()
                                                },
                                                onShuffleTracks = { list ->
                                                    container.playbackController.playQueue(list.shuffled(), 0, true)
                                                    expandPlayer()
                                                },
                                                onSmartDjPlayTracks = { list -> container.playbackController.playSmartDjQueue(list) },
                                                blendSettings = settings.blendSettings,
                                                autoMixEngine = container.autoMixEngine,
                                                onUpdateBlendSettings = { nextBlend ->
                                                    scope.launch { container.preferencesRepository.setBlendSettings(nextBlend) }
                                                },
                                                onApplyPlaylistDjOrder = { plId, sorted ->
                                                    scope.launch(Dispatchers.IO) {
                                                        sorted.forEachIndexed { pos, t ->
                                                            container.database.playlistDao().updateTrackPosition(plId, t.id, pos)
                                                        }
                                                    }
                                                }
                                            )

                                            NavTabType.SETTINGS -> SettingsScreen(
                                                settings = settings,
                                                updateManager = container.updateManager,
                                                onBack = { switchTabWithWave(NavTabType.HOME) },
                                                onThemeModeChanged = { scope.launch { container.preferencesRepository.setThemeMode(it) } },
                                                onGlassSurfaceStyleChanged = { scope.launch { container.preferencesRepository.setGlassSurfaceStyle(it) } },
                                                onHighRefreshRateChanged = { scope.launch { container.preferencesRepository.setHighRefreshRate(it) } },
                                                onHomeCategoriesChanged = { scope.launch { container.preferencesRepository.setHomeCategories(it) } },
                                                onNavBarTabsChanged = { scope.launch { container.preferencesRepository.setNavBarTabs(it) } },
                            onAutoHideNavBarChanged = { scope.launch { container.preferencesRepository.setAutoHideNavBar(it) } },
                            onStartupScreenChanged = { scope.launch { container.preferencesRepository.setStartupScreen(it) } },
                            onTitleFontChanged = { scope.launch { container.preferencesRepository.setTitleFont(it) } },
                            onSubtitleFontChanged = { scope.launch { container.preferencesRepository.setSubtitleFont(it) } },
                            onSongTitleFontChanged = { scope.launch { container.preferencesRepository.setSongTitleFont(it) } },
                            onUiTextFontChanged = { scope.launch { container.preferencesRepository.setUiTextFont(it) } },
                            onLyricsFontChanged = { scope.launch { container.preferencesRepository.setLyricsFont(it) } },
                            onAllFontsChanged = { scope.launch { container.preferencesRepository.setAllFonts(it) } },
                                                isEmbeddedTab = true,
                                                onOpenProfile = { showProfileOverlay = true },
                                                onPauseBehaviorChanged = { scope.launch { container.preferencesRepository.setPauseBehavior(it) } },
                                                onPlayerStageThemeChanged = { scope.launch { container.preferencesRepository.setPlayerStageTheme(it) } },
                                                onDiscMaterialChanged = { scope.launch { container.preferencesRepository.setDiscMaterial(it) } },
                                                onManualScrubChanged = { scope.launch { container.preferencesRepository.setManualVinylScrubbing(it) } },
                                                onReducedMotionChanged = { scope.launch { container.preferencesRepository.setReducedMotion(it) } },
                                                onParallaxDepthChanged = { scope.launch { container.preferencesRepository.setParallaxDepthEnabled(it) } },
                                                playlists = playlists,
                                                onHeroCarouselModeChanged = { scope.launch { container.preferencesRepository.setHeroCarouselMode(it) } },
                                                onHeroCarouselStyleChanged = { scope.launch { container.preferencesRepository.setHeroCarouselStyle(it) } },
                                                onHeroCarouselAutoSlideChanged = { scope.launch { container.preferencesRepository.setHeroCarouselAutoSlide(it) } },
                                                onHeroPinnedPlaylistChanged = { scope.launch { container.preferencesRepository.setHeroPinnedPlaylistId(it) } },
                                                onShowListeningJourneyBannersChanged = { scope.launch { container.preferencesRepository.setShowListeningJourneyBanners(it) } },
                                                onPreferredTranslationLanguageChanged = { scope.launch { container.preferencesRepository.setPreferredTranslationLanguage(it) } },
                                                onAutoTranslateLyricsChanged = { scope.launch { container.preferencesRepository.setAutoTranslateLyrics(it) } },
                                                onAutoRomanizeLyricsChanged = { scope.launch { container.preferencesRepository.setAutoRomanizeLyrics(it) } },
                                                onLyricsDisplayModeChanged = { scope.launch { container.preferencesRepository.setLyricsDisplayMode(it) } },
                                                onLyricsAnimationStyleChanged = { scope.launch { container.preferencesRepository.setLyricsAnimationStyle(it) } },
                                                onLyricsColorModeChanged = { scope.launch { container.preferencesRepository.setLyricsColorMode(it) } },
                                                onLyricsColorPaletteChanged = { scope.launch { container.preferencesRepository.setLyricsColorPalette(it) } },
                                                onLyricsAlignmentChanged = { scope.launch { container.preferencesRepository.setLyricsAlignment(it) } },
                                                onLyricsBackgroundStyleChanged = { scope.launch { container.preferencesRepository.setLyricsBackgroundStyle(it) } },
                                                onLyricsBlurInactiveChanged = { scope.launch { container.preferencesRepository.setLyricsBlurInactive(it) } },
                                                onSaveAiTranslationConfig = { cfg ->
                                                    scope.launch {
                                                        container.preferencesRepository.setAiTranslationConfig(
                                                            cfg.provider,
                                                            cfg.apiKey,
                                                            cfg.model,
                                                            cfg.customBaseUrl,
                                                            cfg.style
                                                        )
                                                    }
                                                },
                                                allTracks = allTracks,
                            onHapticsEnabledChanged = { scope.launch { container.preferencesRepository.setHapticsEnabled(it) } },
                                                onAnimationIntensityChanged = { scope.launch { container.preferencesRepository.setAnimationIntensity(it) } },
                                                onGaplessChanged = { scope.launch { container.preferencesRepository.setGaplessPlayback(it) } },
                                                onSkipShortTracksChanged = { scope.launch { container.preferencesRepository.setSkipShortTracks(it) } },
                                                onOnlineLyricsChanged = { scope.launch { container.preferencesRepository.setOnlineLyricsEnabled(it) } },
                            onLyricsProvidersChanged = { order, disabled -> scope.launch { container.preferencesRepository.setLyricsProviderSettings(order, disabled) } },
                                                onOnlineMetadataChanged = { scope.launch { container.preferencesRepository.setOnlineMetadataEnabled(it) } },
                                                onFingerprintConsentChanged = { scope.launch { container.preferencesRepository.setFingerprintConsent(it) } },
                                                onAcoustIdKeySaved = { scope.launch { container.preferencesRepository.setAcoustIdApiKey(it) } },
                                                onAddSafFolder = {
                                                    onPickSafFolder { uri ->
                                                        scope.launch {
                                                            container.preferencesRepository.addSafFolder(uri.toString())
                                                            isScanning = true
                                                            lastScanResult = container.localMusicScanner.scanLibrary(
                                                                safFolderUris = settings.safFolderUris + uri.toString(),
                                                                skipShortTracks = settings.skipShortTracks,
                                                                includeWholeStorage = false
                                                            )
                                                            isScanning = false
                                                        }
                                                    }
                                                },
                                                onRemoveSafFolder = { scope.launch { container.preferencesRepository.removeSafFolder(it) } },
                                                onScanSelectedFolders = {
                                                    scope.launch {
                                                        isScanning = true
                                                        lastScanResult = container.localMusicScanner.scanLibrary(
                                                            safFolderUris = settings.safFolderUris,
                                                            skipShortTracks = settings.skipShortTracks,
                                                            includeWholeStorage = false
                                                        )
                                                        isScanning = false
                                                    }
                                                },
                                                onScanWholeStorage = {
                                                    scope.launch {
                                                        isScanning = true
                                                        lastScanResult = container.localMusicScanner.scanLibrary(
                                                            safFolderUris = settings.safFolderUris,
                                                            skipShortTracks = settings.skipShortTracks,
                                                            includeWholeStorage = true
                                                        )
                                                        isScanning = false
                                                    }
                                                },
                                                onClearLyricsCache = { scope.launch { container.lyricsRepository.clearCache() } },
                                                audioOutputStatus = audioOutputStatus,
                            onAudioOutputModeChanged = { mode ->
                                scope.launch {
                                    container.preferencesRepository.setAudioOutputMode(mode)
                                    if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                                        container.equalizerEngine.setEnabled(false)
                                        container.playbackController.setPlaybackSpeed(1.0f)
                                        container.usbDacManager.requestPermissionForActiveDac()
                                    }
                                }
                            },
                            onResamplingPolicyChanged = { policy ->
                                scope.launch { container.preferencesRepository.setResamplingPolicy(policy) }
                            },
                            onPreviewFirstBootSplash = { showPreviewFirstBootSplash = true },
                            audioCallbacks = audioSettingsCallbacks,
                            cloudMusicManager = container.cloudMusicManager,
                            onSaveCloudServers = { list -> scope.launch { container.preferencesRepository.setCloudServers(list) } },
                            onChangeCloudCellularQuality = { q -> scope.launch { container.preferencesRepository.setCloudCellularQuality(q) } },
                            onReplayOnboarding = {
                                                    scope.launch { container.preferencesRepository.setOnboardingCompleted(false) }
                                                }
                                            )
                                        }
                                                                            }
                                    }
                                }
                                }
                            }

                            // Build 80 Morphing Glass Dock:
                            // State A (navHideProgress = 0): Mini-Player sits above the static 5-icon glowing navbar.
                            // State B (navHideProgress = 1): Mini-Player shifts down between the dynamic left active-tab orb
                            //                                and the permanent right Settings orb.
                            // Stays composed throughout drag so MiniPlayer expand gesture & FlyingDisc anchors stay 100% live!
                            val selectedIdx = activeNavTabs.indexOf(activeTab).coerceAtLeast(0)
                            val activeNavAccent = monochromeAccent

                            // Audiophile Console Left Navigation Rail on Tablets, Unfolded Foldables, and Phone Landscape
                            if (adaptiveLayout.useNavRail) {
                                QuietGlassNavRail(
                                    items = navItems,
                                    selectedIndex = selectedIdx,
                                    onSelect = { idx -> activeNavTabs.getOrNull(idx)?.let { switchTabWithWave(it) } },
                                    compact = adaptiveLayout.isCompactRail,
                                    activeAccentColor = if (currentTrack != null || cachedMiniTrack != null) activeNavAccent else null,
                                    modifier = Modifier
                                        .align(Alignment.CenterStart)
                                        .statusBarsPadding()
                                        .navigationBarsPadding()
                                        .padding(start = 10.dp)
                                        .graphicsLayer {
                                            val p = effectivePlayerVisualProgress()
                                            val sp = crateSpotlightProgress.floatValue
                                            val railHide = navHideProgressState.value.coerceIn(0f, 1f)
                                            val playerFade = (1f - p * 1.65f).coerceIn(0f, 1f)
                                            val crateFade = (1f - sp * 1.45f).coerceIn(0f, 1f)
                                            alpha = playerFade * crateFade * (1f - railHide)
                                            translationX = -sp * 24.dp.toPx() - railHide * 92.dp.toPx()
                                        }
                                )
                            }

                            CompositionLocalProvider(LocalQuietGlassInteractiveMotion provides isInteractiveMotionActive) {
                            // Phase 2 Revamp: Gooey Melt vertical nav stack emerging upward from the left orb
                            if (!adaptiveLayout.useNavRail && !adaptiveLayout.isFlipCover) {
                                val gooeyNavItems = remember(activeTab) {
                                    listOf(
                                        GooeyOrbItem(
                                            id = NavTabType.PLAYLISTS.name,
                                            label = "Playlists",
                                            icon = Icons.Default.QueueMusic,
                                            isSelected = activeTab == NavTabType.PLAYLISTS
                                        ),
                                        GooeyOrbItem(
                                            id = NavTabType.ARTISTS.name,
                                            label = "Artists",
                                            icon = Icons.Default.Person,
                                            isSelected = activeTab == NavTabType.ARTISTS
                                        ),
                                        GooeyOrbItem(
                                            id = NavTabType.ALBUMS.name,
                                            label = "Albums",
                                            icon = Icons.Default.Album,
                                            isSelected = activeTab == NavTabType.ALBUMS
                                        ),
                                        GooeyOrbItem(
                                            id = NavTabType.LIBRARY.name,
                                            label = "Library",
                                            icon = Icons.Default.LibraryMusic,
                                            isSelected = activeTab == NavTabType.LIBRARY
                                        ),
                                        GooeyOrbItem(
                                            id = NavTabType.HOME.name,
                                            label = "Home",
                                            icon = Icons.Default.Home,
                                            isSelected = activeTab == NavTabType.HOME
                                        )
                                    )
                                }
                                GooeyMeltOrbStack(
                                    expanded = navOrbMenuExpanded && !isPlayerVisible && !libraryMultiSelectActive,
                                    anchorCenterInRoot = leftNavOrbCenterInRoot,
                                    items = gooeyNavItems,
                                    onSelect = { orbItem, orbCenter ->
                                        val target = runCatching { NavTabType.valueOf(orbItem.id) }
                                            .getOrDefault(NavTabType.LIBRARY)
                                        switchTabWithWave(target, orbCenter)
                                    },
                                    onDismiss = { navOrbMenuExpanded = false }
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .align(if (adaptiveLayout.useNavRail) Alignment.BottomEnd else Alignment.BottomCenter)
                                    .then(
                                        when {
                                            adaptiveLayout.isShortLandscape -> Modifier.widthIn(max = 268.dp)
                                            adaptiveLayout.useNavRail -> Modifier.widthIn(max = 340.dp)
                                            adaptiveLayout.isTabletPortrait -> Modifier.widthIn(max = 520.dp).fillMaxWidth()
                                            else -> Modifier.fillMaxWidth()
                                        }
                                    )
                                    .navigationBarsPadding()
                                    .padding(bottom = if (adaptiveLayout.isShortLandscape) 8.dp else 12.dp)
                                    .height(
                                        when {
                                            adaptiveLayout.isFlipCover -> 62.dp
                                            adaptiveLayout.isShortLandscape -> 58.dp
                                            adaptiveLayout.useNavRail -> 70.dp
                                            else -> 64.dp
                                        }
                                    )
                                    .graphicsLayer {
                                        val p = effectivePlayerVisualProgress()
                                        val sp = crateSpotlightProgress.floatValue
                                        val playerFade = (1f - p * 1.65f).coerceIn(0f, 1f)
                                        val crateFade = (1f - sp * 1.45f).coerceIn(0f, 1f)
                                        alpha = playerFade * crateFade
                                        translationY = sp * 34.dp.toPx()
                                    }
                            ) {
                                val activeLeftOrbIcon = when {
                                    navOrbMenuExpanded -> Icons.Default.Close
                                    activeTab == NavTabType.PLAYLISTS -> Icons.Default.QueueMusic
                                    activeTab == NavTabType.ARTISTS -> Icons.Default.Person
                                    activeTab == NavTabType.ALBUMS -> Icons.Default.Album
                                    activeTab == NavTabType.LIBRARY -> Icons.Default.LibraryMusic
                                    else -> Icons.Default.Home
                                }
                                val activeLeftOrbLabel = if (navOrbMenuExpanded) "Close navigation" else activeTab.title

                                val navBarInteractive by remember {
                                    derivedStateOf { !libraryMultiSelectActive && multiSelectDockHideState.value < 0.85f }
                                }
                                val showDockChrome by remember {
                                    derivedStateOf { multiSelectDockHideState.value < 0.96f }
                                }

                                // Permanent Left Navigation Orb (58.dp): tap or swipe up to melt out Library/Albums/Artists/Playlists/Home
                                if (!adaptiveLayout.useNavRail && !adaptiveLayout.isFlipCover && showDockChrome) {
                                    FloatingNavOrb(
                                        icon = activeLeftOrbIcon,
                                        contentDescription = activeLeftOrbLabel,
                                        highlighted = activeTab != NavTabType.SETTINGS || navOrbMenuExpanded,
                                        onClick = {
                                            if (navBarInteractive) {
                                                navOrbMenuExpanded = !navOrbMenuExpanded
                                            }
                                        },
                                        onSwipeUp = {
                                            if (navBarInteractive && !navOrbMenuExpanded) {
                                                navOrbMenuExpanded = true
                                            }
                                        },
                                        onCenterPositioned = { center ->
                                            leftNavOrbCenterInRoot = center
                                        },
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = 14.dp, bottom = 0.dp)
                                            .graphicsLayer {
                                                val msHide = multiSelectDockHideState.value.coerceIn(0f, 1f)
                                                val playerP = effectivePlayerVisualProgress()
                                                val s = lerp(1f, 0.88f, msHide)
                                                scaleX = s
                                                scaleY = s
                                                alpha = ((1f - msHide * 1.55f) * (1f - playerP * 1.45f)).coerceIn(0f, 1f)
                                                translationY = playerP * 36.dp.toPx() + msHide * 22.dp.toPx()
                                            }
                                    )
                                }

                                // 2-Part Floating Bottom Dock: Left expanding Nav Orb + Wider Mini-Player Pill to the right edge
                                // (Settings orb now lives permanently at Home top-right beside the Profile avatar)
                                val activeMiniTrack = effectiveMiniPlaybackState.currentTrack
                                MiniPlayerDockSlot(
                                    navHideProgressState = navHideProgressState,
                                    isFlipCover = adaptiveLayout.isFlipCover,
                                    useNavRail = adaptiveLayout.useNavRail,
                                    modifier = Modifier.align(Alignment.BottomCenter)
                                ) { compactBetweenOrbs, dockModifier ->
                                    MiniPlayerBar(
                                        playbackState = effectiveMiniPlaybackState,
                                        clockTickFlow = container.playbackController.clockTick,
                                        spin = discSpin,
                                        discVisible = {
                                            val scrubDocking = !settings.reducedMotion &&
                                                !songBridgeController.ownsVisualTransition &&
                                                anchors.stage != null &&
                                                anchors.mini != null &&
                                                transition.progress.value > 0.015f &&
                                                transition.progress.value < 0.88f
                                            !(settings.onboardingCompleted && showRegularSplash) &&
                                                !songBridgeController.isFlying &&
                                                !scrubDocking
                                        },
                                        anchors = anchors,
                                        onExpand = {
                                            val trackToOpen = activeMiniTrack ?: return@MiniPlayerBar
                                            if (currentTrack == null && allTracks.isNotEmpty()) {
                                                val idx = allTracks.indexOfFirst { it.id == trackToOpen.id }.takeIf { it >= 0 } ?: 0
                                                container.playbackController.playQueue(allTracks, idx, false)
                                                if (settings.lastPositionMs > 0L) container.playbackController.seekTo(settings.lastPositionMs)
                                            }
                                            expandPlayer()
                                        },
                                        onExpandDrag = { dy ->
                                            if (activeMiniTrack == null) return@MiniPlayerBar
                                            if (songBridgeController.isFlying || songBridgeController.isClosing) {
                                                songBridgeController.cancelFlightOnly()
                                            }
                                            transition.dragBy(dy)
                                            val p = transition.progress.value
                                            songBridgeController.scrubDiscReveal(((p - 0.88f) / 0.12f).coerceIn(0f, 1f))
                                        },
                                        onExpandDragEnd = { vy ->
                                            if (activeMiniTrack == null) return@MiniPlayerBar
                                            transition.release(vy, settings.reducedMotion)
                                        },
                                        onPrevious = {
                                            if (activeMiniTrack != null) container.playbackController.previous()
                                        },
                                        onTogglePlayPause = {
                                            val trackToPlay = activeMiniTrack ?: return@MiniPlayerBar
                                            if (currentTrack == null && allTracks.isNotEmpty()) {
                                                val idx = allTracks.indexOfFirst { it.id == trackToPlay.id }.takeIf { it >= 0 } ?: 0
                                                container.playbackController.playQueue(allTracks, idx, true)
                                                if (settings.lastPositionMs > 0L) container.playbackController.seekTo(settings.lastPositionMs)
                                            } else {
                                                container.playbackController.togglePlayPause()
                                            }
                                        },
                                        onNext = {
                                            if (activeMiniTrack != null) container.playbackController.next()
                                        },
                                        onSeekTo = {
                                            if (activeMiniTrack != null) container.playbackController.seekTo(it)
                                        },
                                        compactBetweenOrbs = compactBetweenOrbs,
                                        landingPulseTrigger = miniLandingPulse,
                                        stageTheme = settings.playerStageTheme,
                                        discMaterial = settings.discMaterial,
                                        modifier = dockModifier
                                            .graphicsLayer {
                                                val p = effectivePlayerVisualProgress()
                                                val s = lerp(1f, 1.02f, (p / 0.45f).coerceIn(0f, 1f))
                                                scaleX = s
                                                scaleY = s
                                                translationY = -p * 12.dp.toPx()
                                            }
                                    )
                                }
                            }

                            } // end LocalQuietGlassInteractiveMotion (dock)

                            // Single-Owner Player Container: locked at exact resting coordinates during bridge flights,
                            // and gently fades/settles during 1:1 interactive swipe-down/up without fighting the sleeve.
                            if (isPlayerVisible || songBridgeController.ownsVisualTransition || anchorWarmup) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val warm = anchorWarmup && transition.progress.value <= 0.015f && !songBridgeController.ownsVisualTransition
                                            if (warm) {
                                                alpha = 0f
                                            } else if (songBridgeController.ownsVisualTransition) {
                                                alpha = songBridgeController.surfaceAlpha.value.coerceIn(0f, 1f)
                                                scaleX = 1f
                                                scaleY = 1f
                                                translationY = 0f
                                                clip = false
                                            } else {
                                                val pNorm = (transition.progress.value / 0.88f).coerceIn(0f, 1f)
                                                val c = 1f - pNorm
                                                alpha = ((pNorm - 0.12f) / 0.88f).coerceIn(0f, 1f)
                                                val s = lerp(0.96f, 1f, pNorm)
                                                scaleX = s
                                                scaleY = s
                                                transformOrigin = TransformOrigin(0.5f, 0.5f)
                                                translationY = c * size.height * 0.06f
                                                shape = Motion.roundedCornerShape(lerp(0f, 28f, c))
                                                clip = pNorm < 0.995f
                                            }
                                        }
                                ) {
                                    CompositionLocalProvider(LocalVinylDynamicAccent provides globalDynamicAccent) {
                                    PlayerScreen(
                                        playbackState = playbackState,
                                        clockTickFlow = container.playbackController.clockTick,
                                        settings = settings,
                                        equalizerState = eqState,
                                        audioOutputStatus = audioOutputStatus,
                                        castState = castState,
                                        onStartCastDiscovery = { container.castManager.startDiscovery() },
                                        onStopCastDiscovery = { container.castManager.stopDiscovery() },
                                        onSelectCastDevice = { routeId -> container.castManager.selectDevice(routeId) },
                                        onDisconnectCast = { container.castManager.disconnect() },
                                        onSetCastVolume = { vol -> container.castManager.setVolume(vol) },
                                        onOpenAlbum = { albumName ->
                                            showLyricsOverlay = false
                                            showSettingsOverlay = false
                                            showProfileOverlay = false
                                            minimizePlayer()
                                            val targetTab = when {
                                                NavTabType.LIBRARY in activeNavTabs -> NavTabType.LIBRARY
                                                NavTabType.ALBUMS in activeNavTabs -> NavTabType.ALBUMS
                                                else -> activeNavTabs.firstOrNull() ?: NavTabType.LIBRARY
                                            }
                                            activeTab = targetTab
                                            pendingNavNonce += 1L
                                            pendingLibraryNavigation = Triple(pendingNavNonce, "ALBUM", albumName)
                                        },
                                        onOpenArtist = { artistName ->
                                            showLyricsOverlay = false
                                            showSettingsOverlay = false
                                            showProfileOverlay = false
                                            minimizePlayer()
                                            val targetTab = when {
                                                NavTabType.LIBRARY in activeNavTabs -> NavTabType.LIBRARY
                                                NavTabType.ARTISTS in activeNavTabs -> NavTabType.ARTISTS
                                                else -> activeNavTabs.firstOrNull() ?: NavTabType.LIBRARY
                                            }
                                            activeTab = targetTab
                                            pendingNavNonce += 1L
                                            pendingLibraryNavigation = Triple(pendingNavNonce, "ARTIST", artistName)
                                        },
                                        currentLyricLine = currentLyricLine,
                                        hasLyrics = parsedLyrics.lines.isNotEmpty(),
                                        parsedLyrics = parsedLyrics,
                                        onAdjustSyncOffset = { nextOffset ->
                                            parsedLyrics = parsedLyrics.copy(syncOffsetMs = nextOffset)
                                        },
                                        onSaveDriverProfile = { profile ->
                                            scope.launch { container.preferencesRepository.saveDriverProfile(profile) }
                                        },
                                        nextTrackTitle = nextTrackTitle,
                                        spin = discSpin,
                                        extractProgress = { 0f },
                                        discVisible = {
                                            val scrubDocking = !settings.reducedMotion &&
                                                !songBridgeController.ownsVisualTransition &&
                                                anchors.stage != null &&
                                                anchors.mini != null &&
                                                transition.progress.value in 0.015f..0.88f
                                            !songBridgeController.isFlying && !scrubDocking
                                        },
                                        anchors = anchors,
                                        onSwipeDownDeltaPx = {
                                            if (!showLyricsOverlay) {
                                                if (songBridgeController.isFlying || songBridgeController.isClosing) {
                                                    songBridgeController.cancelFlightOnly()
                                                }
                                                transition.dragBy(it)
                                                val p = transition.progress.value
                                                songBridgeController.scrubDiscReveal(((p - 0.88f) / 0.12f).coerceIn(0f, 1f))
                                            }
                                        },
                                        onSwipeDownEnded = { vy ->
                                            if (!showLyricsOverlay) {
                                                transition.release(vy, settings.reducedMotion)
                                            }
                                        },
                                        onMinimizePlayer = { minimizePlayer() },
                                        onTogglePlayPause = { container.playbackController.togglePlayPause() },
                                        onPauseRequested = { container.playbackController.pause() },
                                        onPlayRequested = { container.playbackController.play() },
                                        onPrevious = { container.playbackController.previous() },
                                        onNext = { container.playbackController.next() },
                                        onSeekTo = { container.playbackController.seekTo(it) },
                                        onToggleShuffle = { container.playbackController.toggleShuffle() },
                                        onCycleRepeat = { container.playbackController.cycleRepeatMode() },
                                        onCycleAbRepeat = { container.playbackController.cycleAbRepeat() },
                                        onClearAbRepeat = { container.playbackController.clearAbRepeat() },
                                        onSetSpeed = {
                                            container.playbackController.setPlaybackSpeed(it)
                                            scope.launch { container.preferencesRepository.setPlaybackSpeed(it) }
                                        },
                                        onSetSleepTimer = { container.playbackController.setSleepTimerMinutes(it) },
                                        onSetRating = { track, rating ->
                                            val clamped = rating.coerceIn(0, 5)
                                            scope.launch(Dispatchers.IO) {
                                                container.database.trackDao().setRating(track.id, clamped)
                                                container.playbackController.refreshTrackMetadataInQueue(track.copy(rating = clamped))
                                            }
                                        },
                                        onToggleFavourite = { track ->
                                            scope.launch(Dispatchers.IO) {
                                                val next = !track.isFavourite
                                                container.database.trackDao().setFavourite(track.id, next)
                                                container.playbackController.refreshTrackMetadataInQueue(track.copy(isFavourite = next))
                                            }
                                        },
                                        onOpenLyrics = { openLyrics() },
                                        onOpenAudioSettings = {
                                            showSettingsOverlay = true
                                        },
                                        onOpenSettings = { showSettingsOverlay = true },
                                        onOpenProfile = {
                                            minimizePlayer()
                                            showProfileOverlay = true
                                        },
                                        onEqEnabled = { container.equalizerEngine.setEnabled(it) },
                                        onEqBandChanged = { idx, mb -> container.equalizerEngine.setBandLevel(idx, mb) },
                                        onEqPresetSelected = { container.equalizerEngine.usePreset(it) },
                                        onBassBoostChanged = { container.equalizerEngine.setBassBoost(it) },
                                        onPickCustomSleeve = { track ->
                                            onPickImage { uri ->
                                                scope.launch {
                                                    val saved = container.artworkRepository.saveCustomImage(uri, "sleeve", track.id)
                                                    if (saved != null) {
                                                        container.database.trackDao().updateCustomArtwork(track.id, saved, track.customLabelUri)
                                                        container.playbackController.refreshTrackMetadataInQueue(track.copy(customSleeveUri = saved))
                                                    }
                                                }
                                            }
                                        },
                                        onPickCustomLabel = { track ->
                                            onPickImage { uri ->
                                                scope.launch {
                                                    val saved = container.artworkRepository.saveCustomImage(uri, "label", track.id)
                                                    if (saved != null) {
                                                        container.database.trackDao().updateCustomArtwork(track.id, track.customSleeveUri, saved)
                                                        container.playbackController.refreshTrackMetadataInQueue(track.copy(customLabelUri = saved))
                                                    }
                                                }
                                            }
                                        },
                                        onRestoreArtwork = { track ->
                                            scope.launch(Dispatchers.IO) {
                                                container.artworkRepository.deleteLocalFileIfOwned(track.customSleeveUri)
                                                container.artworkRepository.deleteLocalFileIfOwned(track.customLabelUri)
                                                container.database.trackDao().updateCustomArtwork(track.id, "", "")
                                                container.playbackController.refreshTrackMetadataInQueue(track.copy(customSleeveUri = "", customLabelUri = ""))
                                            }
                                        },
                                        onSaveMetadata = { updated ->
                                            scope.launch(Dispatchers.IO) {
                                                container.database.trackDao().updateTrack(updated)
                                                container.playbackController.refreshTrackMetadataInQueue(updated)
                                            }
                                        },
                                        onSearchOnlineMetadata = { t, callback ->
                                            scope.launch {
                                                val res = container.metadataEnrichmentService.searchMusicBrainz(t.title, t.artist)
                                                callback(res)
                                            }
                                        },
                                        onLyricsBoxPositioned = { rect -> lyricsBoxRect = rect },
                                        sleeveFlightProgress = { 0f },
                                        sleeveVisible = {
                                            val scrubDocking = !settings.reducedMotion &&
                                                !songBridgeController.ownsVisualTransition &&
                                                anchors.stage != null &&
                                                anchors.mini != null &&
                                                transition.progress.value in 0.015f..0.88f
                                            !songBridgeController.isFlying && !scrubDocking
                                        },
                                        onJumpToQueueIndex = { idx -> container.playbackController.jumpToQueueIndex(idx) },
                                        onMoveQueueItem = { from, to -> container.playbackController.moveQueueItem(from, to) },
                                        onSmartDjReorderQueue = { container.playbackController.smartReorderUpcomingQueue() }
                                    )
                                    }
                                }
                            }

                            // Build 259 Hero Sleeve Lift + Vinyl Emergence GPU Overlay (synced floating scale & dual-layer shadow)
                            SleeveFlightBridgeOverlay(
                                controller = songBridgeController,
                                anchors = anchors,
                                isPlaying = playbackState.playWhenReady,
                                stageTheme = settings.playerStageTheme,
                                discMaterial = settings.discMaterial,
                                spin = discSpin
                            )

                            // Build 379 Phase 1: Floating Sleeve Spotlight + Kyant0/Haze Waterfall Glass Pills
                            FloatingSleeveSpotlightOverlay(
                                controller = sleeveSpotlightController,
                                playlists = playlists,
                                onPlayFromSpotlight = { spotlightReq, liftedRect ->
                                    songBridgeController.prime(
                                        artworkUri = spotlightReq.track.displaySleeveUri,
                                        sourceRect = liftedRect,
                                        sourceCornerDp = 16f
                                    )
                                    val safeQueue = if (spotlightReq.queue.isNotEmpty()) spotlightReq.queue else listOf(spotlightReq.track)
                                    val safeIdx = spotlightReq.index.coerceIn(0, safeQueue.lastIndex)
                                    container.playbackController.playQueue(safeQueue, safeIdx, true)
                                    expandPlayer(fallbackArtworkUri = spotlightReq.track.displaySleeveUri)
                                },
                                onPlayNext = { track -> container.playbackController.playNext(track) },
                                onAddToQueue = { track -> container.playbackController.addToQueue(track) },
                                onAddToPlaylist = { plId, trackId ->
                                    scope.launch(Dispatchers.IO) {
                                        val nextPos = container.database.playlistDao().getMaxPosition(plId) + 1
                                        container.database.playlistDao().addTrackToPlaylist(
                                            PlaylistTrackCrossRef(plId, trackId, nextPos)
                                        )
                                    }
                                }
                            )

                            // Build 241 Continuous Square Sleeve Dock (derivedStateOf prevents 120Hz root recomposition!)
                            val activeDockTrack = currentTrack ?: cachedMiniTrack
                            val isScrubDocking by remember(settings.reducedMotion, activeDockTrack?.id) {
                                derivedStateOf {
                                    !settings.reducedMotion &&
                                        !songBridgeController.ownsVisualTransition &&
                                        activeDockTrack != null &&
                                        anchors.stage != null &&
                                        anchors.mini != null &&
                                        transition.progress.value > 0.015f &&
                                        transition.progress.value < 0.88f
                                }
                            }
                            if (isScrubDocking && activeDockTrack != null) {
                                ScrubbableSleeveToDiscOverlay(
                                    artworkUri = activeDockTrack.displaySleeveUri,
                                    collapseProgress = { ((0.88f - transition.progress.value) / 0.88f).coerceIn(0f, 1f) },
                                    anchors = anchors,
                                    isPlaying = playbackState.playWhenReady,
                                    stageTheme = settings.playerStageTheme,
                                    discMaterial = settings.discMaterial,
                                    spin = discSpin
                                )
                            }

                            // Full-Screen Lyrics overlay in portrait: vertical bottom-to-top PushPop slide
                            if (isLyricsVisible) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            alpha = (lyricsProgress.value * 0.44f).coerceIn(0f, 0.44f)
                                        }
                                        .background(Color.Black)
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .graphicsLayer {
                                            val p = lyricsProgress.value.coerceIn(0f, 1f)
                                            translationY = size.height * (1f - p)
                                            alpha = (p * 1.55f).coerceIn(0f, 1f)
                                        }
                                        .pointerInput(Unit) {
                                            awaitPointerEventScope {
                                                while (true) {
                                                    val event = awaitPointerEvent(PointerEventPass.Final)
                                                    event.changes.forEach { it.consume() }
                                                }
                                            }
                                        }
                                ) {
                                    BackHandler(enabled = showLyricsOverlay) {
                                        closeLyrics()
                                    }
                                    CompositionLocalProvider(
                                        LocalQuietGlassHazeState provides null,
                                        LocalLiquidGlassBackdrop provides null,
                                        LocalVinylDynamicAccent provides globalDynamicAccent
                                    ) {
                                    LyricsScreen(
                                        playbackState = playbackState,
                                        clockTickFlow = container.playbackController.clockTick,
                                        parsedLyrics = parsedLyrics,
                                        candidates = lyricsCandidates,
                                        fingerprintStatus = fingerprintStatus,
                                        isLoadingLyrics = isLoadingLyrics,
                                        isSearchingCandidates = isSearchingLyrics,
                                        intensity = settings.animationIntensity,
                                        reducedMotion = settings.reducedMotion,
                                        lyricsDisplayMode = settings.lyricsDisplayMode,
                                        onLyricsDisplayModeChanged = { scope.launch { container.preferencesRepository.setLyricsDisplayMode(it) } },
                                        lyricsAnimationStyle = settings.lyricsAnimationStyle,
                                        lyricsColorMode = settings.lyricsColorMode,
                                        lyricsColorPalette = settings.lyricsColorPalette,
                                        lyricsAlignment = settings.lyricsAlignment,
                                        lyricsBackgroundStyle = settings.lyricsBackgroundStyle,
                                        lyricsBlurInactive = settings.lyricsBlurInactive,
                                        onClose = { closeLyrics() },
                                        onPrevious = { container.playbackController.previous() },
                                        onTogglePlayPause = { container.playbackController.togglePlayPause() },
                                        onNext = { container.playbackController.next() },
                                        onSeekTo = { container.playbackController.seekTo(it) },
                                        onToggleFavourite = { track ->
                                            scope.launch(Dispatchers.IO) {
                                                val next = !track.isFavourite
                                                container.database.trackDao().setFavourite(track.id, next)
                                                container.playbackController.refreshTrackMetadataInQueue(track.copy(isFavourite = next))
                                            }
                                        },
                                        onAdjustSyncOffset = { nextOffset ->
                                            val tid = currentTrack?.id ?: return@LyricsScreen
                                            parsedLyrics = parsedLyrics.copy(syncOffsetMs = nextOffset)
                                            scope.launch { container.lyricsRepository.updateSyncOffset(tid, nextOffset) }
                                        },
                                        onSearchOnline = {
                                            val t = currentTrack ?: return@LyricsScreen
                                            scope.launch {
                                                isSearchingLyrics = true
                                                lyricsCandidates = emptyList()
                                                try {
                                                    lyricsCandidates = container.lyricsRepository.searchCandidatesOnline(
                                                        title = t.title,
                                                        artist = t.artist,
                                                        providerSettings = activeLyricsProviderSettings,
                                                        durationMs = t.durationMs
                                                    )
                                                } finally {
                                                    isSearchingLyrics = false
                                                }
                                            }
                                        },
                                        betterSyncedCandidate = betterSyncedCandidate,
                                        onDismissBetterSynced = { betterSyncedCandidate = null },
                                        onSelectCandidate = { cand ->
                                            val tid = currentTrack?.id ?: return@LyricsScreen
                                            betterSyncedCandidate = null
                                            scope.launch {
                                                parsedLyrics = container.lyricsRepository.applyCandidate(tid, cand)
                                            }
                                        },
                                        onImportLrc = {
                                            val targetTrack = currentTrack ?: return@LyricsScreen
                                            onPickLrcFile { uri ->
                                                scope.launch {
                                                    container.lyricsRepository.importLrcUri(targetTrack.id, uri)?.let { parsedLyrics = it; betterSyncedCandidate = null }
                                                    val rawLrc = withContext(Dispatchers.IO) {
                                                        runCatching {
                                                            context.contentResolver.openInputStream(uri)
                                                                ?.bufferedReader()
                                                                ?.use { it.readText() }
                                                        }.getOrNull()
                                                    }
                                                    if (!rawLrc.isNullOrBlank()) {
                                                        pendingEmbedLrcPrompt = targetTrack to rawLrc.trim()
                                                    }
                                                }
                                            }
                                        },
                                        onDownloadLyrics = {
                                            val t = currentTrack ?: return@LyricsScreen
                                            showDownloadLyricsDialog = true
                                            isResolvingExportLyrics = true
                                            exportLyricsPayload = null
                                            exportLyricsError = null
                                            scope.launch {
                                                try {
                                                    val payload = container.lyricsRepository.resolveForExport(
                                                        track = t,
                                                        currentLyrics = parsedLyrics,
                                                        providerSettings = activeLyricsProviderSettings
                                                    )
                                                    if (payload != null) {
                                                        exportLyricsPayload = payload
                                                    } else {
                                                        exportLyricsError = "No downloadable lyrics found from export-permitted providers (lrc.red, LRCLIB, AMLL TTML DB)."
                                                    }
                                                } catch (e: Throwable) {
                                                    exportLyricsError = e.message ?: "Failed to prepare lyrics for export."
                                                } finally {
                                                    isResolvingExportLyrics = false
                                                }
                                            }
                                        },
                                        onIdentifyFingerprint = {
                                            val t = currentTrack ?: return@LyricsScreen
                                            scope.launch {
                                                fingerprintStatus = "Checking audio fingerprint..."
                                                when (val res = container.fingerprintEngine.identifyTrack(t, settings.fingerprintConsentGiven, settings.acoustIdApiKey)) {
                                                    is FingerprintResult.Matched -> {
                                                        fingerprintStatus = "Matched: ${res.title} — ${res.artist} (${res.provider})"
                                                        lyricsCandidates = container.lyricsRepository.searchCandidatesOnline(res.title, res.artist, activeLyricsProviderSettings, t.durationMs)
                                                        if (lyricsCandidates.isNotEmpty()) {
                                                            parsedLyrics = container.lyricsRepository.applyCandidate(t.id, lyricsCandidates.first())
                                                        }
                                                    }
                                                    is FingerprintResult.ConsentRequired -> fingerprintStatus = res.message
                                                                                                        is FingerprintResult.NotMatched -> fingerprintStatus = res.reason
                                                }
                                            }
                                        },
                                        onHeaderDragDelta = { dy ->
                                            lyricsAnimJob[0]?.cancel()
                                            lyricsAnimJob[0] = scope.launch(start = CoroutineStart.UNDISPATCHED) {
                                                val next = (lyricsProgress.value - dy / (screenHeightPx * 0.65f)).coerceIn(0f, 1f)
                                                lyricsProgress.snapTo(next)
                                            }
                                        },
                                        translationManager = container.lyricsTranslationManager,
                                        preferredTranslationLanguage = settings.preferredTranslationLanguage,
                                        autoTranslateLyrics = settings.autoTranslateLyrics,
                                        autoRomanizeLyrics = settings.autoRomanizeLyrics,
                                        aiTranslationConfig = AiTranslationConfig(
                                            provider = settings.aiTranslationProvider,
                                            apiKey = settings.aiTranslationApiKey,
                                            model = settings.aiTranslationModel,
                                            customBaseUrl = settings.aiTranslationCustomBaseUrl,
                                            style = settings.lyricsTranslationStyle
                                        ),
                                        onHeaderDragStopped = { vy ->
                                            val safeTravel = (screenHeightPx * 0.65f).coerceAtLeast(1f)
                                            val normVel = (-vy / safeTravel).coerceIn(-6.5f, 6.5f)
                                            val projected = lyricsProgress.value + normVel * 0.16f
                                            if (projected < 0.62f || vy > 650f) {
                                                closeLyrics(initialVelocity = normVel)
                                            } else {
                                                lyricsAnimJob[0]?.cancel()
                                                lyricsAnimJob[0] = scope.launch {
                                                    lyricsProgress.animateTo(
                                                        targetValue = 1f,
                                                        animationSpec = if (settings.reducedMotion) Motion.reduced() else Motion.sheet(),
                                                        initialVelocity = normVel
                                                    )
                                                }
                                            }
                                        }
                                    )
                                    }
                                }
                            }
                        }

                        if (!isPlayerVisible && !showSettingsOverlay && !showProfileOverlay && !showLyricsOverlay) {
                            UpdateAvailableDialog(
                                updateState = updateUiState,
                                dismissedVersionCode = dismissedUpdateBannerCode,
                                onDownload = { manifest -> container.updateManager.startDownload(manifest) },
                                onInstall = { container.updateManager.launchInstall(context) },
                                onDismiss = { code -> dismissedUpdateBannerCode = code },
                                onCancelDownload = { container.updateManager.cancelDownload() }
                            )
                        }

                        // GPU-animated Profile overlay (zero hard cut; stays composed until exit reaches 0f)
                        if (isProfileOverlayVisible) {
                            PredictiveBackHandler(
                                enabled = isProfileOverlayVisible && !showSettingsOverlay
                            ) { events ->
                                var lastP = profileOverlayP.value
                                var lastT = System.nanoTime()
                                var vel = 0f
                                var committed = false
                                try {
                                    events.collect { e ->
                                        val p = (1f - e.progress).coerceIn(0f, 1f)
                                        val now = System.nanoTime()
                                        val dt = (now - lastT) / 1_000_000_000f
                                        if (dt > 0.0005f) vel = ((p - lastP) / dt).coerceIn(-6.5f, 6.5f)
                                        lastP = p
                                        lastT = now
                                        profileOverlayP.snapTo(p)
                                    }
                                    committed = true
                                    closeProfileOverlay(vel)
                                } catch (_: CancellationException) {
                                    if (!committed && showProfileOverlay) {
                                        scope.launch {
                                            profileOverlayP.animateTo(
                                                targetValue = 1f,
                                                animationSpec = if (settings.reducedMotion) Motion.reduced() else Motion.sheet(),
                                                initialVelocity = vel
                                            )
                                        }
                                    }
                                }
                            }
                            PushPopOverlayLayer(
                                progressProvider = { profileOverlayP.value },
                                modifier = Modifier.zIndex(900f)
                            ) {
                        CompositionLocalProvider(
                            LocalQuietGlassHazeState provides null,
                            LocalLiquidGlassBackdrop provides null
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                            ) {
                            ProfileScreen(
                                settings = settings,
                                stats = stats,
                                exportMessage = exportMessage,
                                onBack = { closeProfileOverlay() },
                                onUpdateProfile = { name, bio ->
                                    scope.launch { container.preferencesRepository.updateProfile(name, bio) }
                                },
                                onPickAvatar = {
                                    onPickImage { uri ->
                                        scope.launch {
                                            val saved = container.artworkRepository.saveCustomImage(uri, "avatar", 0L)
                                            if (saved != null) {
                                                container.preferencesRepository.updateProfile(settings.profileName, settings.profileBio, saved)
                                            }
                                        }
                                    }
                                },
                                onSelectBuiltInAvatar = { builtInUri ->
                                    scope.launch {
                                        container.preferencesRepository.updateProfile(
                                            settings.profileName,
                                            settings.profileBio,
                                            builtInUri
                                        )
                                    }
                                },
                                onClearStatistics = {
                                    scope.launch(Dispatchers.IO) { container.analyticsEngine.clearAllStatistics() }
                                },
                                onExportHistory = {
                                    scope.launch(Dispatchers.IO) {
                                        val json = container.analyticsEngine.exportHistoryJson(settings.profileName)
                                        val outFile = File(context.getExternalFilesDir(null) ?: context.filesDir, "vinchord_listening_export.json")
                                        outFile.writeText(json)
                                        exportMessage = "Exported to ${outFile.name}"
                                    }
                                }
                            )
                            }
                        }
                            }
                        }

                        // GPU-animated Settings overlay (zero hard cut; stays composed until exit reaches 0f)
                        if (isSettingsOverlayVisible) {
                            PredictiveBackHandler(
                                enabled = isSettingsOverlayVisible
                            ) { events ->
                                var lastP = settingsOverlayP.value
                                var lastT = System.nanoTime()
                                var vel = 0f
                                var committed = false
                                try {
                                    events.collect { e ->
                                        val p = (1f - e.progress).coerceIn(0f, 1f)
                                        val now = System.nanoTime()
                                        val dt = (now - lastT) / 1_000_000_000f
                                        if (dt > 0.0005f) vel = ((p - lastP) / dt).coerceIn(-6.5f, 6.5f)
                                        lastP = p
                                        lastT = now
                                        settingsOverlayP.snapTo(p)
                                    }
                                    committed = true
                                    closeSettingsOverlay(vel)
                                } catch (_: CancellationException) {
                                    if (!committed && showSettingsOverlay) {
                                        scope.launch {
                                            settingsOverlayP.animateTo(
                                                targetValue = 1f,
                                                animationSpec = if (settings.reducedMotion) Motion.reduced() else Motion.sheet(),
                                                initialVelocity = vel
                                            )
                                        }
                                    }
                                }
                            }
                            PushPopOverlayLayer(
                                progressProvider = { settingsOverlayP.value },
                                modifier = Modifier.zIndex(910f)
                            ) {
                        CompositionLocalProvider(
                            LocalQuietGlassHazeState provides null,
                            LocalLiquidGlassBackdrop provides null
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.background)
                            ) {
                        SettingsScreen(
                            settings = settings,
                            updateManager = container.updateManager,
                            onBack = { closeSettingsOverlay() },
                            onThemeModeChanged = { scope.launch { container.preferencesRepository.setThemeMode(it) } },
                                                onGlassSurfaceStyleChanged = { scope.launch { container.preferencesRepository.setGlassSurfaceStyle(it) } },
                            onHighRefreshRateChanged = { scope.launch { container.preferencesRepository.setHighRefreshRate(it) } },
                            onHomeCategoriesChanged = { scope.launch { container.preferencesRepository.setHomeCategories(it) } },
                            onNavBarTabsChanged = { scope.launch { container.preferencesRepository.setNavBarTabs(it) } },
                            onAutoHideNavBarChanged = { scope.launch { container.preferencesRepository.setAutoHideNavBar(it) } },
                            onStartupScreenChanged = { scope.launch { container.preferencesRepository.setStartupScreen(it) } },
                            onTitleFontChanged = { scope.launch { container.preferencesRepository.setTitleFont(it) } },
                            onSubtitleFontChanged = { scope.launch { container.preferencesRepository.setSubtitleFont(it) } },
                            onSongTitleFontChanged = { scope.launch { container.preferencesRepository.setSongTitleFont(it) } },
                            onUiTextFontChanged = { scope.launch { container.preferencesRepository.setUiTextFont(it) } },
                            onLyricsFontChanged = { scope.launch { container.preferencesRepository.setLyricsFont(it) } },
                            onAllFontsChanged = { scope.launch { container.preferencesRepository.setAllFonts(it) } },
                            onPauseBehaviorChanged = { scope.launch { container.preferencesRepository.setPauseBehavior(it) } },
                            onPlayerStageThemeChanged = { scope.launch { container.preferencesRepository.setPlayerStageTheme(it) } },
                            onDiscMaterialChanged = { scope.launch { container.preferencesRepository.setDiscMaterial(it) } },
                            onManualScrubChanged = { scope.launch { container.preferencesRepository.setManualVinylScrubbing(it) } },
                            onReducedMotionChanged = { scope.launch { container.preferencesRepository.setReducedMotion(it) } },
                                                onParallaxDepthChanged = { scope.launch { container.preferencesRepository.setParallaxDepthEnabled(it) } },
                                                playlists = playlists,
                                                onHeroCarouselModeChanged = { scope.launch { container.preferencesRepository.setHeroCarouselMode(it) } },
                                                onHeroCarouselStyleChanged = { scope.launch { container.preferencesRepository.setHeroCarouselStyle(it) } },
                                                onHeroCarouselAutoSlideChanged = { scope.launch { container.preferencesRepository.setHeroCarouselAutoSlide(it) } },
                                                onHeroPinnedPlaylistChanged = { scope.launch { container.preferencesRepository.setHeroPinnedPlaylistId(it) } },
                                                onShowListeningJourneyBannersChanged = { scope.launch { container.preferencesRepository.setShowListeningJourneyBanners(it) } },
                                                onPreferredTranslationLanguageChanged = { scope.launch { container.preferencesRepository.setPreferredTranslationLanguage(it) } },
                                                onAutoTranslateLyricsChanged = { scope.launch { container.preferencesRepository.setAutoTranslateLyrics(it) } },
                                                onAutoRomanizeLyricsChanged = { scope.launch { container.preferencesRepository.setAutoRomanizeLyrics(it) } },
                                                onLyricsDisplayModeChanged = { scope.launch { container.preferencesRepository.setLyricsDisplayMode(it) } },
                                                onLyricsAnimationStyleChanged = { scope.launch { container.preferencesRepository.setLyricsAnimationStyle(it) } },
                                                onLyricsColorModeChanged = { scope.launch { container.preferencesRepository.setLyricsColorMode(it) } },
                                                onLyricsColorPaletteChanged = { scope.launch { container.preferencesRepository.setLyricsColorPalette(it) } },
                                                onLyricsAlignmentChanged = { scope.launch { container.preferencesRepository.setLyricsAlignment(it) } },
                                                onLyricsBackgroundStyleChanged = { scope.launch { container.preferencesRepository.setLyricsBackgroundStyle(it) } },
                                                onLyricsBlurInactiveChanged = { scope.launch { container.preferencesRepository.setLyricsBlurInactive(it) } },
                                                onSaveAiTranslationConfig = { cfg ->
                                                    scope.launch {
                                                        container.preferencesRepository.setAiTranslationConfig(
                                                            cfg.provider,
                                                            cfg.apiKey,
                                                            cfg.model,
                                                            cfg.customBaseUrl,
                                                            cfg.style
                                                        )
                                                    }
                                                },
                                                allTracks = allTracks,
                            onHapticsEnabledChanged = { scope.launch { container.preferencesRepository.setHapticsEnabled(it) } },
                            onAnimationIntensityChanged = { scope.launch { container.preferencesRepository.setAnimationIntensity(it) } },
                            onGaplessChanged = { scope.launch { container.preferencesRepository.setGaplessPlayback(it) } },
                            onSkipShortTracksChanged = { enabled ->
                                scope.launch { container.preferencesRepository.setSkipShortTracks(enabled) }
                            },
                            onOnlineLyricsChanged = { scope.launch { container.preferencesRepository.setOnlineLyricsEnabled(it) } },
                            onLyricsProvidersChanged = { order, disabled -> scope.launch { container.preferencesRepository.setLyricsProviderSettings(order, disabled) } },
                            onOnlineMetadataChanged = { scope.launch { container.preferencesRepository.setOnlineMetadataEnabled(it) } },
                            onFingerprintConsentChanged = { scope.launch { container.preferencesRepository.setFingerprintConsent(it) } },
                            onAcoustIdKeySaved = { scope.launch { container.preferencesRepository.setAcoustIdApiKey(it) } },
                            onAddSafFolder = {
                                onPickSafFolder { uri ->
                                    scope.launch {
                                        container.preferencesRepository.addSafFolder(uri.toString())
                                        isScanning = true
                                        lastScanResult = container.localMusicScanner.scanLibrary(
                                            safFolderUris = settings.safFolderUris + uri.toString(),
                                            skipShortTracks = settings.skipShortTracks,
                                            includeWholeStorage = false,
                                            forceRefresh = true
                                        )
                                        isScanning = false
                                    }
                                }
                            },
                            onRemoveSafFolder = { uriStr ->
                                scope.launch { container.preferencesRepository.removeSafFolder(uriStr) }
                            },
                            onScanSelectedFolders = {
                                scope.launch {
                                    isScanning = true
                                    lastScanResult = container.localMusicScanner.scanLibrary(
                                        safFolderUris = settings.safFolderUris,
                                        skipShortTracks = settings.skipShortTracks,
                                        includeWholeStorage = false
                                    )
                                    isScanning = false
                                }
                            },
                            onScanWholeStorage = {
                                scope.launch {
                                    isScanning = true
                                    lastScanResult = container.localMusicScanner.scanLibrary(
                                        safFolderUris = settings.safFolderUris,
                                        skipShortTracks = settings.skipShortTracks,
                                        includeWholeStorage = true
                                    )
                                    isScanning = false
                                }
                            },
                            onClearLyricsCache = { scope.launch { container.lyricsRepository.clearCache() } },
                            audioOutputStatus = audioOutputStatus,
                            onAudioOutputModeChanged = { mode ->
                                scope.launch {
                                    container.preferencesRepository.setAudioOutputMode(mode)
                                    if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                                        container.equalizerEngine.setEnabled(false)
                                        container.playbackController.setPlaybackSpeed(1.0f)
                                        container.usbDacManager.requestPermissionForActiveDac()
                                    }
                                }
                            },
                            onResamplingPolicyChanged = { policy ->
                                scope.launch { container.preferencesRepository.setResamplingPolicy(policy) }
                            },
                            onPreviewFirstBootSplash = { showPreviewFirstBootSplash = true },
                            audioCallbacks = audioSettingsCallbacks,
                            cloudMusicManager = container.cloudMusicManager,
                            onSaveCloudServers = { list -> scope.launch { container.preferencesRepository.setCloudServers(list) } },
                            onChangeCloudCellularQuality = { q -> scope.launch { container.preferencesRepository.setCloudCellularQuality(q) } },
                            onReplayOnboarding = {
                                showSettingsOverlay = false
                                scope.launch { container.preferencesRepository.setOnboardingCompleted(false) }
                            }
                        )
                            }
                        }
                            }
                        }
                    }
                }

                val activeNotice = playbackState.activeNotice
                if (activeNotice != null) {
                    val stripTint = when (activeNotice.kind) {
                        CloudNoticeKind.OFFLINE_BUFFERED -> Color(0xFFF59E0B)
                        CloudNoticeKind.OFFLINE_NEXT_FAILED,
                        CloudNoticeKind.SERVER_DISCONNECTED,
                        CloudNoticeKind.AUTH_FAILED,
                        CloudNoticeKind.TRACK_UNAVAILABLE -> Color(0xFFEF4444)
                        CloudNoticeKind.NETWORK_RESTORED -> Color(0xFF22C55E)
                    }
                    val stripIcon = when (activeNotice.kind) {
                        CloudNoticeKind.NETWORK_RESTORED -> Icons.Default.Wifi
                        else -> Icons.Default.CloudOff
                    }
                    LaunchedEffect(activeNotice.timestampMs) {
                        if (activeNotice.kind == CloudNoticeKind.NETWORK_RESTORED) {
                            kotlinx.coroutines.delay(3_200L)
                            container.playbackController.dismissNotice()
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                            shadowElevation = 10.dp,
                            border = BorderStroke(1.dp, stripTint.copy(alpha = 0.55f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(28.dp)
                                        .clip(CircleShape)
                                        .background(stripTint.copy(alpha = 0.16f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = stripIcon,
                                        contentDescription = null,
                                        tint = stripTint,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(1.dp)
                                ) {
                                    Text(
                                        text = activeNotice.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = stripTint,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = activeNotice.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (activeNotice.canRetry) {
                                    TextButton(onClick = { container.playbackController.retryCurrentTrack() }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                                        Icon(
                                            imageVector = Icons.Default.Refresh,
                                            contentDescription = "Retry",
                                            tint = stripTint,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text("Retry", color = stripTint, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                                IconButton(
                                    onClick = { container.playbackController.dismissNotice() },
                                    modifier = Modifier.size(28.dp).vinylBouncyTouch(pressedScale = 0.88f)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Dismiss",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                if (!settings.onboardingCompleted || onboardingExitOverlayActive) {
                    val activeTrack = effectiveMiniPlaybackState.currentTrack
                    val hasActiveTrack = activeTrack != null
                    OnboardingFlow(
                        hasStoragePermission = hasStoragePermission,
                        safFolderUris = settings.safFolderUris,
                        skipShortTracks = settings.skipShortTracks,
                        isScanning = isScanning,
                        lastScanResult = lastScanResult,
                        reducedMotion = settings.reducedMotion,
                        onRequestPermission = onRequestPermission,
                        onAddSafFolder = {
                            onPickSafFolder { uri ->
                                scope.launch { container.preferencesRepository.addSafFolder(uri.toString()) }
                            }
                        },
                        onRemoveSafFolder = { uriStr ->
                            scope.launch { container.preferencesRepository.removeSafFolder(uriStr) }
                        },
                        onToggleSkipShortTracks = { enabled ->
                            scope.launch { container.preferencesRepository.setSkipShortTracks(enabled) }
                        },
                        initialProfileName = settings.profileName,
                        initialProfileAvatarUri = settings.profileAvatarUri,
                        onSaveProfile = { name, avatarUri ->
                            scope.launch {
                                container.preferencesRepository.updateProfile(
                                    name = name,
                                    bio = settings.profileBio,
                                    avatarUri = avatarUri
                                )
                            }
                        },
                        onSaveOptionalCloudServer = { server ->
                            scope.launch {
                                val updated = settings.cloudServers + server
                                container.preferencesRepository.setCloudServers(updated)
                                container.cloudMusicManager.updateConfiguredServers(updated)
                            }
                        },
                        hasActiveTrack = hasActiveTrack,
                        activeArtworkUri = activeTrack?.artworkUri,
                        miniArtworkBounds = anchors.mini,
                        onBeginLibraryReveal = {
                            // Keep onboarding overlay alive through Beat 4 while live Library composes underneath
                            onboardingExitOverlayActive = true
                            showRegularSplash = false
                            activeTab = NavTabType.HOME
                            scope.launch {
                                container.preferencesRepository.setOnboardingCompleted(true)
                                if (hasStoragePermission || settings.safFolderUris.isNotEmpty()) {
                                    isScanning = true
                                    lastScanResult = container.localMusicScanner.scanLibrary(
                                        safFolderUris = settings.safFolderUris,
                                        skipShortTracks = settings.skipShortTracks,
                                        includeWholeStorage = false,
                                        forceRefresh = true
                                    )
                                    isScanning = false
                                }
                            }
                        },
                        onScanAndFinish = {
                            onboardingExitOverlayActive = false
                            showRegularSplash = false
                        }
                    )
                }

                if (settings.onboardingCompleted && !onboardingExitOverlayActive && showRegularSplash) {
                    val hasCachedTrack = effectiveMiniPlaybackState.currentTrack != null ||
                        settings.lastTrackId > 0L
                    VinChordRegularSplash(
                        isDarkTheme = isDark,
                        reducedMotion = settings.reducedMotion,
                        hasCachedTrack = hasCachedTrack,
                        miniDiscBounds = anchors.mini,
                        hasCachedTrackProvider = {
                            effectiveMiniPlaybackState.currentTrack != null || settings.lastTrackId > 0L
                        },
                        miniDiscBoundsProvider = { anchors.resolveMiniRect() },
                        onFinished = { showRegularSplash = false }
                    )
                }

                if (showPreviewFirstBootSplash) {
                    FirstLaunchVinylSplash(
                        reducedMotion = settings.reducedMotion,
                        allowBackDismiss = true,
                        onFinished = { showPreviewFirstBootSplash = false }
                    )
                }

                homeHoldTracks?.let { targets ->
                    val title = homeHoldTitle ?: targets.firstOrNull()?.title.orEmpty()
                    TrackHoldMenuDialog(
                        title = title,
                        tracks = targets,
                        onDismiss = {
                            homeHoldTracks = null
                            homeHoldTitle = null
                        },
                        onPlayNext = { targets.asReversed().forEach { container.playbackController.playNext(it) } },
                        onAddToQueue = { targets.forEach { container.playbackController.addToQueue(it) } },
                        onAddToPlaylist = { homeAddToPlaylistTracks = targets },
                        onEditMetadata = { firstTrack ->
                            editingMetadataInitialTab = TrackStudioTab.METADATA
                            editingMetadataTrack = firstTrack
                        },
                        onEditArtwork = { firstTrack ->
                            editingMetadataInitialTab = TrackStudioTab.ARTWORK
                            editingMetadataTrack = firstTrack
                        },
                        onDeleteRequest = {
                            homeDeleteTitle = title
                            homeDeleteTracks = targets
                        }
                    )
                }

                homeAddToPlaylistTracks?.let { targets ->
                    AddToPlaylistDialog(
                        tracks = targets,
                        playlists = playlists,
                        onSelectPlaylist = { plId ->
                            scope.launch(Dispatchers.IO) {
                                targets.forEach { t ->
                                    val nextPos = container.database.playlistDao().getMaxPosition(plId) + 1
                                    container.database.playlistDao().addTrackToPlaylist(
                                        PlaylistTrackCrossRef(plId, t.id, nextPos)
                                    )
                                }
                            }
                        },
                        onCreatePlaylistAndAdd = { name, trks ->
                            scope.launch(Dispatchers.IO) {
                                val newId = container.database.playlistDao().insertPlaylist(PlaylistEntity(name = name))
                                trks.forEachIndexed { i, t ->
                                    container.database.playlistDao().addTrackToPlaylist(
                                        PlaylistTrackCrossRef(newId, t.id, i)
                                    )
                                }
                            }
                        },
                        onDismiss = { homeAddToPlaylistTracks = null }
                    )
                }

                homeDeleteTracks?.let { targets ->
                    val label = homeDeleteTitle ?: targets.firstOrNull()?.title.orEmpty()
                    TrackDeleteConfirmDialog(
                        label = label,
                        tracks = targets,
                        onDeleteFromLibrary = { list ->
                            val ids = list.map { it.id }
                            if (ids.isNotEmpty()) {
                                scope.launch(Dispatchers.IO) {
                                    container.database.trackDao().deleteByIds(ids)
                                }
                            }
                        },
                        onDeletePermanently = { list ->
                            val uris = list.mapNotNull { t -> runCatching { Uri.parse(t.contentUri) }.getOrNull() }
                            val ids = list.map { it.id }
                            onDeleteMediaUrisPermanently(uris) { deleted ->
                                if (deleted && ids.isNotEmpty()) {
                                    scope.launch(Dispatchers.IO) {
                                        container.database.trackDao().deleteByIds(ids)
                                    }
                                }
                            }
                        },
                        onDismiss = {
                            homeDeleteTracks = null
                            homeDeleteTitle = null
                        }
                    )
                }

                pendingEmbedLrcPrompt?.let { (targetTrack, rawLrc) ->
                    val ext = targetTrack.filePath.substringAfterLast('.', "").lowercase()
                    val canEmbed = ext in setOf("flac", "mp3", "m4a", "mp4", "aac", "alac")
                    FrostedAlertDialog(
                        onDismissRequest = { pendingEmbedLrcPrompt = null },
                        title = { androidx.compose.material3.Text("Embed .lrc into song?") },
                        text = {
                            androidx.compose.material3.Text(
                                if (canEmbed) {
                                    "Your .lrc lyrics are loaded in VinChord. Would you also like to embed them permanently into \"${targetTrack.title}\" (.${ext.uppercase()})?"
                                } else {
                                    "Your .lrc lyrics are saved in VinChord. Direct embedding supports FLAC, MP3, and M4A files."
                                }
                            )
                        },
                        dismissButton = {
                            androidx.compose.material3.TextButton(onClick = { pendingEmbedLrcPrompt = null }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                                androidx.compose.material3.Text(if (canEmbed) "VinChord Only" else "Close")
                            }
                        },
                        confirmButton = {
                            if (canEmbed) {
                                androidx.compose.material3.Button(
                                    onClick = {
                                        pendingEmbedLrcPrompt = null
                                        val updated = targetTrack.copy(embeddedLyrics = rawLrc)
                                        scope.launch(Dispatchers.IO) {
                                            container.database.trackDao().updateTrack(updated)
                                            container.playbackController.refreshTrackMetadataInQueue(updated)
                                        }
                                        val uri = runCatching { Uri.parse(targetTrack.contentUri) }.getOrNull()
                                        if (uri != null) {
                                            onRequestMediaWritePermission(listOf(uri)) { granted ->
                                                if (granted) {
                                                    scope.launch {
                                                        val res = AudioTagWriter.writeTags(
                                                            context = context,
                                                            contentUri = uri,
                                                            filePath = targetTrack.filePath,
                                                            payload = AudioTagPayload(
                                                                title = updated.title,
                                                                artist = updated.artist,
                                                                album = updated.album,
                                                                albumArtist = updated.albumArtist,
                                                                year = updated.year,
                                                                trackNumber = updated.trackNumber,
                                                                genre = updated.genre,
                                                                composer = updated.composer,
                                                                lyricist = updated.lyricist,
                                                                lyrics = rawLrc
                                                            )
                                                        )
                                                        Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                                    }
                                                } else {
                                                    Toast.makeText(context, "Write permission cancelled. Saved in VinChord only.", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
                                ) {
                                    androidx.compose.material3.Text("Embed into File")
                                }
                            }
                        }
                    )
                }

                if (showDownloadLyricsDialog) {
                    val targetTrack = currentTrack
                    val payload = exportLyricsPayload
                    val ext = targetTrack?.filePath?.substringAfterLast('.', "")?.lowercase().orEmpty()
                    val canEmbed = ext in setOf("flac", "mp3", "m4a", "mp4", "aac", "alac")

                    fun saveLyricsFormat(fmt: LyricsExportFormat) {
                        val t = targetTrack ?: return
                        val p = payload ?: return
                        showDownloadLyricsDialog = false
                        scope.launch(Dispatchers.IO) {
                            val content = LyricsExporter.formatContent(
                                parsed = p.parsed,
                                rawSynced = p.rawSynced,
                                rawPlain = p.rawPlain,
                                track = t,
                                format = fmt
                            )
                            val result = LyricsExporter.saveToSongFolder(context, t, fmt, content)
                            withContext(Dispatchers.Main) {
                                when (result) {
                                    is LyricsSaveResult.Saved -> {
                                        Toast.makeText(context, "Saved to ${result.locationLabel}", Toast.LENGTH_LONG).show()
                                    }
                                    is LyricsSaveResult.NeedsPicker -> {
                                        pendingSaveDocumentContent = result.content
                                        Toast.makeText(context, "Choose folder to save ${result.suggestedFileName}", Toast.LENGTH_SHORT).show()
                                        createLyricsFileLauncher.launch(result.suggestedFileName)
                                    }
                                    is LyricsSaveResult.Error -> {
                                        Toast.makeText(context, result.message, Toast.LENGTH_LONG).show()
                                    }
                                }
                            }
                        }
                    }

                    FrostedAlertDialog(
                        onDismissRequest = { showDownloadLyricsDialog = false },
                        title = { androidx.compose.material3.Text("Save or Embed Lyrics") },
                        text = {
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                when {
                                    isResolvingExportLyrics -> {
                                        androidx.compose.material3.Text(
                                            "Checking provider download terms and preparing lyrics...",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    payload == null -> {
                                        androidx.compose.material3.Text(
                                            exportLyricsError ?: "No downloadable lyrics available for this track.",
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                    }
                                    else -> {
                                        val sourceNote = if (payload.switchedProvider) {
                                            "Switched from ${payload.restrictedSourceName ?: "restricted provider"} to ${payload.sourceLabel} (download-permitted)."
                                        } else {
                                            "Source: ${payload.sourceLabel}"
                                        }
                                        androidx.compose.material3.Text(
                                            sourceNote,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        val isWordSynced = payload.parsed.syncType == LyricsSyncType.WORD_SYNCED
                                        val hasSynced = payload.parsed.syncType != LyricsSyncType.NONE

                                        if (canEmbed && targetTrack != null) {
                                            androidx.compose.material3.Button(
                                                onClick = {
                                                    val embedFormat = if (isWordSynced) LyricsExportFormat.ENHANCED_LRC else LyricsExportFormat.STANDARD_LRC
                                                    val rawToEmbed = LyricsExporter.formatContent(
                                                        parsed = payload.parsed,
                                                        rawSynced = payload.rawSynced,
                                                        rawPlain = payload.rawPlain,
                                                        track = targetTrack,
                                                        format = embedFormat
                                                    )
                                                    showDownloadLyricsDialog = false
                                                    pendingEmbedLrcPrompt = targetTrack to rawToEmbed.trim()
                                                },
                                                modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                            ) {
                                                androidx.compose.material3.Text("Embed into Song (.${ext.uppercase()})")
                                            }
                                        }

                                        if (hasSynced) {
                                            androidx.compose.material3.OutlinedButton(
                                                onClick = { saveLyricsFormat(LyricsExportFormat.TTML) },
                                                modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                            ) {
                                                androidx.compose.material3.Text(
                                                    if (isWordSynced) "Save TTML (.ttml) · Word-Synced" else "Save TTML (.ttml)"
                                                )
                                            }
                                            androidx.compose.material3.OutlinedButton(
                                                onClick = { saveLyricsFormat(LyricsExportFormat.ENHANCED_LRC) },
                                                modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                            ) {
                                                androidx.compose.material3.Text(
                                                    if (isWordSynced) "Save Enhanced LRC (.lrc) · Word-Synced" else "Save Enhanced LRC (.lrc)"
                                                )
                                            }
                                        }

                                        androidx.compose.material3.OutlinedButton(
                                            onClick = { saveLyricsFormat(LyricsExportFormat.STANDARD_LRC) },
                                            modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                                        ) {
                                            androidx.compose.material3.Text("Save Standard LRC (.lrc)")
                                        }
                                    }
                                }
                            }
                        },
                        confirmButton = {
                            androidx.compose.material3.TextButton(onClick = { showDownloadLyricsDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                                androidx.compose.material3.Text("Close")
                            }
                        }
                    )
                }

                editingMetadataTrack?.let { target ->
                    TrackMetadataEditorDialog(
                        track = target,
                        initialTab = editingMetadataInitialTab,
                        metadataEnrichmentService = container.metadataEnrichmentService,
                        lyricsRepository = container.lyricsRepository,
                        onPickImage = onPickImage,
                        onPickLrcFile = onPickLrcFile,
                        onDismiss = { editingMetadataTrack = null },
                        onSave = { req ->
                            editingMetadataTrack = null
                            scope.launch {
                                val savedSleeveUri = req.artworkJpegBytes?.let { bytes ->
                                    container.artworkRepository.saveCustomBytes(bytes, "sleeve", req.updatedTrack.id)
                                }
                                val finalTrack = if (savedSleeveUri != null) {
                                    req.updatedTrack.copy(customSleeveUri = savedSleeveUri)
                                } else {
                                    req.updatedTrack
                                }
                                withContext(Dispatchers.IO) {
                                    container.database.trackDao().updateTrack(finalTrack)
                                    container.playbackController.refreshTrackMetadataInQueue(finalTrack)
                                }
                                if (currentTrack?.id == finalTrack.id && finalTrack.embeddedLyrics.isNotBlank()) {
                                    parsedLyrics = container.lyricsRepository.loadLyricsForTrack(finalTrack, allowOnline = false)
                                }
                                if (req.embedIntoFile) {
                                    val uri = runCatching { Uri.parse(finalTrack.contentUri) }.getOrNull()
                                    if (uri != null) {
                                        onRequestMediaWritePermission(listOf(uri)) { granted ->
                                            if (granted) {
                                                scope.launch {
                                                    val res = AudioTagWriter.writeTags(
                                                        context = context,
                                                        contentUri = uri,
                                                        filePath = finalTrack.filePath,
                                                        payload = AudioTagPayload(
                                                            title = finalTrack.title,
                                                            artist = finalTrack.artist,
                                                            album = finalTrack.album,
                                                            albumArtist = finalTrack.albumArtist,
                                                            year = finalTrack.year,
                                                            trackNumber = finalTrack.trackNumber,
                                                            genre = finalTrack.genre,
                                                            composer = finalTrack.composer,
                                                            lyricist = finalTrack.lyricist,
                                                            lyrics = finalTrack.embeddedLyrics,
                                                            artworkJpegBytes = req.artworkJpegBytes
                                                        )
                                                    )
                                                    Toast.makeText(context, res.message, Toast.LENGTH_SHORT).show()
                                                }
                                            } else {
                                                Toast.makeText(context, "Saved in VinChord only (file permission cancelled).", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                } else {
                                    Toast.makeText(context, "Saved in VinChord.", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    )
                }

                val usbWarmupState by container.audioOutputMonitor.usbWarmupState.collectAsStateWithLifecycle()
    val usbDisconnectNotice by container.audioOutputMonitor.usbDisconnectNotice.collectAsStateWithLifecycle()
                FrostedOverlayHostLayer(
                    host = frostedOverlayHost,
                    hazeState = quietGlassHazeState
                )

                UsbDacWarmupOverlay(
                    state = usbWarmupState,
                    onDismiss = { container.audioOutputMonitor.updateUsbWarmupState(UsbWarmupUiState()) }
                )
                }
            }
        }
            }
    }
}

@Composable
private fun MiniPlayerDockSlot(
    @Suppress("UNUSED_PARAMETER") navHideProgressState: State<Float>,
    isFlipCover: Boolean,
    useNavRail: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable (compactBetweenOrbs: Boolean, dockModifier: Modifier) -> Unit
) {
    // 2-Part Floating Dock: Left Nav Orb (58.dp at start=16.dp) + wider Mini-Player Pill spanning to end=16.dp
    // (gives generous room for Play/Pause + Next track on phone portrait).
    val compactBetweenOrbs = false
    val slotModifier = modifier.layout { measurable, constraints ->
        val startPadPx = when {
            isFlipCover -> 12.dp.roundToPx()
            useNavRail -> 14.dp.roundToPx()
            else -> 80.dp.roundToPx()
        }
        val endPadPx = when {
            isFlipCover -> 12.dp.roundToPx()
            useNavRail -> 14.dp.roundToPx()
            else -> 14.dp.roundToPx()
        }
        val bPadPx = when {
            isFlipCover -> 4.dp.roundToPx()
            useNavRail -> 4.dp.roundToPx()
            else -> 0
        }
        val totalHPadPx = startPadPx + endPadPx
        val maxW = (constraints.maxWidth - totalHPadPx).coerceAtLeast(0)
        val minW = (constraints.minWidth - totalHPadPx).coerceIn(0, maxW)
        val maxH = (constraints.maxHeight - bPadPx).coerceAtLeast(0)
        val minH = (constraints.minHeight - bPadPx).coerceIn(0, maxH)
        val placeable = measurable.measure(
            constraints.copy(minWidth = minW, maxWidth = maxW, minHeight = minH, maxHeight = maxH)
        )
        layout(placeable.width + totalHPadPx, placeable.height + bPadPx) {
            placeable.placeRelative(startPadPx, 0)
        }
    }
    content(compactBetweenOrbs, slotModifier)
}
