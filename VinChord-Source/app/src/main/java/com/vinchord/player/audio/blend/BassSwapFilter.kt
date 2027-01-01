package com.vinchord.player.audio.blend

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.sqrt

data class DjBandGains(
    val low: Float = 1.0f,
    val mid: Float = 1.0f,
    val high: Float = 1.0f
) {
    fun isNeutral(): Boolean =
        abs(low - 1.0f) <= 0.005f && abs(mid - 1.0f) <= 0.005f && abs(high - 1.0f) <= 0.005f
}

/**
 * Clean 64-bit Stereo 3-Band Linkwitz-Riley (LR4, 24 dB/oct) Crossover:
 *  - Low:  < 220 Hz (sub-bass / kick ownership)
 *  - Mid:  220 Hz .. 2800 Hz
 *  - High: > 2800 Hz
 * Sums flat when gains are (1.0, 1.0, 1.0), with 10 ms per-sample gain smoothing
 * and zero-modification passthrough when neutral.
 */
class DjCrossover3Band64(
    private val lowCrossHz: Double = 220.0,
    private val highCrossHz: Double = 2800.0
) {
    private class Lr4FilterPair {
        var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
        var z1L1 = 0.0; var z2L1 = 0.0; var z1L2 = 0.0; var z2L2 = 0.0
        var z1R1 = 0.0; var z2R1 = 0.0; var z1R2 = 0.0; var z2R2 = 0.0

        fun configure(fc: Double, sr: Double, isHighPass: Boolean) {
            val w0 = 2.0 * PI * fc.coerceIn(30.0, sr * 0.42) / sr
            val cosW0 = cos(w0)
            val sinW0 = sin(w0)
            val q = 1.0 / sqrt(2.0)
            val alpha = sinW0 / (2.0 * q)
            val a0 = 1.0 + alpha
            if (isHighPass) {
                b0 = ((1.0 + cosW0) * 0.5) / a0
                b1 = (-(1.0 + cosW0)) / a0
                b2 = ((1.0 + cosW0) * 0.5) / a0
            } else {
                b0 = ((1.0 - cosW0) * 0.5) / a0
                b1 = (1.0 - cosW0) / a0
                b2 = ((1.0 - cosW0) * 0.5) / a0
            }
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun reset() {
            z1L1 = 0.0; z2L1 = 0.0; z1L2 = 0.0; z2L2 = 0.0
            z1R1 = 0.0; z2R1 = 0.0; z1R2 = 0.0; z2R2 = 0.0
        }

        fun processLeft(x: Double): Double {
            val s1 = b0 * x + z1L1
            z1L1 = b1 * x - a1 * s1 + z2L1
            z2L1 = b2 * x - a2 * s1
            val s2 = b0 * s1 + z1L2
            z1L2 = b1 * s1 - a1 * s2 + z2L2
            z2L2 = b2 * s1 - a2 * s2
            return s2
        }

        fun processRight(x: Double): Double {
            val s1 = b0 * x + z1R1
            z1R1 = b1 * x - a1 * s1 + z2R1
            z2R1 = b2 * x - a2 * s1
            val s2 = b0 * s1 + z1R2
            z1R2 = b1 * s1 - a1 * s2 + z2R2
            z2R2 = b2 * s1 - a2 * s2
            return s2
        }
    }

    private val lowLp = Lr4FilterPair()
    private val lowHp = Lr4FilterPair()
    private val highLp = Lr4FilterPair()
    private val highHp = Lr4FilterPair()

    private var curLow = 1.0
    private var curMid = 1.0
    private var curHigh = 1.0
    private var smoothAlpha = 0.004
    private var configuredRateHz = 0

    fun configure(sampleRateHz: Int) {
        if (sampleRateHz <= 0 || sampleRateHz == configuredRateHz) return
        configuredRateHz = sampleRateHz
        val sr = sampleRateHz.toDouble()
        lowLp.configure(lowCrossHz, sr, isHighPass = false)
        lowHp.configure(lowCrossHz, sr, isHighPass = true)
        highLp.configure(highCrossHz, sr, isHighPass = false)
        highHp.configure(highCrossHz, sr, isHighPass = true)
        smoothAlpha = 1.0 - exp(-1.0 / (0.010 * sr))
        reset()
    }

    fun reset() {
        lowLp.reset()
        lowHp.reset()
        highLp.reset()
        highHp.reset()
        curLow = 1.0
        curMid = 1.0
        curHigh = 1.0
    }

    fun processInPlaceFloat64(
        interleaved: DoubleArray,
        frameCount: Int,
        channels: Int,
        targetLow: Double,
        targetMid: Double,
        targetHigh: Double
    ) {
        if (channels <= 0 || frameCount <= 0) return
        val tL = targetLow.coerceIn(0.0, 1.25)
        val tM = targetMid.coerceIn(0.0, 1.25)
        val tH = targetHigh.coerceIn(0.0, 1.25)

        val settledNeutral = abs(tL - 1.0) <= 0.002 && abs(curLow - 1.0) <= 0.002 &&
            abs(tM - 1.0) <= 0.002 && abs(curMid - 1.0) <= 0.002 &&
            abs(tH - 1.0) <= 0.002 && abs(curHigh - 1.0) <= 0.002
        if (settledNeutral) {
            curLow = 1.0; curMid = 1.0; curHigh = 1.0
            return
        }

        if (channels == 1) {
            for (i in 0 until frameCount) {
                curLow += (tL - curLow) * smoothAlpha
                curMid += (tM - curMid) * smoothAlpha
                curHigh += (tH - curHigh) * smoothAlpha
                val x = interleaved[i]
                val lo = lowLp.processLeft(x)
                val aboveLow = lowHp.processLeft(x)
                val mid = highLp.processLeft(aboveLow)
                val hi = highHp.processLeft(aboveLow)
                interleaved[i] = lo * curLow + mid * curMid + hi * curHigh
            }
            return
        }

        for (i in 0 until frameCount) {
            curLow += (tL - curLow) * smoothAlpha
            curMid += (tM - curMid) * smoothAlpha
            curHigh += (tH - curHigh) * smoothAlpha
            val idx = i * channels

            val xL = interleaved[idx]
            val loL = lowLp.processLeft(xL)
            val aboveLowL = lowHp.processLeft(xL)
            val midL = highLp.processLeft(aboveLowL)
            val hiL = highHp.processLeft(aboveLowL)
            interleaved[idx] = loL * curLow + midL * curMid + hiL * curHigh

            val xR = interleaved[idx + 1]
            val loR = lowLp.processRight(xR)
            val aboveLowR = lowHp.processRight(xR)
            val midR = highLp.processRight(aboveLowR)
            val hiR = highHp.processRight(aboveLowR)
            interleaved[idx + 1] = loR * curLow + midR * curMid + hiR * curHigh
        }
    }
}

/**
 * Pure, deterministic AutoMix v2 envelope & complementary bass-swap math.
 */
object AutoMixEnvelope {
    const val MAX_TEMPO_SHIFT_RATIO = 0.06f // ±6% clean pitch-preserving speed limit

    /** Constant-sum sine-squared crossfade (matching BeatWeave's bounded transition curve). */
    fun sineSquaredVolume(tRaw: Float): Pair<Float, Float> {
        val t = tRaw.coerceIn(0f, 1f)
        val s = sin(PI * 0.5 * t)
        val inG = (s * s).toFloat().coerceIn(0f, 1f)
        val outG = (1.0 - s * s).toFloat().coerceIn(0f, 1f)
        return Pair(outG, inG)
    }

    /**
     * Pure complementary LR4 bass handover:
     *  - Outgoing owns < 220 Hz during t = 0.00..0.38, swaps cleanly with Incoming across 0.38..0.62
     *    (lowOut + lowIn == 1.0 at every sample), and releases cleanly.
     *  - Mids and highs remain uncolored (1.0) so vocals and instruments sound completely natural.
     */
    fun complementaryBassSwap(tRaw: Float, isIncoming: Boolean, bassSwapEnabled: Boolean): DjBandGains {
        if (!bassSwapEnabled) return DjBandGains(1f, 1f, 1f)
        val t = tRaw.coerceIn(0f, 1f)
        val swap = when {
            t <= 0.38f -> 0f
            t >= 0.62f -> 1f
            else -> (0.5 * (1.0 - cos(PI * ((t - 0.38) / 0.24)))).toFloat().coerceIn(0f, 1f)
        }
        return if (!isIncoming) {
            DjBandGains(low = (1.0f - swap).coerceIn(0f, 1f), mid = 1.0f, high = 1.0f)
        } else {
            DjBandGains(low = swap.coerceIn(0f, 1f), mid = 1.0f, high = 1.0f)
        }
    }

    fun loudnessMatchedGain(baseInGain: Float, loudnessLinear: Float, tRaw: Float): Float {
        val safeGain = loudnessLinear.coerceIn(0.60f, 1.40f)
        val t = tRaw.coerceIn(0f, 1f)
        val relax = (0.5 * (1.0 - cos(PI * t))).toFloat()
        val mult = safeGain + (1.0f - safeGain) * relax
        return (baseInGain * mult).coerceIn(0f, 1f)
    }

    fun tempoGlideRatio(initialRatio: Float, tRaw: Float): Float {
        val safeInit = if (abs(initialRatio - 1.0f) <= MAX_TEMPO_SHIFT_RATIO) initialRatio else 1.0f
        if (abs(safeInit - 1.0f) < 0.002f) return 1.0f
        val t = tRaw.coerceIn(0f, 1f)
        // Glide continuously across the whole transition. Holding the initial ratio for
        // 55% of the fade contradicts the monotonic convergence contract and causes a
        // perceptible late tempo correction.
        val smooth = (0.5 * (1.0 - cos(PI * t))).toFloat()
        return safeInit + (1.0f - safeInit) * smooth
    }
}

/**
 * 64-bit Cytomic Topology-Preserving Transform (TPT) State-Variable DJ Sweep Filter
 * (ported from MIT `librespot` `filters.rs` `TptSvf2`).
 *
 * Bipolar [filterPos] in [0.0, 1.0]:
 * - [0.0, 0.495): Low-pass sweep 20 Hz .. 20 kHz
 * - [0.495, 0.505]: Bit-exact bypass
 * - (0.505, 1.0]: High-pass sweep 20 Hz .. 20 kHz
 */
class DjSweepFilter64 {
    private var sampleRateHz = 48_000
    private val ic1 = DoubleArray(8)
    private val ic2 = DoubleArray(8)
    private var smoothPos = 0.5
    private var smoothAlpha = 0.006

    fun configure(sampleRate: Int) {
        val sr = sampleRate.coerceAtLeast(8_000)
        if (sr != sampleRateHz) {
            sampleRateHz = sr
            smoothAlpha = 1.0 - exp(-1.0 / (0.008 * sr.toDouble()))
            reset()
        }
    }

    fun reset() {
        ic1.fill(0.0)
        ic2.fill(0.0)
        smoothPos = 0.5
    }

    fun processInPlaceFloat64(interleaved: DoubleArray, frameCount: Int, channels: Int, targetFilterPos: Double) {
        if (frameCount <= 0 || channels <= 0) return
        val clampedTarget = targetFilterPos.coerceIn(0.0, 1.0)
        if (abs(clampedTarget - 0.5) < 0.005 && abs(smoothPos - 0.5) < 0.005) {
            smoothPos = 0.5
            return
        }
        val chCount = channels.coerceAtMost(ic1.size)
        val fs = sampleRateHz.toDouble()
        val k = 1.0 / 0.7071067811865476 // Butterworth Q = 1/sqrt(2)

        for (f in 0 until frameCount) {
            smoothPos += (clampedTarget - smoothPos) * smoothAlpha
            val p = smoothPos
            val base = f * channels
            if (abs(p - 0.5) < 0.004) continue

            val isHighPass = p > 0.5
            val norm = if (isHighPass) {
                ((p - 0.5) / 0.5).coerceIn(0.0, 1.0)
            } else {
                (p / 0.5).coerceIn(0.0, 1.0)
            }
            // Logarithmic 20 Hz .. 20 kHz musical sweep
            val cutoffHz = (20.0 * 1000.0.pow(norm)).coerceIn(20.0, 0.45 * fs)
            val g = tan(PI * cutoffHz / fs)
            val a1 = 1.0 / (1.0 + g * (g + k))
            val a2 = g * a1
            val a3 = g * a2

            for (c in 0 until chCount) {
                val idx = base + c
                val v0 = interleaved[idx]
                val v3 = v0 - ic2[c]
                val v1 = a1 * ic1[c] + a2 * v3
                val v2 = ic2[c] + a2 * ic1[c] + a3 * v3
                ic1[c] = 2.0 * v1 - ic1[c]
                ic2[c] = 2.0 * v2 - ic2[c]
                interleaved[idx] = if (isHighPass) (v0 - k * v1 - v2) else v2
            }
        }
    }
}

data class AutoMixFrameState(
    val progress: Float,
    val deckGain: Float,
    val lowGain: Float,
    val midGain: Float,
    val highGain: Float,
    val filterPos: Float = 0.5f,
    val isComplete: Boolean
)

/**
 * Immutable PCM-frame-clocked automation schedule evaluated directly on the audio-processor thread.
 */
data class AutoMixClockSchedule(
    val plan: AutoMixPlan,
    val fadeCurve: FadeCurve,
    val isIncoming: Boolean,
    val durationMs: Long
) {
    fun totalFrames(sampleRateHz: Int): Long {
        val sr = sampleRateHz.coerceAtLeast(8_000).toLong()
        return ((durationMs.coerceAtLeast(150L) * sr) / 1_000L).coerceAtLeast(1L)
    }

    fun evaluateAtFrame(renderedFrames: Long, sampleRateHz: Int): AutoMixFrameState {
        val total = totalFrames(sampleRateHz)
        val t = (renderedFrames.coerceAtLeast(0L).toDouble() / total.toDouble()).toFloat().coerceIn(0f, 1f)

        val useBezierPreset = plan.kind == PlannedTransitionKind.BEATWEAVE_BAR_BLEND ||
            (plan.kind == PlannedTransitionKind.EQUAL_POWER_CROSSFADE && plan.useBassSwap)

        val eval = if (useBezierPreset) {
            SpotifyMixPresets.get(plan.preset).evaluateDeckFull(
                t = t,
                isIncoming = isIncoming,
                bassSwapEnabled = plan.useBassSwap
            )
        } else {
            val (outG, inG) = fadeCurve.evaluate(t)
            DeckPresetEvaluation(if (isIncoming) inG else outG, DjBandGains(1f, 1f, 1f), 0.5f)
        }
        val gain = if (isIncoming) {
            AutoMixEnvelope.loudnessMatchedGain(eval.volume, plan.loudnessGainLinear, t)
        } else {
            eval.volume
        }

        return AutoMixFrameState(
            progress = t,
            deckGain = gain.coerceIn(0f, 1f),
            lowGain = eval.bands.low,
            midGain = eval.bands.mid,
            highGain = eval.bands.high,
            filterPos = eval.filterPos,
            isComplete = t >= 1.0f
        )
    }
}
