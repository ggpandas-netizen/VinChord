package com.vinchord.player.audio.pcm

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

class DitherState(
    var rng: Long = 0x5DEECE66DL,
    var prevCh0: Double = 0.0,
    var prevCh1: Double = 0.0
)

enum class DitherMode(val label: String) {
    OFF("Off"),
    TPDF("TPDF"),
    NOISE_SHAPED_TPDF("Noise-Shaped")
}

enum class PcmSampleFormat(
    val bytesPerSample: Int,
    val validBitsPerSample: Int,
    val isInteger: Boolean
) {
    PCM_16(bytesPerSample = 2, validBitsPerSample = 16, isInteger = true),
    PCM_24_PACKED(bytesPerSample = 3, validBitsPerSample = 24, isInteger = true),
    PCM_24_IN_32(bytesPerSample = 4, validBitsPerSample = 24, isInteger = true),
    PCM_32(bytesPerSample = 4, validBitsPerSample = 32, isInteger = true),
    FLOAT_32(bytesPerSample = 4, validBitsPerSample = 24, isInteger = false),
    FLOAT_64(bytesPerSample = 8, validBitsPerSample = 53, isInteger = false)
}

enum class ChannelLayout(val channelCount: Int) {
    MONO(1),
    STEREO(2),
    QUAD(4),
    SURROUND_5_1(6),
    UNKNOWN(0);

    companion object {
        fun fromChannelCount(count: Int): ChannelLayout = when (count) {
            1 -> MONO
            2 -> STEREO
            4 -> QUAD
            6 -> SURROUND_5_1
            else -> UNKNOWN
        }
    }
}

data class PcmFormat(
    val sampleRateHz: Int,
    val channelCount: Int,
    val sampleFormat: PcmSampleFormat,
    val channelLayout: ChannelLayout = ChannelLayout.fromChannelCount(channelCount),
    val interleaved: Boolean = true
) {
    val bytesPerFrame: Int
        get() = sampleFormat.bytesPerSample * channelCount.coerceAtLeast(1)

    fun framesToBytes(frameCount: Int): Int = frameCount * bytesPerFrame

    fun bytesToFrames(byteCount: Int): Int =
        if (bytesPerFrame <= 0) 0 else byteCount / bytesPerFrame

    fun durationUs(frameCount: Int): Long =
        if (sampleRateHz <= 0) 0L else (frameCount.toLong() * 1_000_000L) / sampleRateHz.toLong()
}

/**
 * Reusable direct-memory PCM buffer with explicit capacity and ownership tracking.
 * Always little-endian for consistent Kotlin <-> C++ JNI handoff.
 */
class PcmBuffer(
    val capacityBytes: Int,
    direct: Boolean = true
) {
    val byteBuffer: ByteBuffer = if (direct) {
        ByteBuffer.allocateDirect(capacityBytes).order(ByteOrder.LITTLE_ENDIAN)
    } else {
        ByteBuffer.allocate(capacityBytes).order(ByteOrder.LITTLE_ENDIAN)
    }

    @Volatile
    internal var inUse: Boolean = false

    fun clear() {
        byteBuffer.clear()
        byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
    }
}

object AudioBlockFlags {
    const val NONE = 0
    const val END_OF_STREAM = 1 shl 0
    const val DISCONTINUITY = 1 shl 1
    const val TRANSPARENT_PASSTHROUGH = 1 shl 2
}

/**
 * Explicit audio block contract. Avoids implicit ByteBuffer position/limit assumptions
 * by tracking validByteCount and frameCount directly.
 */
class AudioBlock(
    val buffer: PcmBuffer,
    var format: PcmFormat,
    var frameCount: Int = 0,
    var validByteCount: Int = 0,
    var presentationTimeUs: Long = 0L,
    var flags: Int = AudioBlockFlags.NONE
) {
    fun reset(newFormat: PcmFormat, timeUs: Long = 0L) {
        format = newFormat
        frameCount = 0
        validByteCount = 0
        presentationTimeUs = timeUs
        flags = AudioBlockFlags.NONE
        buffer.clear()
    }

    fun setValidFrames(frames: Int) {
        frameCount = frames.coerceAtLeast(0)
        validByteCount = (frameCount * format.bytesPerFrame).coerceAtMost(buffer.capacityBytes)
        buffer.byteBuffer.position(0)
        buffer.byteBuffer.limit(validByteCount)
    }
}

/**
 * Bounded, preallocated PCM buffer pool. Steady-state acquire/release performs zero allocations.
 */
class PcmBufferPool(
    val bufferCapacityBytes: Int,
    val maxPoolSize: Int,
    preallocateCount: Int = maxPoolSize,
    private val direct: Boolean = true
) {
    private val lock = Any()
    private val available = ArrayDeque<PcmBuffer>(maxPoolSize)
    private var totalAllocated = 0

    init {
        require(bufferCapacityBytes > 0) { "bufferCapacityBytes must be > 0" }
        require(maxPoolSize > 0) { "maxPoolSize must be > 0" }
        val pre = preallocateCount.coerceIn(0, maxPoolSize)
        repeat(pre) {
            available.addLast(PcmBuffer(bufferCapacityBytes, direct = direct))
            totalAllocated++
        }
    }

    fun acquire(): PcmBuffer? = synchronized(lock) {
        val buf = if (available.isNotEmpty()) {
            available.removeFirst()
        } else if (totalAllocated < maxPoolSize) {
            totalAllocated++
            PcmBuffer(bufferCapacityBytes, direct = direct)
        } else {
            return null
        }
        buf.inUse = true
        buf.clear()
        buf
    }

    fun release(buffer: PcmBuffer): Boolean = synchronized(lock) {
        if (!buffer.inUse || buffer.capacityBytes != bufferCapacityBytes) return false
        buffer.inUse = false
        buffer.clear()
        if (available.size < maxPoolSize) {
            available.addLast(buffer)
            true
        } else {
            false
        }
    }

    fun availableCount(): Int = synchronized(lock) { available.size }
    fun allocatedCount(): Int = synchronized(lock) { totalAllocated }
}

/**
 * Exact PCM sample conversion utilities handling sign extension, endianness,
 * NaN/Inf/denormal sanitization, saturation, and optional TPDF dither.
 */
object PcmConverter {

    private const val SCALE_16 = 32768.0
    private const val MAX_16 = 32767.0
    private const val MIN_16 = -32768.0

    private const val SCALE_24 = 8388608.0
    private const val MAX_24 = 8388607.0
    private const val MIN_24 = -8388608.0

    private const val SCALE_32 = 2147483648.0
    private const val MAX_32 = 2147483647.0
    private const val MIN_32 = -2147483648.0

    fun sanitizeFloat(v: Float): Float {
        if (v.isNaN() || v.isInfinite()) return 0f
        if (abs(v) < 1e-30f) return 0f
        return v.coerceIn(-1.0f, 1.0f)
    }

    fun sanitizeDouble(v: Double): Double {
        if (v.isNaN() || v.isInfinite()) return 0.0
        if (abs(v) < 1e-300) return 0.0
        return v.coerceIn(-1.0, 1.0)
    }

    fun convertBlock(
        src: AudioBlock,
        dst: AudioBlock,
        applyTpdfDither: Boolean = false,
        ditherSeed: Long = 0x5DEECE66DL,
        ditherMode: DitherMode = if (applyTpdfDither) DitherMode.TPDF else DitherMode.OFF,
        ditherState: DitherState? = null
    ): Int {
        val frames = src.frameCount
        if (frames <= 0) {
            dst.setValidFrames(0)
            return 0
        }
        val srcCh = src.format.channelCount.coerceAtLeast(1)
        val dstCh = dst.format.channelCount.coerceAtLeast(1)
        val sameChannels = srcCh == dstCh

        // Exact zero-conversion copy when formats and channel counts match
        if (sameChannels && src.format.sampleFormat == dst.format.sampleFormat) {
            val bytes = src.validByteCount.coerceAtMost(dst.buffer.capacityBytes)
            val sBuf = src.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
            sBuf.position(0)
            sBuf.limit(bytes)
            val dBuf = dst.buffer.byteBuffer
            dBuf.clear()
            dBuf.put(sBuf)
            dst.setValidFrames(src.format.bytesToFrames(bytes))
            dst.presentationTimeUs = src.presentationTimeUs
            dst.flags = src.flags
            return dst.frameCount
        }

        val sampleCount = frames * srcCh
        val sBuf = src.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        sBuf.position(0)
        sBuf.limit(src.validByteCount)

        val dBuf = dst.buffer.byteBuffer
        dBuf.clear()
        dBuf.order(ByteOrder.LITTLE_ENDIAN)

        // Exact zero-padded integer fast-path for 16-bit -> 24-bit packed (100% bit-perfect)
        if (sameChannels &&
            src.format.sampleFormat == PcmSampleFormat.PCM_16 &&
            dst.format.sampleFormat == PcmSampleFormat.PCM_24_PACKED
        ) {
            for (i in 0 until sampleCount) {
                val s = sBuf.short.toInt()
                dBuf.put(0.toByte())
                dBuf.put((s and 0xFF).toByte())
                dBuf.put(((s ushr 8) and 0xFF).toByte())
            }
            dst.setValidFrames(frames)
            dst.presentationTimeUs = src.presentationTimeUs
            dst.flags = src.flags
            return frames
        }

        var rng = ditherState?.rng ?: ditherSeed
        fun nextTpdf(lsbStep: Double): Double {
            rng = rng * 6364136223846793005L + 1442695040888963407L
            val u1 = ((rng ushr 11).toDouble() / (1L shl 53).toDouble()) - 0.5
            rng = rng * 6364136223846793005L + 1442695040888963407L
            val u2 = ((rng ushr 11).toDouble() / (1L shl 53).toDouble()) - 0.5
            return (u1 + u2) * lsbStep
        }

        val srcFmt = src.format.sampleFormat
        val dstFmt = dst.format.sampleFormat
        val effectiveDither = if (ditherMode != DitherMode.OFF && dstFmt.isInteger &&
            (!srcFmt.isInteger || srcFmt.validBitsPerSample > dstFmt.validBitsPerSample)
        ) ditherMode else DitherMode.OFF

        val lsbStep = when (dstFmt) {
            PcmSampleFormat.PCM_16 -> 1.0 / SCALE_16
            PcmSampleFormat.PCM_24_PACKED, PcmSampleFormat.PCM_24_IN_32 -> 1.0 / SCALE_24
            PcmSampleFormat.PCM_32 -> 1.0 / SCALE_32
            else -> 0.0
        }

        // First-order high-pass TPDF (noise-shaped) state per channel — zero heap allocation!
        var prevCh0 = ditherState?.prevCh0 ?: 0.0
        var prevCh1 = ditherState?.prevCh1 ?: 0.0
        fun applyDither(sample: Double, chIndex: Int): Double = when (effectiveDither) {
            DitherMode.OFF -> sample
            DitherMode.TPDF -> sanitizeDouble(sample + nextTpdf(lsbStep))
            DitherMode.NOISE_SHAPED_TPDF -> {
                rng = rng * 6364136223846793005L + 1442695040888963407L
                val u = ((rng ushr 11).toDouble() / (1L shl 53).toDouble()) - 0.5
                val prev = if (chIndex == 0) prevCh0 else prevCh1
                if (chIndex == 0) prevCh0 = u else prevCh1 = u
                sanitizeDouble(sample + (u - prev) * lsbStep)
            }
        }

        if (sameChannels) {
            for (i in 0 until sampleCount) {
                val normalized: Double = readNormalizedDouble(sBuf, srcFmt)
                val dithered = applyDither(normalized, i % dstCh)
                writeNormalizedDouble(dBuf, dstFmt, dithered)
            }
        } else {
            val frameSamples = DoubleArray(srcCh)
            for (f in 0 until frames) {
                for (c in 0 until srcCh) {
                    frameSamples[c] = readNormalizedDouble(sBuf, srcFmt)
                }
                for (dc in 0 until dstCh) {
                    val mapped = mapChannelSample(frameSamples, srcCh, dc, dstCh)
                    val dithered = applyDither(mapped, dc)
                    writeNormalizedDouble(dBuf, dstFmt, dithered)
                }
            }
        }

        if (ditherState != null) {
            ditherState.rng = rng
            ditherState.prevCh0 = prevCh0
            ditherState.prevCh1 = prevCh1
        }
        dst.setValidFrames(frames)
        dst.presentationTimeUs = src.presentationTimeUs
        dst.flags = src.flags
        return frames
    }

    /**
     * High-precision 64-bit linear resampler + format converter used ONLY when the user
     * selects Fixed-Rate USB Exclusive mode (never invoked in Bit-Perfect Follow Track mode).
     */
    fun resampleAndConvertBlock(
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
            return convertBlock(src, dst, applyTpdfDither = applyTpdfDither)
        }
        val srcCh = src.format.channelCount.coerceAtLeast(1)
        val dstCh = dst.format.channelCount.coerceAtLeast(1)

        val outFrames = ((inFrames.toLong() * outRate.toLong() + (inRate / 2L)) / inRate.toLong())
            .toInt()
            .coerceAtLeast(1)
            .coerceAtMost(dst.buffer.capacityBytes / dst.format.bytesPerFrame)
        if (outFrames <= 0) {
            dst.setValidFrames(0)
            return 0
        }

        val sBuf = src.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        sBuf.position(0)
        sBuf.limit(src.validByteCount)
        val inSamples = DoubleArray(inFrames * srcCh)
        val srcFmt = src.format.sampleFormat
        for (i in inSamples.indices) {
            inSamples[i] = readNormalizedDouble(sBuf, srcFmt)
        }

        val dBuf = dst.buffer.byteBuffer
        dBuf.clear()
        dBuf.order(ByteOrder.LITTLE_ENDIAN)
        val dstFmt = dst.format.sampleFormat
        val ratio = inRate.toDouble() / outRate.toDouble()
        val maxIdx = inFrames - 1
        val interpFrame = DoubleArray(srcCh)

        for (of in 0 until outFrames) {
            val pos = of * ratio
            val idx0 = pos.toInt().coerceIn(0, maxIdx)
            val idx1 = (idx0 + 1).coerceAtMost(maxIdx)
            val frac = (pos - idx0).coerceIn(0.0, 1.0)
            val base0 = idx0 * srcCh
            val base1 = idx1 * srcCh
            for (c in 0 until srcCh) {
                val s0 = inSamples[base0 + c]
                val s1 = inSamples[base1 + c]
                interpFrame[c] = s0 + (s1 - s0) * frac
            }
            for (dc in 0 until dstCh) {
                writeNormalizedDouble(dBuf, dstFmt, mapChannelSample(interpFrame, srcCh, dc, dstCh))
            }
        }

        dst.setValidFrames(outFrames)
        dst.presentationTimeUs = src.presentationTimeUs
        dst.flags = src.flags
        return outFrames
    }

    private fun mapChannelSample(frame: DoubleArray, srcCh: Int, dstChannel: Int, dstCh: Int): Double {
        if (srcCh == dstCh) return frame[dstChannel]
        // Mono -> Stereo/Multi: duplicate mono signal cleanly
        if (srcCh == 1) return frame[0]
        // Multi-channel (5.1 / Quad) -> Stereo standard ITU-R downmix
        if (dstCh == 2 && srcCh >= 6) {
            val fl = frame[0]
            val fr = frame[1]
            val fc = frame[2] * 0.70710678
            val sl = frame[4] * 0.70710678
            val sr = frame[5] * 0.70710678
            val mix = if (dstChannel == 0) (fl + fc + sl) else (fr + fc + sr)
            return sanitizeDouble(mix * 0.65)
        }
        if (dstCh == 2 && srcCh == 4) {
            val mix = if (dstChannel == 0) (frame[0] + frame[2] * 0.70710678) else (frame[1] + frame[3] * 0.70710678)
            return sanitizeDouble(mix * 0.75)
        }
        return if (dstChannel < srcCh) frame[dstChannel] else 0.0
    }

    private fun readNormalizedDouble(buf: ByteBuffer, fmt: PcmSampleFormat): Double = when (fmt) {
        PcmSampleFormat.PCM_16 -> buf.short.toDouble() / SCALE_16
        PcmSampleFormat.PCM_24_PACKED -> {
            val b0 = buf.get().toInt() and 0xFF
            val b1 = buf.get().toInt() and 0xFF
            val b2 = buf.get().toInt() // keep sign bit!
            val signed24 = (b2 shl 16) or (b1 shl 8) or b0
            signed24.toDouble() / SCALE_24
        }
        PcmSampleFormat.PCM_24_IN_32 -> {
            val signed24 = buf.int shr 8
            signed24.toDouble() / SCALE_24
        }
        PcmSampleFormat.PCM_32 -> buf.int.toDouble() / SCALE_32
        PcmSampleFormat.FLOAT_32 -> sanitizeDouble(buf.float.toDouble())
        PcmSampleFormat.FLOAT_64 -> sanitizeDouble(buf.double)
    }

    private fun writeNormalizedDouble(buf: ByteBuffer, fmt: PcmSampleFormat, v: Double) {
        val clamped = sanitizeDouble(v)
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
}
