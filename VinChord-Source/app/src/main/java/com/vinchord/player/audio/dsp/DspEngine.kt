package com.vinchord.player.audio.dsp

import com.vinchord.player.audio.blend.DjCrossover3Band64
import com.vinchord.player.audio.blend.DjSweepFilter64

import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.DitherMode
import com.vinchord.player.audio.pcm.DitherState
import com.vinchord.player.audio.pcm.AudioBlockFlags
import com.vinchord.player.audio.pcm.PcmConverter
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

enum class BiquadFilterType {
    PEAKING,
    LOW_SHELF,
    HIGH_SHELF,
    LOW_PASS,
    HIGH_PASS
}

data class EqBandConfig(
    val frequencyHz: Double,
    val gainDb: Double,
    val q: Double = 1.0,
    val type: BiquadFilterType = BiquadFilterType.PEAKING,
    val enabled: Boolean = true
)

data class AudioEngineConfig(
    val transparentBypass: Boolean = false,
    val preampDb: Float = 0f,
    val replayGainDb: Float = 0f,
    val parametricEqBands: List<EqBandConfig> = emptyList(),
    val crossfeedEnabled: Boolean = false,
    val crossfeedStrength: Float = 0.3f,
    val limiterEnabled: Boolean = true,
    val limiterCeilingDb: Float = -0.5f,
    val balance: Float = 0f,
    val monoDownmix: Boolean = false,
    val swapChannels: Boolean = false,
    val pipeline64Bit: Boolean = true,
    val ditherOnQuantization: Boolean = true,
    val ditherMode: DitherMode = DitherMode.TPDF,
    val djLowGain: Float = 1.0f,
    val djMidGain: Float = 1.0f,
    val djHighGain: Float = 1.0f,
    val djFilterCutoff: Float = 0.5f,
    val djDeckGain: Float = 1.0f
)

data class ProcessResult(
    val framesProcessed: Int,
    val transparentPassthrough: Boolean,
    val activeStages: List<String>
)

data class AudioEngineTelemetry(
    val blocksProcessed: Long = 0L,
    val transparentBlocks: Long = 0L,
    val limiterHits: Long = 0L,
    val lastProcessNanos: Long = 0L
)

interface DspProcessor {
    val id: String
    fun configure(config: AudioEngineConfig, format: PcmFormat)
    fun processInPlaceFloat64(interleaved: DoubleArray, frameCount: Int, channels: Int)
    fun reset()
    fun isActive(): Boolean
    fun latencyFrames(): Int
    fun changesSampleValues(): Boolean
}

/**
 * 64-bit floating-point Parametric EQ using RBJ Audio EQ Cookbook biquads
 * with Nyquist validation and Direct Form II Transposed topology.
 */
class ParametricEqProcessor : DspProcessor {
    override val id: String = "parametric_eq"

    private class Biquad64 {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
        var tB0 = 1.0; var tB1 = 0.0; var tB2 = 0.0; var tA1 = 0.0; var tA2 = 0.0
        var smoothAlpha = 0.008
        var initialized = false
        var slotType: BiquadFilterType? = null
        var slotFreqBucket: Int = -1
        var z1L = 0.0; var z2L = 0.0
        var z1R = 0.0; var z2R = 0.0

        fun setTargets(nb0: Double, nb1: Double, nb2: Double, na1: Double, na2: Double, sampleRate: Double) {
            smoothAlpha = 1.0 - exp(-1.0 / (0.005 * sampleRate.coerceAtLeast(8000.0)))
            tB0 = nb0; tB1 = nb1; tB2 = nb2; tA1 = na1; tA2 = na2
            if (!initialized) {
                b0 = nb0; b1 = nb1; b2 = nb2; a1 = na1; a2 = na2
                initialized = true
            }
        }

        fun reset() {
            z1L = 0.0; z2L = 0.0; z1R = 0.0; z2R = 0.0
            b0 = tB0; b1 = tB1; b2 = tB2; a1 = tA1; a2 = tA2
        }

        fun stepCoeffs() {
            b0 += (tB0 - b0) * smoothAlpha
            b1 += (tB1 - b1) * smoothAlpha
            b2 += (tB2 - b2) * smoothAlpha
            a1 += (tA1 - a1) * smoothAlpha
            a2 += (tA2 - a2) * smoothAlpha
        }

        fun processLeft(x: Double): Double {
            stepCoeffs()
            val y = b0 * x + z1L
            z1L = b1 * x - a1 * y + z2L
            z2L = b2 * x - a2 * y
            return y
        }

        fun processRight(x: Double): Double {
            val y = b0 * x + z1R
            z1R = b1 * x - a1 * y + z2R
            z2R = b2 * x - a2 * y
            return y
        }
    }

    private var active = false
    private val filters = mutableListOf<Biquad64>()
    private var activeFilterCount = 0

    override fun configure(config: AudioEngineConfig, format: PcmFormat) {
        if (config.transparentBypass || format.sampleRateHz <= 0) {
            active = false
            activeFilterCount = 0
            return
        }
        val sr = format.sampleRateHz.toDouble()
        val validBands = config.parametricEqBands.filter {
            it.enabled && it.frequencyHz > 10.0 && it.frequencyHz < sr * 0.48
        }
        val hasAudibleBand = validBands.any {
            it.type == BiquadFilterType.LOW_PASS || it.type == BiquadFilterType.HIGH_PASS || abs(it.gainDb) > 0.05
        }
        if (validBands.isEmpty() || !hasAudibleBand) {
            active = false
            activeFilterCount = 0
            return
        }
        while (filters.size < validBands.size) {
            filters.add(Biquad64())
        }
        for (i in validBands.indices) {
            val band = validBands[i]
            val f = filters[i]
            val freqBucket = (band.frequencyHz * 10.0).toInt()
            if (f.slotType != band.type || f.slotFreqBucket != freqBucket) {
                f.slotType = band.type
                f.slotFreqBucket = freqBucket
                f.z1L = 0.0; f.z2L = 0.0; f.z1R = 0.0; f.z2R = 0.0
                f.initialized = false
            }
            if (band.type != BiquadFilterType.LOW_PASS && band.type != BiquadFilterType.HIGH_PASS && abs(band.gainDb) <= 0.05) {
                f.setTargets(1.0, 0.0, 0.0, 0.0, 0.0, sr)
            } else {
                updateBiquadTargets(f, band, sr)
            }
        }
        activeFilterCount = validBands.size
        active = activeFilterCount > 0
    }

    override fun processInPlaceFloat64(interleaved: DoubleArray, frameCount: Int, channels: Int) {
        if (!active || channels <= 0) return
        if (channels == 2) {
            for (fi in 0 until activeFilterCount) {
                val f = filters[fi]
                var idx = 0
                for (i in 0 until frameCount) {
                    interleaved[idx] = f.processLeft(interleaved[idx])
                    interleaved[idx + 1] = f.processRight(interleaved[idx + 1])
                    idx += 2
                }
                // Flush subnormal delay states to prevent ARM64 denormal CPU spikes/stutters
                if (abs(f.z1L) < 1e-24) f.z1L = 0.0
                if (abs(f.z2L) < 1e-24) f.z2L = 0.0
                if (abs(f.z1R) < 1e-24) f.z1R = 0.0
                if (abs(f.z2R) < 1e-24) f.z2R = 0.0
            }
        } else {
            for (fi in 0 until activeFilterCount) {
                val f = filters[fi]
                for (i in 0 until frameCount * channels step channels) {
                    interleaved[i] = f.processLeft(interleaved[i])
                }
                if (abs(f.z1L) < 1e-24) f.z1L = 0.0
                if (abs(f.z2L) < 1e-24) f.z2L = 0.0
            }
        }
    }

    override fun reset() {
        filters.forEach { it.reset() }
    }

    override fun isActive(): Boolean = active
    override fun latencyFrames(): Int = 0
    override fun changesSampleValues(): Boolean = active

    private fun updateBiquadTargets(target: Biquad64, band: EqBandConfig, sr: Double) {
        val w0 = 2.0 * PI * (band.frequencyHz / sr)
        val cosW0 = cos(w0)
        val sinW0 = sin(w0)
        val q = band.q.coerceIn(0.1, 18.0)
        val aAmp = 10.0.pow(band.gainDb.coerceIn(-24.0, 24.0) / 40.0)
        val alpha = sinW0 / (2.0 * q)

        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0
        var a0 = 1.0; var a1 = 0.0; var a2 = 0.0

        when (band.type) {
            BiquadFilterType.PEAKING -> {
                b0 = 1.0 + alpha * aAmp
                b1 = -2.0 * cosW0
                b2 = 1.0 - alpha * aAmp
                a0 = 1.0 + alpha / aAmp
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha / aAmp
            }
            BiquadFilterType.LOW_SHELF -> {
                val sq = 2.0 * sqrt(aAmp) * alpha
                b0 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 + sq)
                b1 = 2.0 * aAmp * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
                b2 = aAmp * ((aAmp + 1.0) - (aAmp - 1.0) * cosW0 - sq)
                a0 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 + sq
                a1 = -2.0 * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
                a2 = (aAmp + 1.0) + (aAmp - 1.0) * cosW0 - sq
            }
            BiquadFilterType.HIGH_SHELF -> {
                val sq = 2.0 * sqrt(aAmp) * alpha
                b0 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 + sq)
                b1 = -2.0 * aAmp * ((aAmp - 1.0) + (aAmp + 1.0) * cosW0)
                b2 = aAmp * ((aAmp + 1.0) + (aAmp - 1.0) * cosW0 - sq)
                a0 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 + sq
                a1 = 2.0 * ((aAmp - 1.0) - (aAmp + 1.0) * cosW0)
                a2 = (aAmp + 1.0) - (aAmp - 1.0) * cosW0 - sq
            }
            BiquadFilterType.LOW_PASS -> {
                b0 = (1.0 - cosW0) * 0.5
                b1 = 1.0 - cosW0
                b2 = (1.0 - cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
            BiquadFilterType.HIGH_PASS -> {
                b0 = (1.0 + cosW0) * 0.5
                b1 = -(1.0 + cosW0)
                b2 = (1.0 + cosW0) * 0.5
                a0 = 1.0 + alpha
                a1 = -2.0 * cosW0
                a2 = 1.0 - alpha
            }
        }

        target.setTargets(b0 / a0, b1 / a0, b2 / a0, a1 / a0, a2 / a0, sr)
    }
}

/**
 * Unified Gain, ReplayGain, Balance, Mono Downmix, and Channel Swap processor
 * with smooth gain ramping to prevent zipper noise or clicks.
 */
class GainBalanceProcessor : DspProcessor {
    override val id: String = "gain_balance"

    private var active = false
    private var targetLeftGain = 1.0
    private var targetRightGain = 1.0
    private var curLeftGain = 1.0
    private var curRightGain = 1.0
    private var mono = false
    private var swap = false
    private var rampCoeff = 0.002

    override fun configure(config: AudioEngineConfig, format: PcmFormat) {
        if (config.transparentBypass) {
            active = false
            targetLeftGain = 1.0
            targetRightGain = 1.0
            mono = false
            swap = false
            return
        }
        val totalDb = (config.preampDb + config.replayGainDb).coerceIn(-24f, 18f)
        val baseGain = 10.0.pow(totalDb / 20.0)
        val bal = config.balance.coerceIn(-1f, 1f).toDouble()
        targetLeftGain = baseGain * (if (bal > 0.0) 1.0 - bal else 1.0)
        targetRightGain = baseGain * (if (bal < 0.0) 1.0 + bal else 1.0)
        mono = config.monoDownmix
        swap = config.swapChannels
        rampCoeff = if (format.sampleRateHz > 0) (1.0 - exp(-1.0 / (0.015 * format.sampleRateHz))) else 0.01

        val needsRamp = abs(curLeftGain - targetLeftGain) > 1e-4 || abs(curRightGain - targetRightGain) > 1e-4
        active = abs(totalDb) > 0.05f || abs(bal) > 0.02 || mono || swap || needsRamp
    }

    override fun processInPlaceFloat64(interleaved: DoubleArray, frameCount: Int, channels: Int) {
        if (!active) return
        if (channels == 2) {
            var idx = 0
            for (i in 0 until frameCount) {
                curLeftGain += (targetLeftGain - curLeftGain) * rampCoeff
                curRightGain += (targetRightGain - curRightGain) * rampCoeff
                var l = interleaved[idx]
                var r = interleaved[idx + 1]
                if (swap) {
                    val t = l; l = r; r = t
                }
                if (mono) {
                    val m = (l + r) * 0.5
                    l = m; r = m
                }
                interleaved[idx] = l * curLeftGain
                interleaved[idx + 1] = r * curRightGain
                idx += 2
            }
        } else {
            val target = (targetLeftGain + targetRightGain) * 0.5
            for (i in 0 until frameCount * channels) {
                curLeftGain += (target - curLeftGain) * rampCoeff
                interleaved[i] *= curLeftGain
            }
        }
    }

    override fun reset() {
        curLeftGain = targetLeftGain
        curRightGain = targetRightGain
    }

    override fun isActive(): Boolean = active
    override fun latencyFrames(): Int = 0
    override fun changesSampleValues(): Boolean = active
}

/**
 * Optional headphone crossfeed processor with frequency-attenuated contralateral blend.
 */
class CrossfeedProcessor : DspProcessor {
    override val id: String = "crossfeed"

    private var active = false
    private var strength = 0.3
    private var lpCoeff = 0.1
    private var lpL = 0.0
    private var lpR = 0.0

    override fun configure(config: AudioEngineConfig, format: PcmFormat) {
        active = !config.transparentBypass && config.crossfeedEnabled && format.channelCount == 2
        strength = config.crossfeedStrength.coerceIn(0f, 0.7f).toDouble()
        val sr = format.sampleRateHz.coerceAtLeast(8000).toDouble()
        lpCoeff = (2.0 * PI * 700.0 / sr).coerceIn(0.01, 0.5)
    }

    override fun processInPlaceFloat64(interleaved: DoubleArray, frameCount: Int, channels: Int) {
        if (!active || channels != 2) return
        val direct = 1.0 - strength * 0.35
        var idx = 0
        for (i in 0 until frameCount) {
            val l = interleaved[idx]
            val r = interleaved[idx + 1]
            lpL += (l - lpL) * lpCoeff
            lpR += (r - lpR) * lpCoeff
            interleaved[idx] = l * direct + lpR * strength
            interleaved[idx + 1] = r * direct + lpL * strength
            idx += 2
        }
    }

    override fun reset() {
        lpL = 0.0
        lpR = 0.0
    }

    override fun isActive(): Boolean = active
    override fun latencyFrames(): Int = 0
    override fun changesSampleValues(): Boolean = active
}

/**
 * Stereo-linked soft-knee limiter preventing digital clipping across all active DSP stages.
 */
class LimiterProcessor : DspProcessor {
    override val id: String = "limiter"

    private var active = false
    private var ceiling = 0.944 // ~ -0.5 dBFS
    var hitCount: Long = 0L
        private set

    override fun configure(config: AudioEngineConfig, format: PcmFormat) {
        active = !config.transparentBypass && config.limiterEnabled
        val ceilingDb = config.limiterCeilingDb.coerceIn(-6f, -0.05f).toDouble()
        ceiling = 10.0.pow(ceilingDb / 20.0)
    }

    override fun processInPlaceFloat64(interleaved: DoubleArray, frameCount: Int, channels: Int) {
        if (!active) return
        val knee = ceiling * 0.90
        val headroom = ceiling - knee
        if (channels == 2) {
            var idx = 0
            for (i in 0 until frameCount) {
                val l = interleaved[idx]
                val r = interleaved[idx + 1]
                val peak = max(abs(l), abs(r))
                if (peak > knee && headroom > 0.0) {
                    val limited = knee + headroom * tanh((peak - knee) / headroom)
                    val scale = limited / peak
                    interleaved[idx] = l * scale
                    interleaved[idx + 1] = r * scale
                    hitCount++
                }
                idx += 2
            }
        } else {
            for (i in 0 until frameCount * channels) {
                val s = interleaved[i]
                val peak = abs(s)
                if (peak > knee && headroom > 0.0) {
                    val limited = knee + headroom * tanh((peak - knee) / headroom)
                    interleaved[i] = if (s >= 0.0) limited else -limited
                    hitCount++
                }
            }
        }
    }

    override fun reset() {
        hitCount = 0L
    }

    override fun isActive(): Boolean = active
    override fun latencyFrames(): Int = 0
    override fun changesSampleValues(): Boolean = active
}

/**
 * Independent ordered DSP graph controller with genuine zero-conversion transparent pass-through.
 */
private class BassSwapDspProcessor : DspProcessor {
    override val id: String = "dj_crossover_lr4_3band"
    private val crossover = DjCrossover3Band64(220.0, 2800.0)
    private val sweepFilter = DjSweepFilter64()
    private var targetLow = 1.0
    private var targetMid = 1.0
    private var targetHigh = 1.0
    private var targetFilterPos = 0.5
    private var targetDeckGain = 1.0
    private var curDeckGain = 1.0
    private var deckGainSmoothAlpha = 0.004
    private var deckGainRateHz = 0
    private var use3Band = false
    private var useSweepFilter = false
    private var useDeckGain = false
    private var active = false

    override fun configure(config: AudioEngineConfig, format: PcmFormat) {
        if (config.transparentBypass) {
            targetLow = 1.0; targetMid = 1.0; targetHigh = 1.0
            targetFilterPos = 0.5
            targetDeckGain = 1.0; curDeckGain = 1.0
            use3Band = false; useSweepFilter = false; useDeckGain = false; active = false
            return
        }
        if (format.sampleRateHz > 0 && format.sampleRateHz != deckGainRateHz) {
            deckGainRateHz = format.sampleRateHz
            deckGainSmoothAlpha = 1.0 - exp(-1.0 / (0.008 * format.sampleRateHz.toDouble()))
        }
        val bandsActive = abs(config.djLowGain - 1.0f) > 0.005f ||
            abs(config.djMidGain - 1.0f) > 0.005f ||
            abs(config.djHighGain - 1.0f) > 0.005f
        val filterActive = abs(config.djFilterCutoff - 0.5f) > 0.005f
        targetDeckGain = config.djDeckGain.toDouble().coerceIn(0.0, 1.0)
        useDeckGain = targetDeckGain < 0.9995 || curDeckGain < 0.9995
        if (bandsActive) {
            crossover.configure(format.sampleRateHz)
            targetLow = config.djLowGain.toDouble().coerceIn(0.0, 1.25)
            targetMid = config.djMidGain.toDouble().coerceIn(0.0, 1.25)
            targetHigh = config.djHighGain.toDouble().coerceIn(0.0, 1.25)
            use3Band = true
        } else {
            targetLow = 1.0; targetMid = 1.0; targetHigh = 1.0
            use3Band = false
        }
        if (filterActive) {
            sweepFilter.configure(format.sampleRateHz)
            targetFilterPos = config.djFilterCutoff.toDouble().coerceIn(0.0, 1.0)
            useSweepFilter = true
        } else {
            targetFilterPos = 0.5
            useSweepFilter = false
        }
        active = use3Band || useSweepFilter || useDeckGain
    }

    override fun processInPlaceFloat64(interleaved: DoubleArray, frameCount: Int, channels: Int) {
        if (!active) return
        if (use3Band) {
            crossover.processInPlaceFloat64(interleaved, frameCount, channels, targetLow, targetMid, targetHigh)
        }
        if (useSweepFilter) {
            sweepFilter.processInPlaceFloat64(interleaved, frameCount, channels, targetFilterPos)
        }
        if (useDeckGain && channels > 0) {
            if (targetDeckGain <= 0.0005 && curDeckGain <= 0.0005) {
                curDeckGain = 0.0
                val total = frameCount * channels
                for (i in 0 until total) interleaved[i] = 0.0
            } else {
                for (f in 0 until frameCount) {
                    curDeckGain += (targetDeckGain - curDeckGain) * deckGainSmoothAlpha
                    val base = f * channels
                    for (c in 0 until channels) {
                        interleaved[base + c] *= curDeckGain
                    }
                }
                if (targetDeckGain >= 0.9995 && abs(curDeckGain - 1.0) <= 0.0005) {
                    curDeckGain = 1.0
                    useDeckGain = false
                }
            }
        }
    }

    override fun reset() {
        crossover.reset()
        sweepFilter.reset()
        curDeckGain = targetDeckGain
    }

    override fun isActive(): Boolean = active
    override fun latencyFrames(): Int = 0
    override fun changesSampleValues(): Boolean = active
}

class VinChordAudioEngine {
    private val gainBalance = GainBalanceProcessor()
    private val parametricEq = ParametricEqProcessor()
    private val bassSwap = BassSwapDspProcessor()
    private val crossfeed = CrossfeedProcessor()
    private val limiter = LimiterProcessor()

    private val processors: List<DspProcessor> = listOf(
        gainBalance,
        parametricEq,
        bassSwap,
        crossfeed,
        limiter
    )

    private var currentConfig = AudioEngineConfig()
    private var preparedFormat = PcmFormat(48_000, 2, PcmSampleFormat.FLOAT_32)
    private var scratchFloat64 = DoubleArray(0)
    private val persistentDitherState = DitherState()
    private var scratchFloat64Block: AudioBlock? = null
    private var cachedF64Format: PcmFormat = PcmFormat(48_000, 2, PcmSampleFormat.FLOAT_64)
    private var declickFramesTotal: Int = 0
    private var declickFramesDone: Int = 0
    private var blocksProcessed = 0L
    private var transparentBlocks = 0L
    private var lastProcessNanos = 0L

    fun armDeclickFadeIn(frames: Int = 64) {
        declickFramesTotal = frames.coerceIn(0, 256)
        declickFramesDone = 0
    }

    fun configure(config: AudioEngineConfig, format: PcmFormat = preparedFormat) {
        currentConfig = config
        preparedFormat = format
        processors.forEach { it.configure(config, format) }
    }

    fun isTransparentPath(inputFormat: PcmFormat, outputFormat: PcmFormat): Boolean {
        if (inputFormat.sampleFormat != outputFormat.sampleFormat) return false
        if (currentConfig.transparentBypass) return true
        // Transparent only if zero non-limiter processors alter samples
        val nonLimiterActive = gainBalance.isActive() || parametricEq.isActive() || bassSwap.isActive() || crossfeed.isActive()
        return !nonLimiterActive
    }

    fun process(input: AudioBlock, output: AudioBlock): ProcessResult {
        val startNs = System.nanoTime()
        blocksProcessed++

        val frames = input.frameCount
        if (frames <= 0) {
            output.setValidFrames(0)
            return ProcessResult(0, transparentPassthrough = true, activeStages = emptyList())
        }

        if (isTransparentPath(input.format, output.format)) {
            PcmConverter.convertBlock(input, output, applyTpdfDither = false)
            output.flags = output.flags or AudioBlockFlags.TRANSPARENT_PASSTHROUGH
            transparentBlocks++
            lastProcessNanos = System.nanoTime() - startNs
            return ProcessResult(frames, transparentPassthrough = true, activeStages = emptyList())
        }

        val ch = input.format.channelCount
        val totalSamples = frames * ch
        if (scratchFloat64.size < totalSamples) {
            scratchFloat64 = DoubleArray(totalSamples)
        }

        // Reuse cached Float64 scratch block (zero steady-state allocations)
        val neededBytes = totalSamples * 8
        val f64Format = input.format.copy(sampleFormat = PcmSampleFormat.FLOAT_64)
        val float64Block = scratchFloat64Block?.takeIf { it.buffer.capacityBytes >= neededBytes }
            ?: AudioBlock(
                buffer = com.vinchord.player.audio.pcm.PcmBuffer(maxOf(neededBytes, 32 * 1024), direct = false),
                format = f64Format
            ).also { scratchFloat64Block = it }
        float64Block.reset(f64Format, input.presentationTimeUs)
        PcmConverter.convertBlock(input, float64Block, applyTpdfDither = false)
        val f64Buf = float64Block.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        f64Buf.position(0)
        for (i in 0 until totalSamples) {
            scratchFloat64[i] = f64Buf.double
        }

        val activeStages = mutableListOf<String>()
        for (proc in processors) {
            if (proc.isActive()) {
                proc.processInPlaceFloat64(scratchFloat64, frames, ch)
                activeStages.add(proc.id)
            }
        }

        // Write Float64 -> requested output format (with optional TPDF dither when quantizing down)
        f64Buf.clear()
        for (i in 0 until totalSamples) {
            f64Buf.putDouble(scratchFloat64[i])
        }
        float64Block.setValidFrames(frames)
        PcmConverter.convertBlock(
            src = float64Block,
            dst = output,
            applyTpdfDither = currentConfig.ditherOnQuantization,
            ditherMode = if (currentConfig.ditherOnQuantization) currentConfig.ditherMode else DitherMode.OFF,
            ditherState = persistentDitherState
        )
        lastProcessNanos = System.nanoTime() - startNs
        return ProcessResult(frames, transparentPassthrough = false, activeStages = activeStages)
    }

    /**
     * Zero-allocation real-time audio processing path called on Media3's audio thread.
     * Avoids per-buffer PcmFormat, ArrayList, ProcessResult, and ByteBuffer.duplicate() heap churn.
     */
    fun processZeroAlloc(input: AudioBlock, output: AudioBlock): Int {
        blocksProcessed++
        val frames = input.frameCount
        if (frames <= 0) {
            output.setValidFrames(0)
            return 0
        }
        val needsDeclick = declickFramesDone < declickFramesTotal
        if (!needsDeclick && isTransparentPath(input.format, output.format)) {
            PcmConverter.convertBlock(input, output, applyTpdfDither = false)
            output.flags = output.flags or AudioBlockFlags.TRANSPARENT_PASSTHROUGH
            transparentBlocks++
            return frames
        }

        val ch = input.format.channelCount
        val totalSamples = frames * ch
        if (scratchFloat64.size < totalSamples) {
            scratchFloat64 = DoubleArray(totalSamples)
        }

        val neededBytes = totalSamples * 8
        if (cachedF64Format.sampleRateHz != input.format.sampleRateHz || cachedF64Format.channelCount != ch) {
            cachedF64Format = PcmFormat(input.format.sampleRateHz, ch, PcmSampleFormat.FLOAT_64)
        }
        val f64Format = cachedF64Format
        val float64Block = scratchFloat64Block?.takeIf { it.buffer.capacityBytes >= neededBytes }
            ?: AudioBlock(
                buffer = com.vinchord.player.audio.pcm.PcmBuffer(maxOf(neededBytes, 32 * 1024), direct = false),
                format = f64Format
            ).also { scratchFloat64Block = it }
        float64Block.reset(f64Format, input.presentationTimeUs)
        PcmConverter.convertBlock(input, float64Block, applyTpdfDither = false)

        val f64Buf = float64Block.buffer.byteBuffer
        f64Buf.order(ByteOrder.LITTLE_ENDIAN)
        f64Buf.position(0)
        for (i in 0 until totalSamples) {
            scratchFloat64[i] = f64Buf.double
        }

        for (i in 0 until processors.size) {
            val proc = processors[i]
            if (proc.isActive()) {
                proc.processInPlaceFloat64(scratchFloat64, frames, ch)
            }
        }

        // Smooth micro fade-in right after seek/flush/resume to eliminate DC step clicks
        if (declickFramesDone < declickFramesTotal && ch > 0) {
            val total = declickFramesTotal
            var done = declickFramesDone
            val rampFrames = minOf(frames, total - done)
            for (f in 0 until rampFrames) {
                val gain = (done + 1).toDouble() / total.toDouble()
                val base = f * ch
                for (c in 0 until ch) {
                    scratchFloat64[base + c] *= gain
                }
                done++
            }
            declickFramesDone = done
        }

        f64Buf.clear()
        if (currentConfig.pipeline64Bit) {
            for (i in 0 until totalSamples) {
                f64Buf.putDouble(scratchFloat64[i])
            }
        } else {
            for (i in 0 until totalSamples) {
                f64Buf.putDouble(scratchFloat64[i].toFloat().toDouble())
            }
        }
        float64Block.setValidFrames(frames)
        PcmConverter.convertBlock(
            src = float64Block,
            dst = output,
            applyTpdfDither = currentConfig.ditherOnQuantization,
            ditherMode = if (currentConfig.ditherOnQuantization) currentConfig.ditherMode else DitherMode.OFF,
            ditherState = persistentDitherState
        )
        return frames
    }

    fun getTelemetry(): AudioEngineTelemetry = AudioEngineTelemetry(
        blocksProcessed = blocksProcessed,
        transparentBlocks = transparentBlocks,
        limiterHits = limiter.hitCount,
        lastProcessNanos = lastProcessNanos
    )

    fun reset() {
        processors.forEach { it.reset() }
    }
}
