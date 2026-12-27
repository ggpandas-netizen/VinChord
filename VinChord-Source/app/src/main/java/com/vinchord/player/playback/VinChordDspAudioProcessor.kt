package com.vinchord.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.vinchord.player.audio.dsp.AudioEngineConfig
import com.vinchord.player.audio.verification.DebugPcmTap
import com.vinchord.player.audio.dsp.BiquadFilterType
import com.vinchord.player.audio.dsp.EqBandConfig
import com.vinchord.player.audio.blend.AutoMixClockSchedule
import com.vinchord.player.audio.dsp.VinChordAudioEngine
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.DitherMode
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.usb.NativeUsbAudioTransport
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.tanh

data class DspConfig(
    val bypassedForBitPerfect: Boolean = false,
    val bypassedForSpatial: Boolean = false,
    val preampDb: Float = 0f,
    val eqPreampDb: Float = 0f,
    val replayGainDb: Float = 0f,
    val limiterEnabled: Boolean = true,
    val balance: Float = 0f,
    val monoDownmix: Boolean = false,
    val swapChannels: Boolean = false,
    val crossfeedEnabled: Boolean = false,
    val crossfeedStrength: Float = 0.35f,
    val noHeadroomReduction: Boolean = false,
    val pipeline64Bit: Boolean = true,
    val parametricEqBands: List<EqBandConfig> = emptyList(),
    val ditherMode: DitherMode = DitherMode.TPDF,
    val djLowGain: Float = 1.0f,
    val djMidGain: Float = 1.0f,
    val djHighGain: Float = 1.0f,
    val djFilterCutoff: Float = 0.5f,
    val djDeckGain: Float = 1.0f
) {
    fun hasActiveProcessing(): Boolean {
        if (bypassedForBitPerfect || bypassedForSpatial) return false
        val hasActiveEq = parametricEqBands.any {
            it.enabled && (it.type == BiquadFilterType.LOW_PASS || it.type == BiquadFilterType.HIGH_PASS || abs(it.gainDb) > 0.05)
        }
        return abs(preampDb + eqPreampDb) > 0.05f ||
            abs(replayGainDb) > 0.05f ||
            abs(balance) > 0.02f ||
            monoDownmix ||
            swapChannels ||
            (crossfeedEnabled && crossfeedStrength > 0.01f) ||
            hasActiveEq ||
            abs(djLowGain - 1.0f) > 0.005f ||
            abs(djMidGain - 1.0f) > 0.005f ||
            abs(djHighGain - 1.0f) > 0.005f ||
            abs(djFilterCutoff - 0.5f) > 0.005f ||
            djDeckGain < 0.999f
    }

    fun combinedGainLinear(): Float {
        val totalDb = (preampDb + eqPreampDb + replayGainDb).coerceIn(-24f, 18f)
        return 10.0.pow(totalDb / 20.0).toFloat()
    }

    fun toEngineConfig(): AudioEngineConfig = AudioEngineConfig(
        transparentBypass = bypassedForBitPerfect || bypassedForSpatial,
        preampDb = preampDb + eqPreampDb,
        replayGainDb = replayGainDb,
        parametricEqBands = parametricEqBands,
        limiterEnabled = limiterEnabled,
        limiterCeilingDb = if (noHeadroomReduction) -0.05f else -0.5f,
        balance = balance,
        monoDownmix = monoDownmix,
        swapChannels = swapChannels,
        crossfeedEnabled = crossfeedEnabled,
        crossfeedStrength = crossfeedStrength.coerceIn(0f, 0.7f),
        pipeline64Bit = pipeline64Bit,
        ditherOnQuantization = ditherMode != DitherMode.OFF,
        ditherMode = ditherMode,
        djLowGain = djLowGain,
        djMidGain = djMidGain,
        djHighGain = djHighGain,
        djFilterCutoff = djFilterCutoff,
        djDeckGain = djDeckGain
    )
}

/**
 * Media3 AudioProcessor delegating real-time 16/24/32-bit & Float32 PCM blocks into
 * our independent Float64 VinChordAudioEngine (with zero-conversion pass-through
 * when neutral or bypassed for Bit-Perfect). Direct USB Exclusive transport is handled
 * downstream by VinChordUsbAudioSink without opening Android AudioTrack.
 */
@OptIn(UnstableApi::class)
class VinChordDspAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var pendingConfig: DspConfig = DspConfig()

    @Volatile
    private var configVersion: Long = 0L

    @Volatile
    private var usbDirectTargetFormat: PcmFormat? = null

    private var appliedVersion: Long = -1L
    private val engine = VinChordAudioEngine()

    @Volatile
    private var currentPcmFormat = PcmFormat(48_000, 2, PcmSampleFormat.FLOAT_32)

    private var scratchInBlock: AudioBlock? = null
    private var scratchOutBlock: AudioBlock? = null

    // Audio-clock PCM-frame transition automation state (evaluated on audio processor thread)
    @Volatile private var armedSchedule: AutoMixClockSchedule? = null
    @Volatile private var automationFramesRendered: Long = 0L
    @Volatile private var automationProgressVal: Float = 0f

    fun updateConfig(newConfig: DspConfig) {
        if (newConfig == pendingConfig) return
        pendingConfig = newConfig
        configVersion += 1L
    }

    fun setUsbDirectTarget(targetFormat: PcmFormat?) {
        usbDirectTargetFormat = targetFormat
    }

    fun currentConfig(): DspConfig = pendingConfig

    fun setDjBandGains(low: Float, mid: Float, high: Float) {
        val cur = pendingConfig
        if (cur.bypassedForBitPerfect || cur.bypassedForSpatial) return
        val nL = low.coerceIn(0f, 1.25f)
        val nM = mid.coerceIn(0f, 1.25f)
        val nH = high.coerceIn(0f, 1.25f)
        if (abs(cur.djLowGain - nL) > 0.008f ||
            abs(cur.djMidGain - nM) > 0.008f ||
            abs(cur.djHighGain - nH) > 0.008f
        ) {
            updateConfig(cur.copy(djLowGain = nL, djMidGain = nM, djHighGain = nH))
        }
    }

    fun armTransitionAutomation(schedule: AutoMixClockSchedule) {
        val cur = pendingConfig
        if (cur.bypassedForBitPerfect || cur.bypassedForSpatial) return
        automationFramesRendered = 0L
        val init = schedule.evaluateAtFrame(0L, currentPcmFormat.sampleRateHz)
        automationProgressVal = init.progress
        armedSchedule = schedule
        updateConfig(
            cur.copy(
                djLowGain = init.lowGain,
                djMidGain = init.midGain,
                djHighGain = init.highGain,
                djFilterCutoff = init.filterPos,
                djDeckGain = init.deckGain
            )
        )
    }

    fun disarmTransitionAutomation(resetToNeutral: Boolean = true) {
        armedSchedule = null
        if (resetToNeutral) {
            resetDjMixState()
        }
    }

    fun automationProgress(): Float = automationProgressVal

    fun resetDjMixState() {
        armedSchedule = null
        val cur = pendingConfig
        if (abs(cur.djLowGain - 1.0f) > 0.005f ||
            abs(cur.djMidGain - 1.0f) > 0.005f ||
            abs(cur.djHighGain - 1.0f) > 0.005f ||
            abs(cur.djFilterCutoff - 0.5f) > 0.005f ||
            cur.djDeckGain < 0.999f
        ) {
            updateConfig(
                cur.copy(
                    djLowGain = 1.0f,
                    djMidGain = 1.0f,
                    djHighGain = 1.0f,
                    djFilterCutoff = 0.5f,
                    djDeckGain = 1.0f
                )
            )
        }
    }

    fun limiterEngagedCount(): Long = engine.getTelemetry().limiterHits

    fun activeEngineSummary(): String {
        val cfg = pendingConfig
        val fmt = currentPcmFormat
        val fmtLabel = when (fmt.sampleFormat) {
            PcmSampleFormat.PCM_16 -> "16-bit PCM"
            PcmSampleFormat.PCM_24_PACKED, PcmSampleFormat.PCM_24_IN_32 -> "24-bit PCM"
            PcmSampleFormat.PCM_32 -> "32-bit PCM"
            PcmSampleFormat.FLOAT_32 -> "32-bit Float"
            PcmSampleFormat.FLOAT_64 -> "64-bit Float"
        }
        val usbTarget = usbDirectTargetFormat
        if (usbTarget != null && NativeUsbAudioTransport.isActive()) {
            return "VinChord Direct USB (${usbTarget.sampleFormat.validBitsPerSample}-bit · ${usbTarget.sampleRateHz} Hz)"
        }
        if (cfg.bypassedForSpatial) {
            return "Spatial Audio Native Pass-Through ($fmtLabel)"
        }
        val pipeTag = if (cfg.pipeline64Bit) "Float64" else "Standard"
        return if (cfg.hasActiveProcessing()) {
            "VinChord $pipeTag Engine ($fmtLabel)"
        } else {
            "VinChord Engine (Transparent Pass-Through · $fmtLabel)"
        }
    }

    fun resetTelemetry() {
        engine.reset()
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        // True AudioSink bypass for multichannel (>2ch) or Spatial Audio pass-through so Media3's
        // DefaultAudioSink opens a direct/spatialized AudioTrack straight to Android Spatializer / OEM Spatial HAL.
        if (inputAudioFormat.channelCount > 2 || pendingConfig.bypassedForSpatial) {
            return AudioFormat.NOT_SET
        }
        val sampleFmt = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> PcmSampleFormat.PCM_16
            C.ENCODING_PCM_24BIT -> PcmSampleFormat.PCM_24_PACKED
            C.ENCODING_PCM_32BIT -> PcmSampleFormat.PCM_32
            C.ENCODING_PCM_FLOAT -> PcmSampleFormat.FLOAT_32
            else -> return AudioFormat.NOT_SET
        }
        currentPcmFormat = PcmFormat(
            sampleRateHz = inputAudioFormat.sampleRate.coerceAtLeast(1),
            channelCount = inputAudioFormat.channelCount.coerceAtLeast(1),
            sampleFormat = sampleFmt
        )
        val ver = configVersion
        engine.configure(pendingConfig.toEngineConfig(), currentPcmFormat)
        appliedVersion = ver
        return inputAudioFormat
    }

    override fun onFlush() {
        engine.reset()
        engine.armDeclickFadeIn(64)
    }

    override fun onReset() {
        engine.reset()
        engine.armDeclickFadeIn(0)
        armedSchedule = null
        appliedVersion = -1L
        scratchInBlock = null
        scratchOutBlock = null
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val fmt = currentPcmFormat
        val frames = fmt.bytesToFrames(remaining)
        if (frames <= 0) return
        val alignedBytes = fmt.framesToBytes(frames)
        val out = replaceOutputBuffer(alignedBytes)

        val ver = configVersion
        var cfg = pendingConfig
        val sched = armedSchedule
        if (sched != null && !cfg.bypassedForBitPerfect && !cfg.bypassedForSpatial && frames > 0) {
            val nextFrames = automationFramesRendered + frames.toLong()
            automationFramesRendered = nextFrames

            val frameState = sched.evaluateAtFrame(nextFrames, fmt.sampleRateHz)
            automationProgressVal = frameState.progress
            cfg = cfg.copy(
                djLowGain = frameState.lowGain,
                djMidGain = frameState.midGain,
                djHighGain = frameState.highGain,
                djFilterCutoff = frameState.filterPos,
                djDeckGain = frameState.deckGain
            )
            engine.configure(cfg.toEngineConfig(), fmt)
            appliedVersion = ver
        } else if (appliedVersion != ver) {
            engine.configure(cfg.toEngineConfig(), fmt)
            appliedVersion = ver
        }

        val origLimit = inputBuffer.limit()
        val sliceEnd = inputBuffer.position() + alignedBytes

        // Fast zero-conversion pass-through when bypassed or neutral
        if (!cfg.hasActiveProcessing()) {
            inputBuffer.limit(sliceEnd)
            out.put(inputBuffer)
            inputBuffer.limit(origLimit)
            out.flip()
            DebugPcmTap.tapOutput(out, fmt)
            return
        }

        val inBlock = ensureBlock(scratchInBlock, alignedBytes, fmt, direct = false).also { scratchInBlock = it }
        inBlock.reset(fmt)
        val inBuf = inBlock.buffer.byteBuffer
        inBuf.order(ByteOrder.LITTLE_ENDIAN)
        inBuf.clear()
        inputBuffer.limit(sliceEnd)
        inBuf.put(inputBuffer)
        inputBuffer.limit(origLimit)
        inBlock.setValidFrames(frames)

        val outBlock = ensureBlock(scratchOutBlock, alignedBytes, fmt, direct = false).also { scratchOutBlock = it }
        outBlock.reset(fmt)
        engine.processZeroAlloc(inBlock, outBlock)

        val processed = outBlock.buffer.byteBuffer
        processed.order(ByteOrder.LITTLE_ENDIAN)
        processed.position(0)
        processed.limit(outBlock.validByteCount.coerceAtMost(alignedBytes))
        out.put(processed)
        out.flip()
        DebugPcmTap.tapOutput(out, fmt)
    }

    /**
     * Direct PCM block entry point used by [VinChordUsbAudioSink] when Direct USB Exclusive
     * transport bypasses ExoPlayer's delegate [DefaultAudioSink] (and its AudioProcessor chain).
     * Runs the exact same 64-bit [VinChordAudioEngine] (EQ, AutoEQ, Bass/Treble, Preamp,
     * ReplayGain, Limiter, L/R Balance, Mono Downmix, Stereo Swap, and DJ AutoMix) whenever
     * active processing is enabled and Strict Bit-Perfect / Spatial bypass is OFF.
     *
     * @return true if [outBlock] received processed PCM; false if transparent pass-through
     *         applies and the caller should consume [inBlock] directly with zero copy.
     */
    fun isProcessingNeeded(): Boolean {
        val cfg = pendingConfig
        if (cfg.bypassedForBitPerfect || cfg.bypassedForSpatial) return false
        return cfg.hasActiveProcessing() || armedSchedule != null
    }

    fun processDirectBlock(inBlock: AudioBlock, outBlock: AudioBlock): Boolean {
        val frames = inBlock.frameCount
        if (frames <= 0) return false
        val fmt = inBlock.format
        if (fmt.channelCount > 2) return false

        val ver = configVersion
        var cfg = pendingConfig
        val formatChanged = currentPcmFormat.sampleRateHz != fmt.sampleRateHz ||
            currentPcmFormat.channelCount != fmt.channelCount ||
            currentPcmFormat.sampleFormat != fmt.sampleFormat
        if (formatChanged) {
            currentPcmFormat = fmt
        }

        val sched = armedSchedule
        if (sched != null && !cfg.bypassedForBitPerfect && !cfg.bypassedForSpatial) {
            val nextFrames = automationFramesRendered + frames.toLong()
            automationFramesRendered = nextFrames
            val frameState = sched.evaluateAtFrame(nextFrames, fmt.sampleRateHz)
            automationProgressVal = frameState.progress
            cfg = cfg.copy(
                djLowGain = frameState.lowGain,
                djMidGain = frameState.midGain,
                djHighGain = frameState.highGain,
                djFilterCutoff = frameState.filterPos,
                djDeckGain = frameState.deckGain
            )
            engine.configure(cfg.toEngineConfig(), fmt)
            appliedVersion = ver
        } else if (appliedVersion != ver || formatChanged) {
            engine.configure(cfg.toEngineConfig(), fmt)
            appliedVersion = ver
        }

        if (!cfg.hasActiveProcessing()) {
            return false
        }

        outBlock.reset(fmt, inBlock.presentationTimeUs)
        engine.processZeroAlloc(inBlock, outBlock)
        return outBlock.frameCount > 0
    }

    fun flushDirect() {
        engine.reset()
        engine.armDeclickFadeIn(64)
    }

    private fun ensureBlock(existing: AudioBlock?, neededBytes: Int, fmt: PcmFormat, direct: Boolean): AudioBlock {
        if (existing != null && existing.buffer.capacityBytes >= neededBytes) {
            return existing
        }
        val cap = maxOf(neededBytes, 32 * 1024)
        return AudioBlock(PcmBuffer(cap, direct = direct), fmt)
    }

    companion object {
        private const val LIMITER_KNEE = 0.89f

        internal fun softLimit(absPeak: Float): Float {
            if (absPeak <= LIMITER_KNEE) return absPeak
            val excess = absPeak - LIMITER_KNEE
            val headroom = 1.0f - LIMITER_KNEE
            val limited = LIMITER_KNEE + headroom * tanh((excess / headroom).toDouble()).toFloat()
            // tanh() can round to exactly 1.0f for very hot inputs; retain a strict
            // sub-full-scale ceiling so downstream integer conversion never clips.
            return minOf(limited, java.lang.Math.nextDown(1.0f))
        }
    }
}
