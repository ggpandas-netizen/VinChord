package com.vinchord.player.audio.decoder

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.AudioBlockFlags
import com.vinchord.player.audio.pcm.ChannelLayout
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import java.nio.ByteOrder

enum class AudioCodec(val isLossless: Boolean) {
    FLAC(true),
    ALAC(true),
    PCM_WAV(true),
    PCM_AIFF(true),
    MP3(false),
    AAC(false),
    VORBIS(false),
    OPUS(false),
    UNKNOWN(false)
}

enum class AudioContainer {
    FLAC, WAV, AIFF, MP3, MP4_M4A, OGG, UNKNOWN
}

data class AudioSource(
    val uri: String,
    val containerHint: String = "",
    val codecHint: String = "",
    val bitsPerSampleHint: Int? = null,
    val bitrateHint: Long? = null
)

data class DecoderInfo(
    val codec: AudioCodec,
    val container: AudioContainer,
    val sampleRate: Int,
    val channelCount: Int,
    val channelLayout: ChannelLayout,
    val bitsPerSample: Int?,
    val decodedSampleFormat: PcmSampleFormat,
    val durationUs: Long?,
    val bitrate: Long?,
    val isLossless: Boolean,
    val isNativeDecoder: Boolean,
    val decoderName: String = "Unknown"
) {
    fun toPcmFormat(): PcmFormat = PcmFormat(
        sampleRateHz = sampleRate.coerceAtLeast(1),
        channelCount = channelCount.coerceAtLeast(1),
        sampleFormat = decodedSampleFormat,
        channelLayout = channelLayout
    )
}

sealed class DecodeResult {
    data class Ok(val framesRead: Int, val presentationTimeUs: Long) : DecodeResult()
    data object EndOfStream : DecodeResult()
    data class FormatChanged(val newInfo: DecoderInfo) : DecodeResult()
    data class Error(val reason: String) : DecodeResult()
}

sealed class SeekResult {
    data class Ok(val actualPositionUs: Long) : SeekResult()
    data object Unsupported : SeekResult()
    data class Error(val reason: String) : SeekResult()
}

interface AudioDecoder : AutoCloseable {
    fun open(source: AudioSource): DecoderInfo
    fun read(output: AudioBlock): DecodeResult
    fun seekTo(positionUs: Long): SeekResult
    fun flush()
    fun getInfo(): DecoderInfo
    fun isSeekable(): Boolean
    override fun close()
}

interface DecoderFactory {
    val name: String
    val priority: Int
    fun supports(source: AudioSource): Boolean
    fun create(): AudioDecoder
}

data class DecoderSelectionResult(
    val decoder: AudioDecoder?,
    val selectedFactoryName: String?,
    val fallbackUsed: Boolean,
    val reason: String
)

class DecoderRegistry(factories: List<DecoderFactory>) {
    private val orderedFactories = factories.sortedBy { it.priority }

    fun selectAndOpen(source: AudioSource): Pair<DecoderSelectionResult, DecoderInfo?> {
        val candidates = orderedFactories.filter { it.supports(source) }
        if (candidates.isEmpty()) {
            return DecoderSelectionResult(
                decoder = null,
                selectedFactoryName = null,
                fallbackUsed = false,
                reason = "No decoder factory supports source (${source.containerHint}/${source.codecHint})."
            ) to null
        }

        val failures = mutableListOf<String>()
        candidates.forEachIndexed { idx, factory ->
            val decoder = factory.create()
            val opened = runCatching { decoder.open(source) }
            if (opened.isSuccess) {
                val info = opened.getOrThrow()
                return DecoderSelectionResult(
                    decoder = decoder,
                    selectedFactoryName = factory.name,
                    fallbackUsed = idx > 0,
                    reason = if (idx > 0) {
                        "Fell back to ${factory.name} after: ${failures.joinToString("; ")}"
                    } else {
                        "Opened with ${factory.name}"
                    }
                ) to info
            } else {
                runCatching { decoder.close() }
                failures.add("${factory.name}: ${opened.exceptionOrNull()?.message ?: "open failed"}")
            }
        }

        return DecoderSelectionResult(
            decoder = null,
            selectedFactoryName = null,
            fallbackUsed = candidates.size > 1,
            reason = failures.joinToString("; ")
        ) to null
    }
}

class PlatformMediaCodecDecoderFactory(
    private val context: Context
) : DecoderFactory {
    override val name: String = "PlatformMediaCodecDecoder"
    override val priority: Int = 100

    override fun supports(source: AudioSource): Boolean = source.uri.isNotBlank()

    override fun create(): AudioDecoder = PlatformMediaCodecDecoder(context)
}

/**
 * Real Android MediaExtractor + MediaCodec PCM decoder producing standardized AudioBlocks.
 * Always runs on a dedicated decoder worker thread; never on UI or audio output callback.
 */
class PlatformMediaCodecDecoder(
    private val context: Context
) : AudioDecoder {

    private var extractor: MediaExtractor? = null
    private var codec: MediaCodec? = null
    private var info: DecoderInfo? = null
    private var inputEos = false
    private var outputEos = false
    private val bufferInfo = MediaCodec.BufferInfo()

    override fun open(source: AudioSource): DecoderInfo {
        close()
        val ext = MediaExtractor()
        ext.setDataSource(context, Uri.parse(source.uri), null)

        var audioTrackIdx = -1
        var trackFormat: MediaFormat? = null
        for (i in 0 until ext.trackCount) {
            val fmt = ext.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
            if (mime.startsWith("audio/")) {
                audioTrackIdx = i
                trackFormat = fmt
                break
            }
        }
        require(audioTrackIdx >= 0 && trackFormat != null) { "No audio track found in source." }
        ext.selectTrack(audioTrackIdx)

        val mime = trackFormat.getString(MediaFormat.KEY_MIME).orEmpty()
        val mc = MediaCodec.createDecoderByType(mime)
        mc.configure(trackFormat, null, null, 0)
        mc.start()

        extractor = ext
        codec = mc
        inputEos = false
        outputEos = false

        val built = buildDecoderInfo(source, trackFormat, mc.outputFormat, mime)
        info = built
        return built
    }

    override fun read(output: AudioBlock): DecodeResult {
        val ext = extractor ?: return DecodeResult.Error("Decoder not opened.")
        val mc = codec ?: return DecodeResult.Error("Codec not initialized.")
        val curInfo = info ?: return DecodeResult.Error("Missing DecoderInfo.")

        if (outputEos) {
            output.setValidFrames(0)
            output.flags = output.flags or AudioBlockFlags.END_OF_STREAM
            return DecodeResult.EndOfStream
        }

        while (true) {
            if (!inputEos) {
                val inIdx = mc.dequeueInputBuffer(5_000L)
                if (inIdx >= 0) {
                    val inBuf = mc.getInputBuffer(inIdx)
                    val sampleSize = if (inBuf != null) ext.readSampleData(inBuf, 0) else -1
                    if (sampleSize < 0) {
                        mc.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputEos = true
                    } else {
                        val ptsUs = ext.sampleTime.coerceAtLeast(0L)
                        mc.queueInputBuffer(inIdx, 0, sampleSize, ptsUs, 0)
                        ext.advance()
                    }
                }
            }

            val outIdx = mc.dequeueOutputBuffer(bufferInfo, 5_000L)
            when {
                outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                    val updated = buildDecoderInfo(
                        AudioSource(""),
                        mc.outputFormat,
                        mc.outputFormat,
                        mc.outputFormat.getString(MediaFormat.KEY_MIME).orEmpty()
                    ).copy(
                        codec = curInfo.codec,
                        container = curInfo.container,
                        bitsPerSample = curInfo.bitsPerSample,
                        isLossless = curInfo.isLossless,
                        durationUs = curInfo.durationUs,
                        bitrate = curInfo.bitrate
                    )
                    info = updated
                    return DecodeResult.FormatChanged(updated)
                }
                outIdx >= 0 -> {
                    val outBuf = mc.getOutputBuffer(outIdx)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputEos = true
                    }
                    if (outBuf != null && bufferInfo.size > 0) {
                        val fmt = curInfo.toPcmFormat()
                        output.reset(fmt, bufferInfo.presentationTimeUs)
                        outBuf.position(bufferInfo.offset)
                        val copyBytes = bufferInfo.size.coerceAtMost(output.buffer.capacityBytes)
                        outBuf.limit(bufferInfo.offset + copyBytes)
                        val dst = output.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
                        dst.clear()
                        dst.put(outBuf)
                        val frames = fmt.bytesToFrames(copyBytes)
                        output.setValidFrames(frames)
                        if (outputEos) {
                            output.flags = output.flags or AudioBlockFlags.END_OF_STREAM
                        }
                        mc.releaseOutputBuffer(outIdx, false)
                        return DecodeResult.Ok(frames, bufferInfo.presentationTimeUs)
                    }
                    mc.releaseOutputBuffer(outIdx, false)
                    if (outputEos) {
                        output.setValidFrames(0)
                        output.flags = output.flags or AudioBlockFlags.END_OF_STREAM
                        return DecodeResult.EndOfStream
                    }
                }
                else -> {
                    if (inputEos && outputEos) return DecodeResult.EndOfStream
                }
            }
        }
    }

    override fun seekTo(positionUs: Long): SeekResult {
        val ext = extractor ?: return SeekResult.Error("Decoder not opened.")
        val mc = codec ?: return SeekResult.Error("Codec not initialized.")
        return runCatching {
            ext.seekTo(positionUs.coerceAtLeast(0L), MediaExtractor.SEEK_TO_CLOSEST_SYNC)
            mc.flush()
            inputEos = false
            outputEos = false
            SeekResult.Ok(ext.sampleTime.coerceAtLeast(0L))
        }.getOrElse { SeekResult.Error(it.message ?: "Seek failed") }
    }

    override fun flush() {
        runCatching { codec?.flush() }
        inputEos = false
        outputEos = false
    }

    override fun getInfo(): DecoderInfo = info ?: DecoderInfo(
        codec = AudioCodec.UNKNOWN,
        container = AudioContainer.UNKNOWN,
        sampleRate = 48_000,
        channelCount = 2,
        channelLayout = ChannelLayout.STEREO,
        bitsPerSample = null,
        decodedSampleFormat = PcmSampleFormat.PCM_16,
        durationUs = null,
        bitrate = null,
        isLossless = false,
        isNativeDecoder = false,
        decoderName = "PlatformMediaCodec"
    )

    override fun isSeekable(): Boolean = (info?.durationUs ?: 0L) > 0L

    override fun close() {
        runCatching { codec?.stop() }
        runCatching { codec?.release() }
        runCatching { extractor?.release() }
        codec = null
        extractor = null
        inputEos = false
        outputEos = false
    }

    @SuppressLint("InlinedApi")
    private fun buildDecoderInfo(
        source: AudioSource,
        inFmt: MediaFormat,
        outFmt: MediaFormat,
        mime: String
    ): DecoderInfo {
        val sr = runCatching { outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) }
            .getOrElse { runCatching { inFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) }.getOrDefault(48_000) }
        val ch = runCatching { outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }
            .getOrElse { runCatching { inFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) }.getOrDefault(2) }
        val pcmEnc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
        ) {
            outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
        } else {
            AudioFormat.ENCODING_PCM_16BIT
        }
        val decodedSampleFmt = when (pcmEnc) {
            AudioFormat.ENCODING_PCM_FLOAT -> PcmSampleFormat.FLOAT_32
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> PcmSampleFormat.PCM_24_PACKED
            AudioFormat.ENCODING_PCM_32BIT -> PcmSampleFormat.PCM_32
            else -> PcmSampleFormat.PCM_16
        }
        val durationUs = if (inFmt.containsKey(MediaFormat.KEY_DURATION)) {
            runCatching { inFmt.getLong(MediaFormat.KEY_DURATION) }.getOrNull()
        } else null
        val bitrate = if (inFmt.containsKey(MediaFormat.KEY_BIT_RATE)) {
            runCatching { inFmt.getInteger(MediaFormat.KEY_BIT_RATE).toLong() }.getOrNull()
        } else source.bitrateHint

        val audioCodec = mapCodec(mime, source.codecHint)
        val container = mapContainer(source.containerHint, audioCodec)
        return DecoderInfo(
            codec = audioCodec,
            container = container,
            sampleRate = sr,
            channelCount = ch,
            channelLayout = ChannelLayout.fromChannelCount(ch),
            bitsPerSample = source.bitsPerSampleHint,
            decodedSampleFormat = decodedSampleFmt,
            durationUs = durationUs,
            bitrate = bitrate,
            isLossless = audioCodec.isLossless,
            isNativeDecoder = false,
            decoderName = "Android MediaCodec ($mime)"
        )
    }

    private fun mapCodec(mime: String, hint: String): AudioCodec {
        val m = mime.lowercase()
        val h = hint.lowercase()
        return when {
            m.contains("flac") || h.contains("flac") -> AudioCodec.FLAC
            m.contains("alac") || h.contains("alac") -> AudioCodec.ALAC
            m.contains("raw") || h.contains("wav") -> AudioCodec.PCM_WAV
            m.contains("mpeg") || h.contains("mp3") -> AudioCodec.MP3
            m.contains("mp4a") || m.contains("aac") || h.contains("aac") -> AudioCodec.AAC
            m.contains("vorbis") -> AudioCodec.VORBIS
            m.contains("opus") -> AudioCodec.OPUS
            else -> AudioCodec.UNKNOWN
        }
    }

    private fun mapContainer(hint: String, codec: AudioCodec): AudioContainer {
        return when (hint.lowercase()) {
            "flac" -> AudioContainer.FLAC
            "wav" -> AudioContainer.WAV
            "aiff", "aif" -> AudioContainer.AIFF
            "mp3" -> AudioContainer.MP3
            "m4a", "mp4" -> AudioContainer.MP4_M4A
            "ogg", "opus" -> AudioContainer.OGG
            else -> when (codec) {
                AudioCodec.FLAC -> AudioContainer.FLAC
                AudioCodec.PCM_WAV -> AudioContainer.WAV
                AudioCodec.MP3 -> AudioContainer.MP3
                AudioCodec.AAC, AudioCodec.ALAC -> AudioContainer.MP4_M4A
                AudioCodec.VORBIS, AudioCodec.OPUS -> AudioContainer.OGG
                else -> AudioContainer.UNKNOWN
            }
        }
    }
}
