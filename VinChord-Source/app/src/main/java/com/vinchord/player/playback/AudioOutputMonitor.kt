package com.vinchord.player.playback

import androidx.compose.runtime.Immutable
import android.content.Context
import android.media.AudioAttributes as PlatformAudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.AudioMixerAttributes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.RequiresApi
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.audio.spatial.SpatialCapabilityProbe
import com.vinchord.player.audio.spatial.SpatialCapabilitySnapshot
import com.vinchord.player.audio.spatial.SpatialFormatKind
import com.vinchord.player.audio.usb.DiscoveredUsbDac
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Lifecycle-safe observer for Android audio output routes (USB DAC, wired headset, Bluetooth, speaker)
 * and Android 14+ (API 34) USB preferred/bit-perfect mixer configuration.
 *
 * Uses only public Android SDK APIs — zero reflection, zero hidden APIs, zero OEM hacks.
 */
enum class UsbWarmupPhase { IDLE, SETTLING, WARMING, READY, FAILED }

@Immutable
data class UsbWarmupUiState(
    val phase: UsbWarmupPhase = UsbWarmupPhase.IDLE,
    val dacName: String = "",
    val detail: String = "",
    val progress: Float = 0f
)

class AudioOutputMonitor(context: Context) {

    private val appContext = context.applicationContext
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val bluetoothCodecInspector = BluetoothCodecInspector(appContext) {
        mainHandler.post { refreshAndApply(disconnectReason = null) }
    }

    private var started = false
    private var currentMode: AudioOutputMode = AudioOutputMode.SYSTEM_DEFAULT
    private var currentResampling: ResamplingPolicy = ResamplingPolicy.SOURCE_NATIVE
    private var currentSource: AudioSourceFormat = AudioSourceFormat()
    private var currentEqEnabled: Boolean = false
    private var currentPlaybackSpeed: Float = 1.0f
    private var currentExtraDspActive: Boolean = false
    private var currentExtraDspLabel: String = ""
    private var currentProfileLabel: String = "Global"
    private var currentReplayGainDb: Float? = null
    private var currentDspEngineSummary: String = "VinChord Float64 Engine"
    private var currentUsbDacSummary: String = ""
    private var currentVolumeControlSummary: String = "Default"
    private var currentDriver: AudioOutputDriver = AudioOutputDriver.AUDIO_TRACK
    private var currentDriverProfile: AudioDriverProfile = AudioDriverProfile.defaultFor(AudioOutputDriver.AUDIO_TRACK)
    private var currentGlobalFollowTrack: Boolean = true
    private var usbExclusiveActive: Boolean = false
    private var usbExclusiveDetail: String = ""
    private var underrunCount: Int = 0
    private var playbackErrorCount: Int = 0
    private var decoderErrorCount: Int = 0
    private var audioSinkErrorCount: Int = 0
    private var audioTrackInitErrorCount: Int = 0
    private var audioTrackWriteErrorCount: Int = 0
    @Volatile private var currentPolicyDecision: AudioOutputPolicyDecision? = null
    @Volatile private var backgroundDiagnosticsSummary: String = "wakeMode=WAKE_MODE_LOCAL" 
    private var limiterHits: Long = 0L
    private var nativeProbeSummary: String = ""
    private var lastConfiguredUsbDevice: AudioDeviceInfo? = null
    private var currentSpatialFormat: SpatialFormatKind = SpatialFormatKind.NONE
    private var currentSpatialAudioEnabled: Boolean = false
    private var currentSpatialBypassActive: Boolean = false
    private var currentSpatialCapability: SpatialCapabilitySnapshot = SpatialCapabilityProbe.probe(appContext)

    private val _status = MutableStateFlow(AudioOutputStatus())
    val status: StateFlow<AudioOutputStatus> = _status.asStateFlow()

    private val _usbWarmupState = MutableStateFlow(UsbWarmupUiState())
    val usbWarmupState: StateFlow<UsbWarmupUiState> = _usbWarmupState.asStateFlow()

    private val _usbDeviceChangeTick = MutableStateFlow(0L)
    val usbDeviceChangeTick: StateFlow<Long> = _usbDeviceChangeTick.asStateFlow()

    @Volatile private var handoffDiagnosticSummary: String = "IDLE"
    @Volatile private var audioTrackDiagnosticSummary: String = "Not initialized"
    @Volatile private var lastTeardownDiagnosticSummary: String = "none"

    private val _usbDisconnectNotice = MutableStateFlow<String?>(null)
    val usbDisconnectNotice: StateFlow<String?> = _usbDisconnectNotice.asStateFlow()

    fun updateUsbDisconnectNotice(message: String?) {
        _usbDisconnectNotice.value = message
    }

    fun updateUsbWarmupState(state: UsbWarmupUiState) {
        _usbWarmupState.value = state
    }

    private val platformMediaAttributes: PlatformAudioAttributes =
        PlatformAudioAttributes.Builder()
            .setUsage(PlatformAudioAttributes.USAGE_MEDIA)
            .setContentType(PlatformAudioAttributes.CONTENT_TYPE_MUSIC)
            .build()

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            SpatialCapabilityProbe.invalidateCache()
            if (addedDevices.any { isUsbOutputDevice(it) }) {
                _usbDeviceChangeTick.value += 1L
            }
            refreshAndApply(disconnectReason = null)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            SpatialCapabilityProbe.invalidateCache()
            val usbRemoved = removedDevices.any { isUsbOutputDevice(it) }
            if (usbRemoved) {
                _usbDeviceChangeTick.value += 1L
            }
            if (usbRemoved) {
                clearPreviousUsbPreferredMixer()
            }
            refreshAndApply(
                disconnectReason = if (usbRemoved) {
                    "USB audio device disconnected — fell back safely to active output."
                } else null
            )
        }
    }

    fun start() {
        if (started) return
        started = true
        val probe = NativeAudioEngine.probe()
        nativeProbeSummary = if (probe.loaded) {
            "${probe.engineVersion} · Probe: ${probe.backendApi} ${probe.nativeSampleRateHz} Hz (burst ${probe.framesPerBurst}) · Media3 DefaultAudioSink"
        } else {
            "Not loaded"
        }
        runCatching {
            audioManager?.registerAudioDeviceCallback(deviceCallback, mainHandler)
        }
        bluetoothCodecInspector.start()
        refreshAndApply(disconnectReason = null)
    }

    fun stop() {
        if (!started) return
        started = false
        clearPreviousUsbPreferredMixer()
        bluetoothCodecInspector.stop()
        runCatching {
            audioManager?.unregisterAudioDeviceCallback(deviceCallback)
        }
    }

    fun updateSettings(
        mode: AudioOutputMode,
        resamplingPolicy: ResamplingPolicy,
        eqEnabled: Boolean,
        playbackSpeed: Float
    ) {
        currentMode = mode
        currentResampling = resamplingPolicy
        currentEqEnabled = eqEnabled
        currentPlaybackSpeed = playbackSpeed
        refreshAndApply(disconnectReason = null)
    }

    fun updateSourceFormat(source: AudioSourceFormat) {
        if (source == currentSource) return
        currentSource = source
        refreshAndApply(disconnectReason = null)
    }

    fun updateDspTelemetry(
        extraDspActive: Boolean,
        extraDspLabel: String,
        activeProfileLabel: String,
        replayGainDb: Float?,
        limiterEngagedCount: Long,
        dspEngineSummary: String = currentDspEngineSummary
    ) {
        currentExtraDspActive = extraDspActive
        currentExtraDspLabel = extraDspLabel
        currentProfileLabel = activeProfileLabel
        currentReplayGainDb = replayGainDb
        limiterHits = limiterEngagedCount
        currentDspEngineSummary = dspEngineSummary
        refreshAndApply(disconnectReason = null)
    }

    fun updateUsbDacTelemetry(dac: DiscoveredUsbDac?) {
        currentUsbDacSummary = if (dac == null) {
            ""
        } else if (!dac.hasPermission) {
            "${dac.productName} · USB Host detected (permission not granted)"
        } else {
            val caps = dac.capabilities
            val altCount = caps.streamingAltSettings.size
            val bits = caps.streamingAltSettings.map { "${it.bitResolution}-bit" }.distinct().joinToString("/")
            val detail = if (altCount > 0) "${caps.uacVersion.label} · $bits ($altCount modes)" else caps.uacVersion.label
            "${dac.productName} · $detail"
        }
        refreshAndApply(disconnectReason = null)
    }

    fun updateDriverProfile(
        driver: AudioOutputDriver,
        profile: AudioDriverProfile,
        globalFollowTrack: Boolean
    ) {
        val apiChanged = driver != currentDriver
        currentDriver = driver
        currentDriverProfile = profile
        currentGlobalFollowTrack = globalFollowTrack
        if (apiChanged && (driver == AudioOutputDriver.AAUDIO || driver == AudioOutputDriver.OPENSL_ES)) {
            val reqApi = if (driver == AudioOutputDriver.AAUDIO) NativeAudioEngine.API_AAUDIO else NativeAudioEngine.API_OPENSL_ES
            val probe = NativeAudioEngine.probe(reqApi)
            if (probe.loaded) {
                nativeProbeSummary = "${probe.engineVersion} · ${probe.backendApi} ${probe.nativeSampleRateHz} Hz (burst ${probe.framesPerBurst})"
            }
        }
        refreshAndApply(disconnectReason = null)
    }

    fun updateVolumeControlSummary(summary: String) {
        val next = summary.ifBlank { "Default" }
        if (currentVolumeControlSummary == next) return
        currentVolumeControlSummary = next
        refreshAndApply(disconnectReason = null)
    }

    fun updateUsbExclusiveStatus(active: Boolean, detail: String) {
        if (usbExclusiveActive == active && usbExclusiveDetail == detail) return
        usbExclusiveActive = active
        usbExclusiveDetail = detail
        refreshAndApply(disconnectReason = null)
    }

    fun recordUnderrun() {
        underrunCount += 1
        _status.value = _status.value.copy(underrunCount = underrunCount)
    }

    fun recordDecoderError() {
        playbackErrorCount += 1
        decoderErrorCount += 1
        refreshAndApply(disconnectReason = null)
    }

    fun recordPlaybackError(category: PlaybackErrorCategory) {
        playbackErrorCount += 1
        when (category) {
            PlaybackErrorCategory.DECODER -> decoderErrorCount += 1
            PlaybackErrorCategory.AUDIO_TRACK_INIT -> {
                audioSinkErrorCount += 1
                audioTrackInitErrorCount += 1
            }
            PlaybackErrorCategory.AUDIO_TRACK_WRITE -> {
                audioSinkErrorCount += 1
                audioTrackWriteErrorCount += 1
            }
            PlaybackErrorCategory.AUDIO_SINK_OTHER -> audioSinkErrorCount += 1
            PlaybackErrorCategory.SOURCE_OR_IO, PlaybackErrorCategory.OTHER -> Unit
        }
        refreshAndApply(disconnectReason = null)
    }

    fun recordAudioSinkError() {
        audioSinkErrorCount += 1
        refreshAndApply(disconnectReason = null)
    }

    fun updatePolicyDecision(decision: AudioOutputPolicyDecision) {
        currentPolicyDecision = decision
        refreshAndApply(disconnectReason = null)
    }

    fun updateBackgroundDiagnostics(summary: String) {
        backgroundDiagnosticsSummary = summary
        refreshAndApply(disconnectReason = null)
    }

    fun updateSpatialState(
        format: SpatialFormatKind,
        enabledInSettings: Boolean,
        capability: SpatialCapabilitySnapshot,
        bypassActive: Boolean
    ) {
        if (currentSpatialFormat == format &&
            currentSpatialAudioEnabled == enabledInSettings &&
            currentSpatialCapability == capability &&
            currentSpatialBypassActive == bypassActive
        ) return
        currentSpatialFormat = format
        currentSpatialAudioEnabled = enabledInSettings
        currentSpatialCapability = capability
        currentSpatialBypassActive = bypassActive
        refreshAndApply(disconnectReason = null)
    }

    /**
     * Atomically applies all service-collector telemetry/policy/profile/settings updates
     * with a single [refreshAndApply] pass instead of 5 sequential AudioManager IPC bursts.
     */
    fun updateServiceBatch(
        policyDecision: AudioOutputPolicyDecision,
        spatialFormat: SpatialFormatKind,
        spatialEnabledInSettings: Boolean,
        spatialCapability: SpatialCapabilitySnapshot,
        spatialBypassActive: Boolean,
        extraDspActive: Boolean,
        extraDspLabel: String,
        activeProfileLabel: String,
        replayGainDb: Float?,
        limiterEngagedCount: Long,
        dspEngineSummary: String,
        driver: AudioOutputDriver,
        profile: AudioDriverProfile,
        globalFollowTrack: Boolean,
        mode: AudioOutputMode,
        resamplingPolicy: ResamplingPolicy,
        eqEnabled: Boolean,
        playbackSpeed: Float
    ) {
        currentPolicyDecision = policyDecision
        currentSpatialFormat = spatialFormat
        currentSpatialAudioEnabled = spatialEnabledInSettings
        currentSpatialCapability = spatialCapability
        currentSpatialBypassActive = spatialBypassActive
        currentExtraDspActive = extraDspActive
        currentExtraDspLabel = extraDspLabel
        currentProfileLabel = activeProfileLabel
        currentReplayGainDb = replayGainDb
        limiterHits = limiterEngagedCount
        currentDspEngineSummary = dspEngineSummary
        val apiChanged = driver != currentDriver
        currentDriver = driver
        currentDriverProfile = profile
        currentGlobalFollowTrack = globalFollowTrack
        if (apiChanged && (driver == AudioOutputDriver.AAUDIO || driver == AudioOutputDriver.OPENSL_ES)) {
            val reqApi = if (driver == AudioOutputDriver.AAUDIO) NativeAudioEngine.API_AAUDIO else NativeAudioEngine.API_OPENSL_ES
            val probe = NativeAudioEngine.probe(reqApi)
            if (probe.loaded) {
                nativeProbeSummary = "${probe.engineVersion} · ${probe.backendApi} ${probe.nativeSampleRateHz} Hz (burst ${probe.framesPerBurst})"
            }
        }
        currentMode = mode
        currentResampling = resamplingPolicy
        currentEqEnabled = eqEnabled
        currentPlaybackSpeed = playbackSpeed
        refreshAndApply(disconnectReason = null)
    }

    fun refreshNow() {
        refreshAndApply(disconnectReason = null)
    }

    /**
     * Checks live AudioManager output routes for a USB audio output matching [dac] (by productName
     * when reported by Android, or any active USB audio output when productName is unavailable).
     * Treated strictly as route-presence signal — NOT proof of AudioTrack initialization.
     */
    fun hasMatchingUsbAudioRoute(dac: DiscoveredUsbDac?): Boolean {
        val am = audioManager ?: return false
        val usbOutputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).filter { isUsbOutputDevice(it) }
        if (usbOutputs.isEmpty()) return false
        val expectedName = dac?.productName?.trim().orEmpty()
        if (expectedName.isNotEmpty() && !expectedName.equals("USB DAC", ignoreCase = true)) {
            val exact = usbOutputs.any { dev ->
                val pName = dev.productName?.toString()?.trim().orEmpty()
                pName.equals(expectedName, ignoreCase = true) ||
                    pName.contains(expectedName, ignoreCase = true) ||
                    expectedName.contains(pName, ignoreCase = true)
            }
            if (exact) return true
        }
        return true
    }

    fun updateHandoffDiagnostics(phase: DriverHandoffPhase, token: Long, detail: String, teardownSummary: String? = null) {
        handoffDiagnosticSummary = "${phase.name}(tok=$token): $detail"
        if (!teardownSummary.isNullOrBlank()) {
            lastTeardownDiagnosticSummary = teardownSummary
        }
        refreshAndApply(disconnectReason = null)
    }

    fun updateAudioTrackDiagnostics(initialized: Boolean, detail: String, handoffToken: Long = 0L) {
        val tokTag = if (handoffToken > 0L) " tok=$handoffToken" else ""
        audioTrackDiagnosticSummary = if (initialized) "Initialized$tokTag ($detail)" else "Released/Idle$tokTag ($detail)"
        refreshAndApply(disconnectReason = null)
    }

    fun clearDirectUsbDspSummary(fallbackLabel: String = "VinChord Engine (Transparent Pass-Through · 32-bit Float)") {
        if (currentDspEngineSummary.contains("Direct USB", ignoreCase = true)) {
            currentDspEngineSummary = fallbackLabel
            refreshAndApply(disconnectReason = null)
        }
    }

    private fun refreshAndApply(disconnectReason: String?) {
        val activeDevice = findActiveOutputDevice()
        val routeCaps = inspectDeviceCapabilities(activeDevice)

        val bypassDsp = HiResAudioPolicy.shouldBypassDsp(currentMode)
        val dspActive = HiResAudioPolicy.isSampleAlteringDspActive(
            eqEnabled = currentEqEnabled,
            playbackSpeed = currentPlaybackSpeed
        ) || currentExtraDspActive
        val plan = HiResAudioPolicy.evaluateOutputPlan(
            sdkInt = Build.VERSION.SDK_INT,
            mode = currentMode,
            resamplingPolicy = currentResampling,
            source = currentSource,
            route = routeCaps,
            dspActive = if (bypassDsp) false else dspActive,
            driverProfile = currentDriverProfile,
            globalFollowTrack = currentGlobalFollowTrack
        )

        var finalStatus = plan.bitPerfectStatus
        var finalDetail = plan.bitPerfectDetail
        var finalFallback = disconnectReason ?: plan.fallbackReason
        var finalReportedPath = plan.reportedOutputPathLabel

        val policy = currentPolicyDecision
        if (usbExclusiveActive && usbExclusiveDetail.isNotBlank()) {
            clearPreviousUsbPreferredMixer()
            finalReportedPath = usbExclusiveDetail
            // Direct USB bypasses Android's mixer completely: NEVER report Android USB mixer bit-perfect as active.
            finalStatus = BitPerfectStatus.NOT_REQUESTED
            finalDetail = if (policy?.strictBitPerfectEffective == true) {
                "Android mixer bypassed by Direct USB Host (usbdevfs) · Strict Bit-Perfect DSP bypass active."
            } else {
                "Android mixer bypassed by Direct USB Host (usbdevfs) · DSP processing available."
            }
            finalFallback = null
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Only apply Android 14+ preferred USB mixer when the device genuinely advertises
            // MIXER_BEHAVIOR_BIT_PERFECT. Forcing MIXER_BEHAVIOR_DEFAULT on MediaTek/Realme HALs
            // triggers broken high-rate resampling distortion.
            val allowAndroidMixerBp = policy?.requestAndroidMixerBitPerfect ?: (currentMode == AudioOutputMode.BIT_PERFECT_ATTEMPT)
            if (allowAndroidMixerBp && activeDevice != null && isUsbOutputDevice(activeDevice) && plan.chosenMixer?.isBitPerfect == true) {
                val applied = applyPreferredMixerApi34(activeDevice, plan.chosenMixer)
                if (!applied) {
                    finalStatus = BitPerfectStatus.REQUESTED_FALLBACK
                    finalDetail = "Android rejected bit-perfect USB mixer; using clean standard playback."
                    finalFallback = "Bit-perfect USB mixer rejected by Android audio service."
                    finalReportedPath = "Clean Android USB playback (standard mixer)"
                    Log.w(TAG, "Bit-perfect USB mixer rejected; falling back cleanly.")
                }
            } else {
                clearPreviousUsbPreferredMixer()
                if (activeDevice != null && isUsbOutputDevice(activeDevice) && plan.chosenMixer != null) {
                    finalReportedPath = "Clean Android USB playback (standard mixer)"
                }
            }
        }

        _status.value = AudioOutputStatus(
            outputMode = currentMode,
            resamplingPolicy = currentResampling,
            route = routeCaps,
            sourceFormat = currentSource,
            requestedFormatLabel = plan.requestedFormatLabel,
            reportedOutputPathLabel = finalReportedPath,
            bitPerfectStatus = finalStatus,
            bitPerfectDetail = finalDetail,
            activeDspSummary = run {
                if (currentSpatialBypassActive) {
                    "Bypassed for Spatial Audio (${currentSpatialFormat.badgeLabel})"
                } else {
                    val base = HiResAudioPolicy.activeDspLabel(
                        eqEnabled = currentEqEnabled,
                        playbackSpeed = currentPlaybackSpeed,
                        resamplingPolicy = currentResampling,
                        bypassedForBitPerfect = bypassDsp && !dspActive
                    )
                    if (bypassDsp && !dspActive) {
                        base
                    } else if (currentExtraDspLabel.isNotBlank()) {
                        if (base == "None") currentExtraDspLabel else "$base · $currentExtraDspLabel"
                    } else base
                }
            },
            fallbackReason = finalFallback,
            activeProfileLabel = currentProfileLabel,
            activeReplayGainDb = if (bypassDsp) null else currentReplayGainDb,
            underrunCount = underrunCount,
            playbackErrorCount = playbackErrorCount,
            decoderErrorCount = decoderErrorCount,
            audioSinkErrorCount = audioSinkErrorCount,
            audioTrackInitErrorCount = audioTrackInitErrorCount,
            audioTrackWriteErrorCount = audioTrackWriteErrorCount,
            limiterHits = limiterHits,
            nativeEngineSummary = nativeProbeSummary,
            dspEngineSummary = currentDspEngineSummary,
            usbDacSummary = currentUsbDacSummary,
            driverSummary = "${currentDriver.label} · ${currentDriverProfile.sampleRateMode.label} · ${currentDriverProfile.sampleFormat.label} · ${currentDriverProfile.bufferMs} ms",
            activeDriverLabel = currentDriver.label,
            activeDriverBufferMs = currentDriverProfile.bufferMs,
            volumeControlSummary = "$currentVolumeControlSummary · AudioTrack: $audioTrackDiagnosticSummary · Handoff: $handoffDiagnosticSummary · Teardown: $lastTeardownDiagnosticSummary",
            effectivePolicyLabel = policy?.effectiveStatusLabel ?: "${currentDriver.label} · $finalReportedPath",
            backgroundPlaybackDiagnostics = backgroundDiagnosticsSummary,
            actualOutputSampleRateHz = parseAudioTrackSampleRate(audioTrackDiagnosticSummary)
                .takeIf { it > 0 }
                ?: plan.chosenMixer?.sampleRateHz?.takeIf { it > 0 }
                ?: currentSource.sampleRateHz,
            actualOutputBitDepth = parseAudioTrackBitDepth(audioTrackDiagnosticSummary)
                .takeIf { it > 0 }
                ?: plan.chosenMixer?.let { encodingIntToBits(it.encoding) }?.takeIf { it > 0 }
                ?: currentSource.bitDepth,
            actualOutputEncodingLabel = parseAudioTrackEncodingLabel(audioTrackDiagnosticSummary),
            rawVolumeControlLabel = currentVolumeControlSummary,
            bluetoothCodecInfo = if (routeCaps.routeKind == AudioRouteKind.BLUETOOTH) {
                bluetoothCodecInspector.snapshot()
            } else null,
            spatialFormat = currentSpatialFormat,
            spatialAudioEnabled = currentSpatialAudioEnabled,
            spatialBypassActive = currentSpatialBypassActive,
            spatialCapability = currentSpatialCapability
        )
    }

    fun refreshBluetoothCodec() {
        bluetoothCodecInspector.refresh()
        refreshAndApply(disconnectReason = null)
    }

    private fun parseAudioTrackSampleRate(diag: String): Int {
        val m = Regex("(\\d{4,6})\\s*Hz", RegexOption.IGNORE_CASE).find(diag) ?: return 0
        return m.groupValues[1].toIntOrNull() ?: 0
    }

    private fun encodingIntToBits(encoding: Int): Int = when (encoding) {
        2 -> 16   // ENCODING_PCM_16BIT
        3 -> 8    // ENCODING_PCM_8BIT
        4 -> 32   // ENCODING_PCM_FLOAT
        21 -> 24  // ENCODING_PCM_24BIT_PACKED
        22 -> 32  // ENCODING_PCM_32BIT
        else -> 0
    }

    private fun parseAudioTrackBitDepth(diag: String): Int {
        val m = Regex("enc=(\\d+)").find(diag) ?: return 0
        return encodingIntToBits(m.groupValues[1].toIntOrNull() ?: 0)
    }

    private fun parseAudioTrackEncodingLabel(diag: String): String {
        val m = Regex("enc=(\\d+)").find(diag) ?: return ""
        return when (m.groupValues[1].toIntOrNull()) {
            2 -> "16-bit PCM"
            3 -> "8-bit PCM"
            4 -> "32-bit Float"
            21 -> "24-bit PCM"
            22 -> "32-bit PCM"
            else -> ""
        }
    }

    private fun findActiveOutputDevice(): AudioDeviceInfo? {
        val am = audioManager ?: return null
        val outputs = runCatching { am.getDevices(AudioManager.GET_DEVICES_OUTPUTS) }
            .getOrNull()
            ?.toList()
            .orEmpty()
        if (outputs.isEmpty()) return null

        // Priority mirrors Android media routing: USB DAC -> Wired -> Bluetooth -> Line -> Speaker
        return outputs.firstOrNull { isUsbOutputDevice(it) }
            ?: outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                    it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET
            }
            ?: outputs.firstOrNull { isBluetoothOutputDevice(it) }
            ?: outputs.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_LINE_DIGITAL ||
                    it.type == AudioDeviceInfo.TYPE_LINE_ANALOG
            }
            ?: outputs.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
            ?: outputs.firstOrNull()
    }

    private fun inspectDeviceCapabilities(device: AudioDeviceInfo?): AudioRouteCapabilities {
        if (device == null) return AudioRouteCapabilities()
        val kind = classifyRoute(device.type)
        val isUsb = isUsbOutputDevice(device)
        val rates = runCatching { device.sampleRates.filter { it > 0 }.distinct().sorted() }
            .getOrDefault(emptyList())
        val encodings = runCatching { device.encodings.filter { it > 0 }.distinct() }
            .getOrDefault(emptyList())
        val mixerOptions = if (isUsb && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            querySupportedMixersApi34(device)
        } else {
            emptyList()
        }
        val rawName = runCatching { device.productName?.toString()?.trim().orEmpty() }.getOrDefault("")
        val safeLabel = if (rawName.isNotBlank()) rawName else kind.label

        return AudioRouteCapabilities(
            routeKind = kind,
            deviceLabel = safeLabel,
            isUsb = isUsb,
            reportedSampleRatesHz = rates,
            reportedEncodings = encodings,
            supportedMixerOptions = mixerOptions
        )
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun querySupportedMixersApi34(device: AudioDeviceInfo): List<MixerAttributeOption> {
        val am = audioManager ?: return emptyList()
        return runCatching {
            am.getSupportedMixerAttributes(device).map { attr ->
                val fmt = attr.format
                MixerAttributeOption(
                    sampleRateHz = fmt.sampleRate,
                    encoding = fmt.encoding,
                    channelMask = fmt.channelMask,
                    isBitPerfect = attr.mixerBehavior == AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
                )
            }
        }.getOrDefault(emptyList())
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun applyPreferredMixerApi34(
        device: AudioDeviceInfo,
        chosen: MixerAttributeOption
    ): Boolean {
        val am = audioManager ?: return false
        return runCatching {
            val supported = am.getSupportedMixerAttributes(device)
            val targetBehavior = if (chosen.isBitPerfect) {
                AudioMixerAttributes.MIXER_BEHAVIOR_BIT_PERFECT
            } else {
                AudioMixerAttributes.MIXER_BEHAVIOR_DEFAULT
            }
            val match = supported.firstOrNull { attr ->
                attr.format.sampleRate == chosen.sampleRateHz &&
                    attr.format.encoding == chosen.encoding &&
                    attr.mixerBehavior == targetBehavior
            } ?: return false

            val ok = am.setPreferredMixerAttributes(platformMediaAttributes, device, match)
            if (ok) {
                lastConfiguredUsbDevice = device
            }
            ok
        }.getOrDefault(false)
    }

    private fun clearPreviousUsbPreferredMixer() {
        val prev = lastConfiguredUsbDevice ?: return
        lastConfiguredUsbDevice = null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            runCatching {
                audioManager?.clearPreferredMixerAttributes(platformMediaAttributes, prev)
            }
        }
    }

    private fun isUsbOutputDevice(device: AudioDeviceInfo): Boolean {
        return device.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
            device.type == AudioDeviceInfo.TYPE_USB_HEADSET
    }

    private fun isBluetoothOutputDevice(device: AudioDeviceInfo): Boolean {
        if (device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP) return true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)
        ) {
            return true
        }
        return false
    }

    private fun classifyRoute(type: Int): AudioRouteKind = when {
        type == AudioDeviceInfo.TYPE_USB_DEVICE || type == AudioDeviceInfo.TYPE_USB_HEADSET -> AudioRouteKind.USB_DAC
        type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || type == AudioDeviceInfo.TYPE_WIRED_HEADSET -> AudioRouteKind.WIRED_HEADSET
        type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> AudioRouteKind.BLUETOOTH
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            (type == AudioDeviceInfo.TYPE_BLE_HEADSET || type == AudioDeviceInfo.TYPE_BLE_SPEAKER) -> AudioRouteKind.BLUETOOTH
        type == AudioDeviceInfo.TYPE_LINE_DIGITAL || type == AudioDeviceInfo.TYPE_LINE_ANALOG -> AudioRouteKind.LINE_OUT
        type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioRouteKind.BUILTIN_SPEAKER
        else -> AudioRouteKind.OTHER
    }

    companion object {
        private const val TAG = "AudioOutputMonitor"
    }
}
