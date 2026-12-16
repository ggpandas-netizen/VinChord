package com.vinchord.player.audio.output

import com.vinchord.player.audio.decoder.DecoderInfo
import com.vinchord.player.audio.dsp.AudioEngineConfig
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.playback.AudioOutputMode
import com.vinchord.player.playback.AudioRouteCapabilities
import com.vinchord.player.playback.NativeAudioEngine
import com.vinchord.player.playback.ResamplingPolicy

enum class OutputBackendType(val label: String) {
    ANDROID_SHARED("Android Shared Mixer"),
    ANDROID_LOW_LATENCY("Android Oboe / AAudio"),
    ANDROID_USB_ROUTED("Android USB Routed"),
    DIRECT_USB("Direct USB Transport"),
    DIRECT_USB_EXCLUSIVE("Direct USB Exclusive")
}

data class OutputCapabilities(
    val backendType: OutputBackendType,
    val supportedRatesHz: List<Int>,
    val supportedFormats: List<PcmSampleFormat>,
    val supportsExclusive: Boolean,
    val deviceIdentity: String
)

data class OutputConfig(
    val format: PcmFormat,
    val requestedMode: AudioOutputMode,
    val bufferFrames: Int = 2048
)

sealed class OutputConfigurationResult {
    data class Configured(val actualFormat: PcmFormat, val backendType: OutputBackendType) : OutputConfigurationResult()
    data class Fallback(val actualFormat: PcmFormat, val backendType: OutputBackendType, val reason: String) : OutputConfigurationResult()
    data class Failed(val reason: String) : OutputConfigurationResult()
}

sealed class WriteResult {
    data class Written(val framesWritten: Int) : WriteResult()
    data object Disconnected : WriteResult()
    data class Error(val reason: String) : WriteResult()
}

data class OutputStatus(
    val backendType: OutputBackendType,
    val activeFormat: PcmFormat?,
    val isStarted: Boolean,
    val exclusiveActive: Boolean,
    val underrunCount: Int = 0,
    val note: String = ""
)

interface AudioOutputBackend {
    fun getCapabilities(): OutputCapabilities
    fun configure(config: OutputConfig): OutputConfigurationResult
    fun start()
    fun write(block: AudioBlock): WriteResult
    fun pause()
    fun flush()
    fun stop()
    fun getStatus(): OutputStatus
    fun release()
}

data class OutputDecision(
    val backend: OutputBackendType,
    val selectedFormat: PcmFormat?,
    val selectedSampleRate: Int?,
    val selectedBitDepth: Int?,
    val resamplingRequired: Boolean,
    val dspRequired: Boolean,
    val directIntegerPathPossible: Boolean,
    val exclusiveTransportActive: Boolean,
    val reason: String
)

/**
 * Centralized output negotiator combining decoder output, DSP state, route capabilities,
 * and requested mode into an explicit, honest OutputDecision.
 */
object OutputNegotiator {

    fun negotiate(
        decoderInfo: DecoderInfo,
        engineConfig: AudioEngineConfig,
        route: AudioRouteCapabilities,
        requestedMode: AudioOutputMode,
        resamplingPolicy: ResamplingPolicy,
        directUsbClaimed: Boolean = false
    ): OutputDecision {
        val dspActive = !engineConfig.transparentBypass && (
            kotlin.math.abs(engineConfig.preampDb) > 0.05f ||
                kotlin.math.abs(engineConfig.replayGainDb) > 0.05f ||
                engineConfig.parametricEqBands.any { it.enabled } ||
                engineConfig.crossfeedEnabled ||
                kotlin.math.abs(engineConfig.balance) > 0.02f ||
                engineConfig.monoDownmix ||
                engineConfig.swapChannels
            )

        val targetRate = when {
            requestedMode == AudioOutputMode.BIT_PERFECT_ATTEMPT -> decoderInfo.sampleRate
            resamplingPolicy == ResamplingPolicy.MATCH_OUTPUT_PREFERRED && route.reportedSampleRatesHz.isNotEmpty() ->
                route.reportedSampleRatesHz.maxOrNull() ?: decoderInfo.sampleRate
            else -> decoderInfo.sampleRate
        }
        val resamplingRequired = targetRate != decoderInfo.sampleRate

        val integerPreserved = !dspActive &&
            !resamplingRequired &&
            decoderInfo.decodedSampleFormat.isInteger

        val backend = when {
            directUsbClaimed && route.isUsb -> OutputBackendType.DIRECT_USB_EXCLUSIVE
            route.isUsb -> OutputBackendType.ANDROID_USB_ROUTED
            requestedMode == AudioOutputMode.BEST_EFFORT_HIRES -> OutputBackendType.ANDROID_LOW_LATENCY
            else -> OutputBackendType.ANDROID_SHARED
        }

        val selectedFmt = PcmFormat(
            sampleRateHz = targetRate,
            channelCount = decoderInfo.channelCount,
            sampleFormat = if (dspActive) PcmSampleFormat.FLOAT_32 else decoderInfo.decodedSampleFormat
        )

        val reason = when {
            directUsbClaimed && !dspActive && !resamplingRequired ->
                "Direct USB host interface claimed with native sample rate."
            route.isUsb && requestedMode == AudioOutputMode.BIT_PERFECT_ATTEMPT ->
                "Android USB route active; awaiting/checking Android mixer bit-perfect acceptance."
            dspActive ->
                "DSP active; Float64 internal processing selected."
            resamplingRequired ->
                "Opt-in resampling from ${decoderInfo.sampleRate} Hz to $targetRate Hz."
            else ->
                "Standard Android output path."
        }

        return OutputDecision(
            backend = backend,
            selectedFormat = selectedFmt,
            selectedSampleRate = targetRate,
            selectedBitDepth = decoderInfo.bitsPerSample,
            resamplingRequired = resamplingRequired,
            dspRequired = dspActive,
            directIntegerPathPossible = integerPreserved,
            exclusiveTransportActive = directUsbClaimed && route.isUsb,
            reason = reason
        )
    }
}

/**
 * Android Oboe / AAudio backend wrapping NativeAudioEngine for standalone native PCM output.
 */
class AndroidOboeBackend : AudioOutputBackend {
    private var configuredFormat: PcmFormat? = null
    private var started = false

    override fun getCapabilities(): OutputCapabilities {
        val probe = NativeAudioEngine.probe()
        return OutputCapabilities(
            backendType = OutputBackendType.ANDROID_LOW_LATENCY,
            supportedRatesHz = if (probe.nativeSampleRateHz > 0) listOf(probe.nativeSampleRateHz) else emptyList(),
            supportedFormats = listOf(PcmSampleFormat.FLOAT_32, PcmSampleFormat.PCM_16),
            supportsExclusive = false,
            deviceIdentity = if (probe.loaded) "${probe.backendApi} (${probe.engineVersion})" else "Oboe unavailable"
        )
    }

    override fun configure(config: OutputConfig): OutputConfigurationResult {
        val startedNative = NativeAudioEngine.openStream(
            sampleRateHz = config.format.sampleRateHz,
            channelCount = config.format.channelCount
        )
        return if (startedNative) {
            configuredFormat = config.format.copy(sampleFormat = PcmSampleFormat.FLOAT_32)
            OutputConfigurationResult.Configured(configuredFormat!!, OutputBackendType.ANDROID_LOW_LATENCY)
        } else {
            OutputConfigurationResult.Failed("Could not open Oboe output stream.")
        }
    }

    override fun start() {
        if (NativeAudioEngine.startStream()) {
            started = true
        }
    }

    override fun write(block: AudioBlock): WriteResult {
        if (!started) return WriteResult.Error("Oboe stream not started.")
        val written = NativeAudioEngine.writeFloatPcm(block.buffer.byteBuffer, block.frameCount, block.format.channelCount)
        return if (written >= 0) WriteResult.Written(written) else WriteResult.Error("Native ring buffer write failed.")
    }

    override fun pause() {
        started = false
        NativeAudioEngine.pauseStream()
    }

    override fun flush() {
        NativeAudioEngine.flushStream()
    }

    override fun stop() {
        started = false
        NativeAudioEngine.stopStream()
    }

    override fun getStatus(): OutputStatus = OutputStatus(
        backendType = OutputBackendType.ANDROID_LOW_LATENCY,
        activeFormat = configuredFormat,
        isStarted = started,
        exclusiveActive = false,
        underrunCount = NativeAudioEngine.getUnderrunCount(),
        note = "Android Oboe/AAudio shared stream"
    )

    override fun release() {
        started = false
        NativeAudioEngine.closeStream()
    }
}
