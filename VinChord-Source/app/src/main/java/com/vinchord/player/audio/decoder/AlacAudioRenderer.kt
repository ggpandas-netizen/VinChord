package com.vinchord.player.audio.decoder

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.decoder.CryptoConfig
import androidx.media3.decoder.DecoderException
import androidx.media3.decoder.DecoderInputBuffer
import androidx.media3.decoder.SimpleDecoder
import androidx.media3.decoder.SimpleDecoderOutputBuffer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DecoderAudioRenderer
import java.nio.ByteBuffer

@OptIn(UnstableApi::class)
class AlacDecoderException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

/**
 * Media3 SimpleDecoder backed by VinChord's native clean-room C++17 ALAC decoder.
 * Produces exact 16-bit, 24-bit packed, or 32-bit little-endian PCM directly from M4A/ALAC frames.
 */
@OptIn(UnstableApi::class)
class AlacSimpleDecoder(
    initializationData: List<ByteArray>
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, AlacDecoderException>(
    Array(2) { DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT) },
    Array(2) { SimpleDecoderOutputBuffer { /* replaced by createOutputBuffer */ } }
) {
    private val nativeHandle: Long
    val sampleRateHz: Int
    val channelCount: Int
    val pcmEncoding: Int
    private val maxOutputBytes: Int
    private var scratchDirectIn: ByteBuffer? = null

    init {
        val cookie = initializationData.firstOrNull { it.size >= 24 }
            ?: throw AlacDecoderException("Missing ALAC magic cookie in initializationData")
        val handle = NativeAlacDecoder.create(cookie)
        if (handle == 0L) {
            throw AlacDecoderException("Failed to initialize native ALAC decoder from magic cookie")
        }
        nativeHandle = handle
        sampleRateHz = NativeAlacDecoder.getSampleRate(handle).coerceAtLeast(8_000)
        channelCount = NativeAlacDecoder.getChannelCount(handle).coerceIn(1, 2)
        val bits = NativeAlacDecoder.getBitDepth(handle)
        pcmEncoding = when (bits) {
            16 -> C.ENCODING_PCM_16BIT
            24 -> C.ENCODING_PCM_24BIT
            32 -> C.ENCODING_PCM_32BIT
            else -> C.ENCODING_PCM_16BIT
        }
        val bytesPerSample = when (pcmEncoding) {
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT -> 4
            else -> 2
        }
        val maxFrames = NativeAlacDecoder.getFrameLength(handle).coerceIn(256, 16_384)
        maxOutputBytes = maxFrames * channelCount * bytesPerSample
        setInitialInputBufferSize(64 * 1024)
    }

    override fun getName(): String = "VinChordAlacDecoder"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { buffer -> releaseOutputBuffer(buffer) }

    override fun createUnexpectedDecodeException(error: Throwable): AlacDecoderException =
        AlacDecoderException("Unexpected ALAC decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean
    ): AlacDecoderException? {
        val inData = inputBuffer.data ?: return null
        val inOffset = inData.position()
        val inLength = inData.remaining()
        if (inLength <= 0) {
            val emptyOut = outputBuffer.init(inputBuffer.timeUs, 0)
            emptyOut.limit(0)
            return null
        }

        val directIn = if (inData.isDirect) {
            inData
        } else {
            val reused = scratchDirectIn?.takeIf { it.capacity() >= inLength }
                ?: ByteBuffer.allocateDirect(maxOf(inLength, 32 * 1024)).also { scratchDirectIn = it }
            reused.clear()
            val dup = inData.duplicate()
            reused.put(dup)
            reused.flip()
            reused
        }
        val directOffset = if (inData.isDirect) inOffset else 0

        val outBuf = outputBuffer.init(inputBuffer.timeUs, maxOutputBytes)
        val written = NativeAlacDecoder.decode(
            handle = nativeHandle,
            inBuffer = directIn,
            inOffset = directOffset,
            inLength = inLength,
            outBuffer = outBuf,
            outCapacity = maxOutputBytes
        )
        if (written < 0) {
            return AlacDecoderException("Native ALAC decode failed (code=$written)")
        }
        outBuf.position(0)
        outBuf.limit(written)
        return null
    }

    override fun release() {
        super.release()
        NativeAlacDecoder.destroy(nativeHandle)
    }
}

/**
 * Media3 DecoderAudioRenderer for Apple Lossless (ALAC in .m4a).
 * Registered ahead of MediaCodecAudioRenderer so 16-bit and 24-bit ALAC tracks play reliably
 * across all Android devices and route bit-perfectly into VinChordUsbAudioSink.
 */
@OptIn(UnstableApi::class)
class AlacAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink
) : DecoderAudioRenderer<AlacSimpleDecoder>(eventHandler, eventListener, audioSink) {

    override fun getName(): String = "VinChordAlacAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (!NativeAlacDecoder.isLoaded()) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.sampleMimeType != MimeTypes.AUDIO_ALAC) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM
        if (format.initializationData.none { it.size >= 24 }) return C.FORMAT_UNSUPPORTED_TYPE
        val ch = format.channelCount
        if (ch != Format.NO_VALUE && ch !in 1..2) return C.FORMAT_UNSUPPORTED_SUBTYPE
        return C.FORMAT_HANDLED
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): AlacSimpleDecoder {
        return AlacSimpleDecoder(format.initializationData)
    }

    override fun getOutputFormat(decoder: AlacSimpleDecoder): Format {
        return Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setChannelCount(decoder.channelCount)
            .setSampleRate(decoder.sampleRateHz)
            .setPcmEncoding(decoder.pcmEncoding)
            .build()
    }
}
