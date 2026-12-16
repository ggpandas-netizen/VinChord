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
class DsdDecoderException(message: String, cause: Throwable? = null) : DecoderException(message, cause)

data class DsdRenderPolicy(
    val useDop11: Boolean,
    val sacdGainDb: Float = 6.0f,
    val lowPassHz: Int = 40_000
)

/**
 * Media3 SimpleDecoder backed by VinChord's native C++17 DSD / DoP engine (`dsd_decoder.cpp`).
 * Outputs 24-bit packed LE PCM:
 *  - In DoP v1.1 mode: bit-perfect DSD-over-PCM frames at dsdSampleRateHz / 16 (176.4 / 352.8 kHz).
 *  - In PCM64 mode: 64-bit Blackman-Harris FIR decimated PCM at 88.2 / 176.4 kHz.
 */
@OptIn(UnstableApi::class)
class DsdSimpleDecoder(
    initializationData: List<ByteArray>,
    policy: DsdRenderPolicy
) : SimpleDecoder<DecoderInputBuffer, SimpleDecoderOutputBuffer, DsdDecoderException>(
    Array(2) { DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT) },
    Array(2) { SimpleDecoderOutputBuffer { /* replaced by createOutputBuffer */ } }
) {
    private val nativeHandle: Long
    val outputSampleRateHz: Int
    val channelCount: Int
    val isDopActive: Boolean
    private val maxOutputBytes: Int
    private var scratchDirectIn: ByteBuffer? = null

    init {
        val headerBytes = initializationData.firstOrNull { it.size >= 16 }
            ?: throw DsdDecoderException("Missing DSD header initializationData")
        val header = DsdStreamHeader.fromInitData(headerBytes)
            ?: throw DsdDecoderException("Invalid DSD stream header")

        channelCount = header.channelCount.coerceIn(1, 2)
        isDopActive = policy.useDop11
        val decimationFactor = when {
            header.dsdSampleRateHz >= 11_289_600 -> 64 // DSD256 -> 176.4 kHz PCM
            header.dsdSampleRateHz >= 5_644_800 -> 32  // DSD128 -> 176.4 kHz PCM
            else -> 32                                 // DSD64  -> 88.2 kHz PCM
        }
        outputSampleRateHz = if (isDopActive) {
            (header.dsdSampleRateHz / 16).coerceAtLeast(44_100)
        } else {
            (header.dsdSampleRateHz / decimationFactor).coerceAtLeast(44_100)
        }

        val handle = NativeDsdDecoder.create(
            dsdSampleRateHz = header.dsdSampleRateHz,
            channelCount = channelCount,
            isLsbFirst = header.isLsbFirst,
            outputMode = if (isDopActive) NativeDsdDecoder.MODE_DOP_11 else NativeDsdDecoder.MODE_PCM_64,
            sacdGainDb = if (isDopActive) 0f else policy.sacdGainDb,
            lowPassHz = policy.lowPassHz,
            decimationFactor = decimationFactor
        )
        if (handle == 0L) {
            throw DsdDecoderException("Failed to initialize native DSD engine")
        }
        nativeHandle = handle
        // DoP expands 2 input bytes/ch into 3 output bytes/ch (1.5x); allocate generous 32 KB cap
        maxOutputBytes = 32 * 1024
        setInitialInputBufferSize(16 * 1024)
    }

    override fun getName(): String =
        if (isDopActive) "VinChordDsdDopDecoder" else "VinChordDsdPcm64Decoder"

    override fun createInputBuffer(): DecoderInputBuffer =
        DecoderInputBuffer(DecoderInputBuffer.BUFFER_REPLACEMENT_MODE_DIRECT)

    override fun createOutputBuffer(): SimpleDecoderOutputBuffer =
        SimpleDecoderOutputBuffer { buffer -> releaseOutputBuffer(buffer) }

    override fun createUnexpectedDecodeException(error: Throwable): DsdDecoderException =
        DsdDecoderException("Unexpected DSD decode error", error)

    override fun decode(
        inputBuffer: DecoderInputBuffer,
        outputBuffer: SimpleDecoderOutputBuffer,
        reset: Boolean
    ): DsdDecoderException? {
        if (reset) {
            NativeDsdDecoder.reset(nativeHandle)
        }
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
                ?: ByteBuffer.allocateDirect(maxOf(inLength, 16 * 1024)).also { scratchDirectIn = it }
            reused.clear()
            reused.put(inData.duplicate())
            reused.flip()
            reused
        }
        val directOffset = if (inData.isDirect) inOffset else 0

        val neededOut = maxOf(maxOutputBytes, (inLength * 2) + 64)
        val outBuf = outputBuffer.init(inputBuffer.timeUs, neededOut)
        val written = NativeDsdDecoder.process(
            handle = nativeHandle,
            inBuffer = directIn,
            inOffset = directOffset,
            inLength = inLength,
            outBuffer = outBuf,
            outCapacity = neededOut
        )
        if (written < 0) {
            return DsdDecoderException("Native DSD processing failed (code=$written)")
        }
        outBuf.position(0)
        outBuf.limit(written)
        return null
    }

    override fun release() {
        super.release()
        NativeDsdDecoder.destroy(nativeHandle)
    }
}

/**
 * Media3 DecoderAudioRenderer for native DSD (.dsf / .dff).
 * Automatically routes bit-perfect DoP v1.1 when USB Exclusive bit-perfect mode is active and
 * the connected DAC supports the DoP carrier rate; falls back to 64-bit FIR DSD-to-PCM otherwise.
 */
@OptIn(UnstableApi::class)
class DsdAudioRenderer(
    eventHandler: Handler?,
    eventListener: AudioRendererEventListener?,
    audioSink: AudioSink,
    private val resolvePolicy: (dsdSampleRateHz: Int) -> DsdRenderPolicy
) : DecoderAudioRenderer<DsdSimpleDecoder>(eventHandler, eventListener, audioSink) {

    override fun getName(): String = "VinChordDsdAudioRenderer"

    override fun supportsFormatInternal(format: Format): Int {
        if (!NativeDsdDecoder.isLoaded()) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.sampleMimeType != DsdStreamHeader.MIME_TYPE_DSD) return C.FORMAT_UNSUPPORTED_TYPE
        if (format.cryptoType != C.CRYPTO_TYPE_NONE) return C.FORMAT_UNSUPPORTED_DRM
        if (format.initializationData.none { it.size >= 16 }) return C.FORMAT_UNSUPPORTED_TYPE
        val ch = format.channelCount
        if (ch != Format.NO_VALUE && ch !in 1..2) return C.FORMAT_UNSUPPORTED_SUBTYPE
        return C.FORMAT_HANDLED
    }

    override fun createDecoder(format: Format, cryptoConfig: CryptoConfig?): DsdSimpleDecoder {
        val rate = format.sampleRate.takeIf { it > 0 } ?: 2_822_400
        return DsdSimpleDecoder(format.initializationData, resolvePolicy(rate))
    }

    override fun getOutputFormat(decoder: DsdSimpleDecoder): Format {
        return Format.Builder()
            .setSampleMimeType(MimeTypes.AUDIO_RAW)
            .setChannelCount(decoder.channelCount)
            .setSampleRate(decoder.outputSampleRateHz)
            .setPcmEncoding(C.ENCODING_PCM_24BIT)
            .build()
    }
}
