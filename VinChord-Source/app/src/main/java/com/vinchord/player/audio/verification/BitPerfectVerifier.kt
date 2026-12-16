package com.vinchord.player.audio.verification

import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.PcmConverter
import com.vinchord.player.audio.pcm.PcmSampleFormat
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

enum class BitPerfectConfidence(val label: String) {
    NOT_REQUESTED("Not requested"),
    INCOMPATIBLE("Incompatible route or format"),
    DSP_ACTIVE("DSP active (samples modified)"),
    RESAMPLING_ACTIVE("Resampling active"),
    INTEGER_PATH_PRESERVED("Internal integer path preserved"),
    OUTPUT_FORMAT_MATCHED("Output format matched"),
    USB_DIRECT_STREAM_ACTIVE("Direct USB transport active"),
    BIT_PERFECT_UNVERIFIED("Bit-perfect unverified (no capture)"),
    DIGITAL_CAPTURE_MATCHED("Independently verified by digital capture")
}

data class CaptureComparisonReport(
    val confidence: BitPerfectConfidence,
    val alignedOffsetFrames: Int,
    val framesCompared: Int,
    val mismatchSampleCount: Long,
    val firstMismatchFrame: Int?,
    val maxAbsDifference: Double,
    val rmsDifference: Double,
    val summary: String
)

/**
 * Reference digital-capture verification utility.
 * Independently aligns and compares captured PCM against reference decoded PCM.
 * Only reports DIGITAL_CAPTURE_MATCHED when zero sample mismatches exist.
 */
object PcmCaptureComparator {

    fun compare(
        reference: AudioBlock,
        captured: AudioBlock,
        maxSearchOffsetFrames: Int = 64
    ): CaptureComparisonReport {
        val ch = reference.format.channelCount
        require(ch == captured.format.channelCount) { "Channel count mismatch: $ch vs ${captured.format.channelCount}" }

        val refSamples = toFloat64Array(reference)
        val capSamples = toFloat64Array(captured)
        val refFrames = reference.frameCount
        val capFrames = captured.frameCount

        if (refFrames <= 0 || capFrames <= 0) {
            return CaptureComparisonReport(
                confidence = BitPerfectConfidence.BIT_PERFECT_UNVERIFIED,
                alignedOffsetFrames = 0,
                framesCompared = 0,
                mismatchSampleCount = 0L,
                firstMismatchFrame = null,
                maxAbsDifference = 0.0,
                rmsDifference = 0.0,
                summary = "Empty reference or capture block."
            )
        }

        // Find best alignment offset in [-maxSearchOffsetFrames, +maxSearchOffsetFrames]
        val bound = maxSearchOffsetFrames.coerceIn(0, minOf(refFrames, capFrames) - 1)
        var bestOffset = 0
        var bestErr = Double.POSITIVE_INFINITY
        for (offset in -bound..bound) {
            val refStart = if (offset < 0) -offset else 0
            val capStart = if (offset > 0) offset else 0
            val overlap = minOf(refFrames - refStart, capFrames - capStart)
            if (overlap <= 0) continue
            var sumErr = 0.0
            val probeFrames = minOf(overlap, 256)
            for (f in 0 until probeFrames) {
                for (c in 0 until ch) {
                    val d = abs(refSamples[(refStart + f) * ch + c] - capSamples[(capStart + f) * ch + c])
                    sumErr += d
                }
            }
            val avgErr = sumErr / (probeFrames * ch)
            if (avgErr < bestErr) {
                bestErr = avgErr
                bestOffset = offset
            }
        }

        val refStart = if (bestOffset < 0) -bestOffset else 0
        val capStart = if (bestOffset > 0) bestOffset else 0
        val framesCompared = minOf(refFrames - refStart, capFrames - capStart)

        var mismatches = 0L
        var firstMismatch: Int? = null
        var maxDiff = 0.0
        var sumSq = 0.0
        val tol = 1e-9

        for (f in 0 until framesCompared) {
            for (c in 0 until ch) {
                val rVal = refSamples[(refStart + f) * ch + c]
                val cVal = capSamples[(capStart + f) * ch + c]
                val diff = abs(rVal - cVal)
                if (diff > tol) {
                    mismatches++
                    if (firstMismatch == null) firstMismatch = f
                }
                if (diff > maxDiff) maxDiff = diff
                sumSq += diff * diff
            }
        }

        val totalSamples = (framesCompared * ch).coerceAtLeast(1)
        val rms = sqrt(sumSq / totalSamples.toDouble())
        val matched = mismatches == 0L && framesCompared > 0

        return CaptureComparisonReport(
            confidence = if (matched) BitPerfectConfidence.DIGITAL_CAPTURE_MATCHED else BitPerfectConfidence.BIT_PERFECT_UNVERIFIED,
            alignedOffsetFrames = bestOffset,
            framesCompared = framesCompared,
            mismatchSampleCount = mismatches,
            firstMismatchFrame = firstMismatch,
            maxAbsDifference = maxDiff,
            rmsDifference = rms,
            summary = if (matched) {
                "Exact bit match across $framesCompared frames (offset=$bestOffset)."
            } else {
                "$mismatches mismatched samples (first frame=$firstMismatch, maxDiff=${String.format("%.6f", maxDiff)})."
            }
        )
    }

    private fun toFloat64Array(block: AudioBlock): DoubleArray {
        val total = block.frameCount * block.format.channelCount
        val f64Block = AudioBlock(
            buffer = com.vinchord.player.audio.pcm.PcmBuffer(total * 8, direct = false),
            format = block.format.copy(sampleFormat = PcmSampleFormat.FLOAT_64)
        )
        PcmConverter.convertBlock(block, f64Block, applyTpdfDither = false)
        val buf = f64Block.buffer.byteBuffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        buf.position(0)
        return DoubleArray(total) { buf.double }
    }
}
