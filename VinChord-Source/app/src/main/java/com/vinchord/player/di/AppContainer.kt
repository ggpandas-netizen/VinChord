package com.vinchord.player.di

import android.content.Context
import com.vinchord.player.analytics.ListeningAnalyticsEngine
import com.vinchord.player.audio.blend.BeatWeaveAutoMixEngine
import com.vinchord.player.audio.blend.BeatWeaveModelManager
import com.vinchord.player.audio.compatibility.DeviceCompatibilityManager
import com.vinchord.player.audio.driver.AudioDriverWatchdog
import com.vinchord.player.audio.usb.UsbDacManager
import com.vinchord.player.cast.VinChordCastManager
import com.vinchord.player.cloud.CloudMusicManager
import com.vinchord.player.cloud.CloudOfflineCache
import com.vinchord.player.data.local.PreferencesRepository
import com.vinchord.player.data.local.VinChordDatabase
import com.vinchord.player.data.repository.LibraryPagingProvider
import com.vinchord.player.data.repository.EqStudioRepository
import com.vinchord.player.library.ArtworkRepository
import com.vinchord.player.library.LocalMusicScanner
import com.vinchord.player.library.ArtistEnrichmentRepository
import com.vinchord.player.library.MetadataEnrichmentService
import com.vinchord.player.library.audioidentity.AudioIdentityRepository
import com.vinchord.player.lyrics.AudioFingerprintEngine
import com.vinchord.player.lyrics.LyricsRepository
import com.vinchord.player.lyrics.LyricsTranslationManager
import com.vinchord.player.playback.AudioOutputMonitor
import com.vinchord.player.playback.EqualizerEngine
import com.vinchord.player.playback.MultiQueueManager
import com.vinchord.player.playback.PingPongDeckBridge
import com.vinchord.player.playback.PlaybackController
import com.vinchord.player.playback.VinChordDspAudioProcessor
import com.vinchord.player.scrobble.ScrobbleManager
import com.vinchord.player.audio.compatibility.UsbExclusiveSafetyGuard
import com.vinchord.player.audio.verification.DebugPcmTap
import com.vinchord.player.update.UpdateManager

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    // Startup-critical preferences repository (read immediately by splash gate)
    val preferencesRepository: PreferencesRepository = PreferencesRepository(appContext)

    // Lazy singletons: initialized on first access to keep Application.onCreate() cold-start fast
    val database: VinChordDatabase by lazy { VinChordDatabase.getInstance(appContext) }
    val libraryPagingProvider: LibraryPagingProvider by lazy { LibraryPagingProvider(database.trackDao()) }
    val equalizerEngine: EqualizerEngine by lazy { EqualizerEngine() }
    val audioOutputMonitor: AudioOutputMonitor by lazy { AudioOutputMonitor(appContext) }
    val dspAudioProcessor: VinChordDspAudioProcessor by lazy { VinChordDspAudioProcessor() }
    val pingPongBridge: PingPongDeckBridge by lazy { PingPongDeckBridge() }
    val eqStudioRepository: EqStudioRepository by lazy {
        EqStudioRepository(appContext, database.eqStudioDao(), dspAudioProcessor)
    }
    val usbDacManager: UsbDacManager by lazy { UsbDacManager(appContext) }
    val deviceCompatibilityManager: DeviceCompatibilityManager by lazy { DeviceCompatibilityManager(appContext) }
    val beatWeaveModelManager: BeatWeaveModelManager by lazy { BeatWeaveModelManager(appContext) }
    val autoMixEngine: BeatWeaveAutoMixEngine by lazy { BeatWeaveAutoMixEngine(appContext, beatWeaveModelManager) }
    val driverWatchdog: AudioDriverWatchdog by lazy { AudioDriverWatchdog(appContext) }
    val analyticsEngine: ListeningAnalyticsEngine by lazy {
        ListeningAnalyticsEngine(
            analyticsDao = database.analyticsDao(),
            trackDao = database.trackDao()
        )
    }
    val cloudOfflineCache: CloudOfflineCache by lazy { CloudOfflineCache(appContext) }
    val castManager: VinChordCastManager by lazy { VinChordCastManager(appContext) }
    val playbackController: PlaybackController by lazy {
        PlaybackController(
            context = appContext,
            trackDao = database.trackDao(),
            autoMixEngineProvider = { autoMixEngine },
            dspAudioProcessor = dspAudioProcessor,
            pingPongBridge = pingPongBridge,
            cloudOfflineCache = cloudOfflineCache,
            castManager = castManager
        )
    }
    val localMusicScanner: LocalMusicScanner by lazy {
        LocalMusicScanner(
            context = appContext,
            trackDao = database.trackDao()
        )
    }
    val artworkRepository: ArtworkRepository by lazy { ArtworkRepository(appContext) }
    val audioIdentityRepository: AudioIdentityRepository by lazy {
        AudioIdentityRepository(appContext, database.audioIdentityDao())
    }
    val metadataEnrichmentService: MetadataEnrichmentService by lazy { MetadataEnrichmentService() }
    val artistEnrichmentRepository: ArtistEnrichmentRepository by lazy { ArtistEnrichmentRepository(appContext, database.artistProfileDao()) }
    val lyricsRepository: LyricsRepository by lazy {
        LyricsRepository(
            context = appContext,
            lyricsDao = database.lyricsDao()
        )
    }
    val fingerprintEngine: AudioFingerprintEngine by lazy {
        AudioFingerprintEngine(
            context = appContext,
            fingerprintDao = database.fingerprintDao()
        )
    }
    val scrobbleManager: ScrobbleManager by lazy { ScrobbleManager(appContext) }
    val multiQueueManager: MultiQueueManager by lazy { MultiQueueManager(appContext) }
    val cloudMusicManager: CloudMusicManager by lazy { CloudMusicManager(appContext) }
    val lyricsTranslationManager: LyricsTranslationManager by lazy { LyricsTranslationManager(appContext) }
    val updateManager: UpdateManager by lazy { UpdateManager(appContext) }
    val usbExclusiveSafetyGuard: UsbExclusiveSafetyGuard by lazy { UsbExclusiveSafetyGuard(appContext) }

    init {
        DebugPcmTap.configureDirectory(appContext)
    }
}
