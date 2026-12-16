package com.vinchord.player.audio.decoder

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.Extractor
import androidx.media3.extractor.ExtractorInput
import androidx.media3.extractor.ExtractorOutput
import androidx.media3.extractor.PositionHolder
import androidx.media3.extractor.SeekMap
import androidx.media3.extractor.SeekPoint
import androidx.media3.extractor.TrackOutput

/**
 * Media3 Extractor for Sony DSF (.dsf) and Philips DSDIFF (.dff) lossless 1-bit DSD files.
 * Normalizes DSF channel-blocked payloads ([block L][block R]) into uniform byte-interleaved
 * stereo DSD packets ([L0, R0, L1, R1, ...]) so NativeDsdDecoder handles both DSF and DFF cleanly.
 */
@OptIn(UnstableApi::class)
class DsdExtractor : Extractor {

    private var extractorOutput: ExtractorOutput? = null
    private var trackOutput: TrackOutput? = null
    private var header: DsdStreamHeader? = null
    private var bytesReadFromPayload: Long = 0L
    private var headerParsed: Boolean = false
    private val sampleScratch = ParsableByteArray(8192)
    private var blockScratch = ByteArray(8192)
    private var interleavedScratch = ByteArray(8192)

    override fun sniff(input: ExtractorInput): Boolean {
        val peek = ByteArray(16)
        if (!input.peekFully(peek, 0, 16, true)) return false
        val isDsf = peek[0] == 'D'.code.toByte() && peek[1] == 'S'.code.toByte() &&
            peek[2] == 'D'.code.toByte() && peek[3] == ' '.code.toByte()
        val isDff = peek[0] == 'F'.code.toByte() && peek[1] == 'R'.code.toByte() &&
            peek[2] == 'M'.code.toByte() && peek[3] == '8'.code.toByte() &&
            peek[12] == 'D'.code.toByte() && peek[13] == 'S'.code.toByte() &&
            peek[14] == 'D'.code.toByte() && peek[15] == ' '.code.toByte()
        return isDsf || isDff
    }

    override fun init(output: ExtractorOutput) {
        extractorOutput = output
        trackOutput = output.track(0, C.TRACK_TYPE_AUDIO)
    }

    override fun seek(position: Long, timeUs: Long) {
        val h = header
        bytesReadFromPayload = if (h != null && position >= h.dataOffsetBytes) {
            (position - h.dataOffsetBytes).coerceAtLeast(0L)
        } else {
            0L
        }
    }

    override fun read(input: ExtractorInput, seekPosition: PositionHolder): Int {
        if (!headerParsed) {
            val h = parseStreamHeader(input) ?: return Extractor.RESULT_END_OF_INPUT
            header = h
            headerParsed = true

            val format = Format.Builder()
                .setSampleMimeType(DsdStreamHeader.MIME_TYPE_DSD)
                .setChannelCount(h.channelCount)
                .setSampleRate(h.dsdSampleRateHz)
                .setInitializationData(listOf(h.toInitData()))
                .build()
            trackOutput?.format(format)

            val bytesPerSecond = (h.dsdSampleRateHz.toLong() / 8L) * h.channelCount.toLong()
            val alignUnit = if (h.container == DsdContainerKind.DSF && h.blockSizePerChannel > 0) {
                h.blockSizePerChannel.toLong() * h.channelCount.toLong()
            } else {
                (h.channelCount * 2).toLong()
            }
            extractorOutput?.seekMap(
                DsdSeekMap(
                    durationUs = h.durationUs,
                    dataOffset = h.dataOffsetBytes,
                    dataSize = h.dataSizeBytes,
                    bytesPerSecond = bytesPerSecond.coerceAtLeast(1L),
                    alignBytes = alignUnit.coerceAtLeast(2L)
                )
            )
            extractorOutput?.endTracks()

            val skipToPayload = h.dataOffsetBytes - input.position
            if (skipToPayload > 0L) {
                input.skipFully(skipToPayload.toInt())
            }
            bytesReadFromPayload = 0L
        }

        val h = header ?: return Extractor.RESULT_END_OF_INPUT
        val remaining = (h.dataSizeBytes - bytesReadFromPayload).coerceAtLeast(0L)
        if (remaining <= 0L) return Extractor.RESULT_END_OF_INPUT

        val bytesPerSecond = ((h.dsdSampleRateHz.toLong() / 8L) * h.channelCount.toLong()).coerceAtLeast(1L)
        val ptsUs = (bytesReadFromPayload * 1_000_000L) / bytesPerSecond

        if (h.container == DsdContainerKind.DSF && h.channelCount == 2 && h.blockSizePerChannel > 0) {
            val blockPerCh = h.blockSizePerChannel
            val fullBlock = blockPerCh * 2
            val toRead = minOf(remaining, fullBlock.toLong()).toInt()
            if (toRead < fullBlock) return Extractor.RESULT_END_OF_INPUT
            if (blockScratch.size < fullBlock) {
                blockScratch = ByteArray(fullBlock)
                interleavedScratch = ByteArray(fullBlock)
            }
            if (!input.readFully(blockScratch, 0, fullBlock, true)) {
                return Extractor.RESULT_END_OF_INPUT
            }
            // Interleave [L0..L_{N-1}, R0..R_{N-1}] -> [L0, R0, L1, R1, ...]
            var dst = 0
            for (i in 0 until blockPerCh) {
                interleavedScratch[dst++] = blockScratch[i]
                interleavedScratch[dst++] = blockScratch[blockPerCh + i]
            }
            sampleScratch.reset(interleavedScratch, fullBlock)
            trackOutput?.sampleData(sampleScratch, fullBlock)
            trackOutput?.sampleMetadata(ptsUs, C.BUFFER_FLAG_KEY_FRAME, fullBlock, 0, null)
            bytesReadFromPayload += fullBlock.toLong()
            return Extractor.RESULT_CONTINUE
        }

        // DFF or Mono DSF: already byte-interleaved
        val chunk = minOf(remaining, 8192L).toInt()
        val aligned = (chunk / (h.channelCount * 2)) * (h.channelCount * 2)
        if (aligned <= 0) return Extractor.RESULT_END_OF_INPUT
        if (blockScratch.size < aligned) {
            blockScratch = ByteArray(aligned)
        }
        if (!input.readFully(blockScratch, 0, aligned, true)) {
            return Extractor.RESULT_END_OF_INPUT
        }
        sampleScratch.reset(blockScratch, aligned)
        trackOutput?.sampleData(sampleScratch, aligned)
        trackOutput?.sampleMetadata(ptsUs, C.BUFFER_FLAG_KEY_FRAME, aligned, 0, null)
        bytesReadFromPayload += aligned.toLong()
        return Extractor.RESULT_CONTINUE
    }

    override fun release() = Unit

    private fun parseStreamHeader(input: ExtractorInput): DsdStreamHeader? {
        val maxHeader = 16 * 1024
        val buf = ByteArray(maxHeader)
        var filled = 0
        while (filled < maxHeader) {
            val r = input.peek(buf, filled, maxHeader - filled)
            if (r == C.RESULT_END_OF_INPUT) break
            filled += r
            if (filled >= 128) {
                val sliced = if (filled == maxHeader) buf else buf.copyOf(filled)
                val parsed = DsdHeaderParser.parseDsfHeader(sliced)
                    ?: DsdHeaderParser.parseDffHeader(sliced)
                if (parsed != null) return parsed
            }
        }
        if (filled < 48) return null
        val sliced = if (filled == maxHeader) buf else buf.copyOf(filled)
        return DsdHeaderParser.parseDsfHeader(sliced) ?: DsdHeaderParser.parseDffHeader(sliced)
    }

    private class DsdSeekMap(
        private val durationUs: Long,
        private val dataOffset: Long,
        private val dataSize: Long,
        private val bytesPerSecond: Long,
        private val alignBytes: Long
    ) : SeekMap {
        override fun isSeekable(): Boolean = dataSize > 0L && durationUs > 0L
        override fun getDurationUs(): Long = if (durationUs > 0L) durationUs else C.TIME_UNSET
        override fun getSeekPoints(timeUs: Long): SeekMap.SeekPoints {
            val clampedUs = timeUs.coerceIn(0L, durationUs.coerceAtLeast(0L))
            val rawByteOffset = (clampedUs * bytesPerSecond) / 1_000_000L
            val alignedOffset = ((rawByteOffset / alignBytes) * alignBytes).coerceIn(0L, dataSize)
            val actualUs = (alignedOffset * 1_000_000L) / bytesPerSecond
            return SeekMap.SeekPoints(SeekPoint(actualUs, dataOffset + alignedOffset))
        }
    }
}
