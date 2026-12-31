package com.vinchord.player.playback

import androidx.compose.runtime.Immutable
import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.vinchord.player.cast.VinChordCastManager
import com.vinchord.player.cloud.CloudOfflineCache
import com.vinchord.player.cloud.CloudTrackHelper
import com.vinchord.player.data.local.TrackDao
import com.vinchord.player.audio.blend.AutoMixPlan
import com.vinchord.player.audio.blend.BeatWeaveAutoMixEngine
import com.vinchord.player.audio.blend.BlendSettings
import com.vinchord.player.audio.blend.BlendVisualState
import com.vinchord.player.audio.blend.FadeCurve
import com.vinchord.player.audio.blend.PlannedTransitionKind
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.VinChordLogger
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.CueUriCodec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class CloudNoticeKind {
    OFFLINE_BUFFERED,
    OFFLINE_NEXT_FAILED,
    SERVER_DISCONNECTED,
    AUTH_FAILED,
    TRACK_UNAVAILABLE,
    NETWORK_RESTORED
}

data class PlaybackNotice(
    val kind: CloudNoticeKind,
    val title: String,
    val message: String,
    val canRetry: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis()
)

@Immutable
data class PlaybackClockTick(
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L
)

@Immutable
data class PlaybackUiState(
    val currentTrack: TrackEntity? = null,
    val queue: List<TrackEntity> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val playWhenReady: Boolean = false,
    val playbackState: Int = Player.STATE_IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerRemainingMs: Long = 0L,
    val abRepeat: AbRepeatState = AbRepeatState(),
    val sessionCrossfadePaused: Boolean = false,
    val isBlending: Boolean = false,
    val isDjAutoMix: Boolean = false,
    val blendProgress: Float = 0f,
    val blendLabel: String = "",
    val bufferedPositionMs: Long = 0L,
    val isNetworkOnline: Boolean = true,
    val activeNotice: PlaybackNotice? = null,
    val errorMessage: String? = null
)

@OptIn(UnstableApi::class)
class PlaybackController(
    private val context: Context,
    private val trackDao: TrackDao,
    private val autoMixEngineProvider: (() -> BeatWeaveAutoMixEngine)? = null,
    private val dspAudioProcessor: VinChordDspAudioProcessor? = null,
    private val pingPongBridge: PingPongDeckBridge? = null,
    private val cloudOfflineCache: CloudOfflineCache? = null,
    private val castManager: VinChordCastManager? = null
) {
    private val crossfadeRenderer = VinChordCrossfadeRenderer(dspAudioProcessor, pingPongBridge)
    private var preAnalyzedTrackId: Long = -1L
    private var prewarmedDeckTrackId: Long = -1L
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var positionJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var transitionFadeJob: Job? = null
    private var playPauseFadeJob: Job? = null
    private var autoCrossfadeTrackId: Long = -1L
    @Volatile private var currentBlendSettings: BlendSettings = BlendSettings()
    @Volatile private var currentBlendAllowed: Boolean = true
    @Volatile private var currentActiveDriver: AudioOutputDriver = AudioOutputDriver.AAUDIO
    @Volatile private var currentBitPerfectActive: Boolean = false
    @Volatile private var currentUsbExclusiveActive: Boolean = false
    @Volatile private var currentReplayGainActive: Boolean = false
    @Volatile private var currentFadePlayPauseMs: Int = 0
    @Volatile private var currentGaplessPlayback: Boolean = true
    private var queueSnapshot: MutableList<TrackEntity> = mutableListOf()
    @Volatile private var pendingPlayQueue: Triple<List<TrackEntity>, Int, Boolean>? = null

    private val _uiState = MutableStateFlow(PlaybackUiState())
    val uiState: StateFlow<PlaybackUiState> = _uiState.asStateFlow()

    private val _clockTick = MutableStateFlow(PlaybackClockTick())
    /** High-frequency playback clock isolated from structural PlaybackUiState to eliminate root recompositions. */
    val clockTick: StateFlow<PlaybackClockTick> = _clockTick.asStateFlow()

    private var networkCallbackRegistered = false
    private val connectivityManager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    private fun checkCurrentNetworkOnline(): Boolean {
        val cm = connectivityManager ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun ensureNetworkMonitorRegistered() {
        if (networkCallbackRegistered) return
        val cm = connectivityManager ?: return
        networkCallbackRegistered = true
        val initialOnline = checkCurrentNetworkOnline()
        _uiState.update { it.copy(isNetworkOnline = initialOnline) }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val prevOnline = _uiState.value.isNetworkOnline
                _uiState.update { state ->
                    val shouldAnnounce = !prevOnline && state.activeNotice != null &&
                        (state.activeNotice.kind == CloudNoticeKind.OFFLINE_BUFFERED ||
                            state.activeNotice.kind == CloudNoticeKind.OFFLINE_NEXT_FAILED ||
                            state.activeNotice.kind == CloudNoticeKind.SERVER_DISCONNECTED)
                    state.copy(
                        isNetworkOnline = true,
                        activeNotice = if (shouldAnnounce) {
                            PlaybackNotice(
                                kind = CloudNoticeKind.NETWORK_RESTORED,
                                title = "Back online",
                                message = "Connection restored — cloud streaming ready.",
                                canRetry = false
                            )
                        } else state.activeNotice
                    )
                }
            }

            override fun onLost(network: Network) {
                val stillOnline = checkCurrentNetworkOnline()
                if (stillOnline) return
                _uiState.update { state ->
                    val cur = state.currentTrack
                    val isRemoteCloud = cur != null && CloudTrackHelper.isCloudTrack(cur) &&
                        !cur.contentUri.startsWith("file://", ignoreCase = true) &&
                        cloudOfflineCache?.isDownloaded(cur.id) != true
                    val nextNotice = if (isRemoteCloud && (state.isPlaying || state.playWhenReady)) {
                        PlaybackNotice(
                            kind = CloudNoticeKind.OFFLINE_BUFFERED,
                            title = "Offline · Playing preloaded track",
                            message = "Finishing buffered song from ${CloudTrackHelper.serverNameFor(cur)}. Next cloud track needs internet.",
                            canRetry = false
                        )
                    } else state.activeNotice
                    state.copy(isNetworkOnline = false, activeNotice = nextNotice)
                }
            }
        }
        runCatching {
            val req = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm.registerNetworkCallback(req, callback)
        }
    }

    private fun ensureCastBridgeAttached() {
        val cm = castManager ?: return
        cm.setPlaybackBridge(object : VinChordCastManager.PlaybackBridge {
            override fun onCastSessionConnected() {
                val state = _uiState.value
                val track = state.currentTrack
                val wasPlaying = state.isPlaying || state.playWhenReady
                val currentPos = _clockTick.value.positionMs.takeIf { it > 0L } ?: state.positionMs
                cancelActiveBlend()
                pingPongBridge?.host?.pauseBothDecks()
                controller?.pause()
                if (track != null) {
                    cm.castTrack(track, positionMs = currentPos, autoPlay = wasPlaying)
                }
            }

            override fun onCastSessionDisconnected(lastPositionMs: Long, wasPlaying: Boolean) {
                val c = controller ?: return
                val clamped = lastPositionMs.coerceAtLeast(0L)
                if (c.mediaItemCount > 0) {
                    c.seekTo(clamped)
                    if (wasPlaying) c.play() else c.pause()
                }
                _clockTick.value = _clockTick.value.copy(positionMs = clamped)
                syncStateFromController(c)
            }

            override fun onCastRemoteStateChanged(isPlaying: Boolean, positionMs: Long, durationMs: Long) {
                val effectiveDur = if (durationMs > 0L) durationMs else _uiState.value.durationMs
                _clockTick.value = PlaybackClockTick(
                    positionMs = positionMs,
                    bufferedPositionMs = effectiveDur,
                    durationMs = effectiveDur
                )
                _uiState.update {
                    it.copy(
                        isPlaying = isPlaying,
                        playWhenReady = isPlaying,
                        positionMs = positionMs,
                        durationMs = effectiveDur
                    )
                }
            }

            override fun onCastTrackFinished() {
                val state = _uiState.value
                val curIdx = state.currentIndex
                val curTrack = queueSnapshot.getOrNull(curIdx)
                when (state.repeatMode) {
                    Player.REPEAT_MODE_ONE -> {
                        if (curTrack != null) cm.castTrack(curTrack, positionMs = 0L, autoPlay = true)
                    }
                    else -> {
                        val nextIdx = curIdx + 1
                        when {
                            nextIdx in queueSnapshot.indices -> jumpToQueueIndex(nextIdx)
                            state.repeatMode == Player.REPEAT_MODE_ALL && queueSnapshot.isNotEmpty() -> jumpToQueueIndex(0)
                        }
                    }
                }
            }
        })
        cm.initialize()
    }

    fun connect() {
        ensureNetworkMonitorRegistered()
        ensureCastBridgeAttached()
        if (controller != null) return
        scope.launch {
            runCatching {
                val token = SessionToken(context, ComponentName(context, VinChordPlaybackService::class.java))
                val built = MediaController.Builder(context, token).buildAsync().await()
                controller = built
                attachListener(built)
                syncStateFromController(built)
                startPositionTicker()
                pendingPlayQueue?.let { (pendingTracks, pendingIdx, pendingPlay) ->
                    pendingPlayQueue = null
                    playQueue(pendingTracks, pendingIdx, pendingPlay)
                }
            }.onFailure { err ->
                _uiState.update { it.copy(errorMessage = err.localizedMessage) }
            }
        }
    }

    private fun attachListener(c: MediaController) {
        c.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                syncStateFromController(c)
                if (c.isPlaying) {
                    tickerWakeSignal.value = tickerWakeSignal.value + 1L
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val cur = _uiState.value.currentTrack
                val isCloud = cur != null && CloudTrackHelper.isCloudTrack(cur)
                val serverName = cur?.let { CloudTrackHelper.serverNameFor(it) } ?: "Cloud Server"
                val online = checkCurrentNetworkOnline()
                val causeMsg = buildString {
                    append(error.message.orEmpty())
                    error.cause?.message?.let { append(" "); append(it) }
                }
                val notice = if (isCloud) {
                    when {
                        !online -> PlaybackNotice(
                            kind = CloudNoticeKind.OFFLINE_NEXT_FAILED,
                            title = "You're offline",
                            message = "Cannot load '${cur?.title ?: "next track"}' from $serverName without internet.",
                            canRetry = true
                        )
                        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
                            (causeMsg.contains("401") || causeMsg.contains("403")) -> PlaybackNotice(
                            kind = CloudNoticeKind.AUTH_FAILED,
                            title = "Cloud sign-in expired",
                            message = "Authorization failed on $serverName. Check credentials in Cloud Settings.",
                            canRetry = false
                        )
                        error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS &&
                            (causeMsg.contains("404") || causeMsg.contains("410")) -> PlaybackNotice(
                            kind = CloudNoticeKind.TRACK_UNAVAILABLE,
                            title = "Track unavailable",
                            message = "'${cur?.title ?: "This song"}' was not found on $serverName.",
                            canRetry = false
                        )
                        error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ||
                            error.errorCode == PlaybackException.ERROR_CODE_IO_UNSPECIFIED -> PlaybackNotice(
                            kind = CloudNoticeKind.SERVER_DISCONNECTED,
                            title = "Server disconnected",
                            message = "Lost connection to $serverName. Tap Retry when server is reachable.",
                            canRetry = true
                        )
                        else -> PlaybackNotice(
                            kind = CloudNoticeKind.SERVER_DISCONNECTED,
                            title = "Cloud stream interrupted",
                            message = "$serverName returned ${error.errorCodeName}.",
                            canRetry = true
                        )
                    }
                } else {
                    PlaybackNotice(
                        kind = CloudNoticeKind.TRACK_UNAVAILABLE,
                        title = "Playback error",
                        message = "Could not play this file (${error.errorCodeName}).",
                        canRetry = false
                    )
                }
                _uiState.update {
                    it.copy(
                        isNetworkOnline = online,
                        activeNotice = notice,
                        errorMessage = notice.message
                    )
                }
            }
        })
    }

    private fun syncStateFromController(c: MediaController) {
        val currentId = c.currentMediaItem?.mediaId?.toLongOrNull()
        val idx = c.currentMediaItemIndex
        val matched = queueSnapshot.firstOrNull { it.id == currentId }
        val duration = if (c.duration > 0L) c.duration else (matched?.durationMs ?: 0L)
        _uiState.update { state ->
            state.copy(
                currentTrack = matched ?: state.currentTrack?.takeIf { it.id == currentId },
                queue = queueSnapshot.toList(),
                currentIndex = idx,
                isPlaying = c.isPlaying,
                playWhenReady = c.playWhenReady,
                playbackState = c.playbackState,
                positionMs = c.currentPosition.coerceAtLeast(0L),
                bufferedPositionMs = c.bufferedPosition.coerceAtLeast(0L),
                durationMs = duration,
                shuffleEnabled = c.shuffleModeEnabled,
                repeatMode = c.repeatMode,
                playbackSpeed = c.playbackParameters.speed,
                abRepeat = state.abRepeat.onTrackChanged(currentId)
            )
        }
        _clockTick.value = PlaybackClockTick(
            positionMs = c.currentPosition.coerceAtLeast(0L),
            bufferedPositionMs = c.bufferedPosition.coerceAtLeast(0L),
            durationMs = duration
        )
        if (matched == null && currentId != null) {
            scope.launch(Dispatchers.IO) {
                val dbTrack = trackDao.getById(currentId)
                if (dbTrack != null) {
                    _uiState.update { it.copy(currentTrack = dbTrack, durationMs = if (c.duration > 0L) c.duration else dbTrack.durationMs) }
                }
            }
        }
    }

    @Volatile
    private var uiVisible: Boolean = true

    private val tickerWakeSignal = MutableStateFlow(0L)

    /**
     * Keeps MediaController warm across screen-off/background while eliminating unnecessary
     * Compose state recompositions when off-screen, and snaps state immediately on frame 1 at wake.
     */
    fun setUiVisible(visible: Boolean) {
        uiVisible = visible
        if (visible) {
            controller?.let { syncStateFromController(it) }
            tickerWakeSignal.value = tickerWakeSignal.value + 1L
        }
    }

    private fun startPositionTicker() {
        positionJob?.cancel()
        positionJob = scope.launch {
            while (isActive) {
                val c = controller
                val playing = c != null && c.isPlaying
                if (playing) {
                    val pos = c!!.currentPosition.coerceAtLeast(0L)
                    val dur = c.duration.coerceAtLeast(0L)
                    if (uiVisible) {
                        val buf = c.bufferedPosition.coerceAtLeast(0L)
                        val resolvedDur = if (dur > 0L) dur else _uiState.value.durationMs
                        _clockTick.value = PlaybackClockTick(
                            positionMs = pos,
                            bufferedPositionMs = buf,
                            durationMs = resolvedDur
                        )
                        if (dur > 0L && dur != _uiState.value.durationMs) {
                            _uiState.update { it.copy(durationMs = dur) }
                        }
                    }
                    val currentAb = _uiState.value.abRepeat
                    if (currentAb.shouldLoopBack(pos)) {
                        val loopStart = currentAb.pointAMs ?: 0L
                        c.seekTo(loopStart)
                        _clockTick.value = _clockTick.value.copy(positionMs = loopStart)
                    }
                    val nearAbLoop = currentAb.isApproachingLoopEnd(pos)
                    val nearBlendCue = maybeTriggerAutoCrossfade(c, pos, dur)
                    val tickDelay = when {
                        nearAbLoop || nearBlendCue -> 50L
                        uiVisible -> 60L
                        else -> 2_000L
                    }
                    delay(tickDelay)
                } else {
                    // Zero-wake idle suspension when paused: wakes immediately on playback start or UI resume.
                    tickerWakeSignal.first { controller?.isPlaying == true }
                }
            }
        }
    }

    fun playQueue(tracks: List<TrackEntity>, startIndex: Int = 0, playImmediately: Boolean = true) {
        if (tracks.isEmpty()) return
        val c = controller
        if (c == null) {
            val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
            val resolvedTracks = tracks.map { cloudOfflineCache?.resolvePlayableTrack(it) ?: it }
            pendingPlayQueue = Triple(resolvedTracks, safeIndex, playImmediately)
            queueSnapshot = resolvedTracks.toMutableList()
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    activeNotice = null,
                    currentTrack = resolvedTracks[safeIndex],
                    queue = resolvedTracks,
                    currentIndex = safeIndex,
                    playWhenReady = playImmediately
                )
            }
            return
        }
        val safeIndex = startIndex.coerceIn(0, tracks.lastIndex)
        val resolvedTracks = tracks.map { cloudOfflineCache?.resolvePlayableTrack(it) ?: it }
        queueSnapshot = resolvedTracks.toMutableList()
        val items = resolvedTracks.map { it.toMediaItem() }
        c.setMediaItems(items, safeIndex, 0L)
        c.prepare()
        if (castManager?.isConnected == true) {
            c.pause()
            castManager.castTrack(resolvedTracks[safeIndex], positionMs = 0L, autoPlay = playImmediately)
        } else if (playImmediately) {
            c.play()
        }
        _uiState.update {
            it.copy(
                errorMessage = null,
                activeNotice = null,
                currentTrack = resolvedTracks[safeIndex],
                queue = resolvedTracks,
                currentIndex = safeIndex,
                playWhenReady = playImmediately
            )
        }
        scheduleQueuePreAnalysis(safeIndex)
    }

    private fun scheduleQueuePreAnalysis(centerIndex: Int) {
        val blend = currentBlendSettings
        if (!currentBlendAllowed || !blend.enabled) return
        val engine = autoMixEngineProvider?.invoke() ?: return
        val cur = queueSnapshot.getOrNull(centerIndex)
        val next1 = queueSnapshot.getOrNull(centerIndex + 1)
        val next2 = queueSnapshot.getOrNull(centerIndex + 2)
        if (cur != null) engine.prefetchTrackAnalysis(cur)
        if (next1 != null) engine.prefetchTrackAnalysis(next1)
        if (next2 != null) engine.prefetchTrackAnalysis(next2)
    }

    fun playSingle(track: TrackEntity) {
        playQueue(listOf(track), 0, true)
    }

    fun playNext(track: TrackEntity) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            playSingle(track)
            return
        }
        val resolved = cloudOfflineCache?.resolvePlayableTrack(track) ?: track
        val insertIndex = (c.currentMediaItemIndex + 1).coerceAtMost(c.mediaItemCount)
        c.addMediaItem(insertIndex, resolved.toMediaItem())
        if (insertIndex <= queueSnapshot.size) {
            queueSnapshot.add(insertIndex, resolved)
        } else {
            queueSnapshot.add(resolved)
        }
        syncStateFromController(c)
    }

    fun addToQueue(track: TrackEntity) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) {
            playSingle(track)
            return
        }
        val resolved = cloudOfflineCache?.resolvePlayableTrack(track) ?: track
        c.addMediaItem(resolved.toMediaItem())
        queueSnapshot.add(resolved)
        syncStateFromController(c)
    }

    private fun canFadePlayPause(): Boolean =
        currentFadePlayPauseMs > 0 && !currentBitPerfectActive && !currentUsbExclusiveActive

    fun togglePlayPause() {
        if (castManager?.isConnected == true) {
            castManager.togglePlayPause()
            return
        }
        val c = controller ?: return
        if (c.playWhenReady || c.isPlaying || transitionFadeJob?.isActive == true) {
            pause()
        } else {
            play()
        }
    }

    fun pause() {
        if (castManager?.isConnected == true) {
            castManager.pause()
            return
        }
        playPauseFadeJob?.cancel()
        playPauseFadeJob = null
        cancelActiveBlend()
        val c = controller ?: return
        val fadeMs = currentFadePlayPauseMs.coerceIn(0, 1_500)
        if (canFadePlayPause() && c.isPlaying && fadeMs >= 20) {
            playPauseFadeJob = scope.launch {
                val steps = (fadeMs / 15).coerceIn(3, 60)
                val stepDelay = (fadeMs.toLong() / steps.toLong()).coerceAtLeast(10L)
                try {
                    for (i in 1..steps) {
                        val frac = 1f - (i.toFloat() / steps.toFloat())
                        c.volume = frac.coerceIn(0f, 1f)
                        delay(stepDelay)
                    }
                    pingPongBridge?.host?.pauseBothDecks()
                    c.pause()
                } finally {
                    c.volume = 1.0f
                }
            }
        } else {
            pingPongBridge?.host?.pauseBothDecks()
            c.volume = 1.0f
            c.pause()
        }
    }

    fun play() {
        if (castManager?.isConnected == true) {
            castManager.play()
            return
        }
        playPauseFadeJob?.cancel()
        playPauseFadeJob = null
        val c = controller ?: return
        val fadeMs = currentFadePlayPauseMs.coerceIn(0, 1_500)
        if (canFadePlayPause() && fadeMs >= 20) {
            playPauseFadeJob = scope.launch {
                val steps = (fadeMs / 15).coerceIn(3, 60)
                val stepDelay = (fadeMs.toLong() / steps.toLong()).coerceAtLeast(10L)
                try {
                    c.volume = 0f
                    c.play()
                    for (i in 1..steps) {
                        val frac = i.toFloat() / steps.toFloat()
                        c.volume = frac.coerceIn(0f, 1f)
                        delay(stepDelay)
                    }
                } finally {
                    c.volume = 1.0f
                }
            }
        } else {
            c.volume = 1.0f
            c.play()
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val c = controller ?: return
        if (fromIndex == toIndex) return
        if (fromIndex !in queueSnapshot.indices || toIndex !in queueSnapshot.indices) return
        if (fromIndex !in 0 until c.mediaItemCount || toIndex !in 0 until c.mediaItemCount) return
        val moved = queueSnapshot.removeAt(fromIndex)
        queueSnapshot.add(toIndex, moved)
        c.moveMediaItem(fromIndex, toIndex)
        syncStateFromController(c)
    }

    /**
     * Reorders the upcoming queue (after the currently playing song) by BPM + Camelot Key
     * without interrupting live playback, and warms up analysis for upcoming tracks.
     */
    fun smartReorderUpcomingQueue(): Int {
        val c = controller ?: return 0
        val curIdx = c.currentMediaItemIndex
        if (curIdx < 0 || curIdx + 2 >= queueSnapshot.size) return 0
        val intel = autoMixEngineProvider?.invoke() ?: return 0

        val currentTrack = queueSnapshot[curIdx]
        val upcoming = queueSnapshot.subList(curIdx + 1, queueSnapshot.size).toList()
        val sortedWithAnchor = intel.sortTracksForDjSet(
            tracks = listOf(currentTrack) + upcoming,
            anchorFirstTrackId = currentTrack.id
        )
        val sortedUpcoming = sortedWithAnchor.drop(1)
        if (sortedUpcoming.size != upcoming.size) return 0

        // Update MediaController queue tail atomically without touching the active track
        val removeStart = curIdx + 1
        if (removeStart < c.mediaItemCount) {
            c.removeMediaItems(removeStart, c.mediaItemCount)
        }
        c.addMediaItems(sortedUpcoming.map { it.toMediaItem() })

        for (i in sortedUpcoming.indices) {
            queueSnapshot[curIdx + 1 + i] = sortedUpcoming[i]
        }
        prewarmedDeckTrackId = -1L
        syncStateFromController(c)
        scheduleQueuePreAnalysis(curIdx)
        VinChordLogger.log("BLEND", "Smart DJ Order sorted ${sortedUpcoming.size} upcoming tracks by BPM & Camelot key")
        return sortedUpcoming.size
    }

    /**
     * Launches a playlist or track list in optimal BPM + Camelot Key DJ Set order.
     */
    fun playSmartDjQueue(tracks: List<TrackEntity>) {
        if (tracks.isEmpty()) return
        val intel = autoMixEngineProvider?.invoke()
        val ordered = intel?.sortTracksForDjSet(tracks) ?: tracks
        playQueue(ordered, startIndex = 0, playImmediately = true)
    }

    fun jumpToQueueIndex(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount) {
            c.seekToDefaultPosition(index)
            if (castManager?.isConnected == true) {
                c.pause()
                val target = queueSnapshot.getOrNull(index)
                if (target != null) {
                    _uiState.update { it.copy(currentTrack = target, currentIndex = index, positionMs = 0L, durationMs = target.durationMs) }
                    castManager.castTrack(target, positionMs = 0L, autoPlay = true)
                }
            } else {
                c.play()
                syncStateFromController(c)
            }
        }
    }

    private fun cancelActiveBlend() {
        if (transitionFadeJob?.isActive == true) {
            transitionFadeJob?.cancel()
        }
        pingPongBridge?.host?.pauseStandbyDeck()
        pingPongBridge?.host?.getActiveDspProcessor()?.resetDjMixState()
        pingPongBridge?.host?.getStandbyDspProcessor()?.resetDjMixState()
        prewarmedDeckTrackId = -1L
        dspAudioProcessor?.resetDjMixState()
        controller?.volume = 1.0f
        if (_uiState.value.isBlending) {
            _uiState.update { it.copy(isBlending = false, isDjAutoMix = false, blendProgress = 0f, blendLabel = "") }
        }
    }

    private fun updateBlendVisual(state: BlendVisualState) {
        _uiState.update {
            it.copy(
                isBlending = state.isBlending,
                isDjAutoMix = state.isDjAutoMix,
                blendProgress = state.progress,
                blendLabel = state.label
            )
        }
    }

    fun next() {
        if (castManager?.isConnected == true) {
            val nextIdx = _uiState.value.currentIndex + 1
            if (nextIdx in queueSnapshot.indices) jumpToQueueIndex(nextIdx)
            return
        }
        val c = controller ?: return
        if (!c.hasNextMediaItem()) return
        if (transitionFadeJob?.isActive == true) {
            transitionFadeJob?.cancel()
            crossfadeRenderer.releaseDeckB()
            c.volume = 1.0f
            c.seekToNextMediaItem()
            return
        }
        val blend = currentBlendSettings
        val curIdx = c.currentMediaItemIndex
        val curTrack = queueSnapshot.getOrNull(curIdx)
        val nextTrack = queueSnapshot.getOrNull(curIdx + 1)
        if (currentBlendAllowed && c.isPlaying && blend.enabled && blend.crossfadeOnManualSkip &&
            !_uiState.value.sessionCrossfadePaused && curTrack != null && nextTrack != null
        ) {
            transitionFadeJob = scope.launch {
                val engine = autoMixEngineProvider?.invoke()
                val plan = withContext(Dispatchers.IO) {
                    engine?.awaitAnalysesIfPending(curTrack, nextTrack, timeoutMs = 650L)
                    engine?.planTransition(
                        outgoing = curTrack,
                        incoming = nextTrack,
                        settings = blend,
                        driver = currentActiveDriver,
                        isBitPerfectActive = currentBitPerfectActive || !currentBlendAllowed,
                        isUsbExclusiveActive = currentUsbExclusiveActive,
                        isReplayGainActive = currentReplayGainActive
                    )
                } ?: AutoMixPlan(
                    kind = PlannedTransitionKind.EQUAL_POWER_CROSSFADE,
                    fadeDurationMs = blend.durationMs.coerceIn(500, 1200),
                    useBassSwap = blend.bassSwapEnabled,
                    badgeLabel = "Crossfade",
                    reason = "Manual skip overlap"
                )
                val snappyPlan = plan.copy(fadeDurationMs = plan.fadeDurationMs.coerceIn(450, 1200))
                prewarmedDeckTrackId = -1L
                crossfadeRenderer.executeTransition(
                    primary = c,
                    incomingTrack = nextTrack,
                    plan = snappyPlan,
                    blendSettings = blend,
                    targetQueueIndex = curIdx + 1,
                    onVisualStateChanged = ::updateBlendVisual
                )
            }
        } else {
            c.seekToNextMediaItem()
        }
    }

    fun previous() {
        if (castManager?.isConnected == true) {
            val pos = _clockTick.value.positionMs
            if (pos > 3_500L) {
                castManager.seekTo(0L)
            } else {
                val prevIdx = (_uiState.value.currentIndex - 1).coerceAtLeast(0)
                jumpToQueueIndex(prevIdx)
            }
            return
        }
        cancelActiveBlend()
        val c = controller ?: return
        if (c.currentPosition > 3_500L) {
            c.seekTo(0L)
        } else if (c.hasPreviousMediaItem()) {
            c.seekToPreviousMediaItem()
        } else {
            c.seekTo(0L)
        }
    }

    fun seekTo(positionMs: Long) {
        if (castManager?.isConnected == true) {
            val maxDur = _uiState.value.durationMs.coerceAtLeast(0L)
            val clamped = positionMs.coerceIn(0L, maxDur)
            castManager.seekTo(clamped)
            _clockTick.value = _clockTick.value.copy(positionMs = clamped)
            _uiState.update { it.copy(positionMs = clamped) }
            return
        }
        cancelActiveBlend()
        val c = controller ?: return
        val maxDuration = if (c.duration > 0L) c.duration else _uiState.value.durationMs
        val clamped = positionMs.coerceIn(0L, maxDuration.coerceAtLeast(0L))
        c.seekTo(clamped)
        _uiState.update { it.copy(positionMs = clamped) }
    }

    fun toggleShuffle() {
        val c = controller ?: return
        c.shuffleModeEnabled = !c.shuffleModeEnabled
        syncStateFromController(c)
    }

    fun cycleRepeatMode() {
        val c = controller ?: return
        c.repeatMode = when (c.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncStateFromController(c)
    }

    fun cycleAbRepeat() {
        val c = controller ?: return
        val trackId = _uiState.value.currentTrack?.id ?: c.currentMediaItem?.mediaId?.toLongOrNull() ?: return
        val pos = c.currentPosition.coerceAtLeast(0L)
        val dur = if (c.duration > 0L) c.duration else _uiState.value.durationMs
        _uiState.update { state ->
            state.copy(abRepeat = state.abRepeat.advance(trackId, pos, dur))
        }
    }

    fun clearAbRepeat() {
        _uiState.update { it.copy(abRepeat = it.abRepeat.clear()) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val c = controller ?: return
        val clamped = speed.coerceIn(0.5f, 2.0f)
        c.playbackParameters = PlaybackParameters(clamped)
        syncStateFromController(c)
    }

    fun updateBlendPolicy(
        settings: BlendSettings,
        isBlendAllowed: Boolean,
        activeDriver: AudioOutputDriver = AudioOutputDriver.AAUDIO,
        isBitPerfectActive: Boolean = !isBlendAllowed,
        isUsbExclusiveActive: Boolean = false,
        isReplayGainActive: Boolean = false,
        fadePlayPauseMs: Int = currentFadePlayPauseMs,
        gaplessPlayback: Boolean = currentGaplessPlayback
    ) {
        currentBlendSettings = settings
        currentBlendAllowed = isBlendAllowed
        currentActiveDriver = activeDriver
        currentBitPerfectActive = isBitPerfectActive
        currentUsbExclusiveActive = isUsbExclusiveActive
        currentReplayGainActive = isReplayGainActive
        currentFadePlayPauseMs = fadePlayPauseMs.coerceIn(0, 1_500)
        currentGaplessPlayback = gaplessPlayback
        if (!isBlendAllowed || !settings.enabled) {
            crossfadeRenderer.releaseDeckB()
            prewarmedDeckTrackId = -1L
        }
    }

    fun toggleSessionCrossfadePaused(): Boolean {
        val next = !_uiState.value.sessionCrossfadePaused
        _uiState.update { it.copy(sessionCrossfadePaused = next) }
        VinChordLogger.log("BLEND", if (next) "Session crossfade paused" else "Session crossfade resumed")
        return next
    }

    private fun maybeTriggerAutoCrossfade(c: MediaController, posMs: Long, durMs: Long): Boolean {
        if (transitionFadeJob?.isActive == true) return false
        if (!currentBlendAllowed || !c.isPlaying || durMs < 15_000L) return false
        val blend = currentBlendSettings
        if (!blend.enabled || !blend.crossfadeOnAutoAdvance || _uiState.value.sessionCrossfadePaused) return false
        if (!c.hasNextMediaItem()) return false

        val curIdx = c.currentMediaItemIndex
        val curTrack = queueSnapshot.getOrNull(curIdx) ?: return false
        val nextTrack = queueSnapshot.getOrNull(curIdx + 1) ?: return false
        if (posMs < 5_000L && autoCrossfadeTrackId == curTrack.id) {
            autoCrossfadeTrackId = -1L
        }
        if (autoCrossfadeTrackId == curTrack.id) return false

        // Preserve gapless playback for consecutive tracks on the same album when enabled
        val sameAlbumSeq = curTrack.album.isNotBlank() &&
            curTrack.album.equals(nextTrack.album, ignoreCase = true) &&
            (nextTrack.trackNumber == curTrack.trackNumber + 1 || curTrack.trackNumber == 0)
        if (sameAlbumSeq && currentGaplessPlayback && blend.keepSequentialAlbumGapless) return false

        val engine = autoMixEngineProvider?.invoke()
        val fadeWindowMs = engine?.recommendedTriggerRemainingMs(curTrack, nextTrack, durMs, blend)
            ?: blend.durationMs.toLong().coerceIn(750L, 12_000L)
        val remainingMs = durMs - posMs

        // Pre-analyze outgoing & incoming tracks with BeatWeave ahead of transition
        if (posMs > 2_000L && engine != null) {
            engine.prefetchTrackAnalysis(curTrack)
        }
        if (remainingMs in (fadeWindowMs + 500L)..(fadeWindowMs + 32_000L) && preAnalyzedTrackId != nextTrack.id) {
            preAnalyzedTrackId = nextTrack.id
            engine?.prefetchTrackAnalysis(nextTrack)
        }

        // Pre-warm standby peer deck ahead of auto-crossfade (or when manual-skip crossfade is enabled) for 0ms latency
        val shouldPrewarm = (remainingMs in (fadeWindowMs + 350L)..(fadeWindowMs + 12_500L)) ||
            (blend.crossfadeOnManualSkip && posMs > 1_500L && remainingMs > fadeWindowMs + 350L)
        if (shouldPrewarm && prewarmedDeckTrackId != nextTrack.id && transitionFadeJob?.isActive != true) {
            prewarmedDeckTrackId = nextTrack.id
            val prePlan = engine?.planTransition(
                outgoing = curTrack,
                incoming = nextTrack,
                settings = blend,
                driver = currentActiveDriver,
                isBitPerfectActive = currentBitPerfectActive || !currentBlendAllowed,
                isUsbExclusiveActive = currentUsbExclusiveActive,
                isReplayGainActive = currentReplayGainActive
            )
            val preCueMs = prePlan?.incomingCueMs ?: 0L
            scope.launch {
                runCatching {
                    crossfadeRenderer.prewarmNextTrack(
                        incomingTrack = nextTrack,
                        startMs = preCueMs,
                        targetQueueIndex = curIdx + 1
                    )
                }
            }
        }

        if (remainingMs in 350L..fadeWindowMs) {
            autoCrossfadeTrackId = curTrack.id
            prewarmedDeckTrackId = -1L
            transitionFadeJob?.cancel()
            transitionFadeJob = scope.launch {
                val plan = withContext(Dispatchers.IO) {
                    engine?.awaitAnalysesIfPending(curTrack, nextTrack, timeoutMs = 450L)
                    engine?.planTransition(
                        outgoing = curTrack,
                        incoming = nextTrack,
                        settings = blend,
                        driver = currentActiveDriver,
                        isBitPerfectActive = currentBitPerfectActive || !currentBlendAllowed,
                        isUsbExclusiveActive = currentUsbExclusiveActive,
                        isReplayGainActive = currentReplayGainActive
                    )
                } ?: AutoMixPlan(
                    kind = PlannedTransitionKind.EQUAL_POWER_CROSSFADE,
                    fadeDurationMs = remainingMs.toInt().coerceIn(500, fadeWindowMs.toInt()),
                    useBassSwap = blend.bassSwapEnabled,
                    badgeLabel = "Crossfade",
                    reason = "Equal-power overlap"
                )
                // Finish overlap 450ms before outgoing EOF so primary never auto-advances mid-handoff
                val boundedPlan = plan.copy(
                    fadeDurationMs = plan.fadeDurationMs.coerceAtMost((remainingMs - 450L).toInt().coerceAtLeast(450))
                )
                crossfadeRenderer.executeTransition(
                    primary = c,
                    incomingTrack = nextTrack,
                    plan = boundedPlan,
                    blendSettings = blend,
                    targetQueueIndex = curIdx + 1,
                    onVisualStateChanged = ::updateBlendVisual
                )
            }
            return false
        }
        return remainingMs in (fadeWindowMs + 1L)..(fadeWindowMs + 4_500L)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepTimerJob?.cancel()
        controller?.volume = 1.0f
        if (minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingMs = 0L) }
            return
        }
        val totalMs = minutes * 60_000L
        val endTime = System.currentTimeMillis() + totalMs
        sleepTimerJob = scope.launch {
            var lastUiSec = -1L
            while (isActive) {
                val remaining = (endTime - System.currentTimeMillis()).coerceAtLeast(0L)
                val sec = remaining / 1_000L
                if (sec != lastUiSec) {
                    lastUiSec = sec
                    _uiState.update { it.copy(sleepTimerRemainingMs = remaining) }
                }
                val blend = currentBlendSettings
                val fadeWindowMs = if (blend.sleepTimerFadeEnabled && blend.sleepTimerFadeSec > 0) {
                    (blend.sleepTimerFadeSec * 1_000L).coerceAtMost(totalMs)
                } else 0L

                if (fadeWindowMs > 0L && remaining in 1L..fadeWindowMs && currentBlendAllowed) {
                    val progress = 1f - (remaining.toFloat() / fadeWindowMs.toFloat())
                    val (outGain, _) = FadeCurve.SMOOTH_S_CURVE.evaluate(progress)
                    controller?.volume = outGain.coerceIn(0f, 1f)
                }

                if (remaining == 0L) {
                    if (fadeWindowMs > 0L && currentBlendAllowed) {
                        controller?.volume = 0f
                    }
                    controller?.pause()
                    delay(120L)
                    controller?.volume = 1.0f
                    _uiState.update { it.copy(sleepTimerRemainingMs = 0L) }
                    VinChordLogger.log("SLEEP", "Sleep timer completed with smooth fade-out")
                    break
                }
                delay(if (fadeWindowMs > 0L && remaining <= fadeWindowMs + 1_000L) 60L else 500L)
            }
        }
    }

    fun refreshTrackMetadataInQueue(updated: TrackEntity) {
        scope.launch {
            val idx = queueSnapshot.indexOfFirst { it.id == updated.id }
            if (idx >= 0) {
                queueSnapshot[idx] = updated
                val c = controller
                if (c != null && idx in 0 until c.mediaItemCount) {
                    runCatching { c.replaceMediaItem(idx, updated.toMediaItem()) }
                }
            }
            if (_uiState.value.currentTrack?.id == updated.id) {
                _uiState.update { it.copy(currentTrack = updated, queue = queueSnapshot.toList()) }
            }
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null, activeNotice = null) }
    }

    fun dismissNotice() {
        _uiState.update { it.copy(activeNotice = null) }
    }

    fun retryCurrentTrack() {
        val c = controller ?: return
        val online = checkCurrentNetworkOnline()
        _uiState.update { it.copy(isNetworkOnline = online, activeNotice = null, errorMessage = null) }
        c.prepare()
        c.play()
    }

    @OptIn(UnstableApi::class)
    private fun TrackEntity.toMediaItem(): MediaItem {
        val artUri = displaySleeveUri.ifBlank { contentUri }
        val metadata = MediaMetadata.Builder()
            .setTitle(title)
            .setDisplayTitle(title)
            .setArtist(artist)
            .setSubtitle(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist.ifBlank { artist })
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .apply {
                if (durationMs > 0L) setDurationMs(durationMs)
                if (trackNumber > 0) setTrackNumber(trackNumber)
                if (genre.isNotBlank()) setGenre(genre)
                if (artUri.isNotBlank()) setArtworkUri(Uri.parse(artUri))
            }
            .build()

        val cueClip = CueUriCodec.parse(contentUri)
        val builder = MediaItem.Builder()
            .setMediaId(id.toString())
            .setUri(Uri.parse(cueClip?.baseUri ?: contentUri))
            .setMediaMetadata(metadata)
        if (cueClip != null) {
            val clipBuilder = MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(cueClip.startMs)
            if (cueClip.endMs > cueClip.startMs) {
                clipBuilder.setEndPositionMs(cueClip.endMs)
            }
            builder.setClippingConfiguration(clipBuilder.build())
        }
        return builder.build()
    }
}
