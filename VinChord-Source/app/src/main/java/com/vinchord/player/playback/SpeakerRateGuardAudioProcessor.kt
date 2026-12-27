package com.vinchord.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.pcm.PolyphaseFirResampler
import com.vinchord.player.audio.pcm.SrcQuality
import com.vinchord.player.audio.usb.NativeUsbAudioTransport
import com.vinchord.player.audio.VinChordLogger
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * OEM-compatible Built-in Speaker Sample-Rate Guard (Build 260).
 *
 * Many Android OEM AudioFlinger speaker HALs report 44.1 / 48 kHz max rates and silently stall
 * their AudioTrack playback head (zero audio, oscillating Media3 position clock, zero errors)
 * when fed 96 / 192 / 384 kHz Float32 PCM directly on the built-in speaker.
 *
 * Guarantees:
 * - Zero-cost pass-through (`AudioFormat.NOT_SET`) for USB DACs, wired headphones, Bluetooth,
 *   line-out, multichannel (>2ch) spatial tracks, and any track already within the speaker's
 *   reported hardware rate ceiling.
 * - Uses VinChord's stateful Kaiser-windowed [PolyphaseFirResampler] only when a stereo track
 *   exceeds the Built-in Speaker's reported ceiling, choosing integer-multiple targets (44.1 kHz
 *   for 88.2/176.4/352.8 kHz; 48 kHz for 96/192/384 kHz) whenever reported.
 */
@OptIn(UnstableApi::class)
class SpeakerRateGuardAudioProcessor : BaseAudioProcessor() {

    @Volatile
    private var activeRouteKind: AudioRouteKind = AudioRouteKind.UNKNOWN

    @Volatile
    private var reportedSpeakerRatesHz: IntArray = intArrayOf(44_100, 48_000)

    private val resampler = PolyphaseFirResampler(quality = SrcQuality.HIGH)

    private var inPcmFormat: PcmFormat = PcmFormat(48_000, 2, PcmSampleFormat.FLOAT_32)
    private var outPcmFormat: PcmFormat = PcmFormat(48_000, 2, PcmSampleFormat.FLOAT_32)
    private var scratchInBlock: AudioBlock? = null
    private var scratchOutBlock: AudioBlock? = null
    private var tailDrained: Boolean = false

    fun updateRoute(routeKind: AudioRouteKind, reportedSampleRatesHz: List<Int>) {
        activeRouteKind = routeKind
        if (routeKind == AudioRouteKind.BUILTIN_SPEAKER) {
            val valid = reportedSampleRatesHz.filter { it in 8_000..384_000 }.distinct().sorted()
            reportedSpeakerRatesHz = if (valid.isNotEmpty()) valid.toIntArray() else intArrayOf(44_100, 48_000)
        }
    }

    fun resolveSafeSpeakerTargetRate(inputRateHz: Int): Int? {
        if (activeRouteKind != AudioRouteKind.BUILTIN_SPEAKER) return null
        if (NativeUsbAudioTransport.isActive()) return null

        val rates = reportedSpeakerRatesHz
        val maxReported = rates.maxOrNull() ?: 48_000
        // Cap built-in speaker ceiling at the route's reported max (or 48 kHz if route reports only <=48 kHz)
        val safeCeiling = maxReported.coerceAtLeast(44_100)
        if (inputRateHz <= safeCeiling) return null

        // Prefer exact integer decimation (44.1 kHz family -> 44.1 kHz, 48 kHz family -> 48 kHz)
        val is441Family = inputRateHz % 44_100 == 0
        if (is441Family && rates.contains(44_100)) return 44_100
        if (!is441Family && rates.contains(48_000)) return 48_000
        if (rates.contains(48_000)) return 48_000
        if (rates.contains(44_100)) return 44_100
        return safeCeiling
    }

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        // Strictly bypass multichannel spatial/surround streams and non-speaker routes
        if (inputAudioFormat.channelCount !in 1..2) {
            return AudioFormat.NOT_SET
        }
        val targetRateHz = resolveSafeSpeakerTargetRate(inputAudioFormat.sampleRate)
            ?: return AudioFormat.NOT_SET

        val sampleFmt = when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT -> PcmSampleFormat.PCM_16
            C.ENCODING_PCM_24BIT -> PcmSampleFormat.PCM_24_PACKED
            C.ENCODING_PCM_32BIT -> PcmSampleFormat.PCM_32
            C.ENCODING_PCM_FLOAT -> PcmSampleFormat.FLOAT_32
            else -> return AudioFormat.NOT_SET
        }

        inPcmFormat = PcmFormat(
            sampleRateHz = inputAudioFormat.sampleRate,
            channelCount = inputAudioFormat.channelCount,
            sampleFormat = sampleFmt
        )
        outPcmFormat = PcmFormat(
            sampleRateHz = targetRateHz,
            channelCount = inputAudioFormat.channelCount,
            sampleFormat = sampleFmt
        )
        resampler.reset()
        tailDrained = false
        VinChordLogger.log(
            "GUARD",
            "Built-in speaker rate guard active: ${inputAudioFormat.sampleRate}Hz -> ${targetRateHz}Hz (${inputAudioFormat.channelCount}ch)"
        )
        return AudioFormat(targetRateHz, inputAudioFormat.channelCount, inputAudioFormat.encoding)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val inFmt = inPcmFormat
        val outFmt = outPcmFormat
        val frames = inFmt.bytesToFrames(remaining)
        if (frames <= 0) return

        val alignedBytes = inFmt.framesToBytes(frames)
        val inBlock = ensureBlock(scratchInBlock, alignedBytes, inFmt).also { scratchInBlock = it }
        inBlock.reset(inFmt)
        val inBuf = inBlock.buffer.byteBuffer
        inBuf.order(ByteOrder.LITTLE_ENDIAN)
        inBuf.clear()

        val origLimit = inputBuffer.limit()
        inputBuffer.limit(inputBuffer.position() + alignedBytes)
        inBuf.put(inputBuffer)
        inputBuffer.limit(origLimit)
        inBlock.setValidFrames(frames)

        val estOutFrames = ((frames.toLong() * outFmt.sampleRateHz.toLong() + (inFmt.sampleRateHz / 2L)) /
            inFmt.sampleRateHz.toLong()).toInt().coerceAtLeast(1) + 8
        val outCapacityBytes = outFmt.framesToBytes(estOutFrames)
        val outBlock = ensureBlock(scratchOutBlock, outCapacityBytes, outFmt).also { scratchOutBlock = it }
        outBlock.reset(outFmt)

        val producedFrames = resampler.processBlock(
            src = inBlock,
            dst = outBlock,
            applyTpdfDither = false
        )
        val producedBytes = outFmt.framesToBytes(producedFrames)
        if (producedBytes > 0) {
            val out = replaceOutputBuffer(producedBytes)
            val srcOut = outBlock.buffer.byteBuffer
            srcOut.position(0)
            srcOut.limit(producedBytes)
            out.put(srcOut)
            out.flip()
        }
    }

    override fun onQueueEndOfStream() {
        if (tailDrained) return
        tailDrained = true
        val outFmt = outPcmFormat
        val maxTailFrames = 64
        val outCapacityBytes = outFmt.framesToBytes(maxTailFrames)
        val outBlock = ensureBlock(scratchOutBlock, outCapacityBytes, outFmt).also { scratchOutBlock = it }
        outBlock.reset(outFmt)
        val drainedFrames = resampler.drainTail(outBlock, applyTpdfDither = false)
        val drainedBytes = outFmt.framesToBytes(drainedFrames)
        if (drainedBytes > 0) {
            val out = replaceOutputBuffer(drainedBytes)
            val srcOut = outBlock.buffer.byteBuffer
            srcOut.position(0)
            srcOut.limit(drainedBytes)
            out.put(srcOut)
            out.flip()
        }
    }

    override fun onFlush() {
        resampler.reset()
        tailDrained = false
    }

    fun processDirectResample(inBlock: AudioBlock, outBlock: AudioBlock, targetFormat: PcmFormat): Int {
        outBlock.reset(targetFormat, inBlock.presentationTimeUs)
        return resampler.processBlock(
            src = inBlock,
            dst = outBlock,
            applyTpdfDither = false
        )
    }

    fun resetDirect() {
        resampler.reset()
        tailDrained = false
    }

    override fun onReset() {
        resampler.reset()
        tailDrained = false
        scratchInBlock = null
        scratchOutBlock = null
    }

    private fun ensureBlock(existing: AudioBlock?, neededBytes: Int, fmt: PcmFormat): AudioBlock {
        val cap = neededBytes.coerceAtLeast(1024)
        if (existing != null && existing.buffer.capacityBytes >= cap) {
            return existing
        }
        return AudioBlock(PcmBuffer(cap, direct = false), fmt)
    }
}
