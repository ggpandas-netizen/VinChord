package com.vinchord.player.playback

import androidx.compose.runtime.Immutable
import android.annotation.SuppressLint
import android.media.AudioFormat
import android.os.Build
import com.vinchord.player.audio.driver.AudioDriverProfile
import com.vinchord.player.audio.driver.DriverSampleFormat
import com.vinchord.player.audio.driver.DriverSampleRateMode
import com.vinchord.player.audio.spatial.SpatialCapabilitySnapshot
import com.vinchord.player.audio.spatial.SpatialFormatKind
import com.vinchord.player.audio.usb.NativeUsbAudioTransport

enum class AudioOutputMode(val label: String, val summary: String) {
    SYSTEM_DEFAULT(
        label = "System Default",
        summary = "Standard Android/Media3 playback and system mixer."
    ),
    BEST_EFFORT_HIRES(
        label = "Best-Effort Hi-Res",
        summary = "Preserves high-res PCM with float output and preferred USB mixer rate where reported."
    ),
    BIT_PERFECT_ATTEMPT(
        label = "Bit-Perfect Attempt",
        summary = "Requests Android 14+ USB bit-perfect mixer and bypasses all in-app DSP. Falls back safely if unsupported."
    )
}

enum class ResamplingPolicy(val label: String, val summary: String) {
    SOURCE_NATIVE(
        label = "Native Source Rate",
        summary = "Default. Requests the source sample rate without upsampling."
    ),
    MATCH_OUTPUT_PREFERRED(
        label = "Match Output Rate (Opt-In DSP)",
        summary = "Allows resampling to the active output route's highest reported PCM rate."
    )
}

enum class AudioRouteKind(val label: String) {
    USB_DAC("USB Audio / DAC"),
    WIRED_HEADSET("Wired Headphones / Headset"),
    BLUETOOTH("Bluetooth Audio"),
    LINE_OUT("Line / Digital Output"),
    BUILTIN_SPEAKER("Built-in Speaker"),
    OTHER("External Audio Route"),
    UNKNOWN("Unknown Route")
}

enum class BitPerfectStatus(val label: String) {
    NOT_REQUESTED("Not requested"),
    UNAVAILABLE_ANDROID_VERSION("Unavailable (requires Android 14+)"),
    UNAVAILABLE_NON_USB_ROUTE("Unavailable (USB DAC route required)"),
    UNSUPPORTED_BY_ROUTE("Unsupported by route / Android mixer"),
    BYPASSED_DSP_ACTIVE("Bypassed (in-app DSP active)"),
    REQUESTED_AND_ACCEPTED("Requested & accepted by Android USB mixer"),
    REQUESTED_FALLBACK("Requested — fell back to standard mixer")
}

@Immutable
data class AudioSourceFormat(
    val container: String = "",
    val codec: String = "",
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channelCount: Int = 0,
    val bitrateKbps: Int = 0
) {
    fun displaySummary(): String {
        val parts = mutableListOf<String>()
        val fmt = container.ifBlank { codec }
        if (fmt.isNotBlank()) parts.add(fmt.uppercase())
        if (bitDepth > 0) parts.add("${bitDepth}-bit")
        if (sampleRateHz > 0) {
            val khz = sampleRateHz / 1000.0
            val rateStr = if (sampleRateHz % 1000 == 0) "${sampleRateHz / 1000} kHz" else String.format("%.1f kHz", khz)
            parts.add(rateStr)
        }
        if (channelCount > 0) {
            parts.add(if (channelCount == 2) "Stereo" else if (channelCount == 1) "Mono" else "${channelCount}ch")
        }
        return if (parts.isEmpty()) "Unknown source format" else parts.joinToString(" · ")
    }
}

@Immutable
data class MixerAttributeOption(
    val sampleRateHz: Int,
    val encoding: Int,
    val channelMask: Int,
    val isBitPerfect: Boolean
)

@Immutable
data class AudioRouteCapabilities(
    val routeKind: AudioRouteKind = AudioRouteKind.UNKNOWN,
    val deviceLabel: String = "Unknown",
    val isUsb: Boolean = false,
    val reportedSampleRatesHz: List<Int> = emptyList(),
    val reportedEncodings: List<Int> = emptyList(),
    val supportedMixerOptions: List<MixerAttributeOption> = emptyList()
) {
    val supportsBitPerfectMixer: Boolean
        get() = supportedMixerOptions.any { it.isBitPerfect }

    fun reportedRatesSummary(): String {
        if (reportedSampleRatesHz.isEmpty()) return "Unknown"
        return reportedSampleRatesHz.sorted().distinct().joinToString(", ") { hz ->
            if (hz % 1000 == 0) "${hz / 1000} kHz" else String.format("%.1f kHz", hz / 1000.0)
        }
    }

    fun reportedEncodingsSummary(): String {
        if (reportedEncodings.isEmpty()) return "Unknown"
        return reportedEncodings.distinct().mapNotNull { encodingToLabel(it) }
            .ifEmpty { listOf("Unknown") }
            .joinToString(", ")
    }

    fun cleanDeviceName(): String {
        val raw = deviceLabel.trim()
        val stripped = raw
            .removePrefix("USB-Audio - ")
            .removePrefix("USB Audio - ")
            .removePrefix("USB-Audio-")
            .trim()
        return stripped.ifBlank { routeKind.label }
    }

    fun maxCapabilitySummary(): String {
        val maxBits = reportedEncodings.map { encodingToBits(it) }.filter { it > 0 }.maxOrNull() ?: 0
        val maxRate = reportedSampleRatesHz.filter { it > 0 }.maxOrNull() ?: 0
        val rateStr = if (maxRate > 0) {
            if (maxRate % 1000 == 0) "${maxRate / 1000} kHz" else String.format("%.1f kHz", maxRate / 1000.0)
        } else ""
        return when {
            maxBits > 0 && rateStr.isNotBlank() -> "Up to ${maxBits}-bit / $rateStr"
            rateStr.isNotBlank() -> "Up to $rateStr"
            maxBits > 0 -> "Up to ${maxBits}-bit PCM"
            else -> "Capabilities unknown"
        }
    }
}

@Immutable
data class AudioOutputStatus(
    val outputMode: AudioOutputMode = AudioOutputMode.SYSTEM_DEFAULT,
    val resamplingPolicy: ResamplingPolicy = ResamplingPolicy.SOURCE_NATIVE,
    val route: AudioRouteCapabilities = AudioRouteCapabilities(),
    val sourceFormat: AudioSourceFormat = AudioSourceFormat(),
    val requestedFormatLabel: String = "System default",
    val reportedOutputPathLabel: String = "Unknown",
    val bitPerfectStatus: BitPerfectStatus = BitPerfectStatus.NOT_REQUESTED,
    val bitPerfectDetail: String = "Standard Android/Media3 audio output.",
    val activeDspSummary: String = "None (Bypassed)",
    val fallbackReason: String? = null,
    val hardwareVerificationNote: String = "Android cannot verify the final physical DAC signal.",
    val activeProfileLabel: String = "Global",
    val activeReplayGainDb: Float? = null,
    val underrunCount: Int = 0,
    val playbackErrorCount: Int = 0,
    val decoderErrorCount: Int = 0,
    val audioSinkErrorCount: Int = 0,
    val audioTrackInitErrorCount: Int = 0,
    val audioTrackWriteErrorCount: Int = 0,
    val limiterHits: Long = 0L,
    val nativeEngineSummary: String = "",
    val dspEngineSummary: String = "VinChord Float64 Engine",
    val usbDacSummary: String = "",
    val driverSummary: String = "",
    val activeDriverLabel: String = "System Default",
    val activeDriverBufferMs: Int = 50,
    val volumeControlSummary: String = "Default",
    val effectivePolicyLabel: String = "Standard Android Output",
    val backgroundPlaybackDiagnostics: String = "wakeMode=WAKE_MODE_LOCAL",
    val actualOutputSampleRateHz: Int = 0,
    val actualOutputBitDepth: Int = 0,
    val actualOutputEncodingLabel: String = "",
    val rawVolumeControlLabel: String = "Default",
    val bluetoothCodecInfo: ActiveBluetoothCodecInfo? = null,
    val spatialFormat: SpatialFormatKind = SpatialFormatKind.NONE,
    val spatialAudioEnabled: Boolean = false,
    val spatialBypassActive: Boolean = false,
    val spatialCapability: SpatialCapabilitySnapshot = SpatialCapabilitySnapshot()
) {
    /**
     * Sanitized diagnostic report containing zero file paths, track titles, or personal metadata.
     */
    fun buildSafeDiagnostics(sdkInt: Int = Build.VERSION.SDK_INT): String = buildString {
        appendLine("VinChord Audio Diagnostics")
        appendLine("Android API: $sdkInt")
        appendLine("Output Mode: ${outputMode.label}")
        appendLine("Resampling Policy: ${resamplingPolicy.label}")
        appendLine("Active Route: ${route.routeKind.label} (USB=${route.isUsb})")
        appendLine("Reported Route Rates: ${route.reportedRatesSummary()}")
        appendLine("Reported Route Encodings: ${route.reportedEncodingsSummary()}")
        appendLine("Source Format: ${sourceFormat.displaySummary()}")
        appendLine("Requested Output: $requestedFormatLabel")
        appendLine("Android Reported Output: $reportedOutputPathLabel")
        appendLine("Effective Output Policy: $effectivePolicyLabel")
        appendLine("Android Mixer Bit-Perfect Status: ${bitPerfectStatus.label} — $bitPerfectDetail")
        appendLine("Active Profile: $activeProfileLabel")
        appendLine("Active DSP: $activeDspSummary")
        appendLine("Spatial Audio: setting=${if (spatialAudioEnabled) "ON" else "OFF"}, track=${spatialFormat.detailLabel}, bypass=${spatialBypassActive}, device=${spatialCapability.summaryLabel}")
        if (activeReplayGainDb != null) {
            appendLine("ReplayGain Applied: ${String.format("%+.2f dB", activeReplayGainDb)}")
        }
        appendLine("Telemetry: underruns=$underrunCount, playbackErrors=$playbackErrorCount, decoderErrors=$decoderErrorCount, audioSinkErrors=$audioSinkErrorCount, audioTrackInitErrors=$audioTrackInitErrorCount, audioTrackWriteErrors=$audioTrackWriteErrorCount, limiterHits=$limiterHits")
        if (backgroundPlaybackDiagnostics.isNotBlank()) {
            appendLine("Background Power: $backgroundPlaybackDiagnostics")
        }
        if (dspEngineSummary.isNotBlank()) {
            appendLine("DSP Engine: $dspEngineSummary")
        }
        if (nativeEngineSummary.isNotBlank()) {
            appendLine("Native Core: $nativeEngineSummary")
        }
        if (driverSummary.isNotBlank()) {
            appendLine("Active Driver: $driverSummary")
        appendLine("Volume Control: $volumeControlSummary")
        }
        if (usbDacSummary.isNotBlank()) {
            appendLine("USB Host DAC: $usbDacSummary")
            appendLine("USB Transport Stats: ${NativeUsbAudioTransport.getDebugStats()}")
        }
        if (!fallbackReason.isNullOrBlank()) {
            appendLine("Fallback Reason: $fallbackReason")
        }
        appendLine("Note: $hardwareVerificationNote")
    }
}

@Immutable
data class MixerSelectionDecision(
    val chosenMixer: MixerAttributeOption?,
    val requestedFormatLabel: String,
    val reportedOutputPathLabel: String,
    val bitPerfectStatus: BitPerfectStatus,
    val bitPerfectDetail: String,
    val fallbackReason: String?
)

object HiResAudioPolicy {

    fun shouldBypassDsp(mode: AudioOutputMode): Boolean {
        return mode == AudioOutputMode.BIT_PERFECT_ATTEMPT
    }

    fun isSampleAlteringDspActive(
        eqEnabled: Boolean,
        playbackSpeed: Float
    ): Boolean {
        return eqEnabled || kotlin.math.abs(playbackSpeed - 1.0f) > 0.01f
    }

    fun activeDspLabel(
        eqEnabled: Boolean,
        playbackSpeed: Float,
        resamplingPolicy: ResamplingPolicy,
        bypassedForBitPerfect: Boolean
    ): String {
        if (bypassedForBitPerfect) return "Bypassed for Bit-Perfect Attempt"
        val items = mutableListOf<String>()
        if (eqEnabled) items.add("Equalizer / FX")
        if (kotlin.math.abs(playbackSpeed - 1.0f) > 0.01f) {
            items.add(String.format("Speed %.2fx", playbackSpeed))
        }
        if (resamplingPolicy == ResamplingPolicy.MATCH_OUTPUT_PREFERRED) {
            items.add("Opt-in Output Resampling")
        }
        return if (items.isEmpty()) "None" else items.joinToString(" · ")
    }

    /**
     * Pure deterministic format & mixer selection logic (unit-testable without hardware).
     */
    fun resolveDriverSampleRate(
        sourceRateHz: Int,
        routeRatesHz: List<Int>,
        profile: AudioDriverProfile,
        globalFollowTrack: Boolean
    ): Int {
        val supported = routeRatesHz.filter { it >= 44_100 }.distinct().sorted()
        return when (profile.sampleRateMode) {
            DriverSampleRateMode.FIXED -> {
                val desired = profile.fixedSampleRateHz
                if (supported.isEmpty()) desired
                else supported.minByOrNull { kotlin.math.abs(it - desired) } ?: desired
            }
            DriverSampleRateMode.FOLLOW_TRACK -> {
                if (sourceRateHz <= 0) return 0
                if (!globalFollowTrack) return sourceRateHz
                val allowed = profile.allowedSampleRatesHz.filter { it >= 44_100 }.toSet()
                val pool = if (supported.isNotEmpty()) {
                    supported.filter { allowed.contains(it) }.ifEmpty { supported }
                } else {
                    allowed.sorted()
                }
                if (pool.isEmpty()) return sourceRateHz
                if (pool.contains(sourceRateHz)) return sourceRateHz
                if (profile.baseRateSyncScaling) {
                    val baseFamily = if (sourceRateHz % 44_100 == 0) 44_100 else 48_000
                    val multiples = pool.filter { it % baseFamily == 0 }
                    val higherMultiple = multiples.firstOrNull { it >= sourceRateHz }
                    if (higherMultiple != null) return higherMultiple
                    if (multiples.isNotEmpty()) return multiples.last()
                }
                pool.firstOrNull { it >= sourceRateHz } ?: pool.last()
            }
            DriverSampleRateMode.AUTO -> sourceRateHz
        }
    }

    fun evaluateOutputPlan(
        sdkInt: Int,
        mode: AudioOutputMode,
        resamplingPolicy: ResamplingPolicy,
        source: AudioSourceFormat,
        route: AudioRouteCapabilities,
        dspActive: Boolean,
        driverProfile: AudioDriverProfile? = null,
        globalFollowTrack: Boolean = true
    ): MixerSelectionDecision {
        val targetRate = if (driverProfile != null) {
            resolveDriverSampleRate(
                sourceRateHz = source.sampleRateHz,
                routeRatesHz = route.reportedSampleRatesHz,
                profile = driverProfile,
                globalFollowTrack = globalFollowTrack
            )
        } else {
            resolveTargetSampleRate(mode, source, route, resamplingPolicy)
        }
        val preferredBits = when (driverProfile?.sampleFormat) {
            DriverSampleFormat.PCM_16 -> 16
            DriverSampleFormat.PCM_24 -> 24
            DriverSampleFormat.PCM_32, DriverSampleFormat.FLOAT_32 -> 32
            else -> source.bitDepth
        }
        val targetBitLabel = if (preferredBits > 0) "${preferredBits}-bit" else "Auto bit-depth"
        val requestedLabel = when {
            mode == AudioOutputMode.SYSTEM_DEFAULT -> "System default (Media3)"
            targetRate > 0 -> {
                val khz = if (targetRate % 1000 == 0) "${targetRate / 1000} kHz" else String.format("%.1f kHz", targetRate / 1000.0)
                "$targetBitLabel · $khz PCM"
            }
            else -> "Source native PCM (rate unknown)"
        }

        if (mode == AudioOutputMode.SYSTEM_DEFAULT) {
            return MixerSelectionDecision(
                chosenMixer = null,
                requestedFormatLabel = requestedLabel,
                reportedOutputPathLabel = if (route.reportedSampleRatesHz.isNotEmpty()) {
                    "System mixer (route reports ${route.reportedRatesSummary()})"
                } else {
                    "System mixer (capabilities unknown)"
                },
                bitPerfectStatus = BitPerfectStatus.NOT_REQUESTED,
                bitPerfectDetail = "Standard Android/Media3 output selected.",
                fallbackReason = null
            )
        }

        if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT && dspActive) {
            return MixerSelectionDecision(
                chosenMixer = null,
                requestedFormatLabel = requestedLabel,
                reportedOutputPathLabel = "Standard Media3 path (DSP active)",
                bitPerfectStatus = BitPerfectStatus.BYPASSED_DSP_ACTIVE,
                bitPerfectDetail = "Disable Equalizer and reset speed to 1.0x for bit-perfect attempt.",
                fallbackReason = "Sample-altering DSP is enabled."
            )
        }

        if (sdkInt < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            return MixerSelectionDecision(
                chosenMixer = null,
                requestedFormatLabel = requestedLabel,
                reportedOutputPathLabel = if (route.reportedSampleRatesHz.isNotEmpty()) {
                    "Best-effort Media3 float/PCM (route reports ${route.reportedRatesSummary()})"
                } else {
                    "Best-effort Media3 output (capabilities unknown)"
                },
                bitPerfectStatus = if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                    BitPerfectStatus.UNAVAILABLE_ANDROID_VERSION
                } else {
                    BitPerfectStatus.NOT_REQUESTED
                },
                bitPerfectDetail = "Android 14 (API 34+) is required for USB preferred/bit-perfect mixer APIs.",
                fallbackReason = if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                    "Android API $sdkInt does not expose USB bit-perfect mixer APIs; using best-effort Media3 playback."
                } else null
            )
        }

        if (!route.isUsb) {
            return MixerSelectionDecision(
                chosenMixer = null,
                requestedFormatLabel = requestedLabel,
                reportedOutputPathLabel = if (route.reportedSampleRatesHz.isNotEmpty()) {
                    "Best-effort Media3 on ${route.routeKind.label} (${route.reportedRatesSummary()})"
                } else {
                    "Best-effort Media3 on ${route.routeKind.label} (rates unknown)"
                },
                bitPerfectStatus = if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                    BitPerfectStatus.UNAVAILABLE_NON_USB_ROUTE
                } else {
                    BitPerfectStatus.NOT_REQUESTED
                },
                bitPerfectDetail = "Android 14+ bit-perfect mixer applies only to USB audio devices.",
                fallbackReason = if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                    "Active route is ${route.routeKind.label}, not a USB DAC."
                } else null
            )
        }

        if (targetRate <= 0) {
            return MixerSelectionDecision(
                chosenMixer = null,
                requestedFormatLabel = requestedLabel,
                reportedOutputPathLabel = "Waiting for track sample rate (USB mixer unchanged)",
                bitPerfectStatus = if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                    BitPerfectStatus.UNSUPPORTED_BY_ROUTE
                } else {
                    BitPerfectStatus.NOT_REQUESTED
                },
                bitPerfectDetail = "Waiting for active track sample rate before configuring USB mixer.",
                fallbackReason = null
            )
        }

        val candidates = route.supportedMixerOptions
        if (candidates.isEmpty()) {
            return MixerSelectionDecision(
                chosenMixer = null,
                requestedFormatLabel = requestedLabel,
                reportedOutputPathLabel = "USB route reported no configurable mixer attributes",
                bitPerfectStatus = if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                    BitPerfectStatus.UNSUPPORTED_BY_ROUTE
                } else {
                    BitPerfectStatus.NOT_REQUESTED
                },
                bitPerfectDetail = "This phone/OEM/USB DAC did not advertise configurable mixer attributes.",
                fallbackReason = if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
                    "No USB mixer attributes reported by Android; using ordinary Media3 playback."
                } else null
            )
        }

        val bitPerfectPool = candidates.filter { it.isBitPerfect }
        if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
            if (bitPerfectPool.isEmpty()) {
                val fallbackBest = pickClosestMixer(candidates, targetRate, preferredBits)
                return MixerSelectionDecision(
                    chosenMixer = fallbackBest,
                    requestedFormatLabel = requestedLabel,
                    reportedOutputPathLabel = fallbackBest?.let { formatMixerOption(it) } ?: "Standard USB mixer",
                    bitPerfectStatus = BitPerfectStatus.UNSUPPORTED_BY_ROUTE,
                    bitPerfectDetail = "Device/USB DAC does not advertise MIXER_BEHAVIOR_BIT_PERFECT; using best-effort USB mixer.",
                    fallbackReason = "Bit-perfect mixer behavior not advertised for this USB route."
                )
            }
            val exactBp = pickClosestMixer(bitPerfectPool, targetRate, preferredBits, exactRateOnly = true)
            if (exactBp != null) {
                return MixerSelectionDecision(
                    chosenMixer = exactBp,
                    requestedFormatLabel = requestedLabel,
                    reportedOutputPathLabel = formatMixerOption(exactBp),
                    bitPerfectStatus = BitPerfectStatus.REQUESTED_AND_ACCEPTED,
                    bitPerfectDetail = "Matched source rate in Android USB bit-perfect mixer. Hardware volume may be fixed on some DACs.",
                    fallbackReason = null
                )
            }
            val closestAny = pickClosestMixer(candidates, targetRate, preferredBits)
            return MixerSelectionDecision(
                chosenMixer = closestAny,
                requestedFormatLabel = requestedLabel,
                reportedOutputPathLabel = closestAny?.let { formatMixerOption(it) } ?: "Standard USB mixer",
                bitPerfectStatus = BitPerfectStatus.REQUESTED_FALLBACK,
                bitPerfectDetail = "USB bit-perfect mixer did not expose an exact match for ${targetRate} Hz.",
                fallbackReason = "No exact bit-perfect sample-rate match (${targetRate} Hz) on USB DAC."
            )
        }

        // BEST_EFFORT_HIRES on API 34+ USB route
        val bestEffort = pickClosestMixer(candidates, targetRate, preferredBits)
        return MixerSelectionDecision(
            chosenMixer = bestEffort,
            requestedFormatLabel = requestedLabel,
            reportedOutputPathLabel = bestEffort?.let { formatMixerOption(it) } ?: "Standard USB mixer",
            bitPerfectStatus = BitPerfectStatus.NOT_REQUESTED,
            bitPerfectDetail = "Best-effort USB preferred mixer rate requested.",
            fallbackReason = null
        )
    }

    private fun resolveTargetSampleRate(
        mode: AudioOutputMode,
        source: AudioSourceFormat,
        route: AudioRouteCapabilities,
        resamplingPolicy: ResamplingPolicy
    ): Int {
        if (mode == AudioOutputMode.BIT_PERFECT_ATTEMPT) {
            return source.sampleRateHz
        }
        if (resamplingPolicy == ResamplingPolicy.MATCH_OUTPUT_PREFERRED && route.reportedSampleRatesHz.isNotEmpty()) {
            return route.reportedSampleRatesHz.maxOrNull() ?: source.sampleRateHz
        }
        return source.sampleRateHz
    }

    private fun pickClosestMixer(
        options: List<MixerAttributeOption>,
        targetRateHz: Int,
        sourceBitDepth: Int,
        exactRateOnly: Boolean = false
    ): MixerAttributeOption? {
        if (options.isEmpty() || targetRateHz <= 0) return null
        // Never downgrade music (>= 44.1 kHz) into telephony/low-rate USB modes (8/16/32 kHz)
        val musicSafe = if (targetRateHz >= 44_100) {
            options.filter { it.sampleRateHz >= 44_100 }.ifEmpty { options }
        } else {
            options
        }
        val filtered = if (exactRateOnly) {
            musicSafe.filter { it.sampleRateHz == targetRateHz }
        } else {
            musicSafe
        }
        if (filtered.isEmpty()) return null
        return filtered.sortedWith(
            compareBy<MixerAttributeOption>(
                { kotlin.math.abs(it.sampleRateHz - targetRateHz) },
                { -encodingBitDepthRank(it.encoding, sourceBitDepth) }
            )
        ).firstOrNull()
    }

    private fun encodingBitDepthRank(encoding: Int, sourceBitDepth: Int): Int {
        val bits = encodingToBits(encoding)
        return when {
            sourceBitDepth > 0 && bits == sourceBitDepth -> 100
            sourceBitDepth > 0 && bits > sourceBitDepth -> 80 - (bits - sourceBitDepth)
            else -> bits
        }
    }

    private fun formatMixerOption(opt: MixerAttributeOption): String {
        val khz = if (opt.sampleRateHz % 1000 == 0) "${opt.sampleRateHz / 1000} kHz" else String.format("%.1f kHz", opt.sampleRateHz / 1000.0)
        val enc = encodingToLabel(opt.encoding) ?: "PCM"
        val mode = if (opt.isBitPerfect) "Bit-Perfect Mixer" else "USB Mixer"
        return "$enc · $khz ($mode)"
    }
}

@SuppressLint("InlinedApi")
fun encodingToBits(encoding: Int): Int = when (encoding) {
    AudioFormat.ENCODING_PCM_8BIT -> 8
    AudioFormat.ENCODING_PCM_16BIT -> 16
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
    AudioFormat.ENCODING_PCM_32BIT -> 32
    AudioFormat.ENCODING_PCM_FLOAT -> 32
    else -> 0
}

@SuppressLint("InlinedApi")
fun encodingToLabel(encoding: Int): String? = when (encoding) {
    AudioFormat.ENCODING_PCM_8BIT -> "8-bit PCM"
    AudioFormat.ENCODING_PCM_16BIT -> "16-bit PCM"
    AudioFormat.ENCODING_PCM_24BIT_PACKED -> "24-bit PCM"
    AudioFormat.ENCODING_PCM_32BIT -> "32-bit PCM"
    AudioFormat.ENCODING_PCM_FLOAT -> "32-bit Float PCM"
    else -> null
}
