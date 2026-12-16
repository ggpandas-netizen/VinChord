package com.vinchord.player.audio.decoder

import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class DsdContainerKind(val code: Int, val label: String) {
    DSF(1, "DSF"),
    DFF(2, "DSDIFF")
}

data class DsdStreamHeader(
    val container: DsdContainerKind,
    val dsdSampleRateHz: Int,
    val channelCount: Int,
    val isLsbFirst: Boolean,
    val blockSizePerChannel: Int,
    val dataOffsetBytes: Long,
    val dataSizeBytes: Long,
    val sampleCountPerChannel: Long
) {
    val durationUs: Long
        get() = if (dsdSampleRateHz > 0 && sampleCountPerChannel > 0L) {
            (sampleCountPerChannel * 1_000_000L) / dsdSampleRateHz.toLong()
        } else 0L

    val dopCarrierRateHz: Int
        get() = dsdSampleRateHz / 16

    fun toInitData(): ByteArray {
        val bb = ByteBuffer.allocate(16).order(ByteOrder.LITTLE_ENDIAN)
        bb.putInt(dsdSampleRateHz)
        bb.putInt(channelCount)
        bb.put(if (isLsbFirst) 1.toByte() else 0.toByte())
        bb.put(container.code.toByte())
        bb.putInt(blockSizePerChannel)
        bb.putShort(0)
        return bb.array()
    }

    companion object {
        const val MIME_TYPE_DSD = "audio/vnd.vinchord.dsd"

        fun fromInitData(bytes: ByteArray): DsdStreamHeader? {
            if (bytes.size < 16) return null
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val rate = bb.int
            val ch = bb.int
            val lsb = bb.get().toInt() != 0
            val containerCode = bb.get().toInt()
            val blockSize = bb.int
            if (rate < 1_000_000 || ch !in 1..2) return null
            return DsdStreamHeader(
                container = if (containerCode == DsdContainerKind.DFF.code) DsdContainerKind.DFF else DsdContainerKind.DSF,
                dsdSampleRateHz = rate,
                channelCount = ch,
                isLsbFirst = lsb,
                blockSizePerChannel = blockSize.coerceAtLeast(0),
                dataOffsetBytes = 0L,
                dataSizeBytes = 0L,
                sampleCountPerChannel = 0L
            )
        }
    }
}

/**
 * Pure-Kotlin binary parser for Sony DSF v1.01 and Philips DSDIFF v1.5 headers.
 * Shared by DsdExtractor and JVM unit tests.
 */
object DsdHeaderParser {

    fun parseDsfHeader(bytes: ByteArray): DsdStreamHeader? {
        if (bytes.size < 92) return null
        if (bytes[0] != 'D'.code.toByte() || bytes[1] != 'S'.code.toByte() ||
            bytes[2] != 'D'.code.toByte() || bytes[3] != ' '.code.toByte()
        ) return null

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val dsdChunkSize = bb.getLong(4)
        if (dsdChunkSize < 28L || dsdChunkSize.toInt() + 64 > bytes.size) return null

        val fmtPos = dsdChunkSize.toInt()
        if (bytes[fmtPos] != 'f'.code.toByte() || bytes[fmtPos + 1] != 'm'.code.toByte() ||
            bytes[fmtPos + 2] != 't'.code.toByte() || bytes[fmtPos + 3] != ' '.code.toByte()
        ) return null

        val fmtSize = bb.getLong(fmtPos + 4).toInt()
        val formatId = bb.getInt(fmtPos + 16) // 0 = DSD raw
        if (formatId != 0) return null
        val channelCount = bb.getInt(fmtPos + 24)
        val sampleRateHz = bb.getInt(fmtPos + 28)
        val bitsPerSample = bb.getInt(fmtPos + 32)
        val sampleCount = bb.getLong(fmtPos + 36)
        val blockSizePerChannel = bb.getInt(fmtPos + 44)

        val dataPos = fmtPos + fmtSize
        if (dataPos + 12 > bytes.size) return null
        if (bytes[dataPos] != 'd'.code.toByte() || bytes[dataPos + 1] != 'a'.code.toByte() ||
            bytes[dataPos + 2] != 't'.code.toByte() || bytes[dataPos + 3] != 'a'.code.toByte()
        ) return null

        val dataChunkSize = bb.getLong(dataPos + 4)
        val payloadSize = (dataChunkSize - 12L).coerceAtLeast(0L)
        if (channelCount !in 1..2 || sampleRateHz < 1_000_000) return null

        return DsdStreamHeader(
            container = DsdContainerKind.DSF,
            dsdSampleRateHz = sampleRateHz,
            channelCount = channelCount,
            isLsbFirst = (bitsPerSample == 1),
            blockSizePerChannel = blockSizePerChannel.coerceAtLeast(4096),
            dataOffsetBytes = (dataPos + 12).toLong(),
            dataSizeBytes = payloadSize,
            sampleCountPerChannel = sampleCount
        )
    }

    fun parseDffHeader(bytes: ByteArray): DsdStreamHeader? {
        if (bytes.size < 48) return null
        if (bytes[0] != 'F'.code.toByte() || bytes[1] != 'R'.code.toByte() ||
            bytes[2] != 'M'.code.toByte() || bytes[3] != '8'.code.toByte()
        ) return null
        if (bytes[12] != 'D'.code.toByte() || bytes[13] != 'S'.code.toByte() ||
            bytes[14] != 'D'.code.toByte() || bytes[15] != ' '.code.toByte()
        ) return null

        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        var pos = 16
        var sampleRateHz = 0
        var channelCount = 0
        var isRawDsd = true
        var dataOffset = -1L
        var dataSize = 0L

        while (pos + 12 <= bytes.size) {
            val id = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = bb.getLong(pos + 4)
            val payloadStart = pos + 12
            if (chunkSize < 0L) break

            when (id) {
                "PROP" -> {
                    val propEnd = minOf(bytes.size.toLong(), payloadStart.toLong() + chunkSize).toInt()
                    var sub = payloadStart + 4 // skip 'SND '
                    while (sub + 12 <= propEnd) {
                        val subId = String(bytes, sub, 4, Charsets.US_ASCII)
                        val subSize = bb.getLong(sub + 4)
                        val subStart = sub + 12
                        when (subId) {
                            "FS  " -> if (subStart + 4 <= propEnd) sampleRateHz = bb.getInt(subStart)
                            "CHNL" -> if (subStart + 2 <= propEnd) channelCount = bb.getShort(subStart).toInt() and 0xFFFF
                            "CMPR" -> if (subStart + 4 <= propEnd) {
                                val cmpr = String(bytes, subStart, 4, Charsets.US_ASCII)
                                isRawDsd = (cmpr == "DSD ")
                            }
                        }
                        val advance = 12L + subSize + (subSize and 1L)
                        if (advance <= 12L || sub + advance > propEnd) break
                        sub += advance.toInt()
                    }
                }
                "DSD " -> {
                    dataOffset = payloadStart.toLong()
                    dataSize = chunkSize
                    break
                }
            }

            val advance = 12L + chunkSize + (chunkSize and 1L)
            if (advance <= 12L || pos + advance > bytes.size) break
            pos += advance.toInt()
        }

        if (!isRawDsd || dataOffset < 0L || channelCount !in 1..2 || sampleRateHz < 1_000_000) return null
        val samplesPerChannel = if (channelCount > 0) (dataSize / channelCount.toLong()) * 8L else 0L
        return DsdStreamHeader(
            container = DsdContainerKind.DFF,
            dsdSampleRateHz = sampleRateHz,
            channelCount = channelCount,
            isLsbFirst = false,
            blockSizePerChannel = 0,
            dataOffsetBytes = dataOffset,
            dataSizeBytes = dataSize,
            sampleCountPerChannel = samplesPerChannel
        )
    }
}

/**
 * Pure-Kotlin reference DoP v1.1 packer & bit-reversal helper for deterministic JVM unit verification.
 */
object DopReferencePacker {
    private val bitRev = IntArray(256) { v ->
        var r = 0
        for (i in 0 until 8) {
            r = (r shl 1) or ((v ushr i) and 1)
        }
        r
    }

    fun reverseByte(b: Byte): Byte = bitRev[b.toInt() and 0xFF].toByte()

    /**
     * Packs interleaved stereo/mono DSD bytes into 24-bit LE DoP v1.1 frames with alternating 0x05 / 0xFA markers.
     */
    fun packDop24Le(interleavedDsd: ByteArray, channels: Int, isLsbFirst: Boolean): ByteArray {
        if (channels !in 1..2) return ByteArray(0)
        val bytesPerDopFrameIn = channels * 2
        val frameCount = interleavedDsd.size / bytesPerDopFrameIn
        val out = ByteArray(frameCount * channels * 3)
        var inPos = 0
        var outPos = 0
        var toggle = false
        for (f in 0 until frameCount) {
            val marker: Byte = if (toggle) 0xFA.toByte() else 0x05.toByte()
            toggle = !toggle
            for (c in 0 until channels) {
                val rawHigh = interleavedDsd[inPos + c]
                val rawLow = interleavedDsd[inPos + channels + c]
                val high = if (isLsbFirst) reverseByte(rawHigh) else rawHigh
                val low = if (isLsbFirst) reverseByte(rawLow) else rawLow
                out[outPos++] = low
                out[outPos++] = high
                out[outPos++] = marker
            }
            inPos += bytesPerDopFrameIn
        }
        return out
    }
}

/**
 * JNI bridge to VinChord's clean-room C++17 DSD / DoP engine (`dsd_decoder.cpp`).
 */
object NativeDsdDecoder {
    const val MODE_PCM_64 = 0
    const val MODE_DOP_11 = 1

    @Volatile
    private var loaded: Boolean = false

    init {
        loaded = runCatching {
            System.loadLibrary("vinchord_audio")
            true
        }.getOrDefault(false)
    }

    fun isLoaded(): Boolean = loaded

    fun create(
        dsdSampleRateHz: Int,
        channelCount: Int,
        isLsbFirst: Boolean,
        outputMode: Int,
        sacdGainDb: Float = 6.0f,
        lowPassHz: Int = 40_000,
        decimationFactor: Int = 32
    ): Long {
        if (!loaded) return 0L
        return runCatching {
            nativeCreate(
                dsdSampleRateHz,
                channelCount,
                isLsbFirst,
                outputMode,
                sacdGainDb,
                lowPassHz,
                decimationFactor
            )
        }.getOrDefault(0L)
    }

    fun process(
        handle: Long,
        inBuffer: ByteBuffer,
        inOffset: Int,
        inLength: Int,
        outBuffer: ByteBuffer,
        outCapacity: Int
    ): Int {
        if (!loaded || handle == 0L || !inBuffer.isDirect || !outBuffer.isDirect) return -1
        return runCatching {
            nativeProcess(handle, inBuffer, inOffset, inLength, outBuffer, outCapacity)
        }.getOrDefault(-1)
    }

    fun reset(handle: Long) {
        if (loaded && handle != 0L) {
            runCatching { nativeReset(handle) }
        }
    }

    fun destroy(handle: Long) {
        if (loaded && handle != 0L) {
            runCatching { nativeDestroy(handle) }
        }
    }

    private external fun nativeCreate(
        dsdSampleRateHz: Int,
        channelCount: Int,
        isLsbFirst: Boolean,
        outputMode: Int,
        sacdGainDb: Float,
        lowPassHz: Int,
        decimationFactor: Int
    ): Long

    private external fun nativeProcess(
        handle: Long,
        inDirectBuffer: ByteBuffer,
        inOffset: Int,
        inLength: Int,
        outDirectBuffer: ByteBuffer,
        outCapacity: Int
    ): Int

    private external fun nativeReset(handle: Long)
    private external fun nativeDestroy(handle: Long)
}
