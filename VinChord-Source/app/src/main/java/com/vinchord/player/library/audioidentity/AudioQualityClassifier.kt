package com.vinchord.player.library.audioidentity

/**
 * Deterministic Audio Quality Classification Engine.
 * Maintains separate [EncodingClass] and [QualityClass] so LOSSLESS and HI_RES are never
 * mutually exclusive internally.
 */
object AudioQualityClassifier {

    fun classify(
        mediaId: Long,
        fileUri: String,
        fileSizeBytes: Long,
        lastModifiedMs: Long,
        extracted: ExtractedCodecMetadata
    ): AudioIdentity {
        if (extracted.verificationState == VerificationState.CORRUPTED ||
            extracted.verificationState == VerificationState.UNSUPPORTED ||
            extracted.codec == AudioCodecId.UNKNOWN
        ) {
            return AudioIdentity(
                mediaId = mediaId,
                fileUri = fileUri,
                fileSizeBytes = fileSizeBytes,
                lastModifiedMs = lastModifiedMs,
                container = extracted.container,
                codec = extracted.codec,
                sampleRateHz = extracted.sampleRateHz,
                bitDepth = extracted.bitDepth,
                channelCount = extracted.channelCount,
                channelLayoutLabel = extracted.channelLayoutLabel,
                bitrateKbps = extracted.bitrateKbps,
                encodingMode = extracted.encodingMode,
                encodingClass = EncodingClass.UNKNOWN,
                qualityClass = QualityClass.UNKNOWN,
                verificationState = extracted.verificationState,
                provenanceConfidence = extracted.provenanceConfidence,
                suspiciousTranscodeFlag = extracted.suspiciousTranscodeFlag,
                codecSpecificNotes = extracted.codecSpecificNotes
            )
        }

        val encodingClass = extracted.codec.encodingClass
        val qualityClass = when (encodingClass) {
            EncodingClass.DSD -> {
                if (extracted.verificationState == VerificationState.HEADER_VERIFIED ||
                    extracted.verificationState == VerificationState.DECODER_VERIFIED
                ) {
                    QualityClass.DSD
                } else {
                    QualityClass.UNKNOWN
                }
            }

            EncodingClass.LOSSY -> QualityClass.LOSSY

            EncodingClass.LOSSLESS -> classifyLosslessQuality(
                sampleRateHz = extracted.sampleRateHz,
                bitDepth = extracted.bitDepth,
                suspiciousTranscode = extracted.suspiciousTranscodeFlag
            )

            EncodingClass.UNKNOWN -> QualityClass.UNKNOWN
        }

        val provenance = if (extracted.suspiciousTranscodeFlag &&
            extracted.provenanceConfidence == ProvenanceConfidence.VERIFIED_SOURCE_METADATA
        ) {
            ProvenanceConfidence.FORMAT_INFERRED
        } else {
            extracted.provenanceConfidence
        }

        return AudioIdentity(
            mediaId = mediaId,
            fileUri = fileUri,
            fileSizeBytes = fileSizeBytes,
            lastModifiedMs = lastModifiedMs,
            container = extracted.container,
            codec = extracted.codec,
            sampleRateHz = extracted.sampleRateHz,
            bitDepth = extracted.bitDepth,
            channelCount = extracted.channelCount,
            channelLayoutLabel = extracted.channelLayoutLabel,
            bitrateKbps = extracted.bitrateKbps,
            encodingMode = extracted.encodingMode,
            encodingClass = encodingClass,
            qualityClass = qualityClass,
            verificationState = extracted.verificationState,
            provenanceConfidence = provenance,
            suspiciousTranscodeFlag = extracted.suspiciousTranscodeFlag,
            codecSpecificNotes = extracted.codecSpecificNotes
        )
    }

    /**
     * Lossless quality rules:
     * - HI_RES: sampleRate > 48 kHz and bitDepth >= 16, OR bitDepth > 16 and sampleRate >= 44.1 kHz
     *   (unless flagged as a suspicious lossy-to-lossless transcode, which must not automatically
     *   be promoted to authentic Hi-Res provenance).
     * - CD_QUALITY: 16-bit / 44.1 kHz lossless.
     * - LOSSLESS: any other verified lossless source (e.g., 16-bit / 48 kHz or incomplete rate/depth).
     */
    private fun classifyLosslessQuality(
        sampleRateHz: Int,
        bitDepth: Int,
        suspiciousTranscode: Boolean
    ): QualityClass {
        val qualifiesHiRes = (sampleRateHz > 48_000 && bitDepth >= 16) ||
            (bitDepth > 16 && sampleRateHz >= 44_100)
        return when {
            qualifiesHiRes && !suspiciousTranscode -> QualityClass.HI_RES
            bitDepth == 16 && sampleRateHz == 44_100 -> QualityClass.CD_QUALITY
            else -> QualityClass.LOSSLESS
        }
    }
}
