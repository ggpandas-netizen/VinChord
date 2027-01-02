package com.vinchord.player.ui.player

import com.vinchord.player.ui.theme.vinylBouncyTouch
import com.vinchord.player.ui.components.FrostedAlertDialog
import kotlinx.coroutines.flow.StateFlow
import com.vinchord.player.ui.components.backdrop.backdrops.rememberLayerBackdrop
import com.vinchord.player.ui.components.backdrop.backdrops.layerBackdrop
import com.vinchord.player.ui.components.LocalLiquidGlassBackdrop
import com.vinchord.player.ui.components.LocalGlassSurfaceStyle
import com.vinchord.player.data.local.GlassSurfaceStyle
import com.vinchord.player.ui.components.ToggleSquashSwitch
import com.vinchord.player.playback.PlaybackClockTick
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.vinchord.player.ui.theme.VinylSleeveShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import com.vinchord.player.ui.components.FluidCursorOutlinedTextField
import com.vinchord.player.data.local.HoldSkipAction
import com.vinchord.player.ui.components.HoldFillSkipButton
import com.vinchord.player.ui.components.VinChordSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.data.local.VinChordSettings
import com.vinchord.player.data.local.LyricsBackgroundStyle
import com.vinchord.player.library.OnlineMetadataCandidate
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.cast.CastUiState
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.playback.AudioOutputStatus
import com.vinchord.player.playback.BitPerfectStatus
import com.vinchord.player.playback.EqualizerState
import com.vinchord.player.playback.PlaybackUiState
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Timer
import androidx.compose.ui.input.pointer.pointerInput
import com.vinchord.player.library.audioidentity.AudioBadgeResolver
import com.vinchord.player.library.audioidentity.DecoderMetadataProvider
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateListOf
import com.vinchord.player.cloud.CloudTrackHelper
import com.vinchord.player.ui.components.AudioIdentityInfoDialog
import com.vinchord.player.ui.components.AudioSignalColors
import com.vinchord.player.ui.components.CloudStreamHealthSection
import com.vinchord.player.ui.components.FrostedGlassDialog
import com.vinchord.player.ui.components.LocalQuietGlassHazeState
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.pointer.positionChange
import com.vinchord.player.ui.components.VinylDragHandle
import com.vinchord.player.ui.components.rememberVinylReorderState
import com.vinchord.player.ui.components.vinylReorderableRow
import com.vinchord.player.ui.components.AudioQualityBadgeRow
import com.vinchord.player.ui.components.DualVinylMixIndicator
import com.vinchord.player.ui.components.LocalAudioIdentities
import androidx.compose.runtime.rememberCoroutineScope
import com.vinchord.player.ui.components.MorphingPlayPauseButton
import kotlinx.coroutines.launch
import com.vinchord.player.ui.components.MinimalGlowProgressBar
import com.vinchord.player.ui.theme.LocalVinylHapticsEnabled
import com.vinchord.player.ui.theme.Motion
import com.vinchord.player.ui.theme.LocalVinylFontRoles
import com.vinchord.player.ui.theme.LocalVinylDynamicAccent
import com.vinchord.player.ui.theme.readableAccentOn
import com.vinchord.player.ui.theme.formatDurationMs
import coil3.compose.AsyncImage
import com.vinchord.player.ui.components.VinylArtBucket
import com.vinchord.player.ui.components.prefetchVinylArt
import com.vinchord.player.ui.components.rememberVinylArtRequest
import com.vinchord.player.ui.theme.vinylSwitchColors
import androidx.compose.foundation.layout.fillMaxHeight
import com.vinchord.player.lyrics.LyricsSyncType
import com.vinchord.player.lyrics.LyricsTimelineEngine
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.derivedStateOf
import com.vinchord.player.lyrics.ParsedLyrics
import com.vinchord.player.lyrics.rememberLyricsPlaybackClock
import com.vinchord.player.ui.lyrics.CoordinatedLyricLineRow
import com.vinchord.player.ui.lyrics.SingleLineLiveLyricTicker
import kotlinx.coroutines.delay
import kotlin.math.abs
import com.vinchord.player.ui.components.LinerCurtainHost
import com.vinchord.player.ui.components.PushPopOverlayLayer
import com.vinchord.player.ui.theme.LocalVinylAdaptiveLayout
import com.vinchord.player.ui.eq.EqStudioDialog
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import com.vinchord.player.ui.components.rememberAppleFling
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.runtime.withFrameNanos

private enum class InfoPillMode {
    QUALITY,
    UP_NEXT,
    OUTPUT_TECH
}

private fun detectActiveOutputDevice(context: Context): String {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return "Phone Speaker"
    val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }.getOrNull().orEmpty()
    val usb = outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
            it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
    }
    if (usb != null) {
        val name = usb.productName?.toString()?.takeIf { it.isNotBlank() }
        return name ?: "USB DAC"
    }
    val bt = outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    }
    if (bt != null) {
        val name = bt.productName?.toString()?.takeIf { it.isNotBlank() }
        return name ?: "Bluetooth Audio"
    }
    val wired = outputs.firstOrNull {
        it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
    }
    if (wired != null) return "Wired Headphones"
    return "Phone Speaker"
}

private enum class LandscapeRightPane { CONTROLS, LYRICS, UP_NEXT }

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun PlayerScreen(
    playbackState: PlaybackUiState,
    clockTickFlow: StateFlow<PlaybackClockTick>? = null,
    settings: VinChordSettings,
    equalizerState: EqualizerState,
    audioOutputStatus: AudioOutputStatus = AudioOutputStatus(),
    currentLyricLine: String,
    hasLyrics: Boolean = false,
    nextTrackTitle: String = "",
    spin: DiscSpinState,
    extractProgress: () -> Float,
    discVisible: () -> Boolean,
    anchors: DiscAnchors,
    onSwipeDownDeltaPx: (Float) -> Unit,
    onSwipeDownEnded: (Float) -> Unit,
    onMinimizePlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPauseRequested: () -> Unit,
    onPlayRequested: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleAbRepeat: () -> Unit = {},
    onClearAbRepeat: () -> Unit = {},
    onSetSpeed: (Float) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onToggleFavourite: (TrackEntity) -> Unit,
    onSetRating: (TrackEntity, Int) -> Unit = { _, _ -> },
    onOpenLyrics: () -> Unit,
    onOpenAudioSettings: () -> Unit = {},
    onOpenSettings: () -> Unit,
    onOpenProfile: () -> Unit,
    onEqEnabled: (Boolean) -> Unit,
    onEqBandChanged: (Short, Short) -> Unit,
    onEqPresetSelected: (Int) -> Unit,
    onBassBoostChanged: (Int) -> Unit,
    onPickCustomSleeve: (TrackEntity) -> Unit,
    onPickCustomLabel: (TrackEntity) -> Unit,
    onRestoreArtwork: (TrackEntity) -> Unit,
    onSaveMetadata: (TrackEntity) -> Unit,
    onSearchOnlineMetadata: (TrackEntity, (List<OnlineMetadataCandidate>) -> Unit) -> Unit,
    onLyricsBoxPositioned: (Rect) -> Unit = {},
    sleeveFlightProgress: () -> Float = { 0f },
    sleeveVisible: () -> Boolean = { true },
    onJumpToQueueIndex: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit = { _, _ -> },
    onSmartDjReorderQueue: () -> Unit = {},
    parsedLyrics: ParsedLyrics = ParsedLyrics(syncType = LyricsSyncType.NONE, lines = emptyList()),
    onAdjustSyncOffset: (Long) -> Unit = {},
    onSaveDriverProfile: (AudioDriverProfile) -> Unit = {},
    castState: CastUiState = CastUiState(),
    onStartCastDiscovery: () -> Unit = {},
    onStopCastDiscovery: () -> Unit = {},
    onSelectCastDevice: (String) -> Unit = {},
    onDisconnectCast: () -> Unit = {},
    onSetCastVolume: (Float) -> Unit = {},
    onOpenAlbum: (String) -> Unit = {},
    onOpenArtist: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val hapticsEnabled = LocalVinylHapticsEnabled.current
    // Phase 2: clockTickFlow is intentionally NOT collected at PlayerScreen root so
    // steady playback causes 0 root recompositions/sec; only leaf clock scopes collect it.
    val track = playbackState.currentTrack
    LaunchedEffect(playbackState.currentIndex, playbackState.queue.size, track?.id) {
        val q = playbackState.queue
        val idx = playbackState.currentIndex
        val uris = buildList {
            track?.displaySleeveUri?.takeIf { it.isNotBlank() }?.let { add(it) }
            for (offset in listOf(1, 2, -1)) {
                val target = idx + offset
                if (target in q.indices) {
                    q[target].displaySleeveUri.takeIf { it.isNotBlank() }?.let { add(it) }
                }
            }
        }
        prefetchVinylArt(context, uris, VinylArtBucket.HERO_720)
    }
    var showEqDialog by remember { mutableStateOf(false) }
    var showAudioInfoDialog by remember { mutableStateOf(false) }
    var showArtworkDialog by remember { mutableStateOf(false) }
    var showMetadataDialog by remember { mutableStateOf(false) }
    var showRatingDialog by remember { mutableStateOf(false) }
    var pillMode by remember { mutableStateOf(InfoPillMode.QUALITY) }
    var showInfoCard by remember { mutableStateOf(false) }
    var showTimerDialog by remember { mutableStateOf(false) }
    val playerScrollState = rememberLazyListState()
    val playerScrollScope = rememberCoroutineScope()
    val trackAccentColor = LocalVinylDynamicAccent.current
    val upcomingStart = (playbackState.currentIndex + 1).coerceAtLeast(0)
    val upcomingWindow = remember(playbackState.queue, upcomingStart) {
        if (upcomingStart < playbackState.queue.size) {
            val slice = playbackState.queue.subList(upcomingStart, playbackState.queue.size).take(12)
            val seen = HashMap<Long, Int>()
            slice.map { t ->
                val occ = seen[t.id] ?: 0
                seen[t.id] = occ + 1
                "upnext_${t.id}_$occ" to t
            }
        } else {
            emptyList()
        }
    }
    val liveUpcoming = remember { mutableStateListOf<Pair<String, TrackEntity>>() }
    val queueReorderState = rememberVinylReorderState(
        listState = playerScrollState,
        itemCount = liveUpcoming.size,
        onMove = { fromRel, toRel ->
            if (fromRel in liveUpcoming.indices && toRel in liveUpcoming.indices && fromRel != toRel) {
                val moved = liveUpcoming.removeAt(fromRel)
                liveUpcoming.add(toRel, moved)
            }
        },
        onDragEnd = { startRel, endRel ->
            if (startRel != endRel) {
                onMoveQueueItem(upcomingStart + startRel, upcomingStart + endRel)
            }
        }
    )
    LaunchedEffect(upcomingWindow, queueReorderState.draggingItemKey) {
        if (queueReorderState.draggingItemKey == null) {
            liveUpcoming.clear()
            liveUpcoming.addAll(upcomingWindow)
        }
    }

    val queueRowHeightPx = with(LocalDensity.current) { 64.dp.toPx() }
    val audioIdentities = LocalAudioIdentities.current
    val currentIdentity = track?.let { audioIdentities[it.id] }
    val currentBadges = remember(track?.id, currentIdentity) {
        if (track != null) AudioBadgeResolver.resolveQuick(track, currentIdentity, includeSecondary = true)
        else com.vinchord.player.library.audioidentity.ResolvedAudioBadges()
    }
    val currentOutputInfo = remember(audioOutputStatus, currentIdentity) {
        DecoderMetadataProvider.buildPlaybackOutputInfo(audioOutputStatus, currentIdentity)
    }

    BackHandler(enabled = showInfoCard) {
        showInfoCard = false
    }

    var externalScrubDeg by remember { mutableFloatStateOf(0f) }
    var sliderDragFraction by remember(track?.id) { mutableFloatStateOf(-1f) }
    val isScrubbingSlider = sliderDragFraction >= 0f

    val outputDevice = remember(track?.id, showInfoCard, pillMode) {
        detectActiveOutputDevice(context)
    }

    val isHiRes = remember(track) {
        val sr = track?.sampleRateHz ?: 0
        val fmt = track?.container?.ifBlank { track.codec }.orEmpty().uppercase()
        sr > 48000 || fmt in listOf("FLAC", "WAV", "ALAC", "DSD", "AIFF")
    }

    val qualitySummary = remember(track, audioOutputStatus.sourceFormat) {
        if (track == null) "" else buildList {
            val src = audioOutputStatus.sourceFormat
            val fmt = track.container.ifBlank { track.codec }.ifBlank { src.codec }.uppercase()
            if (fmt.isNotBlank()) add(fmt)
            val bits = if (track.bitDepth > 0) track.bitDepth else src.bitDepth
            if (bits > 0) add("${bits}-bit")
            val sr = if (track.sampleRateHz > 0) track.sampleRateHz else src.sampleRateHz
            if (sr > 0) {
                val khz = if (sr % 1000 == 0) "${sr / 1000} kHz" else "%.1f kHz".format(sr / 1000f)
                add(khz)
            }
            val kbps = if (track.bitrateKbps > 0) track.bitrateKbps else src.bitrateKbps
            if (kbps > 0) add("$kbps kbps")
        }.joinToString(" · ").ifBlank { "Audio Info" }
    }

    val upNextSummary = remember(nextTrackTitle) {
        if (nextTrackTitle.isNotBlank()) "Next: $nextTrackTitle" else "End of queue"
    }

    val outputTechSummary = remember(audioOutputStatus.route, outputDevice) {
        val dev = audioOutputStatus.route.deviceLabel.ifBlank { outputDevice }
        val cap = audioOutputStatus.route.maxCapabilitySummary()
        "$dev · $cap"
    }

    val playerHazeState = remember { HazeState() }
    val playerLiquidBackdrop = rememberLayerBackdrop()
    val playerGlassStyle = LocalGlassSurfaceStyle.current
    val isPlayerGlassmorphism = playerGlassStyle == GlassSurfaceStyle.GLASSMORPHISM && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val isPlayerFrosted = playerGlassStyle == GlassSurfaceStyle.FROSTED && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val playerBg = MaterialTheme.colorScheme.background
    val playerIsDark = playerBg.luminance() < 0.5f
    val playerRawAccent = LocalVinylDynamicAccent.current
    val playerPrimaryWash by animateColorAsState(
        targetValue = playerRawAccent,
        animationSpec = tween(durationMillis = 520),
        label = "playerPrimaryWash"
    )
    val playerSecondaryTarget = remember(playerRawAccent, playerIsDark) {
        val companion = if (playerIsDark) Color(0xFF1F2A3C) else Color(0xFFDCE4F2)
        androidx.compose.ui.graphics.lerp(playerRawAccent, companion, if (playerIsDark) 0.42f else 0.52f)
    }
    val playerSecondaryWash by animateColorAsState(
        targetValue = playerSecondaryTarget,
        animationSpec = tween(durationMillis = 560),
        label = "playerSecondaryWash"
    )
    CompositionLocalProvider(
        LocalQuietGlassHazeState provides if (isPlayerFrosted) playerHazeState else null,
        LocalLiquidGlassBackdrop provides if (isPlayerGlassmorphism) playerLiquidBackdrop else null
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .fillMaxSize()
                .then(if (isPlayerFrosted) Modifier.hazeSource(state = playerHazeState) else Modifier)
                .then(if (isPlayerGlassmorphism) Modifier.layerBackdrop(playerLiquidBackdrop) else Modifier)
                .drawWithCache {
                    val gradHeight = (size.height * 0.62f).coerceAtLeast(420.dp.toPx())
                    val topAlpha = if (playerIsDark) 0.44f else 0.22f
                    val midPeakAlpha = if (playerIsDark) 0.50f else 0.28f
                    val panePrimaryAlpha = if (playerIsDark) 0.34f else 0.18f
                    val paneSecondaryAlpha = if (playerIsDark) 0.28f else 0.15f
                    val maxDim = maxOf(size.width, gradHeight).coerceAtLeast(1f)
                    val studioWash = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to playerPrimaryWash.copy(alpha = topAlpha),
                            0.28f to playerPrimaryWash.copy(alpha = midPeakAlpha * 0.86f),
                            0.56f to playerSecondaryWash.copy(alpha = midPeakAlpha * 0.68f),
                            0.84f to playerSecondaryWash.copy(alpha = midPeakAlpha * 0.22f),
                            1.00f to Color.Transparent
                        ),
                        startY = 0f,
                        endY = gradHeight
                    )
                    val leftPaneGlow = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to playerPrimaryWash.copy(alpha = panePrimaryAlpha),
                            0.52f to playerPrimaryWash.copy(alpha = panePrimaryAlpha * 0.36f),
                            1.00f to Color.Transparent
                        ),
                        center = Offset(size.width * 0.18f, gradHeight * 0.28f),
                        radius = maxDim * 0.78f
                    )
                    val rightPaneGlow = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.00f to playerSecondaryWash.copy(alpha = paneSecondaryAlpha),
                            0.52f to playerSecondaryWash.copy(alpha = paneSecondaryAlpha * 0.36f),
                            1.00f to Color.Transparent
                        ),
                        center = Offset(size.width * 0.84f, gradHeight * 0.44f),
                        radius = maxDim * 0.74f
                    )
                    val bottomFeather = Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to Color.Transparent,
                            0.64f to Color.Transparent,
                            0.88f to playerBg.copy(alpha = 0.68f),
                            1.00f to playerBg
                        ),
                        startY = 0f,
                        endY = gradHeight
                    )
                    onDrawBehind {
                        drawRect(color = playerBg)
                        drawRect(brush = studioWash, size = size.copy(height = gradHeight))
                        drawRect(brush = leftPaneGlow, size = size.copy(height = gradHeight))
                        drawRect(brush = rightPaneGlow, size = size.copy(height = gradHeight))
                        drawRect(brush = bottomFeather, size = size.copy(height = gradHeight))
                    }
                }
        ) {
            val playerAdaptive = LocalVinylAdaptiveLayout.current
            val useAdaptivePlayerLayout = playerAdaptive.isFlipCover ||
                playerAdaptive.isTabletopPosture ||
                playerAdaptive.isTabletPortrait ||
                playerAdaptive.isUltraTabletLandscape ||
                playerAdaptive.useDualPanePlayer
            if (useAdaptivePlayerLayout) {
            LiveClockScope(clockTickFlow = clockTickFlow, baseState = playbackState) { playbackState ->
            if (playerAdaptive.isFlipCover) {
                // Dedicated Vertical Flip Cover Deck (4.1" square viewport < 480dp both axes) — preserves core VinChord sleeve + spinning vinyl
                val coverAccent = LocalVinylDynamicAccent.current
                val coverDurMs = playbackState.durationMs.coerceAtLeast(1L)
                val coverActivePosMs = if (isScrubbingSlider) (sliderDragFraction * coverDurMs).toLong() else playbackState.positionMs
                val coverFrac = (coverActivePosMs.toFloat() / coverDurMs.toFloat()).coerceIn(0f, 1f)
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(0.46f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        val fitScale = (minOf(playerAdaptive.widthDp * 0.44f, playerAdaptive.heightDp * 0.72f) / 290f).coerceIn(0.44f, 0.72f)
                        Box(
                            modifier = Modifier.graphicsLayer {
                                scaleX = fitScale
                                scaleY = fitScale
                            },
                            contentAlignment = Alignment.Center
                        ) {
                        PhysicalVinylStage(
                            trackId = track?.id,
                            sleeveArtworkUri = track?.displaySleeveUri.orEmpty(),
                            labelArtworkUri = track?.displayLabelUri.orEmpty(),
                            playWhenReady = playbackState.isPlaying,
                            isScrubbing = isScrubbingSlider,
                            hasActiveTrack = track != null,
                            pauseBehavior = settings.pauseBehavior,
                            stageTheme = settings.playerStageTheme,
                            discMaterial = settings.discMaterial,
                            playbackProgress = ((clockTickFlow?.value?.positionMs ?: playbackState.positionMs).toFloat() / playbackState.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                            manualVinylScrubbing = settings.manualVinylScrubbing,
                            onVinylScrubDeltaMs = { deltaMs ->
                                val dur = playbackState.durationMs.coerceAtLeast(0L)
                                val livePos = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                                if (dur > 0L) onSeekTo((livePos + deltaMs).coerceIn(0L, dur))
                            },
                            reducedMotion = settings.reducedMotion,
                            externalScrubRotationDeg = externalScrubDeg,
                            spin = spin,
                            extractProgress = extractProgress,
                            discVisible = discVisible,
                            anchors = anchors,
                            onPauseRequested = onPauseRequested,
                            onPlayRequested = onPlayRequested,
                            onVerticalDragDelta = onSwipeDownDeltaPx,
                            onVerticalDragStopped = onSwipeDownEnded,
                            sleeveFlightProgress = sleeveFlightProgress,
                            sleeveVisible = sleeveVisible
                        )
                        }
                    }
                    Column(
                        modifier = Modifier
                            .weight(0.54f)
                            .fillMaxHeight(),
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            text = track?.title ?: "No record loaded",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = track != null && track.album.isNotBlank()) {
                                    track?.album?.takeIf { it.isNotBlank() }?.let(onOpenAlbum)
                                }
                                .basicMarquee(iterations = Int.MAX_VALUE)
                        )
                        Text(
                            text = track?.artist.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable(enabled = track != null && track.artist.isNotBlank()) {
                                    track?.artist?.takeIf { it.isNotBlank() }?.let(onOpenArtist)
                                }
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        MinimalGlowProgressBar(
                            progress = coverFrac,
                            activeColor = MaterialTheme.colorScheme.onBackground,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                            onValueChange = { f -> sliderDragFraction = f; externalScrubDeg = f * 720f },
                            onValueChangeFinished = { if (sliderDragFraction >= 0f) onSeekTo((sliderDragFraction * coverDurMs).toLong()); sliderDragFraction = -1f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val coverSkipTint = coverAccent.readableAccentOn(MaterialTheme.colorScheme.background)
                            IconButton(onClick = onPrevious, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = coverSkipTint, modifier = Modifier.size(26.dp))
                            }
                            MorphingPlayPauseButton(
                                isPlaying = playbackState.playWhenReady,
                                accentColor = coverAccent,
                                onClick = onTogglePlayPause,
                                buttonSize = 52.dp,
                                iconSize = 24.dp,
                                reducedMotion = settings.reducedMotion
                            )
                            IconButton(onClick = onNext, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = coverSkipTint, modifier = Modifier.size(26.dp))
                            }
                        }
                    }
                }
            } else if (playerAdaptive.isTabletopPosture) {
                // Vertical Flip Flex / Tabletop Mode (HORIZONTAL + HALF_OPENED): Top Turntable Stage / Hinge Safe Gutter / Bottom Control Deck
                val flexAccent = LocalVinylDynamicAccent.current
                val flexDurMs = playbackState.durationMs.coerceAtLeast(1L)
                val flexActivePosMs = if (isScrubbingSlider) (sliderDragFraction * flexDurMs).toLong() else playbackState.positionMs
                val flexFrac = (flexActivePosMs.toFloat() / flexDurMs.toFloat()).coerceIn(0f, 1f)
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // TOP HALF (Above horizontal crease): Spinning Vinyl Stage + Fixed 22.dp Live Lyric Line
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .graphicsLayer {
                                    scaleX = 0.80f
                                    scaleY = 0.80f
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            PhysicalVinylStage(
                                trackId = track?.id,
                                sleeveArtworkUri = track?.displaySleeveUri.orEmpty(),
                                labelArtworkUri = track?.displayLabelUri.orEmpty(),
                                playWhenReady = playbackState.isPlaying,
                                isScrubbing = isScrubbingSlider,
                                hasActiveTrack = track != null,
                                pauseBehavior = settings.pauseBehavior,
                                stageTheme = settings.playerStageTheme,
                                discMaterial = settings.discMaterial,
                                playbackProgress = ((clockTickFlow?.value?.positionMs ?: playbackState.positionMs).toFloat() / playbackState.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                manualVinylScrubbing = settings.manualVinylScrubbing,
                                onVinylScrubDeltaMs = { deltaMs ->
                                    val dur = playbackState.durationMs.coerceAtLeast(0L)
                                    val livePos = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                                    if (dur > 0L) onSeekTo((livePos + deltaMs).coerceIn(0L, dur))
                                },
                                reducedMotion = settings.reducedMotion,
                                externalScrubRotationDeg = externalScrubDeg,
                                spin = spin,
                                extractProgress = extractProgress,
                                discVisible = discVisible,
                                anchors = anchors,
                                onPauseRequested = onPauseRequested,
                                onPlayRequested = onPlayRequested,
                                onVerticalDragDelta = onSwipeDownDeltaPx,
                                onVerticalDragStopped = onSwipeDownEnded,
                                sleeveFlightProgress = sleeveFlightProgress,
                                sleeveVisible = sleeveVisible
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            if (currentLyricLine.isNotBlank() || parsedLyrics.lines.isNotEmpty()) {
                                SingleLineLiveLyricTicker(
                                    parsedLyrics = parsedLyrics,
                                    currentLyricLine = currentLyricLine,
                                    trackId = track?.id ?: -1L,
                                    positionMs = playbackState.positionMs,
                                    isPlaying = playbackState.isPlaying,
                                    playbackSpeed = playbackState.playbackSpeed,
                                    accentColor = flexAccent,
                                    textColor = MaterialTheme.colorScheme.onBackground,
                                    mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    fontSizeSp = 13f,
                                    reducedMotion = settings.reducedMotion
                                )
                            }
                        }
                    }

                    // PHYSICAL HORIZONTAL HINGE SAFE ZONE
                    Spacer(modifier = Modifier.height(playerAdaptive.effectiveHingeGapDp))

                    // BOTTOM HALF (Below horizontal crease): Tactile Control Deck
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = track?.title ?: "No record loaded",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = track != null && track.album.isNotBlank()) {
                                        track?.album?.takeIf { it.isNotBlank() }?.let(onOpenAlbum)
                                    }
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            Text(
                                text = track?.artist.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = track != null && track.artist.isNotBlank()) {
                                        track?.artist?.takeIf { it.isNotBlank() }?.let(onOpenArtist)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                        Column(modifier = Modifier.fillMaxWidth()) {
                            MinimalGlowProgressBar(
                                progress = flexFrac,
                                activeColor = MaterialTheme.colorScheme.onBackground,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                onValueChange = { f -> sliderDragFraction = f; externalScrubDeg = f * 720f },
                                onValueChangeFinished = { if (sliderDragFraction >= 0f) onSeekTo((sliderDragFraction * flexDurMs).toLong()); sliderDragFraction = -1f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(formatDurationMs(flexActivePosMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("-${formatDurationMs((flexDurMs - flexActivePosMs).coerceAtLeast(0L))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (playerAdaptive.isHorizontalFoldable) playerAdaptive.effectiveHingeGapDp else 24.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val flexSkipTint = flexAccent.readableAccentOn(MaterialTheme.colorScheme.background)
                            IconButton(onClick = onPrevious, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = flexSkipTint, modifier = Modifier.size(32.dp)) }
                            MorphingPlayPauseButton(
                                isPlaying = playbackState.playWhenReady,
                                accentColor = flexAccent,
                                onClick = onTogglePlayPause,
                                buttonSize = 64.dp,
                                iconSize = 28.dp,
                                reducedMotion = settings.reducedMotion
                            )
                            IconButton(onClick = onNext, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = flexSkipTint, modifier = Modifier.size(32.dp)) }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            IconButton(onClick = { track?.let(onToggleFavourite) }, enabled = track != null, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                Icon(if (track?.isFavourite == true) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Favourite", tint = if (track?.isFavourite == true) flexAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = onToggleShuffle, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (playbackState.shuffleEnabled) flexAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { showEqDialog = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                Icon(Icons.Default.GraphicEq, contentDescription = "Equalizer", tint = if (equalizerState.enabled) flexAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = onCycleRepeat, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                Icon(if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, contentDescription = "Repeat", tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) flexAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = onOpenLyrics, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                Icon(Icons.Default.Lyrics, contentDescription = "Lyrics", tint = flexAccent)
                            }
                        }
                    }
                }
            } else if (playerAdaptive.isTabletPortrait) {
                // Dedicated Tablet Portrait Studio Console (8.8" -> 14.6" Ultra) — 100% isolated from Phone Portrait & Landscape!
                var compactTrayTab by remember { mutableStateOf(LandscapeRightPane.LYRICS) }
                val tpLyricsListState = rememberLazyListState()
                val tpPlaybackClock = rememberLyricsPlaybackClock(
                    trackId = track?.id ?: -1L,
                    enginePositionMs = playbackState.positionMs,
                    isPlaying = playbackState.isPlaying,
                    playbackSpeed = playbackState.playbackSpeed,
                    active = parsedLyrics.lines.isNotEmpty()
                )
                val tpTimeline = remember(parsedLyrics) { LyricsTimelineEngine.compile(parsedLyrics) }
                val tpActiveLyricIdx by remember(tpTimeline) {
                    derivedStateOf {
                        LyricsTimelineEngine.evaluate(tpTimeline, tpPlaybackClock.positionMs).activeLineIndex
                    }
                }
                LaunchedEffect(tpActiveLyricIdx, tpTimeline) {
                    if (tpActiveLyricIdx in tpTimeline.lines.indices) {
                        runCatching { tpLyricsListState.animateScrollToItem((tpActiveLyricIdx - 1).coerceAtLeast(0)) }
                    }
                }
                val tpAccent = LocalVinylDynamicAccent.current
                val tpDurMs = playbackState.durationMs.coerceAtLeast(1L)
                val tpActivePosMs = if (isScrubbingSlider) (sliderDragFraction * tpDurMs).toLong() else playbackState.positionMs
                val tpFrac = (tpActivePosMs.toFloat() / tpDurMs.toFloat()).coerceIn(0f, 1f)
                val tpUpcoming = if (upcomingStart < playbackState.queue.size) {
                    playbackState.queue.subList(upcomingStart, playbackState.queue.size)
                } else emptyList()

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 28.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // TIER 1: Horizontal Turntable Deck on Large Tablet Portrait (>=720dp), Centered Stack on Compact Tablet Portrait (8.8"-9.1")
                    if (playerAdaptive.isLargeTabletPortrait) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.45f),
                            horizontalArrangement = Arrangement.spacedBy(28.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(0.50f)
                                    .fillMaxHeight(),
                                contentAlignment = Alignment.Center
                            ) {
                                PhysicalVinylStage(
                                    trackId = track?.id,
                                    sleeveArtworkUri = track?.displaySleeveUri.orEmpty(),
                                    labelArtworkUri = track?.displayLabelUri.orEmpty(),
                                    playWhenReady = playbackState.isPlaying,
                                    isScrubbing = isScrubbingSlider,
                                    hasActiveTrack = track != null,
                                    pauseBehavior = settings.pauseBehavior,
                                    stageTheme = settings.playerStageTheme,
                                    discMaterial = settings.discMaterial,
                                    playbackProgress = ((clockTickFlow?.value?.positionMs ?: playbackState.positionMs).toFloat() / playbackState.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                    manualVinylScrubbing = settings.manualVinylScrubbing,
                                    onVinylScrubDeltaMs = { deltaMs ->
                                        val dur = playbackState.durationMs.coerceAtLeast(0L)
                                        val livePos = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                                        if (dur > 0L) onSeekTo((livePos + deltaMs).coerceIn(0L, dur))
                                    },
                                    reducedMotion = settings.reducedMotion,
                                    externalScrubRotationDeg = externalScrubDeg,
                                    spin = spin,
                                    extractProgress = extractProgress,
                                    discVisible = discVisible,
                                    anchors = anchors,
                                    onPauseRequested = onPauseRequested,
                                    onPlayRequested = onPlayRequested,
                                    onVerticalDragDelta = onSwipeDownDeltaPx,
                                    onVerticalDragStopped = onSwipeDownEnded,
                                    sleeveFlightProgress = sleeveFlightProgress,
                                    sleeveVisible = sleeveVisible
                                )
                            }
                            Column(
                                modifier = Modifier.weight(0.50f),
                                horizontalAlignment = Alignment.Start,
                                verticalArrangement = Arrangement.Center
                            ) {
                                if (track != null && (!currentBadges.isEmpty || audioOutputStatus.spatialFormat.isSpatialOrSurround)) {
                                    AudioQualityBadgeRow(badges = currentBadges, compact = false, spatialFormat = audioOutputStatus.spatialFormat, spatialActive = audioOutputStatus.spatialBypassActive, onClick = { showAudioInfoDialog = true })
                                    Spacer(modifier = Modifier.height(10.dp))
                                }
                                Text(
                                    text = track?.title ?: "No record loaded",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = track?.artist.orEmpty(),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(18.dp))
                                MinimalGlowProgressBar(
                                    progress = tpFrac,
                                    activeColor = MaterialTheme.colorScheme.onBackground,
                                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                    onValueChange = { f -> sliderDragFraction = f; externalScrubDeg = f * 720f },
                                    onValueChangeFinished = { if (sliderDragFraction >= 0f) onSeekTo((sliderDragFraction * tpDurMs).toLong()); sliderDragFraction = -1f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(formatDurationMs(tpActivePosMs), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("-${formatDurationMs((tpDurMs - tpActivePosMs).coerceAtLeast(0L))}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(modifier = Modifier.height(14.dp))
                                val tpSkipTint = tpAccent.readableAccentOn(MaterialTheme.colorScheme.background)
                                Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = onPrevious, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = tpSkipTint, modifier = Modifier.size(32.dp)) }
                                    MorphingPlayPauseButton(
                                        isPlaying = playbackState.playWhenReady,
                                        accentColor = tpAccent,
                                        onClick = onTogglePlayPause,
                                        buttonSize = 68.dp,
                                        iconSize = 28.dp,
                                        reducedMotion = settings.reducedMotion
                                    )
                                    IconButton(onClick = onNext, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = tpSkipTint, modifier = Modifier.size(32.dp)) }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(onClick = { track?.let(onToggleFavourite) }, enabled = track != null, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                        Icon(if (track?.isFavourite == true) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Favourite", tint = if (track?.isFavourite == true) tpAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = onToggleShuffle, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                        Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (playbackState.shuffleEnabled) tpAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { showEqDialog = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                        Icon(Icons.Default.GraphicEq, contentDescription = "Equalizer", tint = if (equalizerState.enabled) tpAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = onCycleRepeat, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                        Icon(if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, contentDescription = "Repeat", tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) tpAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { showTimerDialog = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                        Icon(Icons.Default.Timer, contentDescription = "Sleep Timer", tint = if (playbackState.sleepTimerRemainingMs > 0L) tpAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(260.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                PhysicalVinylStage(
                                    trackId = track?.id,
                                    sleeveArtworkUri = track?.displaySleeveUri.orEmpty(),
                                    labelArtworkUri = track?.displayLabelUri.orEmpty(),
                                    playWhenReady = playbackState.isPlaying,
                                    isScrubbing = isScrubbingSlider,
                                    hasActiveTrack = track != null,
                                    pauseBehavior = settings.pauseBehavior,
                                    stageTheme = settings.playerStageTheme,
                                    discMaterial = settings.discMaterial,
                                    playbackProgress = ((clockTickFlow?.value?.positionMs ?: playbackState.positionMs).toFloat() / playbackState.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                    manualVinylScrubbing = settings.manualVinylScrubbing,
                                    onVinylScrubDeltaMs = { deltaMs ->
                                        val dur = playbackState.durationMs.coerceAtLeast(0L)
                                        val livePos = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                                        if (dur > 0L) onSeekTo((livePos + deltaMs).coerceIn(0L, dur))
                                    },
                                    reducedMotion = settings.reducedMotion,
                                    externalScrubRotationDeg = externalScrubDeg,
                                    spin = spin,
                                    extractProgress = extractProgress,
                                    discVisible = discVisible,
                                    anchors = anchors,
                                    onPauseRequested = onPauseRequested,
                                    onPlayRequested = onPlayRequested,
                                    onVerticalDragDelta = onSwipeDownDeltaPx,
                                    onVerticalDragStopped = onSwipeDownEnded,
                                    sleeveFlightProgress = sleeveFlightProgress,
                                    sleeveVisible = sleeveVisible
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(track?.title ?: "No record loaded", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(track?.artist.orEmpty(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (track != null && (!currentBadges.isEmpty || audioOutputStatus.spatialFormat.isSpatialOrSurround)) {
                                Spacer(modifier = Modifier.height(6.dp))
                                AudioQualityBadgeRow(badges = currentBadges, compact = true, spatialFormat = audioOutputStatus.spatialFormat, spatialActive = audioOutputStatus.spatialBypassActive, onClick = { showAudioInfoDialog = true })
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            MinimalGlowProgressBar(
                                progress = tpFrac,
                                activeColor = MaterialTheme.colorScheme.onBackground,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                onValueChange = { f -> sliderDragFraction = f; externalScrubDeg = f * 720f },
                                onValueChangeFinished = { if (sliderDragFraction >= 0f) onSeekTo((sliderDragFraction * tpDurMs).toLong()); sliderDragFraction = -1f },
                                modifier = Modifier.widthIn(max = 460.dp).fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            val tpCompactSkipTint = tpAccent.readableAccentOn(MaterialTheme.colorScheme.background)
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onPrevious, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = tpCompactSkipTint, modifier = Modifier.size(28.dp)) }
                                MorphingPlayPauseButton(isPlaying = playbackState.playWhenReady, accentColor = tpAccent, onClick = onTogglePlayPause, buttonSize = 62.dp, iconSize = 26.dp, reducedMotion = settings.reducedMotion)
                                IconButton(onClick = onNext, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = tpCompactSkipTint, modifier = Modifier.size(28.dp)) }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))

                    // TIER 2: Simultaneous Borderless Live Lyrics (56%) + Up Next (44%) on Large Tablet Portrait; Tabbed Tray on Compact Tablet Portrait
                    if (playerAdaptive.isLargeTabletPortrait) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(0.55f),
                            horizontalArrangement = Arrangement.spacedBy(24.dp)
                        ) {
                            Column(modifier = Modifier.weight(0.56f).fillMaxHeight()) {
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("Live Lyrics", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = tpAccent)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("-0.25s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onAdjustSyncOffset(parsedLyrics.syncOffsetMs - 250L) })
                                        Text("+0.25s", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { onAdjustSyncOffset(parsedLyrics.syncOffsetMs + 250L) })
                                    }
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                if (tpTimeline.lines.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                        Text("No lyrics loaded. Tap to search.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = track != null) { onOpenLyrics() })
                                    }
                                } else {
                                    val baseText = MaterialTheme.colorScheme.onBackground
                                    LazyColumn(state = tpLyricsListState, verticalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxSize()) {
                                        itemsIndexed(tpTimeline.lines, key = { idx, item -> "tp_lyr_${idx}_${item.startMs}" }) { idx, timedLine ->
                                            val isCur = idx == tpActiveLyricIdx
                                            val targetA = if (tpTimeline.syncType == LyricsSyncType.PLAIN) 0.88f else if (isCur) 1f else if (idx < tpActiveLyricIdx) 0.30f else 0.48f
                                            val animA by animateFloatAsState(targetA, tween(if (settings.reducedMotion) 0 else 280), label = "tpLyrA")
                                            CoordinatedLyricLineRow(
                                                timedLine = timedLine,
                                                timeline = tpTimeline,
                                                playbackClock = tpPlaybackClock,
                                                isActive = isCur,
                                                isWordSynced = tpTimeline.syncType == LyricsSyncType.WORD_SYNCED && timedLine.words.isNotEmpty(),
                                                lineAlphaProvider = { animA },
                                                onSeekTo = { if (timedLine.startMs >= 0L) onSeekTo(timedLine.startMs) },
                                                textColor = if (isCur) tpAccent else baseText,
                                                mutedWordColor = baseText.copy(alpha = 0.34f),
                                                fontSizeSp = if (isCur) 22f else 19f,
                                                lineHeightSp = if (isCur) 30f else 26f,
                                                animationStyle = settings.lyricsAnimationStyle,
                                                colorMode = settings.lyricsColorMode,
                                                colorPalette = settings.lyricsColorPalette,
                                                lyricsAlignment = settings.lyricsAlignment,
                                                blurInactive = settings.lyricsBlurInactive && settings.lyricsBackgroundStyle != LyricsBackgroundStyle.SIMPLE
                                            )
                                        }
                                    }
                                }
                            }
                            Column(modifier = Modifier.weight(0.44f).fillMaxHeight()) {
                                Text("Up Next", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(10.dp))
                                if (tpUpcoming.isEmpty()) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                        Text("End of queue", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
                                        itemsIndexed(tpUpcoming.take(30), key = { rIdx, q -> "tp_q_${rIdx}_${q.id}" }) { rIdx, qItem ->
                                            val absIdx = upcomingStart + rIdx
                                            Row(
                                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onJumpToQueueIndex(absIdx) }.padding(vertical = 6.dp, horizontal = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Box(modifier = Modifier.size(40.dp).clip(VinylSleeveShape).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
                                                    if (qItem.displaySleeveUri.isNotBlank()) {
                                                        AsyncImage(model = rememberVinylArtRequest(qItem.displaySleeveUri, VinylArtBucket.THUMB_160), contentDescription = qItem.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                    } else {
                                                        Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                                    }
                                                }
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(qItem.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    Text(qItem.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Live Lyrics",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (compactTrayTab == LandscapeRightPane.LYRICS) tpAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { compactTrayTab = LandscapeRightPane.LYRICS }
                                )
                                Text(
                                    text = "Up Next",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (compactTrayTab == LandscapeRightPane.UP_NEXT) tpAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { compactTrayTab = LandscapeRightPane.UP_NEXT }
                                )
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            if (compactTrayTab == LandscapeRightPane.LYRICS) {
                                if (tpTimeline.lines.isEmpty()) {
                                    Text("No lyrics loaded. Tap to search.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = track != null) { onOpenLyrics() })
                                } else {
                                    val baseText = MaterialTheme.colorScheme.onBackground
                                    LazyColumn(state = tpLyricsListState, verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxSize()) {
                                        itemsIndexed(tpTimeline.lines, key = { idx, item -> "ctp_lyr_${idx}_${item.startMs}" }) { idx, timedLine ->
                                            val isCur = idx == tpActiveLyricIdx
                                            val targetA = if (tpTimeline.syncType == LyricsSyncType.PLAIN) 0.88f else if (isCur) 1f else if (idx < tpActiveLyricIdx) 0.30f else 0.48f
                                            val animA by animateFloatAsState(targetA, tween(if (settings.reducedMotion) 0 else 280), label = "ctpLyrA")
                                            CoordinatedLyricLineRow(
                                                timedLine = timedLine,
                                                timeline = tpTimeline,
                                                playbackClock = tpPlaybackClock,
                                                isActive = isCur,
                                                isWordSynced = tpTimeline.syncType == LyricsSyncType.WORD_SYNCED && timedLine.words.isNotEmpty(),
                                                lineAlphaProvider = { animA },
                                                onSeekTo = { if (timedLine.startMs >= 0L) onSeekTo(timedLine.startMs) },
                                                textColor = if (isCur) tpAccent else baseText,
                                                mutedWordColor = baseText.copy(alpha = 0.34f),
                                                fontSizeSp = if (isCur) 20f else 18f,
                                                lineHeightSp = if (isCur) 28f else 25f,
                                                animationStyle = settings.lyricsAnimationStyle,
                                                colorMode = settings.lyricsColorMode,
                                                colorPalette = settings.lyricsColorPalette,
                                                lyricsAlignment = settings.lyricsAlignment,
                                                blurInactive = settings.lyricsBlurInactive && settings.lyricsBackgroundStyle != LyricsBackgroundStyle.SIMPLE
                                            )
                                        }
                                    }
                                }
                            } else {
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxSize()) {
                                    itemsIndexed(tpUpcoming.take(30), key = { rIdx, q -> "ctp_q_${rIdx}_${q.id}" }) { rIdx, qItem ->
                                        val absIdx = upcomingStart + rIdx
                                        Row(
                                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onJumpToQueueIndex(absIdx) }.padding(vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(qItem.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(qItem.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (playerAdaptive.isUltraTabletLandscape) {
                // Dedicated Ultra Tablet Landscape 3-Column Studio (12.4" -> 14.6" Ultra >= 1040dp):
                // Col 1: Core VinChord Sleeve + Vinyl + Transport | Col 2: Borderless Live Lyrics | Col 3: Up Next Queue
                val utLyricsListState = rememberLazyListState()
                val utPlaybackClock = rememberLyricsPlaybackClock(
                    trackId = track?.id ?: -1L,
                    enginePositionMs = playbackState.positionMs,
                    isPlaying = playbackState.isPlaying,
                    playbackSpeed = playbackState.playbackSpeed,
                    active = parsedLyrics.lines.isNotEmpty()
                )
                val utTimeline = remember(parsedLyrics) { LyricsTimelineEngine.compile(parsedLyrics) }
                val utActiveLyricIdx by remember(utTimeline) {
                    derivedStateOf {
                        LyricsTimelineEngine.evaluate(utTimeline, utPlaybackClock.positionMs).activeLineIndex
                    }
                }
                LaunchedEffect(utActiveLyricIdx, utTimeline) {
                    if (utActiveLyricIdx in utTimeline.lines.indices) {
                        runCatching { utLyricsListState.animateScrollToItem((utActiveLyricIdx - 1).coerceAtLeast(0)) }
                    }
                }
                val utAccent = LocalVinylDynamicAccent.current
                val utDurMs = playbackState.durationMs.coerceAtLeast(1L)
                val utActivePosMs = if (isScrubbingSlider) (sliderDragFraction * utDurMs).toLong() else playbackState.positionMs
                val utFrac = (utActivePosMs.toFloat() / utDurMs.toFloat()).coerceIn(0f, 1f)
                val utUpcoming = if (upcomingStart < playbackState.queue.size) {
                    playbackState.queue.subList(upcomingStart, playbackState.queue.size)
                } else emptyList()

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 28.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // COLUMN 1 (36%): Signature PhysicalVinylStage + Title/Controls
                    Column(
                        modifier = Modifier
                            .weight(0.36f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .graphicsLayer {
                                    scaleX = 0.88f
                                    scaleY = 0.88f
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            PhysicalVinylStage(
                                trackId = track?.id,
                                sleeveArtworkUri = track?.displaySleeveUri.orEmpty(),
                                labelArtworkUri = track?.displayLabelUri.orEmpty(),
                                playWhenReady = playbackState.isPlaying,
                                isScrubbing = isScrubbingSlider,
                                hasActiveTrack = track != null,
                                pauseBehavior = settings.pauseBehavior,
                                stageTheme = settings.playerStageTheme,
                                discMaterial = settings.discMaterial,
                                playbackProgress = ((clockTickFlow?.value?.positionMs ?: playbackState.positionMs).toFloat() / playbackState.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                manualVinylScrubbing = settings.manualVinylScrubbing,
                                onVinylScrubDeltaMs = { deltaMs ->
                                    val dur = playbackState.durationMs.coerceAtLeast(0L)
                                    val livePos = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                                    if (dur > 0L) onSeekTo((livePos + deltaMs).coerceIn(0L, dur))
                                },
                                reducedMotion = settings.reducedMotion,
                                externalScrubRotationDeg = externalScrubDeg,
                                spin = spin,
                                extractProgress = extractProgress,
                                discVisible = discVisible,
                                anchors = anchors,
                                onPauseRequested = onPauseRequested,
                                onPlayRequested = onPlayRequested,
                                onVerticalDragDelta = onSwipeDownDeltaPx,
                                onVerticalDragStopped = onSwipeDownEnded,
                                sleeveFlightProgress = sleeveFlightProgress,
                                sleeveVisible = sleeveVisible
                            )
                        }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (track != null && (!currentBadges.isEmpty || audioOutputStatus.spatialFormat.isSpatialOrSurround)) {
                                AudioQualityBadgeRow(badges = currentBadges, compact = false, spatialFormat = audioOutputStatus.spatialFormat, spatialActive = audioOutputStatus.spatialBypassActive, onClick = { showAudioInfoDialog = true })
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            Text(
                                text = track?.title ?: "No record loaded",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = track != null && track.album.isNotBlank()) {
                                        track?.album?.takeIf { it.isNotBlank() }?.let(onOpenAlbum)
                                    }
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            Text(
                                text = track?.artist.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = track != null && track.artist.isNotBlank()) {
                                        track?.artist?.takeIf { it.isNotBlank() }?.let(onOpenArtist)
                                    }
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            MinimalGlowProgressBar(
                                progress = utFrac,
                                activeColor = MaterialTheme.colorScheme.onBackground,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                onValueChange = { f -> sliderDragFraction = f; externalScrubDeg = f * 720f },
                                onValueChangeFinished = { if (sliderDragFraction >= 0f) onSeekTo((sliderDragFraction * utDurMs).toLong()); sliderDragFraction = -1f },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(formatDurationMs(utActivePosMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("-${formatDurationMs((utDurMs - utActivePosMs).coerceAtLeast(0L))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            val utSkipTint = utAccent.readableAccentOn(MaterialTheme.colorScheme.background)
                            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onPrevious, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = utSkipTint, modifier = Modifier.size(32.dp)) }
                                MorphingPlayPauseButton(
                                    isPlaying = playbackState.playWhenReady,
                                    accentColor = utAccent,
                                    onClick = onTogglePlayPause,
                                    buttonSize = 64.dp,
                                    iconSize = 28.dp,
                                    reducedMotion = settings.reducedMotion
                                )
                                IconButton(onClick = onNext, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = utSkipTint, modifier = Modifier.size(32.dp)) }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { track?.let(onToggleFavourite) }, enabled = track != null, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(if (track?.isFavourite == true) Icons.Default.Favorite else Icons.Default.FavoriteBorder, contentDescription = "Favourite", tint = if (track?.isFavourite == true) utAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = onToggleShuffle, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (playbackState.shuffleEnabled) utAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { showEqDialog = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = "Equalizer", tint = if (equalizerState.enabled) utAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = onCycleRepeat, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat, contentDescription = "Repeat", tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) utAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { showTimerDialog = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.Timer, contentDescription = "Sleep Timer", tint = if (playbackState.sleepTimerRemainingMs > 0L) utAccent else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    // COLUMN 2 (35%): Simultaneous Borderless Live Lyrics
                    Column(
                        modifier = Modifier
                            .weight(0.35f)
                            .fillMaxHeight()
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = "LIVE LYRICS",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        if (utTimeline.lines.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                Text(
                                    text = "No lyrics loaded. Tap to search.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = track != null) { onOpenLyrics() }
                                )
                            }
                        } else {
                            val utBaseText = MaterialTheme.colorScheme.onBackground
                            LazyColumn(
                                flingBehavior = rememberAppleFling(),
                                state = utLyricsListState,
                                contentPadding = PaddingValues(vertical = 12.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(utTimeline.lines, key = { idx, item -> "ut_lyr_${idx}_${item.startMs}" }) { idx, timedLine ->
                                    val isCur = idx == utActiveLyricIdx
                                    val targetA = if (utTimeline.syncType == LyricsSyncType.PLAIN) 0.88f else if (isCur) 1f else if (idx < utActiveLyricIdx) 0.30f else 0.48f
                                    val animA by animateFloatAsState(targetA, tween(if (settings.reducedMotion) 0 else 280), label = "utLyrA")
                                    CoordinatedLyricLineRow(
                                        timedLine = timedLine,
                                        timeline = utTimeline,
                                        playbackClock = utPlaybackClock,
                                        isActive = isCur,
                                        isWordSynced = utTimeline.syncType == LyricsSyncType.WORD_SYNCED && timedLine.words.isNotEmpty(),
                                        lineAlphaProvider = { animA },
                                        onSeekTo = { if (timedLine.startMs >= 0L) onSeekTo(timedLine.startMs) },
                                        textColor = if (isCur) utAccent else utBaseText,
                                        mutedWordColor = utBaseText.copy(alpha = 0.34f),
                                        fontSizeSp = if (isCur) 22f else 19f,
                                        lineHeightSp = if (isCur) 30f else 26f,
                                        animationStyle = settings.lyricsAnimationStyle,
                                        colorMode = settings.lyricsColorMode,
                                        colorPalette = settings.lyricsColorPalette,
                                        lyricsAlignment = settings.lyricsAlignment,
                                        blurInactive = settings.lyricsBlurInactive && settings.lyricsBackgroundStyle != LyricsBackgroundStyle.SIMPLE
                                    )
                                }
                            }
                        }
                    }

                    // COLUMN 3 (29%): Simultaneous Up Next Queue
                    Column(
                        modifier = Modifier
                            .weight(0.29f)
                            .fillMaxHeight()
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = "UP NEXT (${utUpcoming.size})",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        if (utUpcoming.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                Text(
                                    text = "End of queue",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            LazyColumn(
                                flingBehavior = rememberAppleFling(),
                                contentPadding = PaddingValues(vertical = 4.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.fillMaxSize()
                            ) {
                                itemsIndexed(utUpcoming, key = { idx, t -> "ut_q_${idx}_${t.id}" }) { idx, qTrack ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { onJumpToQueueIndex(upcomingStart + idx) }
                                            .padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(VinylSleeveShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (qTrack.displaySleeveUri.isNotBlank()) {
                                                AsyncImage(
                                                    model = rememberVinylArtRequest(qTrack.displaySleeveUri, VinylArtBucket.THUMB_160),
                                                    contentDescription = qTrack.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(Icons.Default.MusicNote, contentDescription = null, tint = utAccent, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(qTrack.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(qTrack.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (playerAdaptive.useDualPanePlayer) {
                // Audiophile Studio Dual-Pane Player for Phone Landscape, Unfolded Foldables, and Tablets
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(
                            horizontal = if (playerAdaptive.isShortLandscape) 16.dp else 28.dp,
                            vertical = if (playerAdaptive.isShortLandscape) 6.dp else 18.dp
                        ),
                    horizontalArrangement = Arrangement.spacedBy(if (playerAdaptive.isShortLandscape) 16.dp else 28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // LEFT PANE: Physical Vinyl Stage (+ Title/Badges & Transport on Tall Tablets/Foldables)
                    Column(
                        modifier = Modifier
                            .weight(if (playerAdaptive.isShortLandscape) 0.46f else 0.50f)
                            .fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .then(if (playerAdaptive.isShortLandscape) Modifier.fillMaxHeight() else Modifier.weight(1f, fill = false)),
                            contentAlignment = Alignment.Center
                        ) {
                            val stageScale = if (playerAdaptive.isShortLandscape) {
                                (minOf(playerAdaptive.widthDp * 0.44f, playerAdaptive.heightDp * 0.86f) / 310f).coerceIn(0.56f, 0.96f)
                            } else {
                                (minOf(playerAdaptive.widthDp * 0.48f, playerAdaptive.heightDp * 0.78f) / 340f).coerceIn(0.72f, 1.08f)
                            }
                            Box(
                                modifier = Modifier.graphicsLayer {
                                    scaleX = stageScale
                                    scaleY = stageScale
                                },
                                contentAlignment = Alignment.Center
                            ) {
                            PhysicalVinylStage(
                                trackId = track?.id,
                                sleeveArtworkUri = track?.displaySleeveUri.orEmpty(),
                                labelArtworkUri = track?.displayLabelUri.orEmpty(),
                                playWhenReady = playbackState.isPlaying,
                                isScrubbing = isScrubbingSlider,
                                hasActiveTrack = track != null,
                                pauseBehavior = settings.pauseBehavior,
                                stageTheme = settings.playerStageTheme,
                                discMaterial = settings.discMaterial,
                                playbackProgress = ((clockTickFlow?.value?.positionMs ?: playbackState.positionMs).toFloat() / playbackState.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                                manualVinylScrubbing = settings.manualVinylScrubbing,
                                onVinylScrubDeltaMs = { deltaMs ->
                                    val dur = playbackState.durationMs.coerceAtLeast(0L)
                                    val livePos = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                                    if (dur > 0L) onSeekTo((livePos + deltaMs).coerceIn(0L, dur))
                                },
                                reducedMotion = settings.reducedMotion,
                                externalScrubRotationDeg = externalScrubDeg,
                                spin = spin,
                                extractProgress = extractProgress,
                                discVisible = discVisible,
                                anchors = anchors,
                                onPauseRequested = onPauseRequested,
                                onPlayRequested = onPlayRequested,
                                onVerticalDragDelta = onSwipeDownDeltaPx,
                                onVerticalDragStopped = onSwipeDownEnded,
                                sleeveFlightProgress = sleeveFlightProgress,
                                sleeveVisible = sleeveVisible
                            )
                            }
                        }
                        if (!playerAdaptive.isShortLandscape && track != null) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth(0.92f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = track.album.isNotBlank()) { onOpenAlbum(track.album) }
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            Text(
                                text = track.artist,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth(0.92f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .clickable(enabled = track.artist.isNotBlank()) { onOpenArtist(track.artist) }
                                    .padding(vertical = 2.dp)
                                    .basicMarquee(iterations = Int.MAX_VALUE)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            if (!currentBadges.isEmpty) {
                                AudioQualityBadgeRow(
                                    badges = currentBadges,
                                    compact = false,
                                    onClick = { showAudioInfoDialog = true }
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            val durMs = playbackState.durationMs.coerceAtLeast(1L)
                            val activePosMs = if (isScrubbingSlider) (sliderDragFraction * durMs).toLong() else playbackState.positionMs
                            val frac = (activePosMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                            MinimalGlowProgressBar(
                                progress = frac,
                                activeColor = MaterialTheme.colorScheme.onBackground,
                                trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                onValueChange = { f ->
                                    sliderDragFraction = f
                                    externalScrubDeg = f * 720f
                                },
                                onValueChangeFinished = {
                                    if (sliderDragFraction >= 0f) {
                                        onSeekTo((sliderDragFraction * durMs).toLong())
                                    }
                                    sliderDragFraction = -1f
                                },
                                modifier = Modifier.fillMaxWidth(0.90f)
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(0.90f),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(formatDurationMs(activePosMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("-${formatDurationMs((durMs - activePosMs).coerceAtLeast(0L))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            val dualAccent = LocalVinylDynamicAccent.current
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(18.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val dualSkipTint = dualAccent.readableAccentOn(MaterialTheme.colorScheme.background)
                                IconButton(onClick = onPrevious, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = dualSkipTint, modifier = Modifier.size(30.dp))
                                }
                                MorphingPlayPauseButton(
                                    isPlaying = playbackState.playWhenReady,
                                    accentColor = dualAccent,
                                    onClick = onTogglePlayPause,
                                    buttonSize = 68.dp,
                                    iconSize = 28.dp,
                                    reducedMotion = settings.reducedMotion
                                )
                                IconButton(onClick = onNext, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = dualSkipTint, modifier = Modifier.size(30.dp))
                                }
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(0.90f),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(onClick = { onToggleFavourite(track) }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(
                                        if (track.isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                        contentDescription = "Favourite",
                                        tint = if (track.isFavourite) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = onToggleShuffle, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (playbackState.shuffleEnabled) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = { showEqDialog = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = "Equalizer", tint = if (equalizerState.enabled) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(onClick = onCycleRepeat, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(
                                        if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                        contentDescription = "Repeat",
                                        tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { showTimerDialog = true }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)) {
                                    Icon(Icons.Default.Timer, contentDescription = "Sleep Timer", tint = if (playbackState.sleepTimerRemainingMs > 0L) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }

                    // RIGHT PANE: Phone Landscape Borderless Flush Half-Screen Liner Curtain (Controls <-> Live Lyrics <-> Up Next)
                    if (playerAdaptive.isShortLandscape) {
                        var rightPane by remember { mutableStateOf(LandscapeRightPane.CONTROLS) }
                        val landLyricsListState = rememberLazyListState()
                        val landLyricsScope = rememberCoroutineScope()

                        // Exact same Portrait Lyrics Engine: native frame-driven clock + precompiled timeline + reading-zone scroll controller
                        val landPlaybackClock = rememberLyricsPlaybackClock(
                            trackId = track?.id ?: -1L,
                            enginePositionMs = playbackState.positionMs,
                            isPlaying = playbackState.isPlaying,
                            playbackSpeed = playbackState.playbackSpeed,
                            active = rightPane == LandscapeRightPane.LYRICS && parsedLyrics.lines.isNotEmpty()
                        )
                        val landLyricsTimeline = remember(parsedLyrics) { LyricsTimelineEngine.compile(parsedLyrics) }
                        val landActiveLyricIdx by remember(landLyricsTimeline) {
                            derivedStateOf {
                                LyricsTimelineEngine.evaluate(landLyricsTimeline, landPlaybackClock.positionMs).activeLineIndex
                            }
                        }
                        val isUserScrollingLyrics by landLyricsListState.interactionSource.collectIsDraggedAsState()
                        var manualLyricsHold by remember { mutableStateOf(false) }
                        var lastAutoLyricIdx by remember(landLyricsTimeline) { mutableStateOf(-1) }

                        LaunchedEffect(isUserScrollingLyrics) {
                            if (isUserScrollingLyrics) {
                                manualLyricsHold = true
                            } else if (manualLyricsHold) {
                                delay(4_500L)
                                manualLyricsHold = false
                            }
                        }

                        suspend fun scrollLandLyricsToReadingZone(targetIndex: Int, instantIfFar: Boolean = true) {
                            if (targetIndex !in landLyricsTimeline.lines.indices) return
                            val layoutInfo = landLyricsListState.layoutInfo
                            val viewportH = layoutInfo.viewportSize.height
                            val readingAnchorPx = (viewportH * 0.28f).toInt().coerceAtLeast(48)
                            val visibleItem = layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIndex }
                            if (visibleItem != null && !settings.reducedMotion) {
                                val deltaPx = (visibleItem.offset - readingAnchorPx).toFloat()
                                if (abs(deltaPx) > 4f) {
                                    landLyricsListState.animateScrollBy(
                                        value = deltaPx,
                                        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing)
                                    )
                                }
                            } else {
                                val jumpDist = if (lastAutoLyricIdx >= 0) abs(targetIndex - lastAutoLyricIdx) else Int.MAX_VALUE
                                if (settings.reducedMotion || (instantIfFar && jumpDist > 6)) {
                                    landLyricsListState.scrollToItem(index = targetIndex, scrollOffset = -readingAnchorPx)
                                } else {
                                    landLyricsListState.animateScrollToItem(index = targetIndex, scrollOffset = -readingAnchorPx)
                                }
                            }
                            lastAutoLyricIdx = targetIndex
                        }

                        LaunchedEffect(landActiveLyricIdx, manualLyricsHold, landLyricsTimeline, rightPane) {
                            if (rightPane == LandscapeRightPane.LYRICS && !manualLyricsHold && landActiveLyricIdx in landLyricsTimeline.lines.indices) {
                                scrollLandLyricsToReadingZone(landActiveLyricIdx, instantIfFar = true)
                            }
                        }
                        BackHandler(enabled = rightPane != LandscapeRightPane.CONTROLS) {
                            rightPane = LandscapeRightPane.CONTROLS
                        }

                        // Smooth PushPopOverlayLayer for Landscape Lyrics & Up Next (zero text bleed, zero scrim seam)
                        var lastOverlayPane by remember { mutableStateOf(LandscapeRightPane.LYRICS) }
                        if (rightPane != LandscapeRightPane.CONTROLS) {
                            lastOverlayPane = rightPane
                        }
                        val overlayProgress = remember { Animatable(if (rightPane != LandscapeRightPane.CONTROLS) 1f else 0f) }
                        LaunchedEffect(rightPane, settings.reducedMotion) {
                            val target = if (rightPane != LandscapeRightPane.CONTROLS) 1f else 0f
                            if (target > 0.5f && overlayProgress.value <= 0.01f) {
                                withFrameNanos { }
                            }
                            overlayProgress.animateTo(
                                targetValue = target,
                                animationSpec = if (settings.reducedMotion) Motion.reduced<Float>() else spring(dampingRatio = 1f, stiffness = 440f)
                            )
                        }
                        val showOverlayPane by remember {
                            derivedStateOf { rightPane != LandscapeRightPane.CONTROLS || overlayProgress.value > 0.005f }
                        }
                        val ultraShortLand = playerAdaptive.heightDp < 395

                        Box(
                            modifier = Modifier
                                .weight(0.54f)
                                .fillMaxHeight()
                                .padding(end = 4.dp)
                                .clipToBounds()
                        ) {
                            // Base layer: Playback Controls with smooth parallax push & clean fade-out so zero text bleeds behind Lyrics/Up Next
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        val p = overlayProgress.value.coerceIn(0f, 1f)
                                        translationX = -size.width * 0.24f * p
                                        alpha = (1f - p * 1.45f).coerceIn(0f, 1f)
                                    }
                            ) {

                                    // Flush, borderless Playback Controls with scroll safety net for ultra-short landscape heights
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .verticalScroll(rememberScrollState()),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Text(
                                            text = track?.title ?: "No record loaded",
                                            style = MaterialTheme.typography.titleLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = track?.artist ?: "",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (track != null && (!currentBadges.isEmpty || audioOutputStatus.spatialFormat.isSpatialOrSurround)) {
                                                AudioQualityBadgeRow(badges = currentBadges, compact = true, spatialFormat = audioOutputStatus.spatialFormat, spatialActive = audioOutputStatus.spatialBypassActive, onClick = { showAudioInfoDialog = true })
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { rightPane = LandscapeRightPane.UP_NEXT }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.QueueMusic,
                                                    contentDescription = "Up Next",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Text(
                                                    text = "Up Next",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(if (ultraShortLand) 34.dp else 44.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (currentLyricLine.isNotBlank() || parsedLyrics.lines.isNotEmpty()) {
                                                SingleLineLiveLyricTicker(
                                                    parsedLyrics = parsedLyrics,
                                                    currentLyricLine = currentLyricLine,
                                                    trackId = track?.id ?: -1L,
                                                    positionMs = playbackState.positionMs,
                                                    isPlaying = playbackState.isPlaying,
                                                    playbackSpeed = playbackState.playbackSpeed,
                                                    accentColor = LocalVinylDynamicAccent.current,
                                                    textColor = MaterialTheme.colorScheme.onBackground,
                                                    mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                                    fontSizeSp = 13f,
                                                    reducedMotion = settings.reducedMotion,
                                                    modifier = Modifier.clickable(
                                                        interactionSource = remember { MutableInteractionSource() },
                                                        indication = null,
                                                        enabled = track != null
                                                    ) { rightPane = LandscapeRightPane.LYRICS }
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        val durMs = playbackState.durationMs.coerceAtLeast(1L)
                                        val activePosMs = if (isScrubbingSlider) (sliderDragFraction * durMs).toLong() else playbackState.positionMs
                                        val frac = (activePosMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                                        MinimalGlowProgressBar(
                                            progress = frac,
                                            activeColor = MaterialTheme.colorScheme.onBackground,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant,
                                            onValueChange = { f -> sliderDragFraction = f; externalScrubDeg = f * 720f },
                                            onValueChangeFinished = { if (sliderDragFraction >= 0f) onSeekTo((sliderDragFraction * durMs).toLong()); sliderDragFraction = -1f },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(formatDurationMs(activePosMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            Text("-${formatDurationMs((durMs - activePosMs).coerceAtLeast(0L))}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        val landAccent = LocalVinylDynamicAccent.current
                                        val landSkipTint = landAccent.readableAccentOn(MaterialTheme.colorScheme.background)
                                        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(onClick = onPrevious, modifier = Modifier.size(40.dp).vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = landSkipTint, modifier = Modifier.size(26.dp)) }
                                            MorphingPlayPauseButton(
                                                isPlaying = playbackState.playWhenReady,
                                                accentColor = landAccent,
                                                onClick = onTogglePlayPause,
                                                buttonSize = if (ultraShortLand) 46.dp else 52.dp,
                                                iconSize = if (ultraShortLand) 21.dp else 24.dp,
                                                reducedMotion = settings.reducedMotion
                                            )
                                            IconButton(onClick = onNext, modifier = Modifier.size(40.dp).vinylBouncyTouch(pressedScale = 0.88f)) { Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = landSkipTint, modifier = Modifier.size(26.dp)) }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(onClick = { track?.let(onToggleFavourite) }, enabled = track != null, modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(
                                                    imageVector = if (track?.isFavourite == true) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                    contentDescription = "Favourite",
                                                    tint = if (track?.isFavourite == true) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                            IconButton(onClick = onToggleShuffle, modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(Icons.Default.Shuffle, contentDescription = "Shuffle", tint = if (playbackState.shuffleEnabled) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                            }
                                            IconButton(onClick = { showEqDialog = true }, modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(Icons.Default.GraphicEq, contentDescription = "Equalizer", tint = if (equalizerState.enabled) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                            }
                                            IconButton(onClick = onCycleRepeat, modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(
                                                    imageVector = if (playbackState.repeatMode == Player.REPEAT_MODE_ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                                    contentDescription = "Repeat",
                                                    tint = if (playbackState.repeatMode != Player.REPEAT_MODE_OFF) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                            IconButton(onClick = { showTimerDialog = true }, modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)) {
                                                Icon(Icons.Default.Timer, contentDescription = "Sleep Timer", tint = if (playbackState.sleepTimerRemainingMs > 0L) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(19.dp))
                                            }
                                            IconButton(
                                                onClick = { rightPane = LandscapeRightPane.LYRICS },
                                                enabled = track != null,
                                                modifier = Modifier.size(36.dp).vinylBouncyTouch(pressedScale = 0.88f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Lyrics,
                                                    contentDescription = "Lyrics",
                                                    tint = if (hasLyrics) LocalVinylDynamicAccent.current else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp)
                                                )
                                            }
                                        }
                                    }
                            }

                            // Foreground PushPopOverlayLayer: opaque backdrop prevents text overlap & dark rectangle seams
                            if (showOverlayPane) {
                                PushPopOverlayLayer(
                                    progressProvider = { overlayProgress.value },
                                    modifier = Modifier.fillMaxSize()
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxSize()
                                    ) {
                                        if (lastOverlayPane == LandscapeRightPane.LYRICS) {

                                    // Borderless, flush Live Synced Lyrics using the exact Portrait Lyrics Engine
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Lyrics",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.Bold
                                                )
                                                Text(
                                                    text = "-0.25s",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable { onAdjustSyncOffset(parsedLyrics.syncOffsetMs - 250L) }
                                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                                )
                                                Text(
                                                    text = "+0.25s",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier
                                                        .clip(CircleShape)
                                                        .clickable { onAdjustSyncOffset(parsedLyrics.syncOffsetMs + 250L) }
                                                        .padding(horizontal = 6.dp, vertical = 3.dp)
                                                )
                                            }
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { rightPane = LandscapeRightPane.CONTROLS }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Back to controls", modifier = Modifier.size(15.dp))
                                                Text("Controls", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                            if (landLyricsTimeline.lines.isEmpty()) {
                                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                                    Text(
                                                        text = "No lyrics loaded for this track. Tap to search.",
                                                        style = MaterialTheme.typography.bodyMedium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = track != null) { onOpenLyrics() }
                                                    )
                                                }
                                            } else {
                                                val dynamicAccent = LocalVinylDynamicAccent.current
                                                val baseTextColor = MaterialTheme.colorScheme.onBackground
                                                LazyColumn(
                                                    flingBehavior = rememberAppleFling(),
                                                    state = landLyricsListState,
                                                    contentPadding = PaddingValues(top = 8.dp, bottom = 36.dp),
                                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                                    modifier = Modifier.fillMaxSize()
                                                ) {
                                                    itemsIndexed(
                                                        items = landLyricsTimeline.lines,
                                                        key = { lIdx, lItem -> "land_lyr_${lIdx}_${lItem.startMs}" },
                                                        contentType = { _, _ -> "lyric_line" }
                                                    ) { lIdx, timedLine ->
                                                        val isCurrent = lIdx == landActiveLyricIdx
                                                        val isPast = landActiveLyricIdx >= 0 && lIdx < landActiveLyricIdx
                                                        val targetAlpha = when {
                                                            landLyricsTimeline.syncType == LyricsSyncType.PLAIN -> 0.88f
                                                            isCurrent -> 1.0f
                                                            isPast -> 0.30f
                                                            else -> 0.46f
                                                        }
                                                        val animAlpha by animateFloatAsState(
                                                            targetValue = targetAlpha,
                                                            animationSpec = tween(durationMillis = if (settings.reducedMotion) 0 else 280, easing = FastOutSlowInEasing),
                                                            label = "landLyricAlpha"
                                                        )
                                                        CoordinatedLyricLineRow(
                                                            timedLine = timedLine,
                                                            timeline = landLyricsTimeline,
                                                            playbackClock = landPlaybackClock,
                                                            isActive = isCurrent,
                                                            isWordSynced = landLyricsTimeline.syncType == LyricsSyncType.WORD_SYNCED && timedLine.words.isNotEmpty(),
                                                            lineAlphaProvider = { animAlpha },
                                                            onSeekTo = { if (timedLine.startMs >= 0L) onSeekTo(timedLine.startMs) },
                                                            textColor = if (isCurrent) dynamicAccent else baseTextColor,
                                                            mutedWordColor = baseTextColor.copy(alpha = 0.34f),
                                                            fontSizeSp = if (isCurrent) 20f else 18f,
                                                            lineHeightSp = if (isCurrent) 27f else 25f,
                                                            animationStyle = settings.lyricsAnimationStyle,
                                                            colorMode = settings.lyricsColorMode,
                                                            colorPalette = settings.lyricsColorPalette,
                                                            lyricsAlignment = settings.lyricsAlignment,
                                                            blurInactive = settings.lyricsBlurInactive && settings.lyricsBackgroundStyle != LyricsBackgroundStyle.SIMPLE
                                                        )
                                                    }
                                                }

                                                androidx.compose.animation.AnimatedVisibility(
                                                    visible = manualLyricsHold && landActiveLyricIdx in landLyricsTimeline.lines.indices,
                                                    enter = fadeIn(tween(180)),
                                                    exit = fadeOut(tween(180)),
                                                    modifier = Modifier
                                                        .align(Alignment.BottomCenter)
                                                        .padding(bottom = 4.dp)
                                                ) {
                                                    Surface(
                                                        onClick = {
                                                            manualLyricsHold = false
                                                            landLyricsScope.launch { scrollLandLyricsToReadingZone(landActiveLyricIdx, instantIfFar = false) }
                                                        },
                                                        shape = RoundedCornerShape(50),
                                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f),
                                                        contentColor = MaterialTheme.colorScheme.onSurface
                                                    ) {
                                                        Text(
                                                            text = "Return to current line",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            fontWeight = FontWeight.Medium,
                                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                        } else {

                                    // Borderless, flush Up Next queue directly on backdrop (zero box/card!)
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(vertical = 4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "Up Next",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .clickable { rightPane = LandscapeRightPane.CONTROLS }
                                                    .padding(horizontal = 8.dp, vertical = 4.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Back to controls", modifier = Modifier.size(15.dp))
                                                Text("Controls", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        val landUpcoming = if (upcomingStart < playbackState.queue.size) {
                                            playbackState.queue.subList(upcomingStart, playbackState.queue.size)
                                        } else {
                                            emptyList()
                                        }
                                        if (landUpcoming.isEmpty()) {
                                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                                                Text(
                                                    text = "No upcoming records in queue",
                                                    style = MaterialTheme.typography.bodyMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        } else {
                                            LazyColumn(
                                                flingBehavior = rememberAppleFling(),
                                                contentPadding = PaddingValues(bottom = 20.dp),
                                                verticalArrangement = Arrangement.spacedBy(2.dp),
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                itemsIndexed(landUpcoming.take(30), key = { rIdx, qItem -> "land_q_${rIdx}_${qItem.id}" }) { relIdx, qItem ->
                                                    val absIdx = upcomingStart + relIdx
                                                    Row(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(RoundedCornerShape(10.dp))
                                                            .clickable {
                                                                onJumpToQueueIndex(absIdx)
                                                                rightPane = LandscapeRightPane.CONTROLS
                                                            }
                                                            .padding(vertical = 6.dp, horizontal = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .size(36.dp)
                                                                .clip(VinylSleeveShape)
                                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            if (qItem.displaySleeveUri.isNotBlank()) {
                                                                AsyncImage(
                                                                    model = rememberVinylArtRequest(qItem.displaySleeveUri, VinylArtBucket.THUMB_160),
                                                                    contentDescription = qItem.title,
                                                                    contentScale = ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize()
                                                                )
                                                            } else {
                                                                Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp))
                                                            }
                                                        }
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            Text(qItem.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                            Text(qItem.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Foldable & Tablet Right Studio Console: Live Lyrics Teaser + Interactive Up Next Queue
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f),
                            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.22f)),
                            modifier = Modifier
                                .weight(0.50f)
                                .fillMaxHeight()
                                .padding(vertical = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(18.dp)
                            ) {
                                // Live Lyrics Teaser Header Card
                                Surface(
                                    onClick = { if (track != null) onOpenLyrics() },
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 14.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text("Live Lyrics", style = MaterialTheme.typography.labelLarge, color = LocalVinylDynamicAccent.current, fontWeight = FontWeight.SemiBold)
                                            Text("Expand ↗", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Spacer(modifier = Modifier.height(6.dp))
                                        SingleLineLiveLyricTicker(
                                            parsedLyrics = parsedLyrics,
                                            currentLyricLine = currentLyricLine,
                                            trackId = track?.id ?: -1L,
                                            positionMs = playbackState.positionMs,
                                            isPlaying = playbackState.isPlaying,
                                            playbackSpeed = playbackState.playbackSpeed,
                                            accentColor = LocalVinylDynamicAccent.current,
                                            textColor = MaterialTheme.colorScheme.onBackground,
                                            mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.58f),
                                            fontSizeSp = 16f,
                                            placeholderText = if (hasLyrics) "Tap to open Studio Lyrics" else "No synced lyrics for this track",
                                            reducedMotion = settings.reducedMotion
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.height(16.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Bottom
                                ) {
                                    Text("Up Next", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text("Next ${liveUpcoming.size} ${if (liveUpcoming.size == 1) "song" else "songs"}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                LazyColumn(
                                    flingBehavior = rememberAppleFling(),
                                    modifier = Modifier.weight(1f).fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    itemsIndexed(liveUpcoming, key = { _, pair -> "wide_up_${pair.first}" }) { relIdx, (_, qTrack) ->
                                        val absIdx = upcomingStart + relIdx
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { onJumpToQueueIndex(absIdx) }
                                                .padding(vertical = 6.dp, horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(VinylSleeveShape)
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (qTrack.displaySleeveUri.isNotBlank()) {
                                                    AsyncImage(
                                                        model = rememberVinylArtRequest(qTrack.displaySleeveUri, VinylArtBucket.THUMB_160),
                                                        contentDescription = qTrack.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(qTrack.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(qTrack.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            }
                                            Text(formatDurationMs(qTrack.durationMs), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            } // end LiveClockScope (adaptive layouts)
            } else {
            val isSheetDragging = remember { booleanArrayOf(false) }
            val dismissNestedScroll = remember(onSwipeDownDeltaPx, onSwipeDownEnded) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        // Sheet already pulled down and finger moves back up: unwind sheet before scrolling list
                        if (source == NestedScrollSource.UserInput && isSheetDragging[0] && available.y < 0f) {
                            onSwipeDownDeltaPx(available.y)
                            return Offset(0f, available.y)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                        // List reached top and finger continues pulling down: seamless 1:1 handoff with 0px dead zone
                        if (source == NestedScrollSource.UserInput && available.y > 0f) {
                            isSheetDragging[0] = true
                            onSwipeDownDeltaPx(available.y)
                            return Offset(0f, available.y)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (isSheetDragging[0]) {
                            isSheetDragging[0] = false
                            onSwipeDownEnded(available.y)
                            return available
                        }
                        return Velocity.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (isSheetDragging[0]) {
                            isSheetDragging[0] = false
                            onSwipeDownEnded(available.y)
                        }
                        return Velocity.Zero
                    }
                }
            }
            LazyColumn(
                state = playerScrollState,
                flingBehavior = rememberAppleFling(),
                contentPadding = WindowInsets.systemBars.asPaddingValues(),
                modifier = Modifier
                    .fillMaxSize()
                    .nestedScroll(dismissNestedScroll)
            ) {
                item(key = "player_main_viewport", contentType = "player_viewport") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillParentMaxHeight()
                        .padding(horizontal = 24.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                Spacer(modifier = Modifier.height(14.dp))

                // Symmetrically centered Physical Vinyl Sleeve & Disc
                PhysicalVinylStage(
                    trackId = track?.id,
                    sleeveArtworkUri = track?.displaySleeveUri.orEmpty(),
                    labelArtworkUri = track?.displayLabelUri.orEmpty(),
                    playWhenReady = playbackState.isPlaying,
                    isScrubbing = isScrubbingSlider,
                    hasActiveTrack = track != null,
                    pauseBehavior = settings.pauseBehavior,
                    stageTheme = settings.playerStageTheme,
                    discMaterial = settings.discMaterial,
                    playbackProgress = ((clockTickFlow?.value?.positionMs ?: playbackState.positionMs).toFloat() / playbackState.durationMs.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f),
                    manualVinylScrubbing = settings.manualVinylScrubbing,
                    onVinylScrubDeltaMs = { deltaMs ->
                        val dur = playbackState.durationMs.coerceAtLeast(0L)
                        val livePos = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                        if (dur > 0L) onSeekTo((livePos + deltaMs).coerceIn(0L, dur))
                    },
                    reducedMotion = settings.reducedMotion,
                    externalScrubRotationDeg = externalScrubDeg,
                    spin = spin,
                    extractProgress = extractProgress,
                    discVisible = discVisible,
                    anchors = anchors,
                    onPauseRequested = onPauseRequested,
                    onPlayRequested = onPlayRequested,
                    onVerticalDragDelta = onSwipeDownDeltaPx,
                    onVerticalDragStopped = onSwipeDownEnded,
                    sleeveFlightProgress = sleeveFlightProgress,
                    sleeveVisible = sleeveVisible
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Single-line marquee Title & Artist (never shifts Player UI downward!)
                val fontRoles = LocalVinylFontRoles.current
                Text(
                    text = track?.title ?: "No record selected",
                    style = MaterialTheme.typography.headlineLarge.copy(fontFamily = fontRoles.songTitle),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(enabled = track != null && track.album.isNotBlank()) {
                            track?.album?.takeIf { it.isNotBlank() }?.let(onOpenAlbum)
                        }
                        .basicMarquee(iterations = Int.MAX_VALUE)
                )

                Spacer(modifier = Modifier.height(10.dp))

                val artistLine = buildString {
                    append(track?.artist ?: "Pick a song to spin")
                    if (!track?.featuredArtists.isNullOrBlank()) {
                        append(" · feat. ")
                        append(track?.featuredArtists)
                    }
                }
                Text(
                    text = artistLine,
                    style = MaterialTheme.typography.bodyLarge.copy(fontFamily = fontRoles.subtitle),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth(0.90f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(enabled = track != null && track.artist.isNotBlank()) {
                            track?.artist?.takeIf { it.isNotBlank() }?.let(onOpenArtist)
                        }
                        .padding(vertical = 2.dp)
                        .basicMarquee(iterations = Int.MAX_VALUE)
                )

                // Equal spacing between Song Title, Artist, and custom VinChord Audio Quality Badge.
                // Tapping the badge displays full Audio Information.
                if (track != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    if (!currentBadges.isEmpty || audioOutputStatus.spatialFormat.isSpatialOrSurround) {
                        AudioQualityBadgeRow(
                            badges = currentBadges,
                            compact = false,
                            spatialFormat = audioOutputStatus.spatialFormat,
                            spatialActive = audioOutputStatus.spatialBypassActive,
                            onClick = { showAudioInfoDialog = true }
                        )
                    } else {
                        Surface(
                            onClick = { showAudioInfoDialog = true },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Audio Info",
                                fontFamily = fontRoles.uiText,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(0.55f))

                // Compact live 1-line synced lyrics slot
                val lyricDisplayText = when {
                    track == null -> ""
                    currentLyricLine.isNotBlank() -> currentLyricLine
                    hasLyrics -> "Tap for lyrics"
                    else -> "No lyrics"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(92.dp)
                        .onGloballyPositioned { coords ->
                            if (coords.isAttached) onLyricsBoxPositioned(coords.boundsInRoot())
                        }
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = track != null) { onOpenLyrics() },
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        LiveClockScope(clockTickFlow = clockTickFlow, baseState = playbackState) { clockState ->
                            SingleLineLiveLyricTicker(
                                parsedLyrics = parsedLyrics,
                                currentLyricLine = currentLyricLine,
                                trackId = track?.id ?: -1L,
                                positionMs = clockState.positionMs,
                                isPlaying = clockState.isPlaying,
                                playbackSpeed = clockState.playbackSpeed,
                                accentColor = LocalVinylDynamicAccent.current,
                                textColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.92f),
                                mutedColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f),
                                fontSizeSp = 16f,
                                placeholderText = if (track == null) "" else if (hasLyrics) "Tap for lyrics" else "No lyrics",
                                reducedMotion = settings.reducedMotion,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        if (playbackState.sleepTimerRemainingMs > 0L || playbackState.abRepeat.isActive) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (playbackState.sleepTimerRemainingMs > 0L) {
                                    Text(
                                        text = "Sleep ${formatDurationMs(playbackState.sleepTimerRemainingMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = LocalVinylDynamicAccent.current
                                    )
                                }
                                if (playbackState.abRepeat.isActive) {
                                    val abAccent = LocalVinylDynamicAccent.current
                                    Surface(
                                        onClick = onCycleAbRepeat,
                                        shape = RoundedCornerShape(999.dp),
                                        color = abAccent.copy(alpha = 0.16f)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Text(
                                                text = playbackState.abRepeat.formatCompactLabel(),
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = abAccent
                                            )
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Clear A-B Repeat",
                                                tint = abAccent,
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .clickable(onClick = onClearAbRepeat)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(0.45f))

                // Phase C: 3-pill frosted action row (Heart pill + Live Playing Device pill + 3-dot EQ/Timer/Studio menu card)
                PlayerFrostedActionRow(
                    isFavourite = track?.isFavourite == true,
                    hasTrack = track != null,
                    eqEnabled = equalizerState.enabled,
                    sleepTimerActive = playbackState.sleepTimerRemainingMs > 0L,
                    abRepeatLabel = when {
                        playbackState.abRepeat.isLooping -> "Clear ${playbackState.abRepeat.formatCompactLabel()}"
                        playbackState.abRepeat.isActive -> "Set Point B (${playbackState.abRepeat.formatCompactLabel()})"
                        else -> "A-B Repeat: Set Point A"
                    },
                    abRepeatActive = playbackState.abRepeat.isActive,
                    trackRating = track?.rating ?: 0,
                    trackTitle = track?.title.orEmpty(),
                    trackArtist = track?.artist.orEmpty(),
                    qualityBadge = track?.let { t ->
                        val sr = if (t.sampleRateHz >= 1000) "${t.sampleRateHz / 1000} kHz" else ""
                        listOf(t.container.ifBlank { t.codec }.uppercase(), sr).filter { it.isNotBlank() }.joinToString(" · ")
                    }.orEmpty(),
                    onToggleFavourite = { if (track != null) onToggleFavourite(track) },
                    onOpenEq = { showEqDialog = true },
                    onOpenSleepTimer = { showTimerDialog = true },
                    onCycleAbRepeat = onCycleAbRepeat,
                    onOpenRating = { if (track != null) showRatingDialog = true },
                    onOpenTrackStudio = { if (track != null) showMetadataDialog = true },
                    castState = castState,
                    onStartCastDiscovery = onStartCastDiscovery,
                    onStopCastDiscovery = onStopCastDiscovery,
                    onSelectCastDevice = onSelectCastDevice,
                    onDisconnectCast = onDisconnectCast,
                    onSetCastVolume = onSetCastVolume,
                    liquidGlass = settings.playerStageTheme == com.vinchord.player.data.local.PlayerStageTheme.LIQUID_GLASS,
                    modifier = Modifier.padding(bottom = 12.dp)
                )

                LiveClockScope(clockTickFlow = clockTickFlow, baseState = playbackState) { clockState ->
                    val safeDuration = clockState.durationMs.coerceAtLeast(1L)
                    val liveFraction = (clockState.positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
                    val displayFraction = if (isScrubbingSlider) sliderDragFraction else liveFraction
                    val displayPosMs = (displayFraction * safeDuration).toLong()

                    MinimalGlowProgressBar(
                        progress = displayFraction,
                        activeColor = MaterialTheme.colorScheme.onBackground,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant,
                        glowColor = MaterialTheme.colorScheme.onBackground,
                        onValueChange = { next ->
                            if (track != null) {
                                val prev = if (sliderDragFraction >= 0f) sliderDragFraction else liveFraction
                                val deltaFrac = next - prev
                                sliderDragFraction = next
                                externalScrubDeg += deltaFrac * 720f
                            }
                        },
                        onValueChangeFinished = {
                            if (track != null && sliderDragFraction >= 0f) {
                                onSeekTo((sliderDragFraction * safeDuration).toLong())
                                sliderDragFraction = -1f
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(displayPosMs),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val remaining = (safeDuration - displayPosMs).coerceAtLeast(0L)
                        Text(
                            text = "-${formatDurationMs(remaining)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))


                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val audioMgr = remember(context) {
                        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                    }
                    fun triggerHoldStep(isForward: Boolean) {
                        val livePosMs = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                        val liveDurMs = (clockTickFlow?.value?.durationMs?.takeIf { it > 0L } ?: playbackState.durationMs).coerceAtLeast(1L)
                        when (settings.holdSkipAction) {
                            HoldSkipAction.SEEK_5S -> {
                                val delta = if (isForward) 5_000L else -5_000L
                                onSeekTo((livePosMs + delta).coerceIn(0L, liveDurMs))
                            }
                            HoldSkipAction.SEEK_10S -> {
                                val delta = if (isForward) 10_000L else -10_000L
                                onSeekTo((livePosMs + delta).coerceIn(0L, liveDurMs))
                            }
                            HoldSkipAction.FAST_FORWARD_1_5X -> {
                                if (isForward) onSetSpeed(1.5f)
                                else onSeekTo((livePosMs - 5_000L).coerceIn(0L, liveDurMs))
                            }
                            HoldSkipAction.FAST_FORWARD_2X -> {
                                if (isForward) onSetSpeed(2.0f)
                                else onSeekTo((livePosMs - 5_000L).coerceIn(0L, liveDurMs))
                            }
                            HoldSkipAction.PLAYBACK_SPEED -> {
                                val nextSpeed = (playbackState.playbackSpeed + if (isForward) 0.25f else -0.25f).coerceIn(0.5f, 2.0f)
                                onSetSpeed(nextSpeed)
                            }
                            HoldSkipAction.VOLUME -> {
                                val dir = if (isForward) AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER
                                audioMgr?.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI)
                            }
                        }
                    }

                    val isLiquidGlassStage = settings.playerStageTheme == com.vinchord.player.data.local.PlayerStageTheme.LIQUID_GLASS
                    HoldFillSkipButton(
                        icon = Icons.Default.SkipPrevious,
                        contentDescription = "Previous track",
                        fillLeftToRight = false,
                        liquidGlass = isLiquidGlassStage,
                        onTap = onPrevious,
                        onHoldStart = { triggerHoldStep(isForward = false) },
                        onHoldRepeat = {
                            if (settings.holdSkipAction != HoldSkipAction.FAST_FORWARD_1_5X &&
                                settings.holdSkipAction != HoldSkipAction.FAST_FORWARD_2X
                            ) {
                                triggerHoldStep(isForward = false)
                            } else {
                                val livePosMs = clockTickFlow?.value?.positionMs ?: playbackState.positionMs
                                val liveDurMs = (clockTickFlow?.value?.durationMs?.takeIf { it > 0L } ?: playbackState.durationMs).coerceAtLeast(1L)
                                onSeekTo((livePosMs - 5_000L).coerceIn(0L, liveDurMs))
                            }
                        },
                        onHoldEnd = {}
                    )

                    MorphingPlayPauseButton(
                        isPlaying = playbackState.playWhenReady,
                        accentColor = trackAccentColor,
                        onClick = onTogglePlayPause,
                        buttonSize = 76.dp,
                        iconSize = 30.dp,
                        reducedMotion = settings.reducedMotion
                    )

                    HoldFillSkipButton(
                        icon = Icons.Default.SkipNext,
                        contentDescription = "Next track",
                        fillLeftToRight = true,
                        liquidGlass = isLiquidGlassStage,
                        onTap = onNext,
                        onHoldStart = { triggerHoldStep(isForward = true) },
                        onHoldRepeat = {
                            if (settings.holdSkipAction != HoldSkipAction.FAST_FORWARD_1_5X &&
                                settings.holdSkipAction != HoldSkipAction.FAST_FORWARD_2X
                            ) {
                                triggerHoldStep(isForward = true)
                            }
                        },
                        onHoldEnd = {
                            if (settings.holdSkipAction == HoldSkipAction.FAST_FORWARD_1_5X ||
                                settings.holdSkipAction == HoldSkipAction.FAST_FORWARD_2X
                            ) {
                                onSetSpeed(1.0f)
                            }
                        }
                    )
                }
                }
                }

                // Inline Up Next section revealed smoothly by scrolling up the whole Player screen
                // Dynamically capped to the next 12 upcoming songs and live-updated as tracks advance.
                if (upcomingWindow.isNotEmpty()) {
                    item(key = "player_up_next_header", contentType = "up_next_header") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp)
                                .padding(top = 12.dp, bottom = 10.dp)
                        ) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Bottom
                            ) {
                                Text(
                                    text = "Up Next",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                UpNextDjControlBar(
                                    shuffleEnabled = playbackState.shuffleEnabled,
                                    repeatMode = playbackState.repeatMode,
                                    canDjOrder = liveUpcoming.size >= 2,
                                    onToggleShuffle = onToggleShuffle,
                                    onCycleRepeat = onCycleRepeat,
                                    onSmartDjReorder = onSmartDjReorderQueue
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = liveUpcoming,
                        key = { _, entry -> entry.first },
                        contentType = { _, _ -> "up_next_row" }
                    ) { relIdx, (itemKey, qTrack) ->
                        val absIdx = upcomingStart + relIdx
                        val isDragged = queueReorderState.isDragging(itemKey)
                        Row(
                            modifier = Modifier
                                .then(
                                    if (!isDragged) {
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
                                .padding(horizontal = 20.dp, vertical = 2.dp)
                                .vinylReorderableRow(queueReorderState, itemKey)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onJumpToQueueIndex(absIdx)
                                    playerScrollScope.launch {
                                        playerScrollState.animateScrollToItem(0)
                                    }
                                }
                                .padding(vertical = 8.dp, horizontal = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(VinylSleeveShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                if (qTrack.displaySleeveUri.isNotBlank()) {
                                    AsyncImage(
                                        model = rememberVinylArtRequest(qTrack.displaySleeveUri, VinylArtBucket.THUMB_160),
                                        contentDescription = qTrack.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Default.MusicNote, contentDescription = null, tint = LocalVinylDynamicAccent.current, modifier = Modifier.size(18.dp))
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = qTrack.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = qTrack.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            VinylDragHandle(
                                state = queueReorderState,
                                itemKey = itemKey,
                                currentIndex = relIdx,
                                rowHeightPx = queueRowHeightPx
                            )
                        }
                    }

                    item(key = "player_up_next_footer", contentType = "footer") {
                        Spacer(modifier = Modifier.height(32.dp))
                    }
                }
            }
            }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(top = 10.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            DualVinylMixIndicator(
                visible = playbackState.isBlending,
                label = playbackState.blendLabel,
                accentColor = com.vinchord.player.ui.theme.LocalVinylDynamicAccent.current,
                reducedMotion = settings.reducedMotion
            )
        }

        // Long-press floating vertical detail card (closes on back gesture or tapping outside)
        AnimatedVisibility(
            visible = showInfoCard && track != null,
            enter = fadeIn(Motion.smooth()) + scaleIn(Motion.sheet(), initialScale = 0.90f),
            exit = fadeOut(Motion.smooth()) + scaleOut(Motion.snappy(), targetScale = 0.92f),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { showInfoCard = false },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 20.dp,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth(0.90f)
                        .heightIn(max = 480.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {}
                ) {
                    val activeTrack = track ?: return@Surface
                    Column(
                        modifier = Modifier
                            .padding(20.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (pillMode == InfoPillMode.UP_NEXT) {
                            Text("Up Next", style = MaterialTheme.typography.titleLarge)
                            Text(
                                text = "Tap any upcoming record to jump straight to it.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
                            val upcomingStart = (playbackState.currentIndex + 1).coerceAtLeast(0)
                            val upcoming = if (upcomingStart < playbackState.queue.size) {
                                playbackState.queue.subList(upcomingStart, playbackState.queue.size)
                            } else {
                                emptyList()
                            }
                            if (upcoming.isEmpty()) {
                                Text(
                                    text = "No more songs queued after this track.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 12.dp)
                                )
                            } else {
                                upcoming.take(25).forEachIndexed { relIdx, item ->
                                    val absIdx = upcomingStart + relIdx
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable {
                                                onJumpToQueueIndex(absIdx)
                                                showInfoCard = false
                                            }
                                            .padding(vertical = 6.dp, horizontal = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(VinylSleeveShape)
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (item.displaySleeveUri.isNotBlank()) {
                                                AsyncImage(
                                                    model = rememberVinylArtRequest(item.displaySleeveUri, VinylArtBucket.THUMB_160),
                                                    contentDescription = item.title,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(Icons.Default.MusicNote, null, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                                            Text(
                                                text = item.title,
                                                style = MaterialTheme.typography.titleMedium,
                                                softWrap = true
                                            )
                                            Text(
                                                text = item.artist,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                softWrap = true
                                            )
                                        }
                                        Text(
                                            text = formatDurationMs(item.durationMs),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(8.dp)
                                            .clip(CircleShape)
                                            .background(AudioSignalColors.BitPerfectGreen)
                                    )
                                    Text("Audio Info", style = MaterialTheme.typography.titleLarge)
                                }
                                IconButton(
                                    onClick = {
                                        showInfoCard = false
                                        onOpenAudioSettings()
                                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.88f)
                                ) {
                                    Icon(Icons.Default.Settings, contentDescription = "Audio Settings")
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))

                            val srcRateStr = if (activeTrack.sampleRateHz > 0) {
                                if (activeTrack.sampleRateHz % 1000 == 0) "${activeTrack.sampleRateHz / 1000} kHz"
                                else String.format("%.1f kHz", activeTrack.sampleRateHz / 1000.0)
                            } else "Unknown rate"
                            val trackFormat = activeTrack.container.ifBlank { activeTrack.codec }.uppercase().ifBlank { "PCM" }
                            val chLabel = if (activeTrack.channelCount == 1) "1 Channel" else "${activeTrack.channelCount.coerceAtLeast(2)} Channels"
                            val trackLines = buildList {
                                add(
                                    listOfNotNull(
                                        trackFormat,
                                        chLabel,
                                        if (activeTrack.bitrateKbps > 0) "${activeTrack.bitrateKbps} kbps" else null
                                    ).joinToString(" · ")
                                )
                                add(
                                    listOfNotNull(
                                        srcRateStr,
                                        if (activeTrack.bitDepth > 0) "${activeTrack.bitDepth}-bit" else null,
                                        if (settings.gaplessPlayback) "Gapless" else null
                                    ).joinToString(" · ")
                                )
                            }
                            val isHiResActive = activeTrack.sampleRateHz > 48_000 || activeTrack.bitDepth >= 24
                            SignalChainStage(
                                icon = Icons.Default.MusicNote,
                                title = if (isHiResActive) "Track · Hi-Res" else "Track",
                                lines = trackLines,
                                showArrow = true,
                                titleColor = if (isHiResActive) AudioSignalColors.HiResGold else null,
                                iconTint = if (isHiResActive) AudioSignalColors.HiResGold else null
                            )
                            SignalChainStage(
                                icon = Icons.Default.Memory,
                                title = "Decoder",
                                lines = listOf("VinChord Media3 / MediaCodec Decoder"),
                                showArrow = true
                            )
                            val isBitPerfect = audioOutputStatus.bitPerfectStatus == BitPerfectStatus.REQUESTED_AND_ACCEPTED
                            val playbackLines = buildList {
                                if (isBitPerfect) {
                                    add("No Resampling")
                                    add("No DSP")
                                } else {
                                    add("Default")
                                    add("Resampling: ${audioOutputStatus.resamplingPolicy.label}")
                                    add("DSP: ${audioOutputStatus.activeDspSummary}")
                                }
                            }
                            SignalChainStage(
                                icon = Icons.Default.Equalizer,
                                title = if (isBitPerfect) "Bit-Perfect" else "Playback",
                                lines = playbackLines,
                                showArrow = true,
                                titleColor = if (isBitPerfect) AudioSignalColors.BitPerfectGreen else null,
                                firstLineColor = if (isBitPerfect) AudioSignalColors.BitPerfectGreen else null,
                                iconTint = if (isBitPerfect) AudioSignalColors.BitPerfectGreen else null
                            )
                            SignalChainStage(
                                icon = Icons.Default.VolumeUp,
                                title = "Volume Control",
                                lines = listOf(audioOutputStatus.volumeControlSummary),
                                showArrow = true
                            )
                            val outLines = buildList {
                                add(audioOutputStatus.activeDriverLabel)
                                add(audioOutputStatus.reportedOutputPathLabel)
                                add("Buffer: ${audioOutputStatus.activeDriverBufferMs} ms")
                            }
                            val driverColor = AudioSignalColors.colorForDriverLabel(
                                audioOutputStatus.activeDriverLabel,
                                LocalVinylDynamicAccent.current
                            )
                            SignalChainStage(
                                icon = Icons.Default.GraphicEq,
                                title = "Output",
                                lines = outLines,
                                showArrow = true,
                                firstLineColor = driverColor,
                                iconTint = driverColor
                            )
                            SignalChainStage(
                                icon = if (audioOutputStatus.route.isUsb) Icons.Default.Usb else Icons.Default.Speaker,
                                title = "Output Device",
                                lines = listOf(audioOutputStatus.route.cleanDeviceName()),
                                showArrow = false
                            )
                            if (CloudTrackHelper.isCloudTrack(activeTrack)) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                LiveClockScope(clockTickFlow = clockTickFlow, baseState = playbackState) { clockState ->
                                    CloudStreamHealthSection(
                                        track = activeTrack,
                                        isNetworkOnline = clockState.isNetworkOnline,
                                        bufferedPositionMs = clockState.bufferedPositionMs,
                                        currentPositionMs = clockState.positionMs,
                                        isCloudDownloaded = activeTrack.contentUri.startsWith("file://", ignoreCase = true),
                                        cloudCellularQuality = settings.cloudCellularQuality
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.30f))
                                                        Text(
                                text = audioOutputStatus.hardwareVerificationNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
        }
    }

    if (showEqDialog) {
        EqStudioDialog(
            track = track,
            isPlaying = playbackState.playWhenReady,
            onTogglePlayPause = onTogglePlayPause,
            audioOutputStatus = audioOutputStatus,
            onDismiss = { showEqDialog = false }
        )
    }

    if (showAudioInfoDialog && track != null) {
        LiveClockScope(clockTickFlow = clockTickFlow, baseState = playbackState) { clockState ->
            AudioIdentityInfoDialog(
                track = track,
                identity = currentIdentity,
                outputInfo = currentOutputInfo,
                audioOutputStatus = audioOutputStatus,
                usbDriverProfile = settings.profileForDriver(AudioOutputDriver.USB_EXCLUSIVE),
                onUpdateUsbDriverProfile = onSaveDriverProfile,
                isNetworkOnline = clockState.isNetworkOnline,
                bufferedPositionMs = clockState.bufferedPositionMs,
                currentPositionMs = clockState.positionMs,
                isCloudDownloaded = track.contentUri.startsWith("file://", ignoreCase = true),
                cloudCellularQuality = settings.cloudCellularQuality,
                onDismiss = { showAudioInfoDialog = false }
            )
        }
    }

    if (showTimerDialog) {
        FrostedGlassDialog(onDismissRequest = { showTimerDialog = false }) {
            Text("Sleep Timer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            if (playbackState.sleepTimerRemainingMs > 0L) {
                Text(
                    text = "Remaining: ${formatDurationMs(playbackState.sleepTimerRemainingMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = LocalVinylDynamicAccent.current
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                    FilterChip(
                        selected = mins == 0 && playbackState.sleepTimerRemainingMs == 0L,
                        onClick = {
                            onSetSleepTimer(mins)
                            showTimerDialog = false
                        },
                        label = { Text(label) }
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { showTimerDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Done") }
            }
        }
    }

    if (showArtworkDialog && track != null) {
        FrostedGlassDialog(onDismissRequest = { showArtworkDialog = false }) {
            Text("Sleeve & Label Artwork", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(
                "Customize the outer cardboard sleeve and the vinyl centre label independently. Your original audio file is never modified.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = { onPickCustomSleeve(track); showArtworkDialog = false }, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                Text("Choose Outer Sleeve Image")
            }
            OutlinedButton(onClick = { onPickCustomLabel(track); showArtworkDialog = false }, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                Text("Choose Vinyl Centre Label Image")
            }
            TextButton(onClick = { onRestoreArtwork(track); showArtworkDialog = false }, modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)) {
                Text("Restore Original Embedded Artwork")
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { showArtworkDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Done") }
            }
        }
    }

    if (showRatingDialog && track != null) {
        val accent = LocalVinylDynamicAccent.current
        FrostedGlassDialog(onDismissRequest = { showRatingDialog = false }) {
            Text(
                text = "Rate Track",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = track.title,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                (1..5).forEach { star ->
                    val filled = star <= track.rating
                    IconButton(
                        onClick = {
                            onSetRating(track, star)
                            showRatingDialog = false
                        },
                        modifier = Modifier.size(48.dp).vinylBouncyTouch(pressedScale = 0.88f)
                    ) {
                        Icon(
                            imageVector = if (filled) Icons.Default.Star else Icons.Default.StarBorder,
                            contentDescription = "Rate $star out of 5 stars",
                            tint = if (filled) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (track.rating > 0) {
                    TextButton(onClick = {
                        onSetRating(track, 0)
                        showRatingDialog = false
                    }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                        Text("Clear Rating")
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }
                TextButton(onClick = { showRatingDialog = false }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) {
                    Text("Close")
                }
            }
        }
    }

    if (showMetadataDialog && track != null) {
        MetadataEditorDialog(
            track = track,
            onSave = { updated ->
                onSaveMetadata(updated)
                showMetadataDialog = false
            },
            onSearchOnline = onSearchOnlineMetadata,
            onDismiss = { showMetadataDialog = false }
        )
    }
    }
}


@Composable
fun EqualizerDialog(
    state: EqualizerState,
    onEnabled: (Boolean) -> Unit,
    onBandChanged: (Short, Short) -> Unit,
    onPresetSelected: (Int) -> Unit,
    onBassBoostChanged: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    FrostedGlassDialog(onDismissRequest = onDismiss) {
        Text("Equalizer", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (!state.isSupported) {
            Text(
                "Start playing a track to attach Android's audio equalizer to the active playback session.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Enable Audio Effects")
                    ToggleSquashSwitch(
                        checked = state.enabled,
                        onCheckedChange = onEnabled
                    )
                }

                if (state.presets.isNotEmpty()) {
                    Text("Presets", style = MaterialTheme.typography.labelMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        state.presets.take(4).forEachIndexed { idx, name ->
                            FilterChip(
                                selected = state.currentPreset == idx,
                                onClick = { onPresetSelected(idx) },
                                label = { Text(name, maxLines = 1) }
                            )
                        }
                    }
                }

                state.bands.forEach { band ->
                    val freqLabel = if (band.centerFreqHz >= 1000) "${band.centerFreqHz / 1000} kHz" else "${band.centerFreqHz} Hz"
                    val db = band.levelMillibels / 100f
                    Text("$freqLabel (${"%.1f".format(db)} dB)", style = MaterialTheme.typography.labelMedium)
                    VinChordSlider(
                        value = band.levelMillibels.toFloat(),
                        onValueChange = { onBandChanged(band.index, it.toInt().toShort()) },
                        valueRange = state.minLevelMb.toFloat()..state.maxLevelMb.toFloat(),
                        enabled = state.enabled
                    )
                }

                if (state.bassBoostSupported) {
                    Text("Bass Boost (${state.bassBoostStrength / 10}%)", style = MaterialTheme.typography.labelMedium)
                    VinChordSlider(
                        value = state.bassBoostStrength.toFloat(),
                        onValueChange = { onBassBoostChanged(it.toInt()) },
                        valueRange = 0f..1000f,
                        enabled = state.enabled
                    )
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Close") }
        }
    }
}

@Composable
fun AudioInfoDialog(track: TrackEntity, onDismiss: () -> Unit) {
    FrostedGlassDialog(onDismissRequest = onDismiss) {
        Text("Audio File Information", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Source File Specifications", style = MaterialTheme.typography.titleMedium)
            Text("Container: ${track.container.ifBlank { "Unknown" }}")
            Text("Codec: ${track.codec.ifBlank { "Native Media3" }}")
            Text("Bitrate: ${if (track.bitrateKbps > 0) "${track.bitrateKbps} kbps" else "Variable / Unknown"}")
            Text("Sample Rate: ${if (track.sampleRateHz > 0) "${track.sampleRateHz} Hz" else "Unknown"}")
            Text("Channels: ${track.channelCount}")
            Text("Duration: ${formatDurationMs(track.durationMs)}")
            val mb = track.fileSizeBytes / (1024.0 * 1024.0)
            Text("File Size: ${"%.2f MB".format(mb)}")
            Text("Metadata Source: ${track.metadataSource}")
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                "Note: Actual output sample rate depends on Android's active audio mixer and connected Bluetooth/DAC route.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Close") }
        }
    }
}

@Composable
fun MetadataEditorDialog(
    track: TrackEntity,
    onSave: (TrackEntity) -> Unit,
    onSearchOnline: (TrackEntity, (List<OnlineMetadataCandidate>) -> Unit) -> Unit,
    onDismiss: () -> Unit
) {
    var title by remember(track.id) { mutableStateOf(track.title) }
    var artist by remember(track.id) { mutableStateOf(track.artist) }
    var featured by remember(track.id) { mutableStateOf(track.featuredArtists) }
    var album by remember(track.id) { mutableStateOf(track.album) }
    var singer by remember(track.id) { mutableStateOf(track.singer) }
    var composer by remember(track.id) { mutableStateOf(track.composer) }
    var musicDirector by remember(track.id) { mutableStateOf(track.musicDirector) }
    var lyricist by remember(track.id) { mutableStateOf(track.lyricist) }
    var producer by remember(track.id) { mutableStateOf(track.producer) }
    var candidates by remember { mutableStateOf<List<OnlineMetadataCandidate>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }

    FrostedAlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit Metadata & Credits") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FluidCursorOutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                FluidCursorOutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Primary Artist") }, singleLine = true)
                FluidCursorOutlinedTextField(value = featured, onValueChange = { featured = it }, label = { Text("Featured Artists") }, singleLine = true)
                FluidCursorOutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true)
                FluidCursorOutlinedTextField(value = singer, onValueChange = { singer = it }, label = { Text("Singer / Vocalist") }, singleLine = true)
                FluidCursorOutlinedTextField(value = composer, onValueChange = { composer = it }, label = { Text("Composer") }, singleLine = true)
                FluidCursorOutlinedTextField(value = musicDirector, onValueChange = { musicDirector = it }, label = { Text("Music Director") }, singleLine = true)
                FluidCursorOutlinedTextField(value = lyricist, onValueChange = { lyricist = it }, label = { Text("Lyricist") }, singleLine = true)
                FluidCursorOutlinedTextField(value = producer, onValueChange = { producer = it }, label = { Text("Producer") }, singleLine = true)

                OutlinedButton(
                    onClick = {
                        searching = true
                        onSearchOnline(track.copy(title = title, artist = artist)) { results ->
                            candidates = results
                            searching = false
                        }
                    },
                    enabled = !searching,
                    modifier = Modifier.fillMaxWidth().vinylBouncyTouch(pressedScale = 0.94f)
                ) {
                    Text(if (searching) "Searching MusicBrainz..." else "Lookup on MusicBrainz (Optional)")
                }

                candidates.forEach { c ->
                    Surface(
                        onClick = {
                            title = c.title.ifBlank { title }
                            artist = c.artist.ifBlank { artist }
                            album = c.album.ifBlank { album }
                        },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp)) {
                            Text(c.title, style = MaterialTheme.typography.titleMedium)
                            Text("${c.artist} · ${c.album}", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        track.copy(
                            title = title.trim().ifBlank { track.title },
                            artist = artist.trim().ifBlank { track.artist },
                            featuredArtists = featured.trim(),
                            album = album.trim().ifBlank { track.album },
                            singer = singer.trim(),
                            composer = composer.trim(),
                            musicDirector = musicDirector.trim(),
                            lyricist = lyricist.trim(),
                            producer = producer.trim(),
                            metadataSource = TrackEntity.METADATA_USER_EDITED
                        )
                    )
                }, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.vinylBouncyTouch(pressedScale = 0.94f)) { Text("Cancel") }
        }
    )
}

@Composable
private fun SignalChainStage(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    lines: List<String>,
    showArrow: Boolean,
    titleColor: Color? = null,
    firstLineColor: Color? = null,
    iconTint: Color? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.width(34.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint ?: LocalVinylDynamicAccent.current,
                    modifier = Modifier.size(16.dp)
                )
            }
            if (showArrow) {
                Icon(
                    imageVector = Icons.Default.ArrowDownward,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier
                        .padding(vertical = 3.dp)
                        .size(14.dp)
                )
            }
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(bottom = if (showArrow) 6.dp else 0.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = titleColor ?: MaterialTheme.colorScheme.onSurface
            )
            lines.forEachIndexed { idx, line ->
                val lineTint = if (idx == 0 && firstLineColor != null) firstLineColor
                else MaterialTheme.colorScheme.onSurfaceVariant
                Text(
                    text = line,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = if (idx == 0 && firstLineColor != null) FontWeight.SemiBold else FontWeight.Normal,
                    color = lineTint,
                    softWrap = true
                )
            }
        }
    }
}

@Composable
private fun LiveClockScope(
    clockTickFlow: StateFlow<PlaybackClockTick>?,
    baseState: PlaybackUiState,
    content: @Composable (PlaybackUiState) -> Unit
) {
    val tick = clockTickFlow?.collectAsStateWithLifecycle()?.value
    val resolvedState = if (tick != null) {
        baseState.copy(
            positionMs = tick.positionMs,
            bufferedPositionMs = tick.bufferedPositionMs,
            durationMs = if (tick.durationMs > 0L) tick.durationMs else baseState.durationMs
        )
    } else {
        baseState
    }
    content(resolvedState)
}
