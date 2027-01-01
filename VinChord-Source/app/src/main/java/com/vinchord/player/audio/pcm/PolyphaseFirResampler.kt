package com.vinchord.player.audio.pcm

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt

enum class SrcQuality(val taps: Int, val kaiserBeta: Double) {
    FAST(taps = 16, kaiserBeta = 5.5),
    HIGH(taps = 32, kaiserBeta = 7.5),
    STUDIO(taps = 64, kaiserBeta = 9.5)
}

/**
 * Phase 5 Stateful Polyphase Windowed-Sinc FIR Sample-Rate Converter.
 *
 * Design guarantees:
 * - Continuous fractional phase accumulator across block boundaries (zero block-edge clicks).
 * - Per-channel FIR delay-line history preserved between blocks.
 * - Automatic anti-aliasing low-pass cutoff scaling during downsampling.
 * - Exact zero-conversion bit-perfect bypass when source and destination sample rates match.
 * - TPDF dither applied ONLY when reducing integer bit depth (or float -> integer).
 * - Zero steady-state per-block heap allocations (reuses preallocated scratch buffers).
 */
class PolyphaseFirResampler(
    private val quality: SrcQuality = SrcQuality.HIGH
) {
    private var configuredInRate: Int = 0
    private var configuredOutRate: Int = 0
    private var configuredSrcChannels: Int = 0

    private val numPhases: Int = 64
    private val taps: Int = quality.taps
    private val halfTaps: Int = taps / 2

    // Flat [numPhases * taps] polyphase filter table
    private val phaseTable = DoubleArray(numPhases * taps)
    private var history = DoubleArray(0)
    private var workBuf = DoubleArray(0)
    private var frameScratch = DoubleArray(0)

    // Input-position remainder in units of 1 / configuredOutRate. Integer phase
    // accounting avoids block-size-dependent floating-point drift at phase boundaries.
    private var phaseNumerator: Long = 0L
    private var ditherRng: Long = 0x5DEECE66DL

    fun reset() {
        phaseNumerator = 0L
        history.fill(0.0)
    }

    private fun ensureConfigured(inRate: Int, outRate: Int, srcChannels: Int) {
        if (configuredInRate == inRate &&
            configuredOutRate == outRate &&
            configuredSrcChannels == srcChannels
        ) {
            return
        }
        configuredInRate = inRate
        configuredOutRate = outRate
        configuredSrcChannels = srcChannels

        // Cutoff scales strictly below Nyquist of the lower rate for anti-aliasing on downsampling
        val ratio = outRate.toDouble() / inRate.toDouble()
        val cutoff = if (ratio < 1.0) (0.92 * ratio).coerceIn(0.05, 0.94) else 0.94
        buildKaiserPolyphaseTable(cutoff)

        val histSize = taps * srcChannels
        if (history.size != histSize) {
            history = DoubleArray(histSize)
        } else {
            history.fill(0.0)
        }
        if (frameScratch.size != srcChannels) {
            frameScratch = DoubleArray(srcChannels)
        }
        phaseNumerator = 0L
    }

    private fun buildKaiserPolyphaseTable(cutoff: Double) {
        val beta = quality.kaiserBeta
        val invI0Beta = 1.0 / besselI0(beta)
        val half = halfTaps.toDouble()

        for (p in 0 until numPhases) {
            val frac = p.toDouble() / numPhases.toDouble()
            val rowOff = p * taps
            var sum = 0.0
            for (t in 0 until taps) {
                val x = (t - halfTaps + 1).toDouble() - frac
                val normPos = x / half
                val win = if (abs(normPos) <= 1.0) {
                    besselI0(beta * sqrt((1.0 - normPos * normPos).coerceAtLeast(0.0))) * invI0Beta
                } else {
                    0.0
                }
                val arg = cutoff * x
                val sincVal = if (abs(arg) < 1e-12) 1.0 else sin(PI * arg) / (PI * arg)
                val coeff = cutoff * sincVal * win
                phaseTable[rowOff + t] = coeff
                sum += coeff
            }
            // Normalize DC gain to exactly 1.0 for each phase
            if (abs(sum) > 1e-12) {
                val invSum = 1.0 / sum
                for (t in 0 until taps) {
                    phaseTable[rowOff + t] *= invSum
                }
            }
        }
    }

    /**
     * Processes one frame-aligned AudioBlock into [dst].
     * Bypasses SRC completely when sample rates match.
     */
    fun processBlock(
        src: AudioBlock,
        dst: AudioBlock,
        applyTpdfDither: Boolean = false
    ): Int {
        val inFrames = src.frameCount
        if (inFrames <= 0) {
            dst.setValidFrames(0)
            return 0
        }

        val inRate = src.format.sampleRateHz
        val outRate = dst.format.sampleRateHz
        if (inRate <= 0 || outRate <= 0 || inRate == outRate) {
            return PcmConverter.convertBlock(src, dst, applyTpdfDither = applyTpdfDither)
        }

        val srcCh = src.format.channelCount.coerceAtLeast(1)
        val dstCh = dst.format.channelCount.coerceAtLeast(1)
        ensureConfigured(inRate, outRate, srcCh)

        val totalWorkFrames = taps + inFrames
        val neededWork = totalWorkFrames * srcCh
        if (workBuf.size < neededWork) {
            workBuf = DoubleArray(neededWork)
        }

        // Copy history prefix into workBuf[0 .. taps*srcCh)
        val histLen = taps * srcCh
        System.arraycopy(history, 0, workBuf, 0, histLen)

        // Decode input PCM frames into workBuf[taps*srcCh ..)
        val sBuf = src.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        sBuf.position(0)
        sBuf.limit(src.validByteCount)
        val srcFmt = src.format.sampleFormat
        val inSamples = inFrames * srcCh
        for (i in 0 until inSamples) {
            workBuf[histLen + i] = readNormalizedDouble(sBuf, srcFmt)
        }

        val maxOutFrames = dst.buffer.capacityBytes / dst.format.bytesPerFrame
        val dBuf = dst.buffer.byteBuffer
        dBuf.clear()
        dBuf.order(ByteOrder.LITTLE_ENDIAN)

        val dstFmt = dst.format.sampleFormat
        val needsDither = applyTpdfDither && dstFmt.isInteger &&
            (!srcFmt.isInteger || srcFmt.validBitsPerSample > dstFmt.validBitsPerSample)
        val lsbStep = when (dstFmt) {
            PcmSampleFormat.PCM_16 -> 1.0 / SCALE_16
            PcmSampleFormat.PCM_24_PACKED, PcmSampleFormat.PCM_24_IN_32 -> 1.0 / SCALE_24
            PcmSampleFormat.PCM_32 -> 1.0 / SCALE_32
            else -> 0.0
        }

        var outFrames = 0
        // Keep the source position as an exact rational number:
        // pos = posNumerator / outRate. This makes output phase independent
        // of how the caller divides the same input stream into blocks.
        val outRateLong = outRate.toLong()
        val blockLimitNumerator = inFrames.toLong() * outRateLong
        var posNumerator = phaseNumerator

        while (posNumerator < blockLimitNumerator && outFrames < maxOutFrames) {
            val baseIdx = (posNumerator / outRateLong).toInt()
            val phaseRemainder = posNumerator % outRateLong
            val phaseIdx = ((phaseRemainder * numPhases) / outRateLong)
                .toInt().coerceIn(0, numPhases - 1)
            val rowOff = phaseIdx * taps

            // Convolve filter centered at (taps - halfTaps + baseIdx)
            val startFrame = baseIdx + 1
            for (c in 0 until srcCh) {
                var acc = 0.0
                for (t in 0 until taps) {
                    val sampleIdx = (startFrame + t) * srcCh + c
                    acc += workBuf[sampleIdx] * phaseTable[rowOff + t]
                }
                frameScratch[c] = acc
            }

            for (dc in 0 until dstCh) {
                val mapped = mapChannel(frameScratch, srcCh, dc, dstCh)
                val finalVal = if (needsDither) {
                    PcmConverter.sanitizeDouble(mapped + nextTpdf(lsbStep))
                } else {
                    mapped
                }
                writeNormalizedDouble(dBuf, dstFmt, finalVal)
            }

            posNumerator += inRate.toLong()
            outFrames++
        }

        // Preserve the exact fractional source position for the next block.
        phaseNumerator = (posNumerator - blockLimitNumerator).coerceAtLeast(0L)
        val tailStart = inFrames * srcCh
        System.arraycopy(workBuf, tailStart, history, 0, histLen)

        dst.setValidFrames(outFrames)
        dst.presentationTimeUs = src.presentationTimeUs
        dst.flags = src.flags
        return outFrames
    }

    /**
     * End-of-stream FIR tail flush: feeds `halfTaps` frames of silence through the preserved
     * delay line so the final filter group-delay samples are not truncated at track end,
     * then resets filter state cleanly for the next track.
     */
    fun drainTail(
        dst: AudioBlock,
        applyTpdfDither: Boolean = false
    ): Int {
        if (configuredInRate <= 0 || configuredOutRate <= 0 || configuredSrcChannels <= 0 || configuredInRate == configuredOutRate) {
            dst.setValidFrames(0)
            reset()
            return 0
        }
        val tailInFrames = halfTaps
        val zeroFmt = PcmFormat(configuredInRate, configuredSrcChannels, PcmSampleFormat.FLOAT_32)
        val zeroBytes = zeroFmt.framesToBytes(tailInFrames)
        val zeroBlock = AudioBlock(PcmBuffer(zeroBytes, direct = false), zeroFmt)
        zeroBlock.reset(zeroFmt)
        zeroBlock.setValidFrames(tailInFrames)
        val written = processBlock(zeroBlock, dst, applyTpdfDither = applyTpdfDither)
        reset()
        return written
    }

    private fun nextTpdf(lsbStep: Double): Double {
        ditherRng = ditherRng * 6364136223846793005L + 1442695040888963407L
        val u1 = ((ditherRng ushr 11).toDouble() / (1L shl 53).toDouble()) - 0.5
        ditherRng = ditherRng * 6364136223846793005L + 1442695040888963407L
        val u2 = ((ditherRng ushr 11).toDouble() / (1L shl 53).toDouble()) - 0.5
        return (u1 + u2) * lsbStep
    }

    private fun mapChannel(frame: DoubleArray, srcCh: Int, dstChannel: Int, dstCh: Int): Double {
        if (srcCh == dstCh) return frame[dstChannel]
        if (srcCh == 1) return frame[0]
        if (dstCh == 2 && srcCh >= 6) {
            val fl = frame[0]
            val fr = frame[1]
            val fc = frame[2] * 0.70710678
            val sl = frame[4] * 0.70710678
            val sr = frame[5] * 0.70710678
            return PcmConverter.sanitizeDouble((if (dstChannel == 0) (fl + fc + sl) else (fr + fc + sr)) * 0.65)
        }
        if (dstCh == 2 && srcCh == 4) {
            val mix = if (dstChannel == 0) (frame[0] + frame[2] * 0.70710678) else (frame[1] + frame[3] * 0.70710678)
            return PcmConverter.sanitizeDouble(mix * 0.75)
        }
        return if (dstChannel < srcCh) frame[dstChannel] else 0.0
    }

    private fun readNormalizedDouble(buf: ByteBuffer, fmt: PcmSampleFormat): Double = when (fmt) {
        PcmSampleFormat.PCM_16 -> buf.short.toDouble() / SCALE_16
        PcmSampleFormat.PCM_24_PACKED -> {
            val b0 = buf.get().toInt() and 0xFF
            val b1 = buf.get().toInt() and 0xFF
            val b2 = buf.get().toInt()
            ((b2 shl 16) or (b1 shl 8) or b0).toDouble() / SCALE_24
        }
        PcmSampleFormat.PCM_24_IN_32 -> (buf.int shr 8).toDouble() / SCALE_24
        PcmSampleFormat.PCM_32 -> buf.int.toDouble() / SCALE_32
        PcmSampleFormat.FLOAT_32 -> PcmConverter.sanitizeDouble(buf.float.toDouble())
        PcmSampleFormat.FLOAT_64 -> PcmConverter.sanitizeDouble(buf.double)
    }

    private fun writeNormalizedDouble(buf: ByteBuffer, fmt: PcmSampleFormat, v: Double) {
        val clamped = PcmConverter.sanitizeDouble(v)
        when (fmt) {
            PcmSampleFormat.PCM_16 -> {
                val q = (clamped * SCALE_16).roundToInt().toDouble().coerceIn(MIN_16, MAX_16).toInt()
                buf.putShort(q.toShort())
            }
            PcmSampleFormat.PCM_24_PACKED -> {
                val q = (clamped * SCALE_24).roundToInt().toDouble().coerceIn(MIN_24, MAX_24).toInt()
                buf.put((q and 0xFF).toByte())
                buf.put(((q ushr 8) and 0xFF).toByte())
                buf.put(((q ushr 16) and 0xFF).toByte())
            }
            PcmSampleFormat.PCM_24_IN_32 -> {
                val q = (clamped * SCALE_24).roundToInt().toDouble().coerceIn(MIN_24, MAX_24).toInt()
                buf.putInt(q shl 8)
            }
            PcmSampleFormat.PCM_32 -> {
                val q = (clamped * SCALE_32).roundToLong().toDouble().coerceIn(MIN_32, MAX_32).toLong()
                buf.putInt(q.toInt())
            }
            PcmSampleFormat.FLOAT_32 -> buf.putFloat(clamped.toFloat())
            PcmSampleFormat.FLOAT_64 -> buf.putDouble(clamped)
        }
    }

    companion object {
        private const val SCALE_16 = 32768.0
        private const val MAX_16 = 32767.0
        private const val MIN_16 = -32768.0
        private const val SCALE_24 = 8388608.0
        private const val MAX_24 = 8388607.0
        private const val MIN_24 = -8388608.0
        private const val SCALE_32 = 2147483648.0
        private const val MAX_32 = 2147483647.0
        private const val MIN_32 = -2147483648.0

        private fun besselI0(x: Double): Double {
            var sum = 1.0
            var term = 1.0
            val halfX = x * 0.5
            for (k in 1..25) {
                term *= (halfX / k) * (halfX / k)
                sum += term
                if (term < 1e-12 * sum) break
            }
            return sum
        }
    }
}
