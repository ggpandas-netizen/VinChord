package com.vinchord.player.cast

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaSeekOptions
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.google.android.gms.common.images.WebImage
import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@Immutable
data class CastDeviceItem(
    val routeId: String,
    val name: String,
    val description: String,
    val isSelected: Boolean,
    val isConnecting: Boolean
)

@Immutable
data class CastUiState(
    val isAvailable: Boolean = false,
    val isScanning: Boolean = false,
    val isConnected: Boolean = false,
    val isConnecting: Boolean = false,
    val connectedDeviceName: String = "",
    val availableDevices: List<CastDeviceItem> = emptyList(),
    val isRemotePlaying: Boolean = false,
    val remotePositionMs: Long = 0L,
    val remoteDurationMs: Long = 0L,
    val remoteVolume: Float = 1f,
    val statusMessage: String? = null
)

/**
 * Manages Google Cast device discovery (via AndroidX MediaRouter without requiring AppCompatActivity),
 * CastSession lifecycle, local HTTP media handoff, and remote playback control.
 */
class VinChordCastManager(context: Context) {

    interface PlaybackBridge {
        fun onCastSessionConnected()
        fun onCastSessionDisconnected(lastPositionMs: Long, wasPlaying: Boolean)
        fun onCastRemoteStateChanged(isPlaying: Boolean, positionMs: Long, durationMs: Long)
        fun onCastTrackFinished()
    }

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mediaServer = LocalCastMediaServer(appContext)
    private val routeSelector: MediaRouteSelector = MediaRouteSelector.Builder()
        .addControlCategory(
            CastMediaControlIntent.categoryForCast(
                CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID
            )
        )
        .build()

    @Volatile
    private var castContext: CastContext? = null

    @Volatile
    private var currentSession: CastSession? = null

    @Volatile
    private var bridge: PlaybackBridge? = null

    @Volatile
    private var initialized = false

    @Volatile
    private var lastLoadedTrackId: Long = -1L

    @Volatile
    private var notifiedFinishForTrackId: Long = -1L

    private var mediaRouter: MediaRouter? = null
    private var discoveryActive = false
    private var progressJob: Job? = null

    private val _uiState = MutableStateFlow(CastUiState())
    val uiState: StateFlow<CastUiState> = _uiState.asStateFlow()

    val isConnected: Boolean
        get() = _uiState.value.isConnected && currentSession?.isConnected == true

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes(router)
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes(router)
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshRoutes(router)
        override fun onRouteSelected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refreshRoutes(router)
        override fun onRouteUnselected(router: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) = refreshRoutes(router)
    }

    private val remoteMediaCallback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            syncRemoteMediaStatus()
        }
    }

    private val sessionManagerListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(session: CastSession) {
            _uiState.update {
                it.copy(
                    isConnecting = true,
                    connectedDeviceName = session.castDevice?.friendlyName.orEmpty(),
                    statusMessage = "Connecting to ${session.castDevice?.friendlyName ?: "Cast device"}…"
                )
            }
        }

        override fun onSessionStarted(session: CastSession, sessionId: String) {
            attachSession(session)
        }

        override fun onSessionStartFailed(session: CastSession, error: Int) {
            detachSession(notifyBridge = false)
            _uiState.update {
                it.copy(
                    isConnecting = false,
                    isConnected = false,
                    statusMessage = "Could not connect to Cast device"
                )
            }
        }

        override fun onSessionEnding(session: CastSession) {
            // Wait for onSessionEnded to report final state
        }

        override fun onSessionEnded(session: CastSession, error: Int) {
            detachSession(notifyBridge = true)
        }

        override fun onSessionResuming(session: CastSession, sessionId: String) {
            _uiState.update { it.copy(isConnecting = true) }
        }

        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) {
            attachSession(session)
        }

        override fun onSessionResumeFailed(session: CastSession, error: Int) {
            detachSession(notifyBridge = false)
        }

        override fun onSessionSuspended(session: CastSession, reason: Int) {
            _uiState.update { it.copy(statusMessage = "Cast connection paused") }
        }
    }

    fun setPlaybackBridge(playbackBridge: PlaybackBridge?) {
        bridge = playbackBridge
    }

    fun initialize() {
        if (initialized) return
        initialized = true
        runCatching {
            val executor = ContextCompat.getMainExecutor(appContext)
            CastContext.getSharedInstance(appContext, executor)
                .addOnSuccessListener { ctx ->
                    castContext = ctx
                    ctx.sessionManager.addSessionManagerListener(
                        sessionManagerListener,
                        CastSession::class.java
                    )
                    mediaRouter = MediaRouter.getInstance(appContext)
                    _uiState.update { it.copy(isAvailable = true) }
                    ctx.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let { active ->
                        attachSession(active)
                    }
                    mediaRouter?.let { refreshRoutes(it) }
                }
                .addOnFailureListener { err ->
                    Log.w(TAG, "Google Cast unavailable on this device: ${err.message}")
                    _uiState.update { it.copy(isAvailable = false) }
                }
        }.onFailure { err ->
            Log.w(TAG, "Failed to initialize CastContext: ${err.message}")
            _uiState.update { it.copy(isAvailable = false) }
        }
    }

    fun startDiscovery() {
        initialize()
        val router = mediaRouter ?: runCatching { MediaRouter.getInstance(appContext) }.getOrNull() ?: return
        mediaRouter = router
        if (!discoveryActive) {
            discoveryActive = true
            runCatching {
                router.addCallback(
                    routeSelector,
                    routerCallback,
                    MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY or MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN
                )
            }
        }
        _uiState.update { it.copy(isScanning = true) }
        refreshRoutes(router)
    }

    fun stopDiscovery() {
        if (!discoveryActive) return
        discoveryActive = false
        runCatching { mediaRouter?.removeCallback(routerCallback) }
        _uiState.update { it.copy(isScanning = false) }
    }

    fun selectDevice(routeId: String) {
        val router = mediaRouter ?: return
        val target = router.routes.firstOrNull { it.id == routeId } ?: return
        _uiState.update {
            it.copy(
                isConnecting = true,
                connectedDeviceName = target.name,
                statusMessage = "Connecting to ${target.name}…"
            )
        }
        runCatching { router.selectRoute(target) }
            .onFailure { err ->
                Log.w(TAG, "selectRoute failed: ${err.message}")
                _uiState.update { it.copy(isConnecting = false, statusMessage = "Failed to connect") }
            }
    }

    fun disconnect() {
        runCatching {
            castContext?.sessionManager?.endCurrentSession(true)
        }
        runCatching {
            mediaRouter?.unselect(MediaRouter.UNSELECT_REASON_STOPPED)
        }
    }

    fun castTrack(track: TrackEntity, positionMs: Long = 0L, autoPlay: Boolean = true) {
        val session = currentSession ?: return
        val remoteClient = session.remoteMediaClient ?: return
        if (!mediaServer.start()) {
            _uiState.update { it.copy(statusMessage = "Connect to Wi-Fi to cast local tracks") }
            return
        }
        val streamUrl = mediaServer.buildTrackStreamUrl(track)
        if (streamUrl.isNullOrBlank()) {
            _uiState.update { it.copy(statusMessage = "Unable to resolve local Wi-Fi address for Cast") }
            return
        }
        val artUrl = mediaServer.buildTrackArtworkUrl(track)
        val mimeType = LocalCastMediaServer.resolveAudioMimeType(
            container = track.container,
            codec = track.codec,
            filePath = track.filePath,
            contentUri = track.contentUri
        )

        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, track.title.ifBlank { "Unknown Track" })
            putString(MediaMetadata.KEY_ARTIST, track.artist.ifBlank { "Unknown Artist" })
            putString(MediaMetadata.KEY_ALBUM_TITLE, track.album.ifBlank { "Unknown Album" })
            if (!artUrl.isNullOrBlank()) {
                addImage(WebImage(Uri.parse(artUrl)))
            }
        }

        val mediaInfo = MediaInfo.Builder(streamUrl)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setContentType(mimeType)
            .setMetadata(metadata)
            .apply {
                if (track.durationMs > 0L) setStreamDuration(track.durationMs)
            }
            .build()

        val loadRequest = MediaLoadRequestData.Builder()
            .setMediaInfo(mediaInfo)
            .setAutoplay(autoPlay)
            .setCurrentTime(positionMs.coerceAtLeast(0L))
            .build()

        lastLoadedTrackId = track.id
        notifiedFinishForTrackId = -1L
        runCatching {
            remoteClient.load(loadRequest)
            _uiState.update {
                it.copy(
                    isRemotePlaying = autoPlay,
                    remotePositionMs = positionMs.coerceAtLeast(0L),
                    remoteDurationMs = track.durationMs.coerceAtLeast(0L),
                    statusMessage = null
                )
            }
        }.onFailure { err ->
            Log.w(TAG, "Cast load failed: ${err.message}")
            _uiState.update { it.copy(statusMessage = "Cast playback failed") }
        }
    }

    fun play() {
        runCatching { currentSession?.remoteMediaClient?.play() }
        _uiState.update { it.copy(isRemotePlaying = true) }
    }

    fun pause() {
        runCatching { currentSession?.remoteMediaClient?.pause() }
        _uiState.update { it.copy(isRemotePlaying = false) }
    }

    fun togglePlayPause() {
        if (_uiState.value.isRemotePlaying) pause() else play()
    }

    fun seekTo(positionMs: Long) {
        val safePos = positionMs.coerceAtLeast(0L)
        val options = MediaSeekOptions.Builder()
            .setPosition(safePos)
            .build()
        runCatching { currentSession?.remoteMediaClient?.seek(options) }
        _uiState.update { it.copy(remotePositionMs = safePos) }
    }

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        runCatching { currentSession?.setVolume(clamped.toDouble()) }
        _uiState.update { it.copy(remoteVolume = clamped) }
    }

    private fun attachSession(session: CastSession) {
        currentSession?.remoteMediaClient?.unregisterCallback(remoteMediaCallback)
        currentSession = session
        mediaServer.start()
        session.remoteMediaClient?.registerCallback(remoteMediaCallback)
        val deviceName = session.castDevice?.friendlyName?.ifBlank { "Cast Device" } ?: "Cast Device"
        val vol = runCatching { session.volume.toFloat().coerceIn(0f, 1f) }.getOrDefault(1f)
        _uiState.update {
            it.copy(
                isAvailable = true,
                isConnected = true,
                isConnecting = false,
                connectedDeviceName = deviceName,
                remoteVolume = vol,
                statusMessage = null
            )
        }
        mediaRouter?.let { refreshRoutes(it) }
        startProgressPolling()
        bridge?.onCastSessionConnected()
    }

    private fun detachSession(notifyBridge: Boolean) {
        progressJob?.cancel()
        progressJob = null
        val prevState = _uiState.value
        currentSession?.remoteMediaClient?.unregisterCallback(remoteMediaCallback)
        currentSession = null
        lastLoadedTrackId = -1L
        notifiedFinishForTrackId = -1L
        mediaServer.stop()
        _uiState.update {
            it.copy(
                isConnected = false,
                isConnecting = false,
                connectedDeviceName = "",
                isRemotePlaying = false,
                remotePositionMs = 0L,
                remoteDurationMs = 0L,
                statusMessage = null
            )
        }
        mediaRouter?.let { refreshRoutes(it) }
        if (notifyBridge) {
            bridge?.onCastSessionDisconnected(prevState.remotePositionMs, prevState.isRemotePlaying)
        }
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive && currentSession?.isConnected == true) {
                syncRemoteMediaStatus()
                delay(1_000L)
            }
        }
    }

    private fun syncRemoteMediaStatus() {
        val session = currentSession ?: return
        val client = session.remoteMediaClient ?: return
        val status = client.mediaStatus
        val playerState = status?.playerState ?: MediaStatus.PLAYER_STATE_IDLE
        val isPlaying = playerState == MediaStatus.PLAYER_STATE_PLAYING ||
            playerState == MediaStatus.PLAYER_STATE_BUFFERING
        val pos = client.approximateStreamPosition.coerceAtLeast(0L)
        val dur = client.streamDuration.takeIf { it > 0L } ?: _uiState.value.remoteDurationMs
        val vol = runCatching { session.volume.toFloat().coerceIn(0f, 1f) }.getOrDefault(_uiState.value.remoteVolume)

        _uiState.update {
            it.copy(
                isRemotePlaying = isPlaying,
                remotePositionMs = pos,
                remoteDurationMs = dur,
                remoteVolume = vol
            )
        }
        bridge?.onCastRemoteStateChanged(isPlaying, pos, dur)

        if (playerState == MediaStatus.PLAYER_STATE_IDLE &&
            status?.idleReason == MediaStatus.IDLE_REASON_FINISHED &&
            lastLoadedTrackId > 0L &&
            notifiedFinishForTrackId != lastLoadedTrackId
        ) {
            notifiedFinishForTrackId = lastLoadedTrackId
            bridge?.onCastTrackFinished()
        }
    }

    private fun refreshRoutes(router: MediaRouter) {
        val devices = router.routes
            .filter { route ->
                !route.isDefault &&
                    route.isEnabled &&
                    route.matchesSelector(routeSelector)
            }
            .distinctBy { it.id }
            .map { route ->
                CastDeviceItem(
                    routeId = route.id,
                    name = route.name.ifBlank { "Cast Device" },
                    description = route.description?.takeIf { it.isNotBlank() } ?: "Google Cast",
                    isSelected = route.isSelected,
                    isConnecting = route.isConnecting
                )
            }
        _uiState.update { it.copy(availableDevices = devices) }
    }

    companion object {
        private const val TAG = "VinChordCastManager"
    }
}
