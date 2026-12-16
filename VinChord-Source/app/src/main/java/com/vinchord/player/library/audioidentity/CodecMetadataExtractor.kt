package com.vinchord.player.library.audioidentity

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/**
 * Header-only codec & container binary inspector.
 * Identifies actual audio codecs from container headers rather than trusting file extensions:
 * - Differentiates M4A between ALAC and AAC (and FLAC/Opus-in-MP4).
 * - Verifies WAV `fmt ` format tag (PCM / IEEE float vs compressed payloads).
 * - Inspects FLAC STREAMINFO, AIFF COMM, MP3 frame + Xing/VBRI, OGG Opus/Vorbis/FLAC,
 *   APE (MAC ), WavPack (wvpk), and DSD (DSF & DFF).
 */
object CodecMetadataExtractor {

    private val wavPackSampleRates = intArrayOf(
        6000, 8000, 9600, 11025, 12000, 16000, 22050, 24000,
        32000, 44100, 48000, 64000, 88200, 96000, 192000, 0
    )

    private val mp3BitratesV1L3 = intArrayOf(0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320, 0)
    private val mp3BitratesV2L3 = intArrayOf(0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160, 0)
    private val mp3SampleRatesV1 = intArrayOf(44100, 48000, 32000, 0)
    private val mp3SampleRatesV2 = intArrayOf(22050, 24000, 16000, 0)
    private val mp3SampleRatesV25 = intArrayOf(11025, 12000, 8000, 0)

    fun extractFromHeaderBytes(
        bytes: ByteArray,
        fileSizeBytes: Long = 0L,
        hintMimeType: String = "",
        hintExtension: String = ""
    ): ExtractedCodecMetadata {
        if (bytes.size < 12) {
            return ExtractedCodecMetadata(
                verificationState = if (bytes.isEmpty()) VerificationState.UNVERIFIED else VerificationState.CORRUPTED,
                provenanceConfidence = ProvenanceConfidence.UNKNOWN_PROVENANCE
            )
        }

        return when {
            matchesAscii(bytes, 0, "fLaC") -> parseFlac(bytes, fileSizeBytes)
            matchesAscii(bytes, 0, "RIFF") && matchesAscii(bytes, 8, "WAVE") -> parseWav(bytes)
            matchesAscii(bytes, 0, "FORM") && (matchesAscii(bytes, 8, "AIFF") || matchesAscii(bytes, 8, "AIFC")) -> parseAiff(bytes)
            matchesAscii(bytes, 4, "ftyp") -> parseMp4M4a(bytes)
            matchesAscii(bytes, 0, "OggS") -> parseOgg(bytes)
            matchesAscii(bytes, 0, "MAC ") -> parseApe(bytes)
            matchesAscii(bytes, 0, "wvpk") -> parseWavPack(bytes)
            matchesAscii(bytes, 0, "DSD ") -> parseDsf(bytes)
            matchesAscii(bytes, 0, "FRM8") && bytes.size >= 16 && matchesAscii(bytes, 12, "DSD ") -> parseDff(bytes)
            matchesAscii(bytes, 0, "ID3") -> parseId3Prefixed(bytes, fileSizeBytes)
            isMp3FrameSync(bytes, 0) -> parseMp3FromOffset(bytes, 0)
            isAdtsAacSync(bytes, 0) -> parseAdtsAac(bytes, 0)
            else -> inferFallbackFromHints(hintMimeType, hintExtension)
        }
    }

    private fun parseFlac(bytes: ByteArray, fileSizeBytes: Long): ExtractedCodecMetadata {
        // STREAMINFO block must start at offset 4; header is 4 bytes, payload is 34 bytes
        if (bytes.size < 42) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.FLAC,
                codec = AudioCodecId.FLAC,
                verificationState = VerificationState.CORRUPTED,
                provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
            )
        }
        val blockType = bytes[4].toInt() and 0x7F
        val blockLen = ((bytes[5].toInt() and 0xFF) shl 16) or
            ((bytes[6].toInt() and 0xFF) shl 8) or
            (bytes[7].toInt() and 0xFF)
        if (blockType != 0 || blockLen < 34) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.FLAC,
                codec = AudioCodecId.FLAC,
                verificationState = VerificationState.CORRUPTED,
                provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
            )
        }

        // Offset 8 + 10 = 18: 20-bit sample rate, 3-bit (channels-1), 5-bit (bps-1), 36-bit total samples
        val b0 = bytes[18].toInt() and 0xFF
        val b1 = bytes[19].toInt() and 0xFF
        val b2 = bytes[20].toInt() and 0xFF
        val b3 = bytes[21].toInt() and 0xFF
        val sampleRate = (b0 shl 12) or (b1 shl 4) or (b2 ushr 4)
        val channels = ((b2 ushr 1) and 0x07) + 1
        val bitDepth = (((b2 and 0x01) shl 4) or (b3 ushr 4)) + 1
        val totalSamples = ((b3.toLong() and 0x0F) shl 32) or
            ((bytes[22].toLong() and 0xFF) shl 24) or
            ((bytes[23].toLong() and 0xFF) shl 16) or
            ((bytes[24].toLong() and 0xFF) shl 8) or
            (bytes[25].toLong() and 0xFF)

        val bitrateKbps = if (sampleRate > 0 && totalSamples > 0 && fileSizeBytes > 0) {
            val durSec = totalSamples.toDouble() / sampleRate.toDouble()
            if (durSec > 0.1) ((fileSizeBytes * 8.0) / durSec / 1000.0).toInt() else 0
        } else 0

        // Lightweight transcode awareness from Vorbis comment encoder/source hints inside header
        val asciiWindow = String(bytes, 42, (bytes.size - 42).coerceAtMost(8192), Charsets.ISO_8859_1).lowercase()
        val suspicious = asciiWindow.contains("lame3.") ||
            asciiWindow.contains("converted from mp3") ||
            asciiWindow.contains("transcoded from")

        return ExtractedCodecMetadata(
            container = AudioContainerFormat.FLAC,
            codec = AudioCodecId.FLAC,
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channelCount = channels,
            bitrateKbps = bitrateKbps,
            encodingMode = EncodingMode.LOSSLESS_PACKED,
            verificationState = if (sampleRate > 0 && bitDepth > 0) VerificationState.HEADER_VERIFIED else VerificationState.CORRUPTED,
            provenanceConfidence = if (suspicious) ProvenanceConfidence.FORMAT_INFERRED else ProvenanceConfidence.VERIFIED_SOURCE_METADATA,
            suspiciousTranscodeFlag = suspicious,
            codecSpecificNotes = if (suspicious) "Lossy encoder tag detected inside FLAC container" else ""
        )
    }

    private fun parseWav(bytes: ByteArray): ExtractedCodecMetadata {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(pos + 4).toLong() and 0xFFFFFFFFL
            val dataStart = pos + 8
            if (chunkId == "fmt " && dataStart + 16 <= bytes.size) {
                val audioFormat = bb.getShort(dataStart).toInt() and 0xFFFF
                val channels = bb.getShort(dataStart + 2).toInt() and 0xFFFF
                val sampleRate = bb.getInt(dataStart + 4)
                val byteRate = bb.getInt(dataStart + 8)
                val bitsPerSample = bb.getShort(dataStart + 14).toInt() and 0xFFFF

                val resolvedCodec = when (audioFormat) {
                    1 -> AudioCodecId.PCM
                    3 -> AudioCodecId.IEEE_FLOAT_PCM
                    0xFFFE -> {
                        // WAVE_FORMAT_EXTENSIBLE: check SubFormat first 2 bytes at dataStart + 24
                        if (dataStart + 26 <= bytes.size) {
                            val subFmt = bb.getShort(dataStart + 24).toInt() and 0xFFFF
                            when (subFmt) {
                                1 -> AudioCodecId.PCM
                                3 -> AudioCodecId.IEEE_FLOAT_PCM
                                else -> AudioCodecId.UNKNOWN
                            }
                        } else AudioCodecId.UNKNOWN
                    }
                    0x0055 -> AudioCodecId.MP3
                    else -> AudioCodecId.UNKNOWN
                }
                val bitrateKbps = if (byteRate > 0) (byteRate * 8) / 1000 else 0
                val valid = resolvedCodec != AudioCodecId.UNKNOWN && sampleRate > 0 && channels > 0
                return ExtractedCodecMetadata(
                    container = AudioContainerFormat.WAV,
                    codec = resolvedCodec,
                    sampleRateHz = sampleRate,
                    bitDepth = if (resolvedCodec.encodingClass == EncodingClass.LOSSLESS) bitsPerSample else 0,
                    channelCount = channels,
                    bitrateKbps = bitrateKbps,
                    encodingMode = if (resolvedCodec.encodingClass == EncodingClass.LOSSLESS) EncodingMode.UNCOMPRESSED_PCM else EncodingMode.UNKNOWN,
                    verificationState = if (valid) VerificationState.HEADER_VERIFIED else VerificationState.UNSUPPORTED,
                    provenanceConfidence = if (valid) ProvenanceConfidence.VERIFIED_SOURCE_METADATA else ProvenanceConfidence.CONTAINER_VERIFIED,
                    codecSpecificNotes = if (audioFormat !in setOf(1, 3, 0xFFFE)) "Non-PCM WAV format tag 0x${audioFormat.toString(16)}" else ""
                )
            }
            val step = 8L + chunkSize + (chunkSize and 1L)
            if (step <= 8L || pos + step > bytes.size) break
            pos += step.toInt()
        }
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.WAV,
            codec = AudioCodecId.UNKNOWN,
            verificationState = VerificationState.CORRUPTED,
            provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
        )
    }

    private fun parseAiff(bytes: ByteArray): ExtractedCodecMetadata {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        var pos = 12
        while (pos + 8 <= bytes.size) {
            val chunkId = String(bytes, pos, 4, Charsets.US_ASCII)
            val chunkSize = bb.getInt(pos + 4).toLong() and 0xFFFFFFFFL
            val dataStart = pos + 8
            if (chunkId == "COMM" && dataStart + 18 <= bytes.size) {
                val channels = bb.getShort(dataStart).toInt() and 0xFFFF
                val bitsPerSample = bb.getShort(dataStart + 6).toInt() and 0xFFFF
                val sampleRate = decodeIeee80Extended(bytes, dataStart + 8)
                val valid = sampleRate > 0 && channels > 0 && bitsPerSample > 0
                return ExtractedCodecMetadata(
                    container = AudioContainerFormat.AIFF,
                    codec = if (valid) AudioCodecId.PCM else AudioCodecId.UNKNOWN,
                    sampleRateHz = sampleRate,
                    bitDepth = bitsPerSample,
                    channelCount = channels,
                    bitrateKbps = if (valid) (sampleRate.toLong() * channels * bitsPerSample / 1000L).toInt() else 0,
                    encodingMode = EncodingMode.UNCOMPRESSED_PCM,
                    verificationState = if (valid) VerificationState.HEADER_VERIFIED else VerificationState.CORRUPTED,
                    provenanceConfidence = if (valid) ProvenanceConfidence.VERIFIED_SOURCE_METADATA else ProvenanceConfidence.CONTAINER_VERIFIED
                )
            }
            val step = 8L + chunkSize + (chunkSize and 1L)
            if (step <= 8L || pos + step > bytes.size) break
            pos += step.toInt()
        }
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.AIFF,
            codec = AudioCodecId.UNKNOWN,
            verificationState = VerificationState.CORRUPTED,
            provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
        )
    }

    private fun parseMp4M4a(bytes: ByteArray): ExtractedCodecMetadata {
        // Scan for sample description (`stsd`) codec entries: `alac`, `mp4a`, `fLaC`, `Opus`
        val alacIdx = indexOfAscii(bytes, "alac")
        if (alacIdx >= 4) {
            // Check for inner ALAC magic cookie (24 bytes starting at second "alac" or +28 after sample entry)
            var sampleRate = 0
            var bitDepth = 0
            var channels = 0
            var bitrateKbps = 0
            val innerAlac = indexOfAscii(bytes, "alac", alacIdx + 4)
            if (innerAlac >= 4 && innerAlac + 28 <= bytes.size) {
                val cookie = innerAlac + 8 // version/flags (4) + cookie
                if (cookie + 24 <= bytes.size) {
                    val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                    bitDepth = bytes[cookie + 5].toInt() and 0xFF
                    channels = bytes[cookie + 9].toInt() and 0xFF
                    val avgBitRate = bb.getInt(cookie + 16)
                    sampleRate = bb.getInt(cookie + 20)
                    bitrateKbps = if (avgBitRate > 0) avgBitRate / 1000 else 0
                }
            }
            // Fallback to AudioSampleEntry fields (channelCount at +16, sampleSize at +18, sampleRate16.16 at +24)
            if ((sampleRate <= 0 || bitDepth <= 0) && alacIdx + 28 <= bytes.size) {
                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                if (channels <= 0) channels = bb.getShort(alacIdx + 20).toInt() and 0xFFFF
                if (bitDepth <= 0) bitDepth = bb.getShort(alacIdx + 22).toInt() and 0xFFFF
                if (sampleRate <= 0) sampleRate = (bb.getInt(alacIdx + 28) ushr 16) and 0xFFFF
            }
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.MP4_M4A,
                codec = AudioCodecId.ALAC,
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                channelCount = channels.coerceAtLeast(0),
                bitrateKbps = bitrateKbps,
                encodingMode = EncodingMode.LOSSLESS_PACKED,
                verificationState = VerificationState.HEADER_VERIFIED,
                provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
            )
        }

        val flacIdx = indexOfAscii(bytes, "fLaC")
        if (flacIdx >= 4) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.MP4_M4A,
                codec = AudioCodecId.FLAC,
                encodingMode = EncodingMode.LOSSLESS_PACKED,
                verificationState = VerificationState.HEADER_VERIFIED,
                provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
            )
        }

        val opusIdx = indexOfAscii(bytes, "Opus")
        if (opusIdx >= 4) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.MP4_M4A,
                codec = AudioCodecId.OPUS,
                sampleRateHz = 48_000,
                encodingMode = EncodingMode.VBR,
                verificationState = VerificationState.HEADER_VERIFIED,
                provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
            )
        }

        val mp4aIdx = indexOfAscii(bytes, "mp4a")
        if (mp4aIdx >= 4) {
            var channels = 0
            var sampleRate = 0
            if (mp4aIdx + 32 <= bytes.size) {
                val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
                channels = bb.getShort(mp4aIdx + 20).toInt() and 0xFFFF
                sampleRate = (bb.getInt(mp4aIdx + 28) ushr 16) and 0xFFFF
            }
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.MP4_M4A,
                codec = AudioCodecId.AAC,
                sampleRateHz = sampleRate,
                channelCount = channels,
                encodingMode = EncodingMode.VBR,
                verificationState = VerificationState.HEADER_VERIFIED,
                provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
            )
        }

        // Valid MP4 container (`ftyp`) but `moov` box may be at EOF (un-faststarted M4A)
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.MP4_M4A,
            codec = AudioCodecId.UNKNOWN,
            verificationState = VerificationState.TRACK_METADATA_ONLY,
            provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
        )
    }

    private fun parseOgg(bytes: ByteArray): ExtractedCodecMetadata {
        val opusIdx = indexOfAscii(bytes, "OpusHead")
        if (opusIdx >= 0 && opusIdx + 16 <= bytes.size) {
            val channels = bytes[opusIdx + 9].toInt() and 0xFF
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.OGG,
                codec = AudioCodecId.OPUS,
                sampleRateHz = 48_000,
                channelCount = channels,
                encodingMode = EncodingMode.VBR,
                verificationState = VerificationState.HEADER_VERIFIED,
                provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
            )
        }

        val vorbisIdx = indexOfAscii(bytes, "vorbis")
        if (vorbisIdx >= 1 && vorbisIdx + 22 <= bytes.size) {
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val channels = bytes[vorbisIdx + 10].toInt() and 0xFF
            val sampleRate = bb.getInt(vorbisIdx + 11)
            val nominalBitrate = bb.getInt(vorbisIdx + 19)
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.OGG,
                codec = AudioCodecId.VORBIS,
                sampleRateHz = sampleRate,
                channelCount = channels,
                bitrateKbps = if (nominalBitrate > 0) nominalBitrate / 1000 else 0,
                encodingMode = EncodingMode.VBR,
                verificationState = VerificationState.HEADER_VERIFIED,
                provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
            )
        }

        val flacIdx = indexOfAscii(bytes, "FLAC")
        if (flacIdx >= 1) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.OGG,
                codec = AudioCodecId.FLAC,
                encodingMode = EncodingMode.LOSSLESS_PACKED,
                verificationState = VerificationState.HEADER_VERIFIED,
                provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
            )
        }

        return ExtractedCodecMetadata(
            container = AudioContainerFormat.OGG,
            codec = AudioCodecId.UNKNOWN,
            verificationState = VerificationState.UNSUPPORTED,
            provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
        )
    }

    private fun parseApe(bytes: ByteArray): ExtractedCodecMetadata {
        if (bytes.size < 32) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.APE,
                codec = AudioCodecId.APE,
                verificationState = VerificationState.CORRUPTED,
                provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
            )
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val version = bb.getShort(4).toInt() and 0xFFFF
        var sampleRate = 0
        var channels = 0
        var bitDepth = 0
        if (version >= 3980 && bytes.size >= 76) {
            val descLen = bb.getInt(8).coerceIn(52, bytes.size - 24)
            if (descLen + 24 <= bytes.size) {
                bitDepth = bb.getShort(descLen + 16).toInt() and 0xFFFF
                channels = bb.getShort(descLen + 18).toInt() and 0xFFFF
                sampleRate = bb.getInt(descLen + 20)
            }
        }
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.APE,
            codec = AudioCodecId.APE,
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channelCount = channels,
            encodingMode = EncodingMode.LOSSLESS_PACKED,
            verificationState = VerificationState.HEADER_VERIFIED,
            provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
        )
    }

    private fun parseWavPack(bytes: ByteArray): ExtractedCodecMetadata {
        if (bytes.size < 32) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.WAVPACK,
                codec = AudioCodecId.WAVPACK,
                verificationState = VerificationState.CORRUPTED,
                provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
            )
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val flags = bb.getInt(24)
        val bytesPerSample = (flags and 0x03) + 1
        val bitDepth = bytesPerSample * 8
        val isMono = (flags and 0x04) != 0
        val srIndex = (flags ushr 23) and 0x0F
        val sampleRate = wavPackSampleRates.getOrElse(srIndex) { 0 }
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.WAVPACK,
            codec = AudioCodecId.WAVPACK,
            sampleRateHz = sampleRate,
            bitDepth = bitDepth,
            channelCount = if (isMono) 1 else 2,
            encodingMode = EncodingMode.LOSSLESS_PACKED,
            verificationState = VerificationState.HEADER_VERIFIED,
            provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
        )
    }

    private fun parseDsf(bytes: ByteArray): ExtractedCodecMetadata {
        // DSF: DSD chunk (28 bytes) followed by `fmt ` chunk (52 bytes)
        if (bytes.size < 80 || !matchesAscii(bytes, 28, "fmt ")) {
            return ExtractedCodecMetadata(
                container = AudioContainerFormat.DSF,
                codec = AudioCodecId.DSD_OTHER,
                verificationState = VerificationState.CORRUPTED,
                provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
            )
        }
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val channels = bb.getInt(52)
        val sampleRate = bb.getInt(56)
        val bitsPerSample = bb.getInt(60)
        val codec = dsdCodecForSampleRate(sampleRate)
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.DSF,
            codec = codec,
            sampleRateHz = sampleRate,
            bitDepth = if (bitsPerSample > 0) bitsPerSample else 1,
            channelCount = channels,
            bitrateKbps = if (sampleRate > 0 && channels > 0) (sampleRate.toLong() * channels / 1000L).toInt() else 0,
            encodingMode = EncodingMode.DSD_1BIT,
            verificationState = if (sampleRate > 0) VerificationState.HEADER_VERIFIED else VerificationState.CORRUPTED,
            provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
        )
    }

    private fun parseDff(bytes: ByteArray): ExtractedCodecMetadata {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.BIG_ENDIAN)
        var sampleRate = 0
        var channels = 0
        val fsIdx = indexOfAscii(bytes, "FS  ")
        if (fsIdx >= 0 && fsIdx + 16 <= bytes.size) {
            sampleRate = bb.getInt(fsIdx + 12)
        }
        val chIdx = indexOfAscii(bytes, "CHNL")
        if (chIdx >= 0 && chIdx + 14 <= bytes.size) {
            channels = bb.getShort(chIdx + 12).toInt() and 0xFFFF
        }
        val codec = dsdCodecForSampleRate(sampleRate)
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.DFF,
            codec = codec,
            sampleRateHz = sampleRate,
            bitDepth = 1,
            channelCount = channels,
            bitrateKbps = if (sampleRate > 0 && channels > 0) (sampleRate.toLong() * channels / 1000L).toInt() else 0,
            encodingMode = EncodingMode.DSD_1BIT,
            verificationState = if (sampleRate > 0) VerificationState.HEADER_VERIFIED else VerificationState.CORRUPTED,
            provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
        )
    }

    private fun parseId3Prefixed(bytes: ByteArray, fileSizeBytes: Long): ExtractedCodecMetadata {
        if (bytes.size < 10) return ExtractedCodecMetadata(verificationState = VerificationState.CORRUPTED)
        val tagSize = ((bytes[6].toInt() and 0x7F) shl 21) or
            ((bytes[7].toInt() and 0x7F) shl 14) or
            ((bytes[8].toInt() and 0x7F) shl 7) or
            (bytes[9].toInt() and 0x7F)
        val payloadOffset = 10 + tagSize
        if (payloadOffset + 4 <= bytes.size) {
            if (matchesAscii(bytes, payloadOffset, "fLaC")) {
                return parseFlac(bytes.copyOfRange(payloadOffset, bytes.size), fileSizeBytes)
            }
            for (scan in payloadOffset until (payloadOffset + 512).coerceAtMost(bytes.size - 4)) {
                if (isMp3FrameSync(bytes, scan)) {
                    return parseMp3FromOffset(bytes, scan)
                }
                if (isAdtsAacSync(bytes, scan)) {
                    return parseAdtsAac(bytes, scan)
                }
            }
        }
        // ID3 tag larger than header buffer — mark as MP3 container inferred
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.MP3,
            codec = AudioCodecId.MP3,
            verificationState = VerificationState.TRACK_METADATA_ONLY,
            provenanceConfidence = ProvenanceConfidence.CONTAINER_VERIFIED
        )
    }

    private fun parseMp3FromOffset(bytes: ByteArray, offset: Int): ExtractedCodecMetadata {
        if (offset + 4 > bytes.size) return ExtractedCodecMetadata(verificationState = VerificationState.CORRUPTED)
        val b1 = bytes[offset + 1].toInt() and 0xFF
        val b2 = bytes[offset + 2].toInt() and 0xFF
        val b3 = bytes[offset + 3].toInt() and 0xFF

        val versionBits = (b1 ushr 3) and 0x03
        val bitrateIdx = (b2 ushr 4) and 0x0F
        val srIdx = (b2 ushr 2) and 0x03
        val channelMode = (b3 ushr 6) and 0x03

        val bitrate = if (versionBits == 3) {
            mp3BitratesV1L3.getOrElse(bitrateIdx) { 0 }
        } else {
            mp3BitratesV2L3.getOrElse(bitrateIdx) { 0 }
        }
        val sampleRate = when (versionBits) {
            3 -> mp3SampleRatesV1.getOrElse(srIdx) { 0 }
            2 -> mp3SampleRatesV2.getOrElse(srIdx) { 0 }
            0 -> mp3SampleRatesV25.getOrElse(srIdx) { 0 }
            else -> 0
        }
        val channels = if (channelMode == 3) 1 else 2

        val windowEnd = (offset + 256).coerceAtMost(bytes.size)
        val frameSlice = String(bytes, offset, windowEnd - offset, Charsets.ISO_8859_1)
        val mode = when {
            frameSlice.contains("Xing") || frameSlice.contains("VBRI") -> EncodingMode.VBR
            frameSlice.contains("Info") -> EncodingMode.CBR
            else -> EncodingMode.CBR
        }

        return ExtractedCodecMetadata(
            container = AudioContainerFormat.MP3,
            codec = AudioCodecId.MP3,
            sampleRateHz = sampleRate,
            bitDepth = 0,
            channelCount = channels,
            bitrateKbps = bitrate,
            encodingMode = mode,
            verificationState = if (sampleRate > 0) VerificationState.HEADER_VERIFIED else VerificationState.CORRUPTED,
            provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
        )
    }

    private fun parseAdtsAac(bytes: ByteArray, offset: Int): ExtractedCodecMetadata {
        if (offset + 7 > bytes.size) return ExtractedCodecMetadata(verificationState = VerificationState.CORRUPTED)
        val srTable = intArrayOf(96000, 88200, 64000, 48000, 44100, 32000, 24000, 22050, 16000, 12000, 11025, 8000, 7350)
        val b2 = bytes[offset + 2].toInt() and 0xFF
        val b3 = bytes[offset + 3].toInt() and 0xFF
        val srIdx = (b2 ushr 2) and 0x0F
        val channels = ((b2 and 0x01) shl 2) or ((b3 ushr 6) and 0x03)
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.MP4_M4A,
            codec = AudioCodecId.AAC,
            sampleRateHz = srTable.getOrElse(srIdx) { 0 },
            channelCount = channels,
            encodingMode = EncodingMode.VBR,
            verificationState = VerificationState.HEADER_VERIFIED,
            provenanceConfidence = ProvenanceConfidence.VERIFIED_SOURCE_METADATA
        )
    }

    private fun inferFallbackFromHints(mime: String, ext: String): ExtractedCodecMetadata {
        val m = mime.lowercase()
        val e = ext.lowercase()
        val codec = when {
            "flac" in m || e == "flac" -> AudioCodecId.FLAC
            "alac" in m || e == "alac" -> AudioCodecId.ALAC
            "dsd" in m || "dsf" in m || e == "dsf" || e == "dff" -> AudioCodecId.DSD_OTHER
            "opus" in m || e == "opus" -> AudioCodecId.OPUS
            "vorbis" in m || e == "ogg" -> AudioCodecId.VORBIS
            "mpeg" in m || "mp3" in m || e == "mp3" -> AudioCodecId.MP3
            "aac" in m || "mp4a" in m || e == "aac" -> AudioCodecId.AAC
            else -> AudioCodecId.UNKNOWN
        }
        return ExtractedCodecMetadata(
            container = AudioContainerFormat.UNKNOWN,
            codec = codec,
            verificationState = if (codec == AudioCodecId.UNKNOWN) VerificationState.UNSUPPORTED else VerificationState.TRACK_METADATA_ONLY,
            provenanceConfidence = if (codec == AudioCodecId.UNKNOWN) ProvenanceConfidence.UNKNOWN_PROVENANCE else ProvenanceConfidence.FORMAT_INFERRED
        )
    }

    fun dsdCodecForSampleRate(sampleRateHz: Int): AudioCodecId = when {
        sampleRateHz in 2_600_000..3_200_000 -> AudioCodecId.DSD64
        sampleRateHz in 5_200_000..6_400_000 -> AudioCodecId.DSD128
        sampleRateHz in 10_400_000..12_800_000 -> AudioCodecId.DSD256
        sampleRateHz in 20_800_000..25_600_000 -> AudioCodecId.DSD512
        sampleRateHz > 2_000_000 -> AudioCodecId.DSD_OTHER
        else -> AudioCodecId.DSD_OTHER
    }

    private fun isMp3FrameSync(b: ByteArray, o: Int): Boolean {
        if (o + 3 >= b.size) return false
        val b0 = b[o].toInt() and 0xFF
        val b1 = b[o + 1].toInt() and 0xFF
        val layer = (b1 ushr 1) and 0x03
        val version = (b1 ushr 3) and 0x03
        return b0 == 0xFF && (b1 and 0xE0) == 0xE0 && version != 1 && layer == 1
    }

    private fun isAdtsAacSync(b: ByteArray, o: Int): Boolean {
        if (o + 3 >= b.size) return false
        val b0 = b[o].toInt() and 0xFF
        val b1 = b[o + 1].toInt() and 0xFF
        return b0 == 0xFF && (b1 and 0xF6) == 0xF0
    }

    private fun matchesAscii(bytes: ByteArray, offset: Int, target: String): Boolean {
        if (offset < 0 || offset + target.length > bytes.size) return false
        for (i in target.indices) {
            if (bytes[offset + i].toInt().toChar() != target[i]) return false
        }
        return true
    }

    private fun indexOfAscii(bytes: ByteArray, needle: String, startIndex: Int = 0): Int {
        val n = needle.length
        if (n == 0 || bytes.size < n) return -1
        val limit = bytes.size - n
        var i = startIndex.coerceAtLeast(0)
        while (i <= limit) {
            var matched = true
            for (j in 0 until n) {
                if (bytes[i + j].toInt().toChar() != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return i
            i++
        }
        return -1
    }

    private fun decodeIeee80Extended(bytes: ByteArray, offset: Int): Int {
        if (offset + 10 > bytes.size) return 0
        val exponent = ((bytes[offset].toInt() and 0x7F) shl 8) or (bytes[offset + 1].toInt() and 0xFF)
        var hiMantissa = 0L
        for (i in 2..5) {
            hiMantissa = (hiMantissa shl 8) or (bytes[offset + i].toLong() and 0xFF)
        }
        if (exponent == 0 && hiMantissa == 0L) return 0
        val value = hiMantissa.toDouble() * 2.0.pow((exponent - 16383 - 31).toDouble())
        return value.toInt().coerceIn(0, 10_000_000)
    }
}
