package com.vinchord.player.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import kotlin.math.roundToInt
import kotlin.math.pow
import com.vinchord.player.audio.usb.UacVersion
import android.provider.Settings
import android.os.Looper
import android.os.PowerManager
import android.os.Handler
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.database.ContentObserver
import android.content.IntentFilter
import android.content.BroadcastReceiver
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.extractor.ExtractorsFactory
import com.vinchord.player.audio.decoder.AlacAudioRenderer
import com.vinchord.player.audio.decoder.DsdAudioRenderer
import com.vinchord.player.audio.decoder.DsdExtractor
import com.vinchord.player.audio.decoder.DsdRenderPolicy
import com.vinchord.player.audio.driver.DsdOutputMode
import com.vinchord.player.library.CueUriCodec
import com.vinchord.player.audio.orchestrator.AudioPlaybackOrchestrator
import com.vinchord.player.audio.orchestrator.OutputPipelineState
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaLibraryService
import com.vinchord.player.MainActivity
import com.vinchord.player.R
import com.vinchord.player.VinChordApplication
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.driver.DriverVolumeType
import com.vinchord.player.audio.driver.UsbVolumePolicy
import com.vinchord.player.audio.driver.DriverSampleRateMode
import com.vinchord.player.audio.driver.TriStateOption
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.spatial.SpatialCapabilityProbe
import com.vinchord.player.audio.spatial.SpatialAudioDetector
import com.vinchord.player.audio.spatial.SpatialFormatKind
import com.vinchord.player.audio.usb.NativeUsbAudioTransport
import com.vinchord.player.audio.usb.UsbFormatNegotiator
import com.vinchord.player.audio.compatibility.SocFamily
import com.vinchord.player.audio.compatibility.DeviceCompatibilityManager
import com.vinchord.player.audio.usb.UsbOutputStatus
import com.vinchord.player.lyrics.LrcParser
import com.vinchord.player.lyrics.LyricsProviderSettings
import com.vinchord.player.lyrics.LyricsSyncType
import com.vinchord.player.lyrics.ParsedLyrics
import com.vinchord.player.widget.WidgetLyricsLines
import com.vinchord.player.widget.WidgetPlaybackSnapshot
import com.vinchord.player.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import com.vinchord.player.audio.VinChordLogger
import com.vinchord.player.audio.blend.BlendEligibility
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CompletableDeferred
import java.util.concurrent.atomic.AtomicLong

@OptIn(UnstableApi::class)
class VinChordPlaybackService : MediaLibraryService() {

    private var mediaSession: MediaLibrarySession? = null
    @Volatile private var scrobbleTrackId: Long = -1L
    @Volatile private var scrobbleArtist: String = ""
    @Volatile private var scrobbleTitle: String = ""
    @Volatile private var scrobbleAlbum: String = ""
    @Volatile private var scrobbleDurationMs: Long = 0L
    @Volatile private var scrobbleStartElapsedMs: Long = 0L
    private var player: ExoPlayer? = null
    private var primaryDeckA: ExoPlayer? = null
    private var peerDeckB: ExoPlayer? = null
    private val peerDspProcessorB = VinChordDspAudioProcessor()
    private val speakerRateGuardA = SpeakerRateGuardAudioProcessor()
    private val speakerRateGuardB = SpeakerRateGuardAudioProcessor()
    private var audioTrackStallWatchdogJob: Job? = null
    private var widgetLyricsJob: Job? = null
    private var usbHealthClearJob: Job? = null
    @Volatile private var stallWatchdogResetNonce: Long = 0L
    @Volatile private var activeIsDeckB: Boolean = false
    @Volatile private var suppressTransitionSeekUntilMs: Long = 0L
    private var serviceAudioFocusRequest: AudioFocusRequest? = null
    @Volatile private var hasServiceAudioFocus: Boolean = false

    private val serviceAudioFocusListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                hasServiceAudioFocus = false
                serviceScope.launch(Dispatchers.Main.immediate) {
                    pingPongHost?.pauseBothDecks()
                    player?.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                serviceScope.launch(Dispatchers.Main.immediate) {
                    player?.volume = 0.25f
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasServiceAudioFocus = true
                serviceScope.launch(Dispatchers.Main.immediate) {
                    player?.volume = 1.0f
                }
            }
        }
    }

    private fun requestServiceAudioFocusIfNeeded() {
        if (hasServiceAudioFocus) return
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val req = serviceAudioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                PlatformAudioAttributes.Builder()
                    .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
                    .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener(serviceAudioFocusListener, Handler(Looper.getMainLooper()))
            .build()
            .also { serviceAudioFocusRequest = it }
        val granted = am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        hasServiceAudioFocus = granted
    }

    private fun abandonServiceAudioFocus() {
        if (!hasServiceAudioFocus) return
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        serviceAudioFocusRequest?.let { runCatching { am.abandonAudioFocusRequest(it) } }
        hasServiceAudioFocus = false
    }
    @Volatile private var watchdogUsbFallbackActive: Boolean = false
    private var servicePlayerListener: Player.Listener? = null
    private var pingPongHost: PingPongServiceHost? = null

    private fun buildCloudAwareDataSourceFactory(container: com.vinchord.player.di.AppContainer): DataSource.Factory {
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)
        val baseFactory = DefaultDataSource.Factory(this, httpFactory)
        return DataSource.Factory {
            val delegate = baseFactory.createDataSource()
            object : DataSource {
                override fun addTransferListener(transferListener: TransferListener) = delegate.addTransferListener(transferListener)
                override fun open(dataSpec: DataSpec): Long {
                    val uriStr = dataSpec.uri.toString()
                    val extra = container.cloudMusicManager.resolveAuthHeadersForUrl(uriStr)
                    val spec = if (extra.isNotEmpty()) {
                        dataSpec.buildUpon().setHttpRequestHeaders(dataSpec.httpRequestHeaders + extra).build()
                    } else dataSpec
                    return delegate.open(spec)
                }
                override fun read(buffer: ByteArray, offset: Int, length: Int): Int = delegate.read(buffer, offset, length)
                override fun getUri(): Uri? = delegate.uri
                override fun getResponseHeaders(): Map<String, List<String>> = delegate.responseHeaders
                override fun close() = delegate.close()
            }
        }
    }

    @OptIn(UnstableApi::class)
    private fun buildCloudResilientLoadControl(): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                45_000,   // minBufferMs: preload generously so active cloud song survives drops
                240_000,  // maxBufferMs: buffer up to 4 min ahead of current track
                1_500,    // bufferForPlaybackMs: fast start
                3_000     // bufferForPlaybackAfterRebufferMs
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }

    private fun buildPeerDeckB(container: com.vinchord.player.di.AppContainer): ExoPlayer {
        val peerRenderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: AudioSink,
                eventHandler: Handler,
                eventListener: AudioRendererEventListener,
                out: ArrayList<Renderer>
            ) {
                out.add(AlacAudioRenderer(eventHandler, eventListener, audioSink))
                out.add(
                    DsdAudioRenderer(eventHandler, eventListener, audioSink) {
                        DsdRenderPolicy(useDop11 = false, sacdGainDb = 0.0f, lowPassHz = 40_000)
                    }
                )
                super.buildAudioRenderers(
                    context, extensionRendererMode, mediaCodecSelector,
                    enableDecoderFallback, audioSink, eventHandler, eventListener, out
                )
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val peerDelegateSink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(speakerRateGuardB))
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
                return VinChordUsbAudioSink(
                    delegate = peerDelegateSink,
                    isBitPerfectBypass = { peerDspProcessorB.currentConfig().bypassedForBitPerfect },
                    dspProcessor = peerDspProcessorB
                )
            }
        }
        val peerExtractorsFactory = ExtractorsFactory {
            DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setConstantBitrateSeekingAlwaysEnabled(true)
                .createExtractors() + DsdExtractor()
        }
        val peerAttrs = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .setSpatializationBehavior(
                if (lastAppliedSpatialBehavior == C.SPATIALIZATION_BEHAVIOR_NEVER) {
                    C.SPATIALIZATION_BEHAVIOR_NEVER
                } else {
                    C.SPATIALIZATION_BEHAVIOR_AUTO
                }
            )
            .build()
        return ExoPlayer.Builder(this, peerRenderersFactory)
            .setLoadControl(buildCloudResilientLoadControl())
            .setMediaSourceFactory(DefaultMediaSourceFactory(buildCloudAwareDataSourceFactory(container), peerExtractorsFactory))
            .setAudioAttributes(peerAttrs, false) // Peer deck never steals audio focus during overlap
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
    }

    private fun ensurePrimaryDeckActiveForExclusive() {
        val deckA = primaryDeckA ?: return
        val deckB = peerDeckB
        if (activeIsDeckB && deckB != null) {
            val count = deckB.mediaItemCount
            val items = ArrayList<MediaItem>(count)
            for (i in 0 until count) items.add(deckB.getMediaItemAt(i))
            val curIdx = deckB.currentMediaItemIndex.coerceAtLeast(0)
            val curPos = deckB.currentPosition.coerceAtLeast(0L)
            val wasPlaying = deckB.playWhenReady
            val rep = deckB.repeatMode
            val shuf = deckB.shuffleModeEnabled

            servicePlayerListener?.let { deckB.removeListener(it) }
            deckB.pause()
            deckB.volume = 0f

            deckA.repeatMode = rep
            deckA.shuffleModeEnabled = shuf
            deckA.volume = 1.0f
            if (items.isNotEmpty()) {
                deckA.setMediaItems(items, curIdx.coerceIn(0, items.lastIndex), curPos)
                deckA.prepare()
                deckA.playWhenReady = wasPlaying
            }
            activeIsDeckB = false
            player = deckA
            servicePlayerListener?.let { deckA.addListener(it) }
            mediaSession?.setPlayer(deckA)
            VinChordLogger.log("BLEND", "Returned active playback to primary Deck A for Bit-Perfect/USB Exclusive")
        }
        if (deckB != null) {
            runCatching {
                deckB.stop()
                deckB.release()
            }
            peerDeckB = null
            peerDspProcessorB.resetDjMixState()
        }
    }
    private var bitmapLoader: VinChordBitmapLoader? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var heartbeatJob: Job? = null
    private val currentTrackReplayGain = MutableStateFlow(ReplayGainInfo())
    private var lastAutoRequestedUsbDeviceName: String? = null
    private var activeDirectUsbKey: String? = null
    private val cachedUsbReportedRates = java.util.concurrent.ConcurrentHashMap<String, List<Int>>()
    private var pendingUnmuteJob: Job? = null
    private var transientRecoveryJob: Job? = null
    private val transientRecoveryTimestamps = ArrayDeque<Long>()
    private var usbAudioSink: VinChordUsbAudioSink? = null

    /**
     * Resolves the USB DAC's supported sample rates without ever leaking the phone speaker's
     * rates after `snd-usb-audio` detaches in USB Exclusive mode.
     */
    private fun resolveEffectiveUsbRates(
        liveDac: com.vinchord.player.audio.usb.DiscoveredUsbDac,
        route: AudioRouteCapabilities,
        compatMgr: com.vinchord.player.audio.compatibility.DeviceCompatibilityManager
    ): List<Int> {
        val probedUac2 = liveDac.probedUac2RatesHz.filter { it >= 8_000 }.distinct().sorted()
        if (probedUac2.isNotEmpty()) {
            compatMgr.recordVerifiedUac2Rates(liveDac.vendorId, liveDac.productId, probedUac2)
            cachedUsbReportedRates[liveDac.deviceName] = probedUac2
            return probedUac2
        }
        val persistedUac2 = compatMgr.getVerifiedUac2Rates(liveDac.vendorId, liveDac.productId)
        if (persistedUac2.isNotEmpty()) {
            cachedUsbReportedRates[liveDac.deviceName] = persistedUac2
            return persistedUac2
        }
        if (route.isUsb && route.reportedSampleRatesHz.isNotEmpty()) {
            val cleaned = route.reportedSampleRatesHz.filter { it > 0 }.distinct().sorted()
            if (cleaned.isNotEmpty()) {
                cachedUsbReportedRates[liveDac.deviceName] = cleaned
            }
        }
        val descriptorRates = liveDac.capabilities.streamingAltSettings
            .flatMap { it.discreteSampleRatesHz }
            .filter { it > 0 }
        val cached = cachedUsbReportedRates[liveDac.deviceName].orEmpty()
        return (cached + descriptorRates).distinct().sorted()
    }

    /**
     * Builds an ordered candidate rate ladder starting with [primaryRateHz] (bit-perfect first),
     * followed by integer-family step-downs (44.1k or 48k family) and universal safe fallbacks
     * so mixed libraries (8 kHz MP3 -> 384 kHz+ PCM / DSD) play continuously without dropping out.
     */
    private fun buildUsbFallbackRates(
        primaryRateHz: Int,
        knownUsbRates: List<Int>,
        liveDac: com.vinchord.player.audio.usb.DiscoveredUsbDac,
        compatMgr: com.vinchord.player.audio.compatibility.DeviceCompatibilityManager
    ): List<Int> {
        val is441Family = primaryRateHz % 44_100 == 0 || primaryRateHz == 22_050 || primaryRateHz == 11_025
        val familyLadder = if (is441Family) {
            listOf(352_800, 176_400, 88_200, 44_100)
        } else {
            listOf(384_000, 192_000, 96_000, 48_000)
        }
        val crossFamilySafe = if (is441Family) {
            listOf(48_000, 96_000, 192_000)
        } else {
            listOf(44_100, 88_200, 176_400)
        }
        val ordered = LinkedHashSet<Int>()
        if (primaryRateHz > 0) ordered.add(primaryRateHz)
        // Prefer rates at or below primary in the same integer clock family first
        familyLadder.filter { it <= primaryRateHz || primaryRateHz < 44_100 }.forEach { ordered.add(it) }
        // Then any known supported rates from the DAC cache/descriptors
        knownUsbRates.filter { it >= 44_100 }.sortedDescending().forEach { ordered.add(it) }
        // Finally cross-family universal rates
        crossFamilySafe.forEach { ordered.add(it) }
        // Deprioritize rates that repeatedly failed on this exact VID/PID within the 24h window
        val (healthy, recentlyFailed) = ordered.partition {
            !compatMgr.isSampleRateRecentlyFailed(liveDac.vendorId, liveDac.productId, it)
        }
        return healthy + recentlyFailed
    }

    /**
     * Bounded retry loop for clearing the native hardware Feature Unit mute gate once
     * the initial silent filter-flush URBs have been reaped. Stops immediately if paused,
     * inactive, or superseded by a newer USB generation.
     */
    private fun schedulePendingUnmuteRetry(expectedGenId: Long) {
        pendingUnmuteJob?.cancel()
        pendingUnmuteJob = serviceScope.launch(usbControlDispatcher) {
            val delaysMs = longArrayOf(40L, 45L, 60L, 80L, 100L, 150L, 200L, 250L)
            for (waitMs in delaysMs) {
                delay(waitMs)
                if (!NativeUsbAudioTransport.isActive()) break
                if (expectedGenId > 0L && playbackOrchestrator.currentGenerationId() != expectedGenId) break
                val stillPlaying = withContext(Dispatchers.Main.immediate) {
                    player?.playWhenReady == true && player?.playbackState != Player.STATE_ENDED
                }
                if (!stillPlaying) break
                if (NativeUsbAudioTransport.completePendingUnmute()) {
                    break
                }
            }
        }
    }
    private val usbControlDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "vinchord-usb-ctl").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private lateinit var playbackOrchestrator: AudioPlaybackOrchestrator
    private val disconnectHandledForSession = AtomicBoolean(false)
    private val handoffTokenCounter = AtomicLong(0L)
    private val postHandoffRecoveryGate = PostHandoffRecoveryGate()
    private var postHandoffRetryJob: Job? = null
    @Volatile private var handoffUserPlayIntentOverride: Boolean? = null
    @Volatile private var suppressInternalHandoffPlayIntent: Boolean = false
    @Volatile private var currentSelectedDriverLabel: String = "System Default"

    private fun captureBackgroundPowerDiagnostics(contextTag: String): String {
        val pm = runCatching { getSystemService(PowerManager::class.java) }.getOrNull()
        val interactive = pm?.isInteractive
        val deviceIdle = pm?.isDeviceIdleMode
        val p = player
        val onAppLooper = p != null && Looper.myLooper() == p.applicationLooper
        val stateName = if (onAppLooper) {
            when (p?.playbackState) {
                Player.STATE_IDLE -> "IDLE"
                Player.STATE_BUFFERING -> "BUFFERING"
                Player.STATE_READY -> "READY"
                Player.STATE_ENDED -> "ENDED"
                else -> "NONE"
            }
        } else if (p != null) {
            "OFF_THREAD"
        } else {
            "NONE"
        }
        val pwr = if (onAppLooper) p?.playWhenReady else null
        val playing = if (onAppLooper) p?.isPlaying else null
        val usbActive = NativeUsbAudioTransport.isActive()
        val termSt = NativeUsbAudioTransport.getTerminalStatus().name
        val stats = NativeUsbAudioTransport.getDebugStats()
        val summary = "tag=$contextTag wakeMode=WAKE_MODE_LOCAL state=$stateName pwr=$pwr playing=$playing interactive=$interactive doze=$deviceIdle usbActive=$usbActive termSt=$termSt"
        (application as? VinChordApplication)?.container?.audioOutputMonitor?.updateBackgroundDiagnostics(summary)
        VinChordLogger.log("PWR", "$summary | $stats")
        return summary
    }

    private fun handleExclusiveOutputLost(status: UsbOutputStatus, reason: String) {
        val app = application as? VinChordApplication ?: return
        val container = app.container
        // Idempotent on sink: captures frozen Direct USB position once on first transition;
        // subsequent calls preserve frozen position and only permit narrow status upgrade to DEVICE_REMOVED_CONFIRMED.
        usbAudioSink?.markOutputLost(status)
        if (!disconnectHandledForSession.compareAndSet(false, true)) {
            return // Idempotent: ignore duplicate service-level release/pause actions
        }
        postHandoffRetryJob?.cancel()
        postHandoffRecoveryGate.cancel("Terminal exclusive output loss (${status.name})")
        VinChordLogger.log("USB", "Exclusive output lost [${status.name}] — pausing playback immediately ($reason)")
        val userMsg = if (status == UsbOutputStatus.DEVICE_REMOVED_CONFIRMED) {
            "USB DAC disconnected. Playback paused."
        } else {
            reason
        }
        serviceScope.launch(Dispatchers.Main.immediate) {
            captureBackgroundPowerDiagnostics("exclusive_loss_${status.name}")
            player?.playWhenReady = false
            player?.pause()
            container.dspAudioProcessor.setUsbDirectTarget(null)
            container.audioOutputMonitor.updateUsbDisconnectNotice(userMsg)
            container.audioOutputMonitor.updateUsbExclusiveStatus(false, "")
            container.audioOutputMonitor.updateVolumeControlSummary("Default")
        }
        container.audioOutputMonitor.clearDirectUsbDspSummary()
        playbackOrchestrator.requestRelease(
            reason = "${status.name}: $reason",
            targetState = OutputPipelineState.IDLE,
            terminal = true
        ) {
            NativeUsbAudioTransport.stop()
            val td = NativeUsbAudioTransport.getLastTeardownDiagnostics()
            container.usbDacManager.releaseActiveConnection()
            activeDirectUsbKey = null
            container.dspAudioProcessor.setUsbDirectTarget(null)
            usbAudioSink?.setDirectUsbTarget(null)
            activeUsbFeatureUnitId = 0
            lastSyncedVolumePct = -1
            hwVolumeSupportedForSession = false
                            usbSessionStartupCapApplied = false
            container.audioOutputMonitor.clearDirectUsbDspSummary()
            container.audioOutputMonitor.updateHandoffDiagnostics(
                DriverHandoffPhase.FAILED,
                handoffTokenCounter.get(),
                "Terminal exclusive loss (${status.name})",
                td.summary()
            )
        }
        serviceScope.launch {
            delay(5_000L)
            if (container.audioOutputMonitor.usbDisconnectNotice.value == userMsg) {
                container.audioOutputMonitor.updateUsbDisconnectNotice(null)
            }
        }
    }
    private var usbVolumeJob: Job? = null
    private val usbDecodedTrigger = MutableStateFlow(0L)
    private val eqStudioTrigger = MutableStateFlow(0L)
    private val currentSpatialFormatFlow = MutableStateFlow(SpatialFormatKind.NONE)
    @Volatile
    private var lastAppliedSpatialBehavior: Int = C.SPATIALIZATION_BEHAVIOR_AUTO
    @Volatile private var lastDecodedRateHz: Int = 0
    @Volatile private var lastDecodedChannels: Int = 2
    @Volatile private var lastDecodedBits: Int = 0
    @Volatile private var activeUsbFeatureUnitId: Int = 0
    @Volatile private var activeUsbUacVersion: UacVersion = UacVersion.UAC2
    @Volatile private var usbExclusiveSelectedForRoute: Boolean = false
    @Volatile private var latestUsbDriverProfile: AudioDriverProfile = AudioDriverProfile.defaultFor(AudioOutputDriver.USB_EXCLUSIVE)
    @Volatile private var usbSessionStartupCapApplied: Boolean = false
    private var bitPerfectWakeLock: PowerManager.WakeLock? = null

    private fun updateBitPerfectWakeLock(shouldHold: Boolean) {
        runCatching {
            if (shouldHold) {
                val wl = bitPerfectWakeLock ?: (getSystemService(Context.POWER_SERVICE) as? PowerManager)
                    ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "VinChord::BitPerfectAudioWakeLock")
                    ?.apply { setReferenceCounted(false) }
                    ?.also { bitPerfectWakeLock = it }
                if (wl != null) {
                    wl.acquire(4 * 60 * 60 * 1000L)
                }
            } else {
                bitPerfectWakeLock?.let { if (it.isHeld) it.release() }
            }
        }
    }
    @Volatile private var lastSyncedVolumePct: Int = -1
    @Volatile private var hwVolumeSupportedForSession: Boolean = false
    private var volumeReceiver: BroadcastReceiver? = null
    private var volumeObserver: ContentObserver? = null

    private fun readStreamMusicVolumePercent(): Int? {
        val am = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
        val maxVol = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val curVol = am.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVol)
        return ((curVol.toFloat() / maxVol.toFloat()) * 100f).roundToInt().coerceIn(0, 100)
    }

    private fun scheduleUsbVolumeSync(force: Boolean = false) {
        if (!NativeUsbAudioTransport.isActive()) return
        val sysPct = readStreamMusicVolumePercent() ?: 50
        val decision = UsbVolumePolicy.resolveTargetVolumePercent(
            systemPercent = sysPct,
            profile = latestUsbDriverProfile,
            isSessionStart = !usbSessionStartupCapApplied
        )
        if (!force && decision.effectivePercent == lastSyncedVolumePct) return
        usbVolumeJob?.cancel()
        usbVolumeJob = serviceScope.launch(usbControlDispatcher) {
            if (!force) {
                delay(USB_HW_VOLUME_DEBOUNCE_MS)
            }
            syncUsbExclusiveVolume(force = force)
        }
    }

    private fun syncUsbExclusiveVolume(force: Boolean = false) {
        val app = application as? VinChordApplication ?: return
        val monitor = app.container.audioOutputMonitor
        if (!NativeUsbAudioTransport.isActive()) {
            lastSyncedVolumePct = -1
            hwVolumeSupportedForSession = false
                            usbSessionStartupCapApplied = false
            monitor.updateVolumeControlSummary("Default")
            return
        }
        val sysPct = readStreamMusicVolumePercent() ?: 50
        val usbProf = latestUsbDriverProfile
        val decision = UsbVolumePolicy.resolveTargetVolumePercent(
            systemPercent = sysPct,
            profile = usbProf,
            isSessionStart = !usbSessionStartupCapApplied
        )
        val pct = decision.effectivePercent
        if (!force && pct == lastSyncedVolumePct) return
        usbSessionStartupCapApplied = true
        if (decision.capApplied) {
            VinChordLogger.log("VOL", "Safe USB startup cap applied -> $pct% (cap=${usbProf.safeStartupCapPercent}%)")
        }
        val modeTag = if (decision.isFineMode) "Fine 100-Step" else "USB"
        val capTag = if (decision.capApplied) " · Safe Cap" else ""
        val fuId = activeUsbFeatureUnitId
        val allowHw = usbProf.volumeType != DriverVolumeType.SOFTWARE && fuId > 0
        val hwOk = allowHw && NativeUsbAudioTransport.setHardwareVolume(fuId, activeUsbUacVersion, pct)
        if (hwOk) {
            hwVolumeSupportedForSession = true
            lastSyncedVolumePct = pct
            NativeUsbAudioTransport.setSoftwareGain(1.0f)
            monitor.updateVolumeControlSummary("$modeTag HW Volume ($pct% · ${decision.formatDbLabel()}$capTag)")
            VinChordLogger.log("VOL", "HW USB volume -> $pct% (fu=$fuId, fine=${decision.isFineMode})")
        } else if (allowHw && hwVolumeSupportedForSession) {
            // Never stack software attenuation on top of active hardware USB volume (prevents double-attenuation silence)
            NativeUsbAudioTransport.setSoftwareGain(1.0f)
            VinChordLogger.log("VOL", "HW USB volume transient miss ($pct%) — keeping HW mode")
        } else {
            lastSyncedVolumePct = pct
            val gain = if (pct == 0) 0f else if (pct >= 100) 1f else 10f.pow(((pct - 100) * 0.45f) / 20f)
            NativeUsbAudioTransport.setSoftwareGain(gain)
            monitor.updateVolumeControlSummary(
                if (pct >= 100) "$modeTag SW Volume (100% · Unity)" else "$modeTag SW Volume ($pct% · ${decision.formatDbLabel()}$capTag)"
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()

        val app = application as VinChordApplication
        val container = app.container

        val audioAttributes = AudioAttributes.Builder()
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .setUsage(C.USAGE_MEDIA)
            .setSpatializationBehavior(C.SPATIALIZATION_BEHAVIOR_AUTO)
            .build()

        val isMediaTekHost = container.deviceCompatibilityManager.hostProfile.socFamily == SocFamily.MEDIATEK
        val rebootBlock = container.usbExclusiveSafetyGuard.checkRebootBreakerOnStartup()
        if (rebootBlock != null) {
            VinChordLogger.log("USB", "Reboot breaker tripped: ${rebootBlock.reason}")
            serviceScope.launch(Dispatchers.IO) {
                runCatching {
                    container.preferencesRepository.setRouteDriver(AudioRouteKind.USB_DAC, AudioOutputDriver.HI_RES)
                }
            }
            container.audioOutputMonitor.updateUsbDisconnectNotice(rebootBlock.reason)
        }
        if (isMediaTekHost && container.deviceCompatibilityManager.consumeInterruptedUsbConfigureFlag()) {
            VinChordLogger.log("USB", "Detected interrupted USB Exclusive configure on MediaTek — downgrading USB DAC route to Safe Hi-Res")
            serviceScope.launch(Dispatchers.IO) {
                runCatching {
                    container.preferencesRepository.setRouteDriver(AudioRouteKind.USB_DAC, AudioOutputDriver.HI_RES)
                }
            }
            container.audioOutputMonitor.updateUsbDisconnectNotice(
                "Direct USB was interrupted by your device's USB driver — switched to Safe Hi-Res mode to prevent restarts."
            )
        }
        playbackOrchestrator = AudioPlaybackOrchestrator(
            scope = serviceScope,
            controlDispatcher = usbControlDispatcher,
            coalesceDelayMs = if (isMediaTekHost) 300L else 150L
        )

        val renderersFactory = object : DefaultRenderersFactory(this) {
            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: AudioSink,
                eventHandler: Handler,
                eventListener: AudioRendererEventListener,
                out: ArrayList<Renderer>
            ) {
                out.add(AlacAudioRenderer(eventHandler, eventListener, audioSink))
                out.add(
                    DsdAudioRenderer(eventHandler, eventListener, audioSink) { dsdRateHz ->
                        val prof = latestUsbDriverProfile
                        val isUsbExcl = NativeUsbAudioTransport.isActive()
                        val isBypass = container.dspAudioProcessor.currentConfig().bypassedForBitPerfect
                        val dopCarrierHz = dsdRateHz / 16
                        val dacSupportsDopRate = container.usbDacManager.discoveredDac.value
                            ?.capabilities
                            ?.streamingAltSettings
                            ?.any { it.supportsRate(dopCarrierHz) && it.subslotSizeBytes >= 3 } == true
                        // DoP v1.1 requires bit-exact 0x05/0xFA markers — never engage if SW volume < 100% is attenuating PCM
                        val dopGainSafe = hwVolumeSupportedForSession || lastSyncedVolumePct >= 100 || lastSyncedVolumePct < 0
                        val useDop = when (prof.dsdOutputMode) {
                            DsdOutputMode.PCM_64BIT -> false
                            // Only send raw DoP v1.1 markers when explicitly requested by the user for a confirmed DSD DAC;
                            // AUTO_DOP_OR_PCM uses the 2-stage 64-bit PCM decimator so PCM-only USB dongles (e.g. CX31993) never play DoP static.
                            DsdOutputMode.DOP_PREFERRED -> isUsbExcl && isBypass && dacSupportsDopRate && dopGainSafe
                            DsdOutputMode.AUTO_DOP_OR_PCM -> false
                        }
                        DsdRenderPolicy(
                            useDop11 = useDop,
                            sacdGainDb = if (prof.dsdSacdGain6Db) 6.0f else 0.0f,
                            lowPassHz = 40_000
                        )
                    }
                )
                super.buildAudioRenderers(
                    context,
                    extensionRendererMode,
                    mediaCodecSelector,
                    enableDecoderFallback,
                    audioSink,
                    eventHandler,
                    eventListener,
                    out
                )
            }

            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val initialRoute = container.audioOutputMonitor.status.value.route
                speakerRateGuardA.updateRoute(initialRoute.routeKind, initialRoute.reportedSampleRatesHz)
                speakerRateGuardB.updateRoute(initialRoute.routeKind, initialRoute.reportedSampleRatesHz)
                val delegateSink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(speakerRateGuardA))
                    .setEnableFloatOutput(true)
                    .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
                    .build()
                return VinChordUsbAudioSink(
                    delegate = delegateSink,
                    isBitPerfectBypass = { container.dspAudioProcessor.currentConfig().bypassedForBitPerfect },
                    dspProcessor = container.dspAudioProcessor,
                    onDecodedFormatChanged = { rateHz, ch, bits ->
                        lastDecodedRateHz = rateHz
                        lastDecodedChannels = ch
                        if (bits > 0) lastDecodedBits = bits
                        val prev = container.audioOutputMonitor.status.value.sourceFormat
                        val targetRateMismatch = usbAudioSink?.isDirectUsbEngaged() == false ||
                            (activeDirectUsbKey != null && !activeDirectUsbKey!!.contains("|$rateHz|"))
                        if (prev.sampleRateHz != rateHz || prev.channelCount != ch || targetRateMismatch) {
                            VinChordLogger.log("SINK", "Decoded format -> ${rateHz}Hz ${bits}b ${ch}ch")
                            container.audioOutputMonitor.updateSourceFormat(
                                prev.copy(
                                    sampleRateHz = rateHz,
                                    channelCount = ch,
                                    bitDepth = if (prev.bitDepth > 0 && prev.sampleRateHz == rateHz) prev.bitDepth else bits
                                )
                            )
                            usbDecodedTrigger.value = usbDecodedTrigger.value + 1L
                        }
                    },
                    onFallbackRequested = { reason ->
                        VinChordLogger.log("USB", "Sink requested clean fallback: $reason")
                        playbackOrchestrator.requestRelease(
                            reason = reason,
                            targetState = OutputPipelineState.FALLBACK
                        ) {
                            NativeUsbAudioTransport.stop()
                            container.usbDacManager.releaseActiveConnection()
                            activeDirectUsbKey = null
                            container.dspAudioProcessor.setUsbDirectTarget(null)
                            usbAudioSink?.setDirectUsbTarget(null)
                            activeUsbFeatureUnitId = 0
                            lastSyncedVolumePct = -1
                            hwVolumeSupportedForSession = false
                            usbSessionStartupCapApplied = false
                            container.audioOutputMonitor.updateVolumeControlSummary("Default")
                            container.audioOutputMonitor.updateUsbExclusiveStatus(false, "")
                        }
                    },
                    onExclusiveOutputLost = { status, reason ->
                        handleExclusiveOutputLost(status, reason)
                    }
                ).also { usbAudioSink = it }
            }
        }

        val dsdAwareExtractorsFactory = ExtractorsFactory {
            DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
                .setConstantBitrateSeekingAlwaysEnabled(true)
                .createExtractors() + DsdExtractor()
        }
        val exoPlayer = ExoPlayer.Builder(this, renderersFactory)
            .setLoadControl(buildCloudResilientLoadControl())
            .setMediaSourceFactory(DefaultMediaSourceFactory(buildCloudAwareDataSourceFactory(container), dsdAwareExtractorsFactory))
            .setAudioAttributes(audioAttributes, false)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        exoPlayer.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioTrackInitialized(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                val tok = handoffTokenCounter.get()
                val info = "${audioTrackConfig.sampleRate}Hz enc=${audioTrackConfig.encoding} chMask=${audioTrackConfig.channelConfig}"
                VinChordLogger.log("TRACK", "AudioTrack initialized tok=$tok ts=${eventTime.realtimeMs} ($info)")
                container.audioOutputMonitor.updateAudioTrackDiagnostics(true, info, tok)
            }

            override fun onAudioTrackReleased(
                eventTime: AnalyticsListener.EventTime,
                audioTrackConfig: AudioSink.AudioTrackConfig
            ) {
                val tok = handoffTokenCounter.get()
                VinChordLogger.log("TRACK", "AudioTrack released tok=$tok ts=${eventTime.realtimeMs}")
                container.audioOutputMonitor.updateAudioTrackDiagnostics(false, "released", tok)
            }

            override fun onAudioSinkError(
                eventTime: AnalyticsListener.EventTime,
                audioSinkError: Exception
            ) {
                val tok = handoffTokenCounter.get()
                VinChordLogger.log("TRACK", "AudioSink error tok=$tok: ${audioSinkError::class.java.simpleName}: ${audioSinkError.message}")
                container.audioOutputMonitor.recordAudioSinkError()
                container.audioOutputMonitor.updateAudioTrackDiagnostics(false, "error: ${audioSinkError.message ?: audioSinkError::class.java.simpleName}", tok)
            }
        })

        val crashFallback = container.driverWatchdog.consumeCrashFallbackIfAny()
        if (crashFallback != null) {
            if (crashFallback.isUsbRoute && crashFallback.fallbackDriver != AudioOutputDriver.USB_EXCLUSIVE) {
                watchdogUsbFallbackActive = true
            }
            VinChordLogger.log("WATCHDOG", "Crash recovery: ${crashFallback.reason}")
            serviceScope.launch {
                if (crashFallback.isUsbRoute) {
                    container.preferencesRepository.setRouteDriver(AudioRouteKind.USB_DAC, crashFallback.fallbackDriver)
                } else {
                    container.preferencesRepository.setRouteDriver(AudioRouteKind.WIRED_HEADSET, crashFallback.fallbackDriver)
                    container.preferencesRepository.setRouteDriver(AudioRouteKind.BUILTIN_SPEAKER, crashFallback.fallbackDriver)
                }
                container.preferencesRepository.setAudioOutputMode(AudioOutputMode.SYSTEM_DEFAULT)
            }
        }
        container.audioOutputMonitor.start()
        container.usbDacManager.onDacDisconnected = { reason ->
            if (activeDirectUsbKey != null || NativeUsbAudioTransport.isActive() || usbExclusiveSelectedForRoute) {
                handleExclusiveOutputLost(UsbOutputStatus.DEVICE_REMOVED_CONFIRMED, reason)
            }
        }
        container.usbDacManager.onDacReconnected = { dac ->
            disconnectHandledForSession.set(false)
            playbackOrchestrator.allowNewSession()
            playbackOrchestrator.resetCircuitBreaker()
            // Keep outputLossHold active until verified configure succeeds; keep playback PAUSED until user presses Play
            serviceScope.launch(Dispatchers.Main.immediate) {
                container.audioOutputMonitor.updateUsbDisconnectNotice("USB DAC reconnected (${dac.productName}). Press Play to resume.")
            }
            serviceScope.launch {
                delay(4_500L)
                if (container.audioOutputMonitor.usbDisconnectNotice.value?.startsWith("USB DAC reconnected") == true) {
                    container.audioOutputMonitor.updateUsbDisconnectNotice(null)
                }
            }
        }
        container.usbDacManager.onDifferentDacAttached = { dac ->
            postHandoffRetryJob?.cancel()
            postHandoffRecoveryGate.cancel("Different USB DAC attached (${dac.productName})")
            // Do NOT clear hold or impersonate the previously disconnected DAC
            serviceScope.launch(Dispatchers.Main.immediate) {
                container.audioOutputMonitor.updateUsbDisconnectNotice("Different USB DAC detected (${dac.productName}). Select it in Audio Settings to switch.")
            }
        }
        container.usbDacManager.start()
        val vReceiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val streamType = intent?.getIntExtra("android.media.EXTRA_VOLUME_STREAM_TYPE", -1) ?: -1
                if (streamType == -1 || streamType == AudioManager.STREAM_MUSIC) {
                    scheduleUsbVolumeSync(force = false)
                }
            }
        }
        volumeReceiver = vReceiver
        val volFilter = IntentFilter("android.media.VOLUME_CHANGED_ACTION")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(vReceiver, volFilter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(vReceiver, volFilter)
        }
        val vObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                scheduleUsbVolumeSync(force = false)
            }
        }
        volumeObserver = vObserver
        runCatching {
            contentResolver.registerContentObserver(Settings.System.CONTENT_URI, true, vObserver)
        }
        serviceScope.launch {
            container.usbDacManager.discoveredDac.collect { dac ->
                if (dac == null) {
                    lastAutoRequestedUsbDeviceName = null
                    playbackOrchestrator.resetCircuitBreaker()
                } else if (usbExclusiveSelectedForRoute &&
                    !dac.hasPermission &&
                    !dac.userDeclinedPermission &&
                    lastAutoRequestedUsbDeviceName != dac.deviceName
                ) {
                    lastAutoRequestedUsbDeviceName = dac.deviceName
                    container.usbDacManager.requestPermissionForActiveDac(userInitiated = false)
                }
                container.audioOutputMonitor.updateUsbDacTelemetry(dac)
            }
        }
        exoPlayer.addAnalyticsListener(object : AnalyticsListener {
            override fun onAudioUnderrun(
                eventTime: AnalyticsListener.EventTime,
                bufferSize: Int,
                bufferSizeMs: Long,
                elapsedSinceLastFeedMs: Long
            ) {
                container.audioOutputMonitor.recordUnderrun()
            }
        })

        primaryDeckA = exoPlayer
        player = exoPlayer

        val host = object : PingPongServiceHost {
            override fun getActiveDeck(): ExoPlayer? = player

            override fun getOrCreateStandbyDeck(): ExoPlayer? {
                val activeCfg = container.dspAudioProcessor.currentConfig()
                if (NativeUsbAudioTransport.isActive() || activeCfg.bypassedForBitPerfect || activeCfg.bypassedForSpatial) {
                    return null
                }
                return if (activeIsDeckB) {
                    primaryDeckA
                } else {
                    peerDeckB ?: buildPeerDeckB(container).also { peerDeckB = it }
                }
            }

            override fun getActiveDspProcessor(): VinChordDspAudioProcessor =
                if (activeIsDeckB) peerDspProcessorB else container.dspAudioProcessor

            override fun getStandbyDspProcessor(): VinChordDspAudioProcessor =
                if (activeIsDeckB) container.dspAudioProcessor else peerDspProcessorB

            override fun syncStandbyDspConfigFromActive() {
                val activeCfg = getActiveDspProcessor().currentConfig()
                val standby = getStandbyDspProcessor()
                val curStandby = standby.currentConfig()
                standby.updateConfig(
                    activeCfg.copy(
                        djLowGain = curStandby.djLowGain,
                        djMidGain = curStandby.djMidGain,
                        djHighGain = curStandby.djHighGain,
                        djFilterCutoff = curStandby.djFilterCutoff,
                        djDeckGain = curStandby.djDeckGain
                    )
                )
            }

            override fun promoteStandbyToActiveMidBlend(newActive: ExoPlayer, oldActive: ExoPlayer) {
                if (newActive === oldActive) return
                suppressTransitionSeekUntilMs = android.os.SystemClock.elapsedRealtime() + 2_500L
                servicePlayerListener?.let { oldActive.removeListener(it) }
                activeIsDeckB = (newActive === peerDeckB)
                player = newActive
                servicePlayerListener?.let { newActive.addListener(it) }
                mediaSession?.setPlayer(newActive)
                if (container.equalizerEngine.state.value.enabled && newActive.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
                    container.equalizerEngine.attachToSession(newActive.audioSessionId)
                }
                val newItem = newActive.currentMediaItem
                servicePlayerListener?.onMediaItemTransition(
                    newItem,
                    Player.MEDIA_ITEM_TRANSITION_REASON_AUTO
                )
                VinChordLogger.log(
                    "BLEND",
                    "Ping-Pong midpoint swap -> dominant=${if (activeIsDeckB) "DeckB" else "DeckA"} trackId=${newItem?.mediaId} elapsed=${newActive.currentPosition}ms"
                )
            }

            override fun finalizeOutgoingFadeOut(oldActive: ExoPlayer) {
                if (oldActive === player) return
                oldActive.volume = 0f
                oldActive.pause()
                oldActive.stop()
                oldActive.clearMediaItems()
                oldActive.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
                container.dspAudioProcessor.resetDjMixState()
                peerDspProcessorB.resetDjMixState()
            }

            override fun commitPingPongSwap(newActive: ExoPlayer, oldActive: ExoPlayer) {
                promoteStandbyToActiveMidBlend(newActive, oldActive)
                finalizeOutgoingFadeOut(oldActive)
                newActive.volume = 1.0f
            }

            override fun pauseBothDecks() {
                primaryDeckA?.let {
                    it.pause()
                    it.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
                }
                peerDeckB?.let {
                    it.pause()
                    it.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
                }
                container.dspAudioProcessor.resetDjMixState()
                peerDspProcessorB.resetDjMixState()
            }

            override fun pauseStandbyDeck() {
                val standby = if (activeIsDeckB) primaryDeckA else peerDeckB
                standby?.let {
                    it.volume = 0f
                    it.pause()
                    it.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
                }
            }

            override fun releaseStandbyDeck() {
                if (!activeIsDeckB) {
                    peerDeckB?.let {
                        runCatching {
                            it.stop()
                            it.release()
                        }
                    }
                    peerDeckB = null
                    peerDspProcessorB.resetDjMixState()
                } else {
                    primaryDeckA?.let {
                        it.volume = 0f
                        it.pause()
                    }
                }
            }
        }
        pingPongHost = host
        container.pingPongBridge.attachHost(host)

        val sessionActivityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val artLoader = VinChordBitmapLoader(applicationContext)
        bitmapLoader = artLoader

        val libraryCallback = VinChordMediaLibraryCallback(
            database = container.database,
            preferencesRepository = container.preferencesRepository,
            scope = serviceScope
        )

        mediaSession = MediaLibrarySession.Builder(this, exoPlayer, libraryCallback)
            .setSessionActivity(sessionActivityIntent)
            .setBitmapLoader(artLoader)
            .build()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(NOTIFICATION_CHANNEL_ID)
            .setChannelName(R.string.notification_channel_name)
            .build()
            .apply {
                setSmallIcon(R.drawable.ic_stat_vinyl)
            }
        setMediaNotificationProvider(notificationProvider)

        val mainListener = object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                container.equalizerEngine.attachToSession(audioSessionId)
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                val prevId = scrobbleTrackId
                if (prevId > 0L && scrobbleStartElapsedMs > 0L) {
                    val elapsed = (android.os.SystemClock.elapsedRealtime() - scrobbleStartElapsedMs).coerceAtLeast(0L)
                    container.scrobbleManager.recordTrackCompletion(
                        artist = scrobbleArtist,
                        title = scrobbleTitle,
                        album = scrobbleAlbum,
                        playedMs = elapsed,
                        durationMs = scrobbleDurationMs
                    )
                }
                val nextTrackId = mediaItem?.mediaId?.toLongOrNull() ?: -1L
                val nextMeta = mediaItem?.mediaMetadata
                scrobbleTrackId = nextTrackId
                scrobbleArtist = nextMeta?.artist?.toString().orEmpty()
                scrobbleTitle = nextMeta?.title?.toString().orEmpty()
                scrobbleAlbum = nextMeta?.albumTitle?.toString().orEmpty()
                scrobbleDurationMs = nextMeta?.durationMs ?: (player ?: exoPlayer).duration.coerceAtLeast(0L)
                scrobbleStartElapsedMs = android.os.SystemClock.elapsedRealtime()
                if (nextTrackId > 0L && scrobbleTitle.isNotBlank()) {
                    container.scrobbleManager.sendNowPlaying(
                        artist = scrobbleArtist,
                        title = scrobbleTitle,
                        album = scrobbleAlbum,
                        durationMs = scrobbleDurationMs
                    )
                }
                serviceScope.launch(Dispatchers.IO) {
                    val curSettings = container.preferencesRepository.settingsFlow.first()
                    val blendCfg = curSettings.blendSettings
                    val isUsbExcl = NativeUsbAudioTransport.isActive()
                    val isBp = curSettings.globalStrictBitPerfect || isUsbExcl
                    if (!isBp && blendCfg.enabled) {
                        val curId = mediaItem?.mediaId?.toLongOrNull()
                        val curTrack = curId?.let { container.database.trackDao().getById(it) }
                        if (curTrack != null) {
                            container.autoMixEngine.prefetchTrackAnalysis(curTrack)
                        }
                    }
                }
                val trackId = mediaItem?.mediaId?.toLongOrNull()
                val snapshot = captureMainThreadSnapshot(player ?: exoPlayer)
                serviceScope.launch(Dispatchers.IO) {
                    val track = trackId?.let { container.database.trackDao().getById(it) }
                    container.analyticsEngine.onTrackChanged(track, snapshot.isPlaying)
                    if (track != null) {
                        container.audioOutputMonitor.updateSourceFormat(
                            AudioSourceFormat(
                                container = track.container,
                                codec = track.codec,
                                sampleRateHz = track.sampleRateHz,
                                bitDepth = track.bitDepth,
                                channelCount = track.channelCount,
                                bitrateKbps = track.bitrateKbps
                            )
                        )
                        val rg = runCatching {
                            ReplayGainReader.read(applicationContext, Uri.parse(CueUriCodec.stripFragment(track.contentUri)))
                        }.getOrDefault(ReplayGainInfo())
                        currentTrackReplayGain.value = rg
                    } else {
                        currentTrackReplayGain.value = ReplayGainInfo()
                    }
                    WidgetUpdater.updateAll(
                        applicationContext,
                        snapshot.copy(
                            trackId = track?.id ?: snapshot.trackId,
                            isFavourite = track?.isFavourite == true,
                            artworkUri = track?.displaySleeveUri?.ifBlank { snapshot.artworkUri } ?: snapshot.artworkUri,
                            durationMs = track?.durationMs?.takeIf { it > 0L } ?: snapshot.durationMs,
                            formatLabel = buildWidgetFormatLabel(track, container.audioOutputMonitor.status.value.sourceFormat)
                        )
                    )
                    syncLiveLyricsWidgetState(player ?: exoPlayer, container, forceRefresh = true)
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (playWhenReady) {
                    if (audioTrackStallWatchdogJob?.isActive != true) {
                        startAudioTrackStallWatchdog(exoPlayer, container.audioOutputMonitor)
                    }
                } else {
                    audioTrackStallWatchdogJob?.cancel()
                    audioTrackStallWatchdogJob = null
                }
                if (!suppressInternalHandoffPlayIntent &&
                    usbAudioSink?.isDriverHandoffHeld() == true &&
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                ) {
                    handoffUserPlayIntentOverride = playWhenReady
                }
                if (!suppressInternalHandoffPlayIntent &&
                    !playWhenReady &&
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                ) {
                    postHandoffRetryJob?.cancel()
                    postHandoffRecoveryGate.cancel("User paused playback")
                }
                if (playWhenReady && usbAudioSink?.isDisconnectHeld() == true) {
                    val lossStatus = usbAudioSink?.lastOutputLossStatus()
                    val dacStillAttached = container.usbDacManager.discoveredDac.value != null
                    if (lossStatus != UsbOutputStatus.DEVICE_REMOVED_CONFIRMED && dacStillAttached) {
                        // Non-removal endpoint hiccup while same DAC is still attached:
                        // let explicit user Play trigger a fresh USB session reconfigure (never speaker fallback).
                        VinChordLogger.log("USB", "User pressed Play after ${lossStatus?.name} — attempting clean USB session recovery")
                        disconnectHandledForSession.set(false)
                        playbackOrchestrator.allowNewSession()
                        playbackOrchestrator.resetCircuitBreaker()
                        usbDecodedTrigger.value += 1L
                    } else {
                        (player ?: exoPlayer).playWhenReady = false
                        (player ?: exoPlayer).pause()
                        container.audioOutputMonitor.updateUsbDisconnectNotice(
                            "USB DAC disconnected — reconnect or choose another output."
                        )
                    }
                }
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    stallWatchdogResetNonce += 1L
                    container.analyticsEngine.onUserSeeked()
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) {
                    requestServiceAudioFocusIfNeeded()
                    if (audioTrackStallWatchdogJob?.isActive != true) {
                        startAudioTrackStallWatchdog(exoPlayer, container.audioOutputMonitor)
                    }
                } else if ((player ?: exoPlayer).playWhenReady != true) {
                    audioTrackStallWatchdogJob?.cancel()
                    audioTrackStallWatchdogJob = null
                }
                if (isPlaying && usbAudioSink?.isDisconnectHeld() == true) {
                    (player ?: exoPlayer).playWhenReady = false
                    (player ?: exoPlayer).pause()
                    container.audioOutputMonitor.updateUsbDisconnectNotice(
                        "USB DAC disconnected — reconnect or choose another output."
                    )
                    return
                }
                if (isPlaying && NativeUsbAudioTransport.isActive()) {
                    val activeGen = playbackOrchestrator.currentGenerationId()
                    serviceScope.launch(usbControlDispatcher) {
                        NativeUsbAudioTransport.setPaused(false)
                    }
                    schedulePendingUnmuteRetry(activeGen)
                }
                container.analyticsEngine.onIsPlayingChanged(isPlaying)
                if (!isPlaying) {
                    serviceScope.launch(Dispatchers.IO) {
                        val s = container.preferencesRepository.settingsFlow.first()
                        val usbProf = s.profileForDriver(AudioOutputDriver.USB_EXCLUSIVE)
                        if (usbProf.releaseUsbWhilePaused && NativeUsbAudioTransport.isActive()) {
                            playbackOrchestrator.requestRelease("Released USB DAC while paused") {
                                activeDirectUsbKey = null
                                usbAudioSink?.setDirectUsbTarget(null)
                                container.dspAudioProcessor.setUsbDirectTarget(null)
                                NativeUsbAudioTransport.stop()
                                container.usbDacManager.releaseActiveConnection()
                            }
                        }
                    }
                }
                val trackId = (player ?: exoPlayer).currentMediaItem?.mediaId?.toLongOrNull()
                val pos = (player ?: exoPlayer).currentPosition.coerceAtLeast(0L)
                val snapshot = captureMainThreadSnapshot(player ?: exoPlayer)
                val liveFmt = (player ?: exoPlayer).audioFormat
                serviceScope.launch(Dispatchers.IO) {
                    val track = trackId?.let { container.database.trackDao().getById(it) }
                    if (track != null || liveFmt != null) {
                        val cur = container.audioOutputMonitor.status.value.sourceFormat
                        val sr = when {
                            liveFmt != null && liveFmt.sampleRate > 0 -> liveFmt.sampleRate
                            track != null && track.sampleRateHz > 0 -> track.sampleRateHz
                            else -> cur.sampleRateHz
                        }
                        val ch = when {
                            liveFmt != null && liveFmt.channelCount > 0 -> liveFmt.channelCount
                            track != null && track.channelCount > 0 -> track.channelCount
                            else -> cur.channelCount
                        }
                        val bits = when (liveFmt?.pcmEncoding) {
                            C.ENCODING_PCM_8BIT -> 8
                            C.ENCODING_PCM_16BIT -> 16
                            C.ENCODING_PCM_24BIT -> 24
                            C.ENCODING_PCM_32BIT -> 32
                            C.ENCODING_PCM_FLOAT -> 32
                            else -> track?.bitDepth?.takeIf { it > 0 } ?: cur.bitDepth
                        }
                        container.audioOutputMonitor.updateSourceFormat(
                            AudioSourceFormat(
                                container = track?.container?.ifBlank { cur.container } ?: cur.container,
                                codec = liveFmt?.sampleMimeType?.substringAfter('/')?.uppercase()
                                    ?: track?.codec?.ifBlank { cur.codec } ?: cur.codec,
                                sampleRateHz = sr,
                                bitDepth = bits,
                                channelCount = ch,
                                bitrateKbps = track?.bitrateKbps ?: cur.bitrateKbps
                            )
                        )
                    }
                    WidgetUpdater.updateAll(
                        applicationContext,
                        snapshot.copy(
                            trackId = track?.id ?: snapshot.trackId,
                            isFavourite = track?.isFavourite == true,
                            artworkUri = track?.displaySleeveUri?.ifBlank { snapshot.artworkUri } ?: snapshot.artworkUri,
                            durationMs = track?.durationMs?.takeIf { it > 0L } ?: snapshot.durationMs,
                            formatLabel = buildWidgetFormatLabel(track, container.audioOutputMonitor.status.value.sourceFormat)
                        )
                    )
                    syncLiveLyricsWidgetState(player ?: exoPlayer, container, forceRefresh = true)
                    if (trackId != null) {
                        container.preferencesRepository.savePlaybackCheckpoint(trackId, pos)
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                val fmt = (player ?: exoPlayer).audioFormat ?: return
                currentSpatialFormatFlow.value = SpatialAudioDetector.detectFromMedia3Format(
                    sampleMimeType = fmt.sampleMimeType,
                    codecs = fmt.codecs,
                    channelCount = fmt.channelCount
                )
                val current = container.audioOutputMonitor.status.value.sourceFormat
                val decodedBits = when (fmt.pcmEncoding) {
                    C.ENCODING_PCM_8BIT -> 8
                    C.ENCODING_PCM_16BIT -> 16
                    C.ENCODING_PCM_24BIT -> 24
                    C.ENCODING_PCM_32BIT -> 32
                    C.ENCODING_PCM_FLOAT -> 32
                    else -> current.bitDepth
                }
                container.audioOutputMonitor.updateSourceFormat(
                    current.copy(
                        codec = fmt.sampleMimeType?.substringAfter('/')?.uppercase() ?: current.codec,
                        sampleRateHz = if (fmt.sampleRate > 0) fmt.sampleRate else current.sampleRateHz,
                        bitDepth = if (decodedBits > 0) decodedBits else current.bitDepth,
                        channelCount = if (fmt.channelCount > 0) fmt.channelCount else current.channelCount
                    )
                )
            }

            override fun onPlayerError(error: PlaybackException) {
                val causes = generateSequence<Throwable>(error) { it.cause }.take(6).toList()
                val causeNames = causes.map { it::class.java.simpleName }
                val causeChain = causes.joinToString(" -> ") { "${it::class.java.simpleName}(${it.message ?: ""})" }
                val stackSnippet = error.stackTrace.take(5).joinToString(" | ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                val category = PlaybackErrorClassifier.classify(error.errorCode, causeNames)
                val dac = container.usbDacManager.discoveredDac.value
                val tok = usbAudioSink?.currentHandoffToken() ?: handoffTokenCounter.get()
                val phase = usbAudioSink?.currentHandoffPhase()?.name ?: "NONE"
                VinChordLogger.log(
                    "ERROR",
                    "PlayerError cat=${category.name} code=${error.errorCode}(${error.errorCodeName}) cls=${error::class.java.simpleName} msg=${error.message} itemIdx=${(player ?: exoPlayer).currentMediaItemIndex} itemId=${(player ?: exoPlayer).currentMediaItem?.mediaId} posMs=${(player ?: exoPlayer).currentPosition} pwr=${(player ?: exoPlayer).playWhenReady} state=${(player ?: exoPlayer).playbackState} drv=$currentSelectedDriverLabel dac=${dac?.productName ?: "none"} handoffTok=$tok phase=$phase | causes=$causeChain | stack=$stackSnippet"
                )
                container.audioOutputMonitor.recordPlaybackError(category)

                val decision = postHandoffRecoveryGate.tryConsumeRetry(
                    category = category,
                    nowMs = android.os.SystemClock.elapsedRealtime(),
                    currentDacKey = dac?.deviceName,
                    isUsbRouteSelected = !usbExclusiveSelectedForRoute,
                    outputLossHeld = usbAudioSink?.isDisconnectHeld() == true,
                    userIntendsPlayback = (player ?: exoPlayer).playWhenReady,
                    latestHandoffToken = handoffTokenCounter.get()
                )
                if (decision.shouldRetry) {
                    VinChordLogger.log("USB", "Scheduling one-shot post-handoff AudioTrack recovery tok=${decision.token} in ${postHandoffRecoveryGate.retryDelayMs}ms (cat=${category.name})")
                    postHandoffRetryJob?.cancel()
                    postHandoffRetryJob = serviceScope.launch {
                        delay(postHandoffRecoveryGate.retryDelayMs)
                        val stillDac = container.usbDacManager.discoveredDac.value
                        if (stillDac == null ||
                            stillDac.deviceName != dac?.deviceName ||
                            usbExclusiveSelectedForRoute ||
                            usbAudioSink?.isDisconnectHeld() == true ||
                            handoffTokenCounter.get() != decision.token
                        ) {
                            VinChordLogger.log("USB", "Cancelled one-shot recovery tok=${decision.token} before prepare (route/DAC/token changed)")
                            return@launch
                        }
                        withContext(Dispatchers.Main.immediate) {
                            val p = player ?: return@withContext
                            if (!p.playWhenReady) {
                                VinChordLogger.log("USB", "Cancelled one-shot recovery tok=${decision.token} (user paused)")
                                return@withContext
                            }
                            if (decision.savedMediaItemIndex in 0 until p.mediaItemCount) {
                                p.seekTo(decision.savedMediaItemIndex, decision.savedPositionMs)
                            }
                            p.prepare()
                            p.play()
                            VinChordLogger.log("USB", "Executed one-shot post-handoff prepare()+play() tok=${decision.token} posMs=${decision.savedPositionMs}")
                        }
                    }
                } else {
                    if (category == PlaybackErrorCategory.AUDIO_TRACK_INIT || category == PlaybackErrorCategory.AUDIO_TRACK_WRITE) {
                        VinChordLogger.log("USB", "Post-handoff AudioTrack recovery not triggered: ${decision.rejectReason}")
                    }
                    // Bounded auto-recovery for transient sink/decoder errors during continuous playback
                    // so controls never stay frozen in STATE_IDLE after rapid skips or format switches.
                    val pNow = player ?: exoPlayer
                    val nowMs = android.os.SystemClock.elapsedRealtime()
                    while (transientRecoveryTimestamps.isNotEmpty() && nowMs - transientRecoveryTimestamps.first() > 15_000L) {
                        transientRecoveryTimestamps.removeFirst()
                    }
                    val canAutoRecover = pNow.playWhenReady &&
                        pNow.mediaItemCount > 0 &&
                        usbAudioSink?.isDisconnectHeld() != true &&
                        usbAudioSink?.isDriverHandoffHeld() != true &&
                        transientRecoveryTimestamps.size < 2 &&
                        (category == PlaybackErrorCategory.AUDIO_TRACK_INIT ||
                            category == PlaybackErrorCategory.AUDIO_TRACK_WRITE ||
                            category == PlaybackErrorCategory.AUDIO_SINK_OTHER ||
                            category == PlaybackErrorCategory.DECODER ||
                            category == PlaybackErrorCategory.OTHER)
                    if (canAutoRecover) {
                        transientRecoveryTimestamps.addLast(nowMs)
                        val resumeIdx = pNow.currentMediaItemIndex.coerceIn(0, pNow.mediaItemCount - 1)
                        val resumePos = pNow.currentPosition.coerceAtLeast(0L)
                        VinChordLogger.log("ERROR", "Scheduling bounded transient recovery #${transientRecoveryTimestamps.size} (cat=${category.name}, idx=$resumeIdx, posMs=$resumePos)")
                        transientRecoveryJob?.cancel()
                        transientRecoveryJob = serviceScope.launch {
                            delay(350L)
                            if (usbAudioSink?.isDisconnectHeld() == true || usbAudioSink?.isDriverHandoffHeld() == true) {
                                return@launch
                            }
                            withContext(Dispatchers.Main.immediate) {
                                val activeP = player ?: return@withContext
                                if (!activeP.playWhenReady || activeP.mediaItemCount == 0) return@withContext
                                if (NativeUsbAudioTransport.isActive()) {
                                    NativeUsbAudioTransport.flush()
                                }
                                activeP.seekTo(resumeIdx.coerceIn(0, activeP.mediaItemCount - 1), resumePos)
                                activeP.prepare()
                                activeP.play()
                                VinChordLogger.log("ERROR", "Executed bounded transient recovery prepare()+play() idx=$resumeIdx posMs=$resumePos")
                            }
                        }
                    }
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val fmt = (player ?: exoPlayer).audioFormat
                    if (fmt != null && fmt.sampleRate > 0) {
                        val cur = container.audioOutputMonitor.status.value.sourceFormat
                        val bits = when (fmt.pcmEncoding) {
                            C.ENCODING_PCM_8BIT -> 8
                            C.ENCODING_PCM_16BIT -> 16
                            C.ENCODING_PCM_24BIT -> 24
                            C.ENCODING_PCM_32BIT -> 32
                            C.ENCODING_PCM_FLOAT -> 32
                            else -> cur.bitDepth
                        }
                        currentSpatialFormatFlow.value = SpatialAudioDetector.detectFromMedia3Format(
                            sampleMimeType = fmt.sampleMimeType,
                            codecs = fmt.codecs,
                            channelCount = fmt.channelCount
                        )
                        container.audioOutputMonitor.updateSourceFormat(
                            cur.copy(
                                codec = fmt.sampleMimeType?.substringAfter('/')?.uppercase() ?: cur.codec,
                                sampleRateHz = fmt.sampleRate,
                                bitDepth = if (bits > 0) bits else cur.bitDepth,
                                channelCount = if (fmt.channelCount > 0) fmt.channelCount else cur.channelCount
                            )
                        )
                    }
                }
                if (playbackState == Player.STATE_ENDED) {
                    container.analyticsEngine.flushCurrentSpan()
                }
            }
        }
        servicePlayerListener = mainListener
        exoPlayer.addListener(mainListener)


        if (exoPlayer.audioSessionId != C.AUDIO_SESSION_ID_UNSET) {
            container.equalizerEngine.attachToSession(exoPlayer.audioSessionId)
        }
        container.eqStudioRepository.attachPeerProcessor(peerDspProcessorB)
        container.eqStudioRepository.setOnDspChangedListener {
            eqStudioTrigger.value = eqStudioTrigger.value + 1L
        }

        serviceScope.launch {
            val activeRouteFlow = container.audioOutputMonitor.status
                .map { it.route.routeKind }
                .distinctUntilChanged()
            val signalTriggers = combine(usbDecodedTrigger, eqStudioTrigger, currentSpatialFormatFlow) { _, _, sp -> sp }
            combine(
                container.preferencesRepository.settingsFlow,
                container.equalizerEngine.state,
                currentTrackReplayGain,
                activeRouteFlow,
                signalTriggers
            ) { settings, eq, rgInfo, activeRouteKind, detectedSpatial ->
                val prevUsbProf = latestUsbDriverProfile
                val nextUsbProf = settings.profileForDriver(AudioOutputDriver.USB_EXCLUSIVE)
                latestUsbDriverProfile = nextUsbProf
                if (NativeUsbAudioTransport.isActive() && (
                        prevUsbProf.fineVolumeEnabled != nextUsbProf.fineVolumeEnabled ||
                        prevUsbProf.fineVolumePercent != nextUsbProf.fineVolumePercent ||
                        prevUsbProf.volumeType != nextUsbProf.volumeType
                    )
                ) {
                    scheduleUsbVolumeSync(force = true)
                }
                Pair(Triple(settings, eq, rgInfo), Pair(activeRouteKind, detectedSpatial))
            }.collect { (triple, routeAndSpatial) ->
                val (settings, eq, rgInfo) = triple
                val (activeRouteKind, detectedSpatial) = routeAndSpatial
                val eqStudioState = container.eqStudioRepository.state.value
                val eqStudioActive = eqStudioState.enabled && container.eqStudioRepository.activeDspBands().isNotEmpty()
                container.cloudMusicManager.updateConfiguredServers(settings.cloudServers)
                val routeOverride = if (settings.perRouteProfilesEnabled) {
                    settings.routeOutputModes[activeRouteKind]
                } else null
                val effectiveMode = routeOverride ?: settings.audioOutputMode
                val profileLabel = if (routeOverride != null) {
                    "${activeRouteKind.label} Profile"
                } else {
                    "Global Default"
                }

                val activeDriver = settings.driverForRoute(activeRouteKind)
                currentSelectedDriverLabel = activeDriver.label
                val activeDriverProfile = settings.profileForDriver(activeDriver)
                val usbRouteDriver = settings.driverForRoute(AudioRouteKind.USB_DAC)
                val liveDacForPolicy = container.usbDacManager.discoveredDac.value
                val currentRouteCaps = container.audioOutputMonitor.status.value.route
                val policyDecision = AudioOutputPolicyResolver.resolve(
                    AudioOutputPolicyInput(
                        selectedRoute = activeRouteKind,
                        selectedDriver = activeDriver,
                        usbRouteDriver = usbRouteDriver,
                        driverProfile = activeDriverProfile,
                        globalStrictBitPerfect = settings.globalStrictBitPerfect,
                        effectiveAndroidOutputMode = effectiveMode,
                        dacAttached = liveDacForPolicy != null,
                        dacPermitted = liveDacForPolicy?.hasPermission == true,
                        dacMatchesActiveSession = liveDacForPolicy?.let { container.usbDacManager.matchesDisconnectedDac(it) } ?: true,
                        androidSupportsBitPerfectMixer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                        routeSupportsBitPerfectMixer = currentRouteCaps.supportsBitPerfectMixer,
                        dspHasActiveProcessing = eqStudioActive || eq.enabled ||
                            kotlin.math.abs(exoPlayer.playbackParameters.speed - 1.0f) > 0.01f ||
                            kotlin.math.abs(settings.dspPreampDb) > 0.05f ||
                            kotlin.math.abs(settings.balance) > 0.02f ||
                            settings.monoDownmix ||
                            settings.swapChannels ||
                            (settings.crossfeedEnabled && settings.crossfeedStrength > 0.01f)
                    )
                )
                container.audioOutputMonitor.updatePolicyDecision(policyDecision)
                val bypassForBp = policyDecision.bypassDsp
                if (bypassForBp) {
                    ensurePrimaryDeckActiveForExclusive()
                    if (eq.enabled) {
                        container.equalizerEngine.setEnabled(false)
                    }
                    if (kotlin.math.abs(exoPlayer.playbackParameters.speed - 1.0f) > 0.01f) {
                        exoPlayer.setPlaybackSpeed(1.0f)
                    }
                    val usbExclOn = settings.driverForRoute(AudioRouteKind.USB_DAC) == AudioOutputDriver.USB_EXCLUSIVE
                    usbExclusiveSelectedForRoute = usbExclOn
                    val usbDac = container.usbDacManager.discoveredDac.value
                    if (usbExclOn && usbDac != null && !usbDac.hasPermission && !usbDac.userDeclinedPermission &&
                        lastAutoRequestedUsbDeviceName != usbDac.deviceName
                    ) {
                        lastAutoRequestedUsbDeviceName = usbDac.deviceName
                        container.usbDacManager.requestPermissionForActiveDac(userInitiated = false)
                    }
                }

                val resolvedRgDb = if (bypassForBp) {
                    null
                } else {
                    rgInfo.resolveGainDb(settings.replayGainMode, settings.replayGainFallbackDb)?.let {
                        it + settings.replayGainPreampDb
                    }
                }

                speakerRateGuardA.updateRoute(currentRouteCaps.routeKind, currentRouteCaps.reportedSampleRatesHz)
                speakerRateGuardB.updateRoute(currentRouteCaps.routeKind, currentRouteCaps.reportedSampleRatesHz)
                container.eqStudioRepository.onAudioRouteChanged(
                    routeKind = currentRouteCaps.routeKind,
                    deviceId = currentRouteCaps.deviceLabel,
                    deviceLabel = currentRouteCaps.deviceLabel
                )
                val spatialCaps = SpatialCapabilityProbe.probe(applicationContext)
                val spatialBypassActive = settings.spatialAudioEnabled &&
                    spatialCaps.canBypassForSpatial &&
                    detectedSpatial.isSpatialOrSurround &&
                    !bypassForBp
                val anyDspBypass = bypassForBp || spatialBypassActive
                val eqBands = if (anyDspBypass) emptyList() else container.eqStudioRepository.activeDspBands()
                val eqPreamp = if (anyDspBypass) 0f else container.eqStudioRepository.activeEqPreampDb()
                usbAudioSink?.setResamplerQuality(activeDriverProfile.resamplerQuality)
                val curDeckA = container.dspAudioProcessor.currentConfig()
                val dspCfg = DspConfig(
                    bypassedForBitPerfect = bypassForBp,
                    bypassedForSpatial = spatialBypassActive,
                    preampDb = settings.dspPreampDb,
                    eqPreampDb = eqPreamp,
                    replayGainDb = if (anyDspBypass) 0f else (resolvedRgDb ?: 0f),
                    parametricEqBands = eqBands,
                    ditherMode = activeDriverProfile.ditherMode,
                    limiterEnabled = settings.limiterEnabled,
                    balance = settings.balance,
                    monoDownmix = settings.monoDownmix,
                    swapChannels = settings.swapChannels,
                    crossfeedEnabled = settings.crossfeedEnabled,
                    crossfeedStrength = settings.crossfeedStrength,
                    noHeadroomReduction = activeDriverProfile.noHeadroomReduction,
                    pipeline64Bit = when (activeDriverProfile.pipeline64Bit) {
                        TriStateOption.ENABLE -> true
                        TriStateOption.DISABLE -> false
                        TriStateOption.AUTO -> settings.globalPipeline64Bit
                    },
                    djLowGain = curDeckA.djLowGain,
                    djMidGain = curDeckA.djMidGain,
                    djHighGain = curDeckA.djHighGain,
                    djFilterCutoff = curDeckA.djFilterCutoff,
                    djDeckGain = curDeckA.djDeckGain
                )
                container.dspAudioProcessor.updateConfig(dspCfg)
                val curPeer = peerDspProcessorB.currentConfig()
                peerDspProcessorB.updateConfig(
                    dspCfg.copy(
                        djLowGain = curPeer.djLowGain,
                        djMidGain = curPeer.djMidGain,
                        djHighGain = curPeer.djHighGain,
                        djFilterCutoff = curPeer.djFilterCutoff,
                        djDeckGain = curPeer.djDeckGain
                    )
                )
                val desiredSpatialBehavior = if (settings.spatialAudioEnabled) {
                    C.SPATIALIZATION_BEHAVIOR_AUTO
                } else {
                    C.SPATIALIZATION_BEHAVIOR_NEVER
                }
                if (desiredSpatialBehavior != lastAppliedSpatialBehavior) {
                    lastAppliedSpatialBehavior = desiredSpatialBehavior
                    val updatedAttrs = AudioAttributes.Builder()
                        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                        .setUsage(C.USAGE_MEDIA)
                        .setSpatializationBehavior(desiredSpatialBehavior)
                        .build()
                    runCatching { exoPlayer.setAudioAttributes(updatedAttrs, false) }
                    runCatching { peerDeckB?.setAudioAttributes(updatedAttrs, false) }
                }
                container.audioOutputMonitor.updateSpatialState(
                    format = detectedSpatial,
                    enabledInSettings = settings.spatialAudioEnabled,
                    capability = spatialCaps,
                    bypassActive = spatialBypassActive
                )
                updateBitPerfectWakeLock(exoPlayer.isPlaying && (bypassForBp || NativeUsbAudioTransport.isActive()))

                val extraLabels = mutableListOf<String>()
                if (!bypassForBp) {
                    if (resolvedRgDb != null) extraLabels.add("ReplayGain (${settings.replayGainMode.label})")
                    if (kotlin.math.abs(settings.dspPreampDb) > 0.05f) extraLabels.add("Preamp ${String.format("%+.1f dB", settings.dspPreampDb)}")
                    if (kotlin.math.abs(settings.balance) > 0.02f) extraLabels.add("Balance")
                    if (settings.monoDownmix) extraLabels.add("Mono")
                    if (settings.swapChannels) extraLabels.add("L/R Swap")
                    if (settings.crossfeedEnabled && settings.crossfeedStrength > 0.01f) extraLabels.add("Crossfeed ${(settings.crossfeedStrength * 100f).toInt()}%")
                }

                container.audioOutputMonitor.updateDspTelemetry(
                    extraDspActive = dspCfg.hasActiveProcessing(),
                    extraDspLabel = extraLabels.joinToString(" · "),
                    activeProfileLabel = profileLabel,
                    replayGainDb = resolvedRgDb,
                    limiterEngagedCount = container.dspAudioProcessor.limiterEngagedCount(),
                    dspEngineSummary = container.dspAudioProcessor.activeEngineSummary()
                )
                val blendAllowed = BlendEligibility.isBlendAllowed(
                    driver = activeDriver,
                    isBitPerfectActive = bypassForBp,
                    isUsbExclusiveActive = NativeUsbAudioTransport.isActive()
                )
                container.playbackController.updateBlendPolicy(
                    settings = settings.blendSettings,
                    isBlendAllowed = blendAllowed,
                    activeDriver = activeDriver,
                    isBitPerfectActive = bypassForBp,
                    isUsbExclusiveActive = NativeUsbAudioTransport.isActive(),
                    isReplayGainActive = settings.replayGainMode != ReplayGainMode.OFF
                )
                container.audioOutputMonitor.updateDriverProfile(
                    driver = activeDriver,
                    profile = activeDriverProfile,
                    globalFollowTrack = settings.globalFollowTrackRate
                )
                container.audioOutputMonitor.updateSettings(
                    mode = effectiveMode,
                    resamplingPolicy = settings.resamplingPolicy,
                    eqEnabled = eqStudioActive || eq.enabled,
                    playbackSpeed = exoPlayer.playbackParameters.speed
                )

                // Live Direct USB Exclusive activation / clean fallback
                // Note: Once snd-usb-audio detaches, AudioManager may remove USB_DAC from its route list,
                // so keep Direct USB Exclusive active whenever the physical USB DAC is attached & permitted.
                val liveDac = container.usbDacManager.discoveredDac.value
                val srcFmt = container.audioOutputMonitor.status.value.sourceFormat
                val rawUsbDriverSelected = settings.driverForRoute(AudioRouteKind.USB_DAC) == AudioOutputDriver.USB_EXCLUSIVE
                if (watchdogUsbFallbackActive && !rawUsbDriverSelected) {
                    watchdogUsbFallbackActive = false
                }
                val usbDriverSelected = rawUsbDriverSelected && !watchdogUsbFallbackActive
                usbExclusiveSelectedForRoute = usbDriverSelected
                val usbProfile = settings.profileForDriver(AudioOutputDriver.USB_EXCLUSIVE)
                if ((!watchdogUsbFallbackActive && (activeDriver == AudioOutputDriver.USB_EXCLUSIVE || usbDriverSelected)) &&
                    liveDac != null &&
                    liveDac.hasPermission &&
                    container.usbDacManager.matchesDisconnectedDac(liveDac)
                ) {
                    // Accept any valid decoded rate (>0, including 22.05/24/32 kHz AAC M4A) so low-rate tracks never stall in warm-up
                    val realRate = when {
                        lastDecodedRateHz > 0 -> lastDecodedRateHz
                        srcFmt.sampleRateHz > 0 -> srcFmt.sampleRateHz
                        else -> 0
                    }
                    val isWarmup = realRate == 0
                    if (isWarmup && (activeDirectUsbKey != null || NativeUsbAudioTransport.isActive())) {
                        return@collect
                    }
                    val effectiveSrcRate = if (isWarmup) 48_000 else realRate
                    val rawBitDepth = when {
                        srcFmt.bitDepth in listOf(16, 24, 32) && (srcFmt.sampleRateHz == realRate || realRate == 0) -> srcFmt.bitDepth
                        lastDecodedBits in listOf(16, 24, 32) -> lastDecodedBits
                        else -> 24
                    }
                    val hasUac2Alt24 = liveDac.capabilities.uacVersion == UacVersion.UAC2 &&
                        liveDac.capabilities.streamingAltSettings.any { it.bitResolution == 24 }
                    val effectiveBitDepth = if (hasUac2Alt24 && rawBitDepth <= 24) 24 else rawBitDepth
                    val effectiveUsbRates = resolveEffectiveUsbRates(liveDac, container.audioOutputMonitor.status.value.route, container.deviceCompatibilityManager)
                    val resolvedRate = HiResAudioPolicy.resolveDriverSampleRate(
                        sourceRateHz = effectiveSrcRate,
                        routeRatesHz = effectiveUsbRates,
                        profile = usbProfile,
                        globalFollowTrack = settings.globalFollowTrackRate
                    )
                    // If source is <44.1 kHz (e.g. 11.025/22.05/24/32 kHz MP3/M4A) and DAC doesn't expose it,
                    // map 11.025/22.05 kHz -> 44.1 kHz (exact integer multiple) and 8/16/24/32 kHz -> 48 kHz with Auto-SRC.
                    val targetRate = if (resolvedRate < 44_100) {
                        when {
                            effectiveUsbRates.contains(resolvedRate) -> resolvedRate
                            resolvedRate == 22_050 || resolvedRate == 11_025 -> 44_100
                            else -> 48_000
                        }
                    } else {
                        resolvedRate
                    }
                    val needsAutoResample = !isWarmup && effectiveSrcRate != targetRate
                    val allowResample = usbProfile.sampleRateMode == DriverSampleRateMode.FIXED || needsAutoResample
                    if (usbAudioSink?.isDriverHandoffHeld() == true && usbAudioSink?.isDisconnectHeld() != true) {
                        usbAudioSink?.clearDriverHandoffForNewRoute()
                    }
                    val desiredKey = "${liveDac.deviceName}|$targetRate|$effectiveBitDepth|$allowResample|${usbProfile.reconfigDelayMs}|${usbProfile.usbSampleRateQuirk}"
                    if (activeDirectUsbKey != desiredKey || !NativeUsbAudioTransport.isActive()) {
                        val isSwitchOnActive = NativeUsbAudioTransport.isActive() && activeDirectUsbKey != null
                        playbackOrchestrator.requestConfigure(
                            configKey = desiredKey,
                            isSwitchOnActive = isSwitchOnActive,
                            onExecute = execute@{ genId, transition ->
                                val srcSampleFmt = when (effectiveBitDepth) {
                                    16 -> PcmSampleFormat.PCM_16
                                    24 -> PcmSampleFormat.PCM_24_PACKED
                                    32 -> PcmSampleFormat.PCM_32
                                    else -> PcmSampleFormat.PCM_24_PACKED
                                }
                                val compatQuirks = container.deviceCompatibilityManager.resolveUsbQuirks(liveDac)
                                val candidateRates = buildUsbFallbackRates(targetRate, effectiveUsbRates, liveDac, container.deviceCompatibilityManager)
                                var chosenNeg: com.vinchord.player.audio.usb.UsbNegotiationResult? = null
                                for (candRate in candidateRates) {
                                    // Stereo DACs accept mono/surround via PcmConverter channel mapping
                                    val candidate = UsbFormatNegotiator.negotiate(
                                        source = PcmFormat(candRate, 2, srcSampleFmt),
                                        caps = liveDac.capabilities,
                                        uac2SupportedRatesHz = effectiveUsbRates,
                                        dspActive = dspCfg.hasActiveProcessing(),
                                        preferSingleAlt24Bit = compatQuirks.preferSingleAlt24Bit
                                    )
                                    if (candidate.supported && candidate.selectedAltSetting != null && candidate.negotiatedFormat != null) {
                                        chosenNeg = candidate
                                        break
                                    }
                                }
                                val neg = chosenNeg
                                var alt = neg?.selectedAltSetting
                                var negFmt = neg?.negotiatedFormat
                                var chain = neg?.playbackChain
                                if (neg == null || !neg.supported || alt == null || negFmt == null || chain == null) {
                                    VinChordLogger.log("USB", "Negotiate unsupported for target=$targetRate (candidates=$candidateRates)")
                                    return@execute false
                                }

                                usbAudioSink?.setReconfiguring(true)
                                val showWarmupUi = !isSwitchOnActive
                                try {
                                    if (showWarmupUi) {
                                        val totalSettleMs = compatQuirks.coldStartSettleMs.coerceIn(300, 2_500)
                                        val settleSteps = (totalSettleMs / 150).coerceIn(2, 16)
                                        val stepDelayMs = (totalSettleMs / settleSteps).toLong().coerceAtLeast(50L)
                                        for (step in 1..settleSteps) {
                                            container.audioOutputMonitor.updateUsbWarmupState(
                                                UsbWarmupUiState(
                                                    phase = UsbWarmupPhase.SETTLING,
                                                    dacName = liveDac.productName,
                                                    detail = "Preparing USB bus and bypassing Android's audio mixer…",
                                                    progress = 0.08f + (step / settleSteps.toFloat()) * 0.42f
                                                )
                                            )
                                            delay(stepDelayMs)
                                        }
                                        container.audioOutputMonitor.updateUsbWarmupState(
                                            UsbWarmupUiState(
                                                phase = UsbWarmupPhase.WARMING,
                                                dacName = liveDac.productName,
                                                detail = "Locking DAC clock and priming audio buffer…",
                                                progress = 0.65f
                                            )
                                        )
                                    }
                                    container.driverWatchdog.markStartAttempt(AudioOutputDriver.USB_EXCLUSIVE, isUsbRoute = true)
                                    val effectiveReconfigDelayMs = maxOf(usbProfile.reconfigDelayMs, compatQuirks.minReconfigDelayMs)
                                    val effectiveSampleRateQuirk = usbProfile.usbSampleRateQuirk || compatQuirks.sampleRateQuirk
                                    val warmupMs = if (usbProfile.usbStartupWarmup || usbProfile.usbFormatChangeWarmup) 40 else 0
                                    var resolvedFu = chain.featureUnitId.takeIf { it > 0 } ?: (liveDac.capabilities.featureUnits.firstOrNull()?.unitId ?: 0)
                                    var resolvedClk = chain.clockSourceId.takeIf { it > 0 } ?: (neg.selectedClockSource?.clockId ?: 0)
                                    var effectiveAllowResample = allowResample || (!isWarmup && negFmt.sampleRateHz != effectiveSrcRate)
                                    VinChordLogger.log(
                                        "USB",
                                        "${if (isWarmup) "Warm-up" else "Configure"} gen=$genId ${liveDac.productName}: ${negFmt.sampleRateHz}Hz ${alt.bitResolution}b/${alt.subslotSizeBytes}B alt=${alt.alternateSetting} clk=$resolvedClk fu=$resolvedFu resample=$effectiveAllowResample"
                                    )
                                    fun attemptConfigure(
                                        curAlt: com.vinchord.player.audio.usb.UacStreamingAltSetting,
                                        curFmt: PcmFormat,
                                        curChain: com.vinchord.player.audio.usb.UacPlaybackChain,
                                        curClk: Int,
                                        curFu: Int
                                    ): Boolean {
                                        val conn = container.usbDacManager.ensureExclusiveConnection(curAlt.interfaceNumber, liveDac.capabilities.audioControlInterface)
                                        if (conn == null) return false
                                        val isMtk = container.deviceCompatibilityManager.hostProfile.socFamily == SocFamily.MEDIATEK
                                        val dacKeyForGuard = DeviceCompatibilityManager.formatDacKey(liveDac.vendorId, liveDac.productId)
                                        container.usbExclusiveSafetyGuard.markSessionOpen(
                                            dacKey = dacKeyForGuard,
                                            dacName = liveDac.productName,
                                            socModel = container.deviceCompatibilityManager.hostProfile.socModel
                                        )
                                        if (isMtk) {
                                            usbHealthClearJob?.cancel()
                                            container.deviceCompatibilityManager.markUsbConfigureInFlight(true)
                                        }
                                        val configured = NativeUsbAudioTransport.configure(
                                            fd = conn.fileDescriptor,
                                            altSetting = curAlt,
                                            sampleRateHz = curFmt.sampleRateHz,
                                            uacVersion = liveDac.capabilities.uacVersion,
                                            clockSourceId = curClk,
                                            clockSelectorId = curChain.clockSelectorId,
                                            clockSelectorPin = curChain.clockSelectorPin,
                                            controlInterfaceNumber = liveDac.capabilities.audioControlInterface.coerceAtLeast(0),
                                            featureUnitId = curFu,
                                            reconfigDelayMs = effectiveReconfigDelayMs,
                                            sampleRateQuirk = effectiveSampleRateQuirk,
                                            warmupMs = warmupMs,
                                            generationId = genId,
                                            strictAltBarrier = isMtk
                                        )
                                        if (configured) {
                                            usbHealthClearJob?.cancel()
                                            usbHealthClearJob = serviceScope.launch {
                                                delay(3_000L)
                                                container.usbExclusiveSafetyGuard.markSessionClosed()
                                                if (isMtk) container.deviceCompatibilityManager.markUsbConfigureInFlight(false)
                                            }
                                        } else {
                                            container.usbExclusiveSafetyGuard.markSessionClosed()
                                            if (isMtk) container.deviceCompatibilityManager.markUsbConfigureInFlight(false)
                                        }
                                        return configured
                                    }
                                    var ok = attemptConfigure(alt, negFmt, chain, resolvedClk, resolvedFu)
                                    if (!ok && container.usbDacManager.discoveredDac.value != null) {
                                        VinChordLogger.log("USB", "Configure retry with clean USB reopen: ${NativeUsbAudioTransport.getDebugStats()}")
                                        if (showWarmupUi) {
                                            container.audioOutputMonitor.updateUsbWarmupState(
                                                UsbWarmupUiState(
                                                    phase = UsbWarmupPhase.WARMING,
                                                    dacName = liveDac.productName,
                                                    detail = "Retrying DAC clock lock…",
                                                    progress = 0.82f
                                                )
                                            )
                                        }
                                        NativeUsbAudioTransport.stop()
                                        container.usbDacManager.releaseActiveConnection()
                                        delay(if (showWarmupUi) 900L else 250L)
                                        ok = attemptConfigure(alt, negFmt, chain, resolvedClk, resolvedFu)
                                    }
                                    // If an ultra-high or exotic rate (e.g. 352.8/384/768 kHz) was rejected by the DAC hardware,
                                    // automatically step down to a supported integer-family rate with Auto-SRC instead of failing.
                                    if (!ok && container.usbDacManager.discoveredDac.value != null) {
                                        val fallbackCandidates = candidateRates.filter { it != negFmt!!.sampleRateHz }.take(3)
                                        for (fbRate in fallbackCandidates) {
                                            val fbNeg = UsbFormatNegotiator.negotiate(
                                                source = PcmFormat(fbRate, 2, srcSampleFmt),
                                                caps = liveDac.capabilities,
                                                uac2SupportedRatesHz = effectiveUsbRates,
                                                dspActive = dspCfg.hasActiveProcessing(),
                                                preferSingleAlt24Bit = compatQuirks.preferSingleAlt24Bit
                                            )
                                            val fbAlt = fbNeg.selectedAltSetting ?: continue
                                            val fbFmt = fbNeg.negotiatedFormat ?: continue
                                            val fbChain = fbNeg.playbackChain
                                            val fbFu = fbChain.featureUnitId.takeIf { it > 0 } ?: (liveDac.capabilities.featureUnits.firstOrNull()?.unitId ?: 0)
                                            val fbClk = fbChain.clockSourceId.takeIf { it > 0 } ?: (fbNeg.selectedClockSource?.clockId ?: 0)
                                            VinChordLogger.log("USB", "Rate ${negFmt!!.sampleRateHz}Hz failed — stepping down to ${fbFmt.sampleRateHz}Hz with Auto-SRC")
                                            NativeUsbAudioTransport.stop()
                                            container.usbDacManager.releaseActiveConnection()
                                            delay(150L)
                                            if (attemptConfigure(fbAlt, fbFmt, fbChain, fbClk, fbFu)) {
                                                alt = fbAlt
                                                negFmt = fbFmt
                                                chain = fbChain
                                                resolvedFu = fbFu
                                                resolvedClk = fbClk
                                                effectiveAllowResample = true
                                                ok = true
                                                break
                                            }
                                        }
                                    }
                                    val finalAlt = alt!!
                                    val finalNegFmt = negFmt!!
                                    if (ok) {
                                        transition(OutputPipelineState.VALIDATING, "Validating DAC clock and volume")
                                        activeDirectUsbKey = desiredKey
                                        activeUsbFeatureUnitId = resolvedFu
                                        activeUsbUacVersion = liveDac.capabilities.uacVersion
                                        syncUsbExclusiveVolume(force = true)
                                        transition(OutputPipelineState.PRIMING, "Priming USB buffer (gen=$genId)")
                                        container.dspAudioProcessor.setUsbDirectTarget(finalNegFmt)
                                        container.usbDacManager.clearDisconnectedIdentity()
                                        usbAudioSink?.clearDisconnectedForVerifiedRoute(DisconnectClearReason.VERIFIED_USB_RECONNECT)
                                        disconnectHandledForSession.set(false)
                                        val shouldPlayNow = withContext(Dispatchers.Main.immediate) {
                                            player?.playWhenReady == true && player?.playbackState != Player.STATE_ENDED
                                        }
                                        NativeUsbAudioTransport.setPaused(!shouldPlayNow)
                                        usbAudioSink?.setDirectUsbTarget(finalNegFmt, allowResample = effectiveAllowResample, generationId = genId)
                                        // Complete mute-gate unmute with bounded retries ONLY if actively playing
                                        if (shouldPlayNow) {
                                            schedulePendingUnmuteRetry(genId)
                                        }
                                        val khz = if (finalNegFmt.sampleRateHz % 1000 == 0) "${finalNegFmt.sampleRateHz / 1000} kHz" else String.format("%.1f kHz", finalNegFmt.sampleRateHz / 1000.0)
                                        val modeSuffix = if (effectiveAllowResample && !isWarmup && finalNegFmt.sampleRateHz != effectiveSrcRate) " · Auto-SRC" else ""
                                        container.audioOutputMonitor.updateUsbExclusiveStatus(
                                            active = true,
                                            detail = "Direct USB Exclusive (${liveDac.capabilities.uacVersion.label} · ${finalAlt.bitResolution}-bit · $khz$modeSuffix)"
                                        )
                                        container.driverWatchdog.markStable()
                                        container.deviceCompatibilityManager.recordUsbSuccess(liveDac.vendorId, liveDac.productId, finalNegFmt.sampleRateHz)
                                        VinChordLogger.log("USB", "Active gen=$genId [${compatQuirks.profileId}]: ${NativeUsbAudioTransport.getDebugStats()}")
                                        if (showWarmupUi) {
                                            container.audioOutputMonitor.updateUsbWarmupState(
                                                UsbWarmupUiState(
                                                    phase = UsbWarmupPhase.READY,
                                                    dacName = liveDac.productName,
                                                    detail = "Direct USB Exclusive · ${finalAlt.bitResolution}-bit · $khz",
                                                    progress = 1f
                                                )
                                            )
                                            serviceScope.launch {
                                                delay(900L)
                                                if (container.audioOutputMonitor.usbWarmupState.value.phase == UsbWarmupPhase.READY) {
                                                    container.audioOutputMonitor.updateUsbWarmupState(UsbWarmupUiState())
                                                }
                                            }
                                        }
                                        true
                                    } else {
                                        container.driverWatchdog.markStable()
                                        container.deviceCompatibilityManager.recordUsbFailure(liveDac.vendorId, liveDac.productId, NativeUsbAudioTransport.getDebugStats(), sampleRateHz = finalNegFmt.sampleRateHz)
                                        VinChordLogger.log("USB", "Configure failed [${compatQuirks.profileId}]: ${NativeUsbAudioTransport.getDebugStats()}")
                                        if (showWarmupUi) {
                                            container.audioOutputMonitor.updateUsbWarmupState(
                                                UsbWarmupUiState(
                                                    phase = UsbWarmupPhase.FAILED,
                                                    dacName = liveDac.productName,
                                                    detail = "DAC didn't respond — fell back cleanly to Android audio.",
                                                    progress = 1f
                                                )
                                            )
                                            serviceScope.launch {
                                                delay(2200L)
                                                if (container.audioOutputMonitor.usbWarmupState.value.phase == UsbWarmupPhase.FAILED) {
                                                    container.audioOutputMonitor.updateUsbWarmupState(UsbWarmupUiState())
                                                }
                                            }
                                        }
                                        false
                                    }
                                } finally {
                                    usbAudioSink?.setReconfiguring(false)
                                }
                            },
                            onFallback = { reason ->
                                pendingUnmuteJob?.cancel()
                                VinChordLogger.log("USB", "Fallback: $reason")
                                NativeUsbAudioTransport.stop()
                                container.usbDacManager.releaseActiveConnection()
                                activeDirectUsbKey = null
                                container.dspAudioProcessor.setUsbDirectTarget(null)
                                usbAudioSink?.setDirectUsbTarget(null)
                                activeUsbFeatureUnitId = 0
                                lastSyncedVolumePct = -1
                                hwVolumeSupportedForSession = false
                            usbSessionStartupCapApplied = false
                                if (usbAudioSink?.isDisconnectHeld() == true &&
                                    usbAudioSink?.lastOutputLossStatus() != UsbOutputStatus.DEVICE_REMOVED_CONFIRMED &&
                                    container.usbDacManager.discoveredDac.value != null
                                ) {
                                    disconnectHandledForSession.set(false)
                                    usbAudioSink?.clearDisconnectedForVerifiedRoute(DisconnectClearReason.EXPLICIT_USER_ROUTE_SWITCH)
                                    container.audioOutputMonitor.updateUsbDisconnectNotice(null)
                                }
                                container.audioOutputMonitor.updateVolumeControlSummary("Default")
                                container.audioOutputMonitor.updateUsbExclusiveStatus(false, "")
                                container.audioOutputMonitor.clearDirectUsbDspSummary()
                            }
                        )
                    }
                } else {
                    if (!usbDriverSelected && usbAudioSink?.isDisconnectHeld() == true) {
                        // Explicit user route switch away from USB Exclusive clears the disconnect hold cleanly
                        disconnectHandledForSession.set(false)
                        playbackOrchestrator.allowNewSession()
                        container.usbDacManager.clearDisconnectedIdentity()
                        usbAudioSink?.clearDisconnectedForVerifiedRoute(DisconnectClearReason.EXPLICIT_USER_ROUTE_SWITCH)
                        container.audioOutputMonitor.updateUsbDisconnectNotice(null)
                    }
                    if (activeDirectUsbKey != null || NativeUsbAudioTransport.isActive()) {
                        val attachedDac = container.usbDacManager.discoveredDac.value
                        val isExplicitDriverSwitchWithSameDac = !usbDriverSelected &&
                            attachedDac != null &&
                            usbAudioSink?.isDisconnectHeld() != true

                        if (isExplicitDriverSwitchWithSameDac) {
                            // Phase 1 (Synchronous): Begin dedicated driver-handoff hold BEFORE enqueuing release
                            postHandoffRetryJob?.cancel()
                            postHandoffRecoveryGate.cancel("New driver handoff started")
                            handoffUserPlayIntentOverride = null
                            val targetDriver = settings.driverForRoute(AudioRouteKind.USB_DAC)
                            val token = handoffTokenCounter.incrementAndGet()
                            val wasAlreadyListedBeforeTeardown = container.audioOutputMonitor.hasMatchingUsbAudioRoute(attachedDac)
                            val handoffStarted = usbAudioSink?.beginDriverHandoff(token) == true
                            val savedState = withContext(Dispatchers.Main.immediate) {
                                val p = player
                                SavedHandoffPlayerState(
                                    hasPlayer = p != null && p.mediaItemCount > 0,
                                    mediaItemIndex = p?.currentMediaItemIndex ?: -1,
                                    mediaId = p?.currentMediaItem?.mediaId,
                                    positionMs = p?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                                    playWhenReady = p?.playWhenReady == true,
                                    repeatMode = p?.repeatMode ?: Player.REPEAT_MODE_OFF,
                                    shuffleModeEnabled = p?.shuffleModeEnabled == true,
                                    playbackParameters = p?.playbackParameters ?: androidx.media3.common.PlaybackParameters.DEFAULT
                                )
                            }
                            VinChordLogger.log(
                                "USB",
                                "Driver handoff start tok=$token (USB Exclusive -> ${targetDriver.label}, dac=${attachedDac.productName}, playWhenReady=${savedState.playWhenReady}, itemIdx=${savedState.mediaItemIndex}, posMs=${savedState.positionMs}, preListed=$wasAlreadyListedBeforeTeardown)"
                            )
                            container.audioOutputMonitor.updateHandoffDiagnostics(
                                DriverHandoffPhase.QUIESCING,
                                token,
                                "Switching to ${targetDriver.label}"
                            )
                            usbVolumeJob?.cancel()

                            playbackOrchestrator.requestRelease("Explicit driver switch -> ${targetDriver.label} (tok=$token)") {
                                // Phase 2 (Serialized on usbControlDispatcher): Stop native USB & rebind kernel FIRST
                                usbAudioSink?.updateDriverHandoffPhase(token, DriverHandoffPhase.TEARING_DOWN_USB)
                                NativeUsbAudioTransport.stop()
                                val teardown = NativeUsbAudioTransport.getLastTeardownDiagnostics()
                                container.usbDacManager.releaseActiveConnection()
                                activeDirectUsbKey = null
                                activeUsbFeatureUnitId = 0
                                lastSyncedVolumePct = -1
                                hwVolumeSupportedForSession = false
                            usbSessionStartupCapApplied = false
                                VinChordLogger.log("USB", "Driver handoff teardown tok=$token: ${teardown.summary()}")

                                // Phase 3: Wait existing 220 ms kernel settling interval + validate native rebind & route presence
                                usbAudioSink?.updateDriverHandoffPhase(token, DriverHandoffPhase.WAITING_ANDROID_ROUTE)
                                delay(USB_KERNEL_REBIND_SETTLE_MS)

                                val currentDac = container.usbDacManager.discoveredDac.value
                                val sameDacAttached = currentDac != null && currentDac.deviceName == attachedDac.deviceName
                                if (usbAudioSink?.isDisconnectHeld() == true || !sameDacAttached) {
                                    val reason = "DAC detached or changed during handoff"
                                    usbAudioSink?.failDriverHandoff(token, reason)
                                    container.audioOutputMonitor.updateHandoffDiagnostics(DriverHandoffPhase.FAILED, token, reason, teardown.summary())
                                    return@requestRelease
                                }
                                if (!teardown.kernelRebindAcceptable) {
                                    val reason = "Native kernel rebind failed (${teardown.summary()})"
                                    VinChordLogger.log("USB", "Driver handoff FAILED tok=$token: $reason")
                                    usbAudioSink?.failDriverHandoff(token, reason)
                                    container.audioOutputMonitor.updateHandoffDiagnostics(DriverHandoffPhase.FAILED, token, reason, teardown.summary())
                                    return@requestRelease
                                }

                                var routeReady = container.audioOutputMonitor.hasMatchingUsbAudioRoute(attachedDac)
                                val routeObservedSource = if (routeReady && wasAlreadyListedBeforeTeardown) "already_listed" else "appeared_after_rebind"
                                if (!routeReady) {
                                    val deadlineMs = android.os.SystemClock.elapsedRealtime() + ANDROID_ROUTE_READY_TIMEOUT_MS
                                    while (!routeReady && android.os.SystemClock.elapsedRealtime() < deadlineMs) {
                                        if (usbAudioSink?.isDisconnectHeld() == true || usbAudioSink?.currentHandoffToken() != token) break
                                        delay(60L)
                                        routeReady = container.audioOutputMonitor.hasMatchingUsbAudioRoute(attachedDac)
                                    }
                                }
                                if (!routeReady) {
                                    val reason = "Android USB audio route unavailable after kernel rebind"
                                    VinChordLogger.log("USB", "Driver handoff FAILED tok=$token: $reason")
                                    usbAudioSink?.failDriverHandoff(token, reason)
                                    container.audioOutputMonitor.updateHandoffDiagnostics(DriverHandoffPhase.FAILED, token, reason, teardown.summary())
                                    return@requestRelease
                                }

                                // Phase 4: Clear Direct USB metadata WITHOUT invoking Media3 delegate from USB worker
                                container.dspAudioProcessor.setUsbDirectTarget(null)
                                usbAudioSink?.setDirectUsbTarget(null)
                                container.audioOutputMonitor.updateVolumeControlSummary("Default")
                                container.audioOutputMonitor.updateUsbExclusiveStatus(false, "")
                                container.audioOutputMonitor.clearDirectUsbDspSummary()

                                // Phase 5: Controlled Media3 lifecycle reset on Player application thread:
                                // stop() -> restore playlist position/config -> prepare() -> verified STATE_READY ack
                                usbAudioSink?.updateDriverHandoffPhase(token, DriverHandoffPhase.REINITIALIZING_SINK)
                                val prepAck = CompletableDeferred<Boolean>()
                                var prepFailed = false
                                var tempListener: Player.Listener? = null
                                val resetIssued = withContext(Dispatchers.Main.immediate) {
                                    val p = player
                                    if (p != null &&
                                        savedState.hasPlayer &&
                                        p.mediaItemCount > 0 &&
                                        usbAudioSink?.currentHandoffToken() == token &&
                                        usbAudioSink?.isDisconnectHeld() != true
                                    ) {
                                        val listener = object : Player.Listener {
                                            override fun onPlaybackStateChanged(playbackState: Int) {
                                                if (playbackState == Player.STATE_READY && !prepAck.isCompleted) {
                                                    prepAck.complete(true)
                                                }
                                            }
                                            override fun onPlayerError(error: PlaybackException) {
                                                prepFailed = true
                                                if (!prepAck.isCompleted) {
                                                    prepAck.complete(false)
                                                }
                                            }
                                        }
                                        tempListener = listener
                                        p.addListener(listener)
                                        suppressInternalHandoffPlayIntent = true
                                        try {
                                            p.playWhenReady = false
                                        } finally {
                                            suppressInternalHandoffPlayIntent = false
                                        }
                                        p.stop()
                                        p.repeatMode = savedState.repeatMode
                                        p.shuffleModeEnabled = savedState.shuffleModeEnabled
                                        p.playbackParameters = savedState.playbackParameters
                                        if (savedState.mediaItemIndex in 0 until p.mediaItemCount) {
                                            p.seekTo(savedState.mediaItemIndex, savedState.positionMs)
                                        }
                                        p.prepare()
                                        if (p.playbackState == Player.STATE_READY && !prepAck.isCompleted) {
                                            prepAck.complete(true)
                                        }
                                        true
                                    } else {
                                        false
                                    }
                                }
                                val prepResult = if (resetIssued) {
                                    withTimeoutOrNull(PLAYBACK_THREAD_PREP_ACK_TIMEOUT_MS) { prepAck.await() }
                                } else {
                                    null
                                }
                                val restoredItemMatched = withContext(Dispatchers.Main.immediate) {
                                    val p = player
                                    tempListener?.let { p?.removeListener(it) }
                                    if (p == null) false
                                    else (savedState.mediaId == null || p.currentMediaItem?.mediaId == savedState.mediaId) &&
                                        p.currentMediaItemIndex == savedState.mediaItemIndex
                                }

                                val verdict = HandoffCheckpointValidator.validateBeforeCompletion(
                                    token = token,
                                    activeSinkToken = usbAudioSink?.currentHandoffToken() ?: 0L,
                                    dacStillAttached = container.usbDacManager.discoveredDac.value?.deviceName == attachedDac.deviceName,
                                    outputLossHeld = usbAudioSink?.isDisconnectHeld() == true,
                                    kernelRebindAcceptable = teardown.kernelRebindAcceptable,
                                    routePresent = routeReady,
                                    lifecycleResetIssued = resetIssued,
                                    preparationAcknowledged = prepResult == true,
                                    preparationFailed = prepFailed || prepResult == false,
                                    restoredItemMatched = restoredItemMatched
                                )

                                if (!verdict.canComplete || !handoffStarted) {
                                    val reason = verdict.failureReason ?: "Handoff start rejected"
                                    VinChordLogger.log("USB", "Driver handoff FAILED tok=$token: $reason (route=$routeObservedSource)")
                                    usbAudioSink?.failDriverHandoff(token, reason)
                                    container.audioOutputMonitor.updateHandoffDiagnostics(
                                        DriverHandoffPhase.FAILED,
                                        token,
                                        reason,
                                        teardown.summary()
                                    )
                                    return@requestRelease
                                }

                                // Phase 6: Complete matching handoff token ONLY after all checkpoints succeeded,
                                // arm bounded one-shot AudioTrack recovery, and restore latest playWhenReady intent.
                                val completed = usbAudioSink?.completeDriverHandoff(token) == true
                                if (completed) {
                                    postHandoffRecoveryGate.arm(
                                        token = token,
                                        nowMs = android.os.SystemClock.elapsedRealtime(),
                                        dacKey = attachedDac.deviceName,
                                        mediaItemIndex = savedState.mediaItemIndex,
                                        positionMs = savedState.positionMs
                                    )
                                    val finalPlayIntent = handoffUserPlayIntentOverride ?: savedState.playWhenReady
                                    handoffUserPlayIntentOverride = null
                                    withContext(Dispatchers.Main.immediate) {
                                        val p = player
                                        if (p != null &&
                                            usbAudioSink?.isDisconnectHeld() != true &&
                                            handoffTokenCounter.get() == token
                                        ) {
                                            suppressInternalHandoffPlayIntent = true
                                            try {
                                                p.playWhenReady = finalPlayIntent
                                                if (finalPlayIntent) {
                                                    p.play()
                                                }
                                            } finally {
                                                suppressInternalHandoffPlayIntent = false
                                            }
                                        }
                                    }
                                    VinChordLogger.log(
                                        "USB",
                                        "Driver handoff completed tok=$token (route=$routeObservedSource, finalPlay=$finalPlayIntent, posMs=${savedState.positionMs}, ${teardown.summary()})"
                                    )
                                    container.audioOutputMonitor.updateHandoffDiagnostics(
                                        DriverHandoffPhase.COMPLETED,
                                        token,
                                        "Ready ($routeObservedSource · play=$finalPlayIntent)",
                                        teardown.summary()
                                    )
                                }
                            }
                        } else {
                            // Non-handoff release (DAC detached or terminal output-loss already active): never resume playback
                            playbackOrchestrator.requestRelease("USB Exclusive deselected or DAC detached") {
                                NativeUsbAudioTransport.stop()
                                container.usbDacManager.releaseActiveConnection()
                                activeDirectUsbKey = null
                                container.dspAudioProcessor.setUsbDirectTarget(null)
                                usbAudioSink?.setDirectUsbTarget(null)
                            }
                            activeUsbFeatureUnitId = 0
                            lastSyncedVolumePct = -1
                            hwVolumeSupportedForSession = false
                            usbSessionStartupCapApplied = false
                            usbVolumeJob?.cancel()
                            container.audioOutputMonitor.updateVolumeControlSummary("Default")
                            container.audioOutputMonitor.updateUsbExclusiveStatus(false, "")
                            container.audioOutputMonitor.clearDirectUsbDspSummary()
                        }
                    }
                }
            }
        }

        heartbeatJob = serviceScope.launch {
            while (isActive) {
                delay(5_000L)
                val activeP = player
                if (activeP != null && activeP.isPlaying) {
                    container.driverWatchdog.markStable()
                    container.analyticsEngine.onPlaybackHeartbeat()
                    // Build 266: Standard music widgets are strictly event-driven (zero 5s bitmap redraws).
                    // Only the opt-in Live Lyrics widget runs a lightweight, screen-aware line-change sync.
                    if (widgetLyricsJob?.isActive != true && WidgetUpdater.hasActiveLyricsWidgets(applicationContext)) {
                        syncLiveLyricsWidgetState(activeP, container, forceRefresh = false)
                    }
                }
            }
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            if (nm.getNotificationChannel(NOTIFICATION_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    NOTIFICATION_CHANNEL_ID,
                    getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = getString(R.string.notification_channel_desc)
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val exoPlayer = player
        if (intent != null && exoPlayer != null) {
            when (intent.action) {
                ACTION_TOGGLE_PLAY -> {
                    if (exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                        pingPongHost?.pauseBothDecks()
                        exoPlayer.pause()
                    } else {
                        exoPlayer.play()
                    }
                }
                ACTION_NEXT -> {
                    if (exoPlayer.hasNextMediaItem()) exoPlayer.seekToNextMediaItem()
                }
                ACTION_PREVIOUS -> {
                    if (exoPlayer.hasPreviousMediaItem()) exoPlayer.seekToPreviousMediaItem()
                    else exoPlayer.seekTo(0L)
                }
                ACTION_TOGGLE_FAVOURITE -> {
                    val trackId = exoPlayer.currentMediaItem?.mediaId?.toLongOrNull()
                    if (trackId != null) {
                        val snapshot = captureMainThreadSnapshot(exoPlayer)
                        val container = (application as VinChordApplication).container
                        serviceScope.launch(Dispatchers.IO) {
                            val track = container.database.trackDao().getById(trackId)
                            if (track != null) {
                                val nextFav = !track.isFavourite
                                container.database.trackDao().setFavourite(trackId, nextFav)
                                WidgetUpdater.updateAll(
                                    applicationContext,
                                    snapshot.copy(
                                        trackId = track.id,
                                        isFavourite = nextFav,
                                        artworkUri = track.displaySleeveUri.ifBlank { snapshot.artworkUri },
                                        durationMs = track.durationMs.takeIf { it > 0L } ?: snapshot.durationMs,
                                        formatLabel = buildWidgetFormatLabel(track, container.audioOutputMonitor.status.value.sourceFormat)
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
        return super.onStartCommand(intent, flags, startId)
    }

    private fun captureMainThreadSnapshot(exoPlayer: ExoPlayer): WidgetPlaybackSnapshot {
        val meta = exoPlayer.mediaMetadata
        val rawDuration = exoPlayer.duration
        val duration = rawDuration.coerceAtLeast(1L)
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        val percent = ((pos * 100L) / duration).toInt().coerceIn(0, 100)
        return WidgetPlaybackSnapshot(
            trackId = exoPlayer.currentMediaItem?.mediaId?.toLongOrNull() ?: -1L,
            title = meta.title?.toString().orEmpty(),
            artist = meta.artist?.toString().orEmpty(),
            artworkUri = meta.artworkUri?.toString().orEmpty(),
            isPlaying = exoPlayer.isPlaying,
            isFavourite = false,
            progressPercent = percent,
            durationMs = rawDuration.coerceAtLeast(0L)
        )
    }

    private fun buildWidgetFormatLabel(
        track: com.vinchord.player.data.local.TrackEntity?,
        source: AudioSourceFormat
    ): String {
        val codec = (track?.codec?.takeIf { it.isNotBlank() } ?: source.codec).uppercase()
        val sr = track?.sampleRateHz?.takeIf { it > 0 } ?: source.sampleRateHz
        val bits = track?.bitDepth?.takeIf { it > 0 } ?: source.bitDepth
        val srText = when {
            sr >= 1_000_000 -> String.format("%.1f MHZ", sr / 1_000_000.0)
            sr >= 1000 && sr % 1000 == 0 -> "${sr / 1000} KHZ"
            sr >= 1000 -> String.format("%.1f KHZ", sr / 1000.0)
            else -> ""
        }
        return when {
            bits > 0 && srText.isNotEmpty() -> "${bits}-BIT · $srText"
            codec.isNotEmpty() && srText.isNotEmpty() -> "$codec · $srText"
            codec.isNotEmpty() -> codec
            else -> "LOSSLESS"
        }
    }

    /**
     * Opt-in, zero-drain Live Lyrics widget synchronizer (Build 266).
     * Runs only when at least one LiveLyricsWidgetProvider instance is pinned AND playback is active.
     * Pauses automatically when the screen is off and pushes text-only partial updates strictly
     * when the active lyric line index changes.
     */
    private fun syncLiveLyricsWidgetState(
        exoPlayer: ExoPlayer,
        container: com.vinchord.player.di.AppContainer,
        forceRefresh: Boolean
    ) {
        if (!WidgetUpdater.hasActiveLyricsWidgets(applicationContext)) {
            widgetLyricsJob?.cancel()
            widgetLyricsJob = null
            return
        }
        if (forceRefresh) {
            widgetLyricsJob?.cancel()
            widgetLyricsJob = null
        } else if (widgetLyricsJob?.isActive == true) {
            return
        }

        widgetLyricsJob = serviceScope.launch(Dispatchers.Main.immediate) {
            val powerManager = getSystemService(Context.POWER_SERVICE) as? PowerManager
            var cachedTrackId = -1L
            var cachedParsed: ParsedLyrics? = null
            var lastPushedTrackId = -1L
            var lastPushedLineIndex = Int.MIN_VALUE

            while (isActive) {
                if (!WidgetUpdater.hasActiveLyricsWidgets(applicationContext)) {
                    break
                }
                val activeP = player ?: exoPlayer
                val playing = activeP.isPlaying
                val trackId = activeP.currentMediaItem?.mediaId?.toLongOrNull() ?: -1L
                val screenOn = powerManager?.isInteractive != false

                if (trackId != cachedTrackId) {
                    cachedTrackId = trackId
                    lastPushedLineIndex = Int.MIN_VALUE
                    cachedParsed = if (trackId > 0L) {
                        withContext(Dispatchers.IO) {
                            runCatching {
                                val track = container.database.trackDao().getById(trackId)
                                if (track != null) {
                                    val s = container.preferencesRepository.settingsFlow.first()
                                    val providerSettings = LyricsProviderSettings(
                                        onlineLyricsEnabled = s.onlineLyricsEnabled,
                                        enabledOrder = s.lyricsProviderOrder,
                                        disabledIds = s.disabledLyricsProviders
                                    ).reconciled()
                                    container.lyricsRepository.loadLyricsForTrack(
                                        track = track,
                                        allowOnline = providerSettings.onlineLyricsEnabled,
                                        providerSettings = providerSettings
                                    )
                                } else {
                                    val entity = container.database.lyricsDao().getForTrack(trackId)
                                    entity?.let {
                                        LrcParser.parse(
                                            syncedContent = it.syncedLrc,
                                            plainLyrics = it.plainLyrics,
                                            source = it.source,
                                            syncOffsetMs = it.syncOffsetMs
                                        )
                                    }
                                }
                            }.getOrNull()
                        }
                    } else {
                        null
                    }
                }

                if (screenOn) {
                    val parsed = cachedParsed
                    val lines = parsed?.lines.orEmpty()
                    val isSynced = parsed != null &&
                        (parsed.syncType == LyricsSyncType.LINE_SYNCED || parsed.syncType == LyricsSyncType.WORD_SYNCED) &&
                        lines.isNotEmpty()

                    if (!isSynced) {
                        if (lastPushedTrackId != trackId || lastPushedLineIndex != -2) {
                            lastPushedTrackId = trackId
                            lastPushedLineIndex = -2
                            val fallbackCurr = lines.firstOrNull()?.text?.trim().orEmpty()
                            val fallbackNext = lines.getOrNull(1)?.text?.trim().orEmpty()
                            WidgetUpdater.updateLiveLyricsTextOnly(
                                applicationContext,
                                WidgetLyricsLines(prevLine = "", currLine = fallbackCurr, nextLine = fallbackNext)
                            )
                        }
                    } else {
                        val posMs = activeP.currentPosition.coerceAtLeast(0L) + parsed.syncOffsetMs
                        var activeIdx = -1
                        for (i in lines.indices) {
                            if (lines[i].timeMs <= posMs) activeIdx = i else break
                        }
                        if (activeIdx < 0) activeIdx = 0
                        if (lastPushedTrackId != trackId || activeIdx != lastPushedLineIndex) {
                            lastPushedTrackId = trackId
                            lastPushedLineIndex = activeIdx
                            val prev = lines.getOrNull(activeIdx - 1)?.text?.trim().orEmpty()
                            val curr = lines.getOrNull(activeIdx)?.text?.trim().orEmpty()
                            val next = lines.getOrNull(activeIdx + 1)?.text?.trim().orEmpty()
                            WidgetUpdater.updateLiveLyricsTextOnly(
                                applicationContext,
                                WidgetLyricsLines(prevLine = prev, currLine = curr, nextLine = next)
                            )
                        }
                    }
                }

                if (!playing) {
                    // Stop loop cleanly when paused so 0% background work runs while idle
                    break
                }
                delay(if (screenOn) 500L else 2_500L)
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val exoPlayer = player
        if (exoPlayer == null || !exoPlayer.playWhenReady || exoPlayer.mediaItemCount == 0) {
            stopSelf()
        }
    }

    /**
     * OEM-compatible AudioTrack hardware-clock stall watchdog (Build 260).
     * Detects silent AudioFlinger stalls where Media3 stays in STATE_READY with isPlaying=true
     * while AudioTrack.getPlaybackHeadPosition() freezes or oscillates backward, and cleanly
     * re-initializes the AudioSink at the exact playback timestamp without user intervention.
     */
    private fun startAudioTrackStallWatchdog(fallbackPlayer: ExoPlayer, audioOutputMonitor: AudioOutputMonitor) {
        audioTrackStallWatchdogJob?.cancel()
        audioTrackStallWatchdogJob = serviceScope.launch(Dispatchers.Main.immediate) {
            var trackedMediaId: String? = null
            var lastResetNonce = stallWatchdogResetNonce
            var highWaterPosMs = -1L
            var lastPosMs = -1L
            var stalledWindowMs = 0L
            var attemptsForTrack = 0
            val pollMs = 600L

            while (isActive) {
                delay(pollMs)
                val activeP = player ?: fallbackPlayer
                val pState = activeP.playbackState
                if (!activeP.playWhenReady || pState == Player.STATE_ENDED || pState == Player.STATE_IDLE) {
                    stalledWindowMs = 0L
                    highWaterPosMs = -1L
                    lastPosMs = -1L
                    continue
                }
                if (usbAudioSink?.isDisconnectHeld() == true ||
                    usbAudioSink?.isDriverHandoffHeld() == true ||
                    NativeUsbAudioTransport.isActive()
                ) {
                    stalledWindowMs = 0L
                    highWaterPosMs = -1L
                    lastPosMs = -1L
                    continue
                }

                val curUri = activeP.currentMediaItem?.localConfiguration?.uri?.toString().orEmpty()
                val isRemoteHttp = curUri.startsWith("http://", ignoreCase = true) || curUri.startsWith("https://", ignoreCase = true)
                // Allow normal network buffering on remote HTTP streams; monitor STATE_READY stalls on ALL tracks
                // and stuck STATE_BUFFERING on local/downloaded files.
                if (pState == Player.STATE_BUFFERING && isRemoteHttp) {
                    stalledWindowMs = 0L
                    continue
                }

                val curMediaId = activeP.currentMediaItem?.mediaId
                val curPos = activeP.currentPosition.coerceAtLeast(0L)
                val curDur = activeP.duration
                val curNonce = stallWatchdogResetNonce

                // Ignore track changes, explicit seeks, or very end of track (within 1.5s of EOS)
                val trackChanged = curMediaId != trackedMediaId
                if (trackChanged || curNonce != lastResetNonce) {
                    trackedMediaId = curMediaId
                    lastResetNonce = curNonce
                    highWaterPosMs = curPos
                    lastPosMs = curPos
                    stalledWindowMs = 0L
                    if (trackChanged) attemptsForTrack = 0
                    continue
                }
                if (curDur > 0L && curPos >= curDur - 1_500L) {
                    stalledWindowMs = 0L
                    continue
                }

                val madeForwardProgress = pState == Player.STATE_READY &&
                    activeP.isPlaying &&
                    (highWaterPosMs < 0L || curPos > highWaterPosMs + 120L)
                val snappedBackward = lastPosMs >= 0L && curPos < lastPosMs - 150L
                if (madeForwardProgress && !snappedBackward) {
                    highWaterPosMs = curPos
                    lastPosMs = curPos
                    stalledWindowMs = 0L
                } else {
                    lastPosMs = curPos
                    stalledWindowMs += pollMs
                    val stallThresholdMs = if (pState == Player.STATE_BUFFERING) 3_000L else 2_400L
                    if (stalledWindowMs >= stallThresholdMs && attemptsForTrack < 2) {
                        attemptsForTrack += 1
                        val resumeIdx = activeP.currentMediaItemIndex
                        val resumePos = highWaterPosMs.coerceAtLeast(curPos).coerceAtLeast(0L)
                        VinChordLogger.log(
                            "WATCHDOG",
                            "Playback stall detected state=$pState isPlaying=${activeP.isPlaying} sup=${activeP.playbackSuppressionReason} pos=${curPos}ms highWater=${highWaterPosMs}ms attempt=$attemptsForTrack — re-initializing sink"
                        )
                        // Re-sync current route guard before re-opening AudioTrack
                        val liveRoute = audioOutputMonitor.status.value.route
                        speakerRateGuardA.updateRoute(liveRoute.routeKind, liveRoute.reportedSampleRatesHz)
                        speakerRateGuardB.updateRoute(liveRoute.routeKind, liveRoute.reportedSampleRatesHz)

                        val wasPlaying = activeP.playWhenReady
                        runCatching {
                            activeP.stop()
                            activeP.prepare()
                            if (resumeIdx in 0 until activeP.mediaItemCount) {
                                activeP.seekTo(resumeIdx, resumePos)
                            } else {
                                activeP.seekTo(resumePos)
                            }
                            activeP.playWhenReady = wasPlaying
                        }.onFailure { err ->
                            VinChordLogger.log("WATCHDOG", "AudioTrack stall recovery failed: ${err.message}")
                        }
                        stalledWindowMs = 0L
                        highWaterPosMs = resumePos
                        lastPosMs = resumePos
                        lastResetNonce = stallWatchdogResetNonce
                        delay(5_000L)
                    }
                }
            }
        }
    }

    override fun onDestroy() {
        audioTrackStallWatchdogJob?.cancel()
        audioTrackStallWatchdogJob = null
        widgetLyricsJob?.cancel()
        widgetLyricsJob = null
        usbHealthClearJob?.cancel()
        usbHealthClearJob = null
        runCatching { (application as? VinChordApplication)?.container?.usbExclusiveSafetyGuard?.markSessionClosed() }
        runCatching { (application as? VinChordApplication)?.container?.deviceCompatibilityManager?.markUsbConfigureInFlight(false) }
        abandonServiceAudioFocus()
        updateBitPerfectWakeLock(false)
        bitPerfectWakeLock = null
        pendingUnmuteJob?.cancel()
        transientRecoveryJob?.cancel()
        postHandoffRetryJob?.cancel()
        postHandoffRecoveryGate.cancel("Service destroyed")
        heartbeatJob?.cancel()
        val container = (application as VinChordApplication).container
        container.analyticsEngine.flushCurrentSpan()
        container.equalizerEngine.release()
        volumeReceiver?.let { runCatching { unregisterReceiver(it) } }
        volumeReceiver = null
        volumeObserver?.let { runCatching { contentResolver.unregisterContentObserver(it) } }
        volumeObserver = null
        usbVolumeJob?.cancel()
        container.usbDacManager.onDacDisconnected = null
        container.usbDacManager.onDacReconnected = null
        container.usbDacManager.onDifferentDacAttached = null
        container.audioOutputMonitor.stop()
        pingPongHost?.let { container.pingPongBridge.detachHost(it) }
        pingPongHost = null
        mediaSession?.run {
            release()
            mediaSession = null
        }
        runCatching { primaryDeckA?.release() }
        runCatching { peerDeckB?.release() }
        primaryDeckA = null
        peerDeckB = null
        activeIsDeckB = false
        bitmapLoader?.release()
        bitmapLoader = null
        player = null
        // Bounded synchronous USB teardown before async orchestrator shutdown so abrupt Recents swipes
        // cleanly reset alt=0, restore hardware volume, and rebind snd-usb-audio before process exit.
        if (NativeUsbAudioTransport.isActive()) {
            runCatching { NativeUsbAudioTransport.stop() }
            runCatching { container.usbDacManager.releaseActiveConnection() }
        }
        activeDirectUsbKey = null
        container.dspAudioProcessor.setUsbDirectTarget(null)
        usbAudioSink?.setDirectUsbTarget(null)
        if (::playbackOrchestrator.isInitialized) {
            val teardownJob = playbackOrchestrator.shutdownWithRelease("Service destroyed") {
                NativeUsbAudioTransport.stop()
                container.usbDacManager.releaseActiveConnection()
                container.usbDacManager.stop()
            }
            teardownJob.invokeOnCompletion {
                runCatching { usbControlDispatcher.close() }
                serviceScope.cancel()
            }
        } else {
            usbAudioSink?.setDirectUsbTarget(null)
            container.usbDacManager.stop()
            runCatching { usbControlDispatcher.close() }
            serviceScope.cancel()
        }
        super.onDestroy()
    }

    private data class SavedHandoffPlayerState(
        val hasPlayer: Boolean,
        val mediaItemIndex: Int,
        val mediaId: String?,
        val positionMs: Long,
        val playWhenReady: Boolean,
        val repeatMode: Int,
        val shuffleModeEnabled: Boolean,
        val playbackParameters: androidx.media3.common.PlaybackParameters
    )

    companion object {
        private const val USB_HW_VOLUME_DEBOUNCE_MS = 75L
        private const val USB_KERNEL_REBIND_SETTLE_MS = 220L
        private const val ANDROID_ROUTE_READY_TIMEOUT_MS = 1_200L
        private const val PLAYBACK_THREAD_FLUSH_ACK_TIMEOUT_MS = 600L
        private const val PLAYBACK_THREAD_PREP_ACK_TIMEOUT_MS = 3_500L
        const val NOTIFICATION_CHANNEL_ID = "vinchord_playback"
        const val ACTION_TOGGLE_PLAY = "com.vinchord.player.action.TOGGLE_PLAY"
        const val ACTION_NEXT = "com.vinchord.player.action.NEXT"
        const val ACTION_PREVIOUS = "com.vinchord.player.action.PREVIOUS"
        const val ACTION_TOGGLE_FAVOURITE = "com.vinchord.player.action.TOGGLE_FAVOURITE"
    }
}
