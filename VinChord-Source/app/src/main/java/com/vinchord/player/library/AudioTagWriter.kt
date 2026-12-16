package com.vinchord.player.library

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

data class AudioTagPayload(
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val genre: String = "",
    val composer: String = "",
    val lyricist: String = "",
    val lyrics: String = "",
    val artworkJpegBytes: ByteArray? = null
)

data class TagWriteResult(
    val success: Boolean,
    val message: String,
    val format: String = ""
)

object AudioTagWriter {

    enum class SupportedFormat { FLAC, MP3, MP4, UNSUPPORTED }

    fun detectFormat(filePath: String, header: ByteArray): SupportedFormat {
        if (header.size >= 4) {
            if (header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte()
            ) {
                return SupportedFormat.FLAC
            }
            if (header.size >= 8 &&
                header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte()
            ) {
                return SupportedFormat.MP4
            }
            if ((header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() && header[2] == '3'.code.toByte()) ||
                ((header[0].toInt() and 0xFF) == 0xFF && (header[1].toInt() and 0xE0) == 0xE0)
            ) {
                return SupportedFormat.MP3
            }
        }
        return when (filePath.substringAfterLast('.', "").lowercase()) {
            "flac" -> SupportedFormat.FLAC
            "mp3" -> SupportedFormat.MP3
            "m4a", "mp4", "aac", "alac" -> SupportedFormat.MP4
            else -> SupportedFormat.UNSUPPORTED
        }
    }

    suspend fun writeTags(
        context: Context,
        contentUri: Uri,
        filePath: String,
        payload: AudioTagPayload
    ): TagWriteResult = withContext(Dispatchers.IO) {
        val original = try {
            context.contentResolver.openInputStream(contentUri)?.use { it.readBytes() }
        } catch (_: Throwable) {
            null
        } ?: return@withContext TagWriteResult(
            success = false,
            message = "Could not read audio file."
        )

        if (original.size < 16) {
            return@withContext TagWriteResult(false, "Audio file is too small or empty.")
        }

        val format = detectFormat(filePath, original)
        val updated = when (format) {
            SupportedFormat.FLAC -> runCatching { writeFlac(original, payload) }.getOrNull()
            SupportedFormat.MP3 -> runCatching { writeMp3(original, payload) }.getOrNull()
            SupportedFormat.MP4 -> runCatching { writeMp4(original, payload) }.getOrNull()
            SupportedFormat.UNSUPPORTED -> return@withContext TagWriteResult(
                success = false,
                message = "Direct embedding supports FLAC, MP3, and M4A. Saved in VinChord only."
            )
        } ?: return@withContext TagWriteResult(
            success = false,
            message = "Failed to encode ${format.name} tags safely.",
            format = format.name
        )

        if (!verifyContainer(format, updated)) {
            return@withContext TagWriteResult(
                success = false,
                message = "Verification failed; original file untouched.",
                format = format.name
            )
        }

        val tempFile = File(context.cacheDir, "tag_write_${System.currentTimeMillis()}.tmp")
        return@withContext try {
            tempFile.writeBytes(updated)
            val stream = runCatching {
                context.contentResolver.openOutputStream(contentUri, "wt")
            }.getOrNull() ?: runCatching {
                context.contentResolver.openOutputStream(contentUri, "rwt")
            }.getOrNull()

            if (stream == null) {
                TagWriteResult(
                    success = false,
                    message = "Write permission denied by Android. Saved in VinChord only.",
                    format = format.name
                )
            } else {
                stream.use { out ->
                    tempFile.inputStream().use { inp -> inp.copyTo(out) }
                    out.flush()
                }
                TagWriteResult(
                    success = true,
                    message = "Embedded into ${format.name} file.",
                    format = format.name
                )
            }
        } catch (e: Exception) {
            TagWriteResult(
                success = false,
                message = "Could not write file: ${e.message ?: "permission required"}",
                format = format.name
            )
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    private fun verifyContainer(format: SupportedFormat, data: ByteArray): Boolean {
        if (data.size < 32) return false
        return when (format) {
            SupportedFormat.FLAC ->
                data[0] == 'f'.code.toByte() && data[1] == 'L'.code.toByte() &&
                    data[2] == 'a'.code.toByte() && data[3] == 'C'.code.toByte()
            SupportedFormat.MP3 ->
                data[0] == 'I'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == '3'.code.toByte()
            SupportedFormat.MP4 ->
                data[4] == 'f'.code.toByte() && data[5] == 't'.code.toByte() &&
                    data[6] == 'y'.code.toByte() && data[7] == 'p'.code.toByte()
            SupportedFormat.UNSUPPORTED -> false
        }
    }

    // -------------------------------------------------------------------------
    // FLAC: Vorbis Comment (type 4) + METADATA_BLOCK_PICTURE (type 6)
    // -------------------------------------------------------------------------
    private fun writeFlac(original: ByteArray, payload: AudioTagPayload): ByteArray? {
        if (original.size < 8) return null
        val blocks = mutableListOf<Pair<Int, ByteArray>>()
        var pos = 4
        var audioStart = -1
        var existingVorbis: ByteArray? = null

        while (pos + 4 <= original.size) {
            val headerByte = original[pos].toInt() and 0xFF
            val isLast = (headerByte and 0x80) != 0
            val blockType = headerByte and 0x7F
            val len = ((original[pos + 1].toInt() and 0xFF) shl 16) or
                ((original[pos + 2].toInt() and 0xFF) shl 8) or
                (original[pos + 3].toInt() and 0xFF)
            pos += 4
            if (pos + len > original.size) return null
            val body = original.copyOfRange(pos, pos + len)
            pos += len

            when (blockType) {
                4 -> existingVorbis = body
                6 -> if (payload.artworkJpegBytes == null) blocks.add(blockType to body)
                1 -> Unit // skip old padding; we add fresh small padding
                else -> blocks.add(blockType to body)
            }

            if (isLast) {
                audioStart = pos
                break
            }
        }
        if (audioStart < 0 || audioStart >= original.size) return null

        val newVorbis = buildVorbisCommentBlock(existingVorbis, payload)
        blocks.add(4 to newVorbis)
        payload.artworkJpegBytes?.let { art ->
            blocks.add(6 to buildFlacPictureBlock(art))
        }
        blocks.add(1 to ByteArray(512))

        val out = ByteArrayOutputStream(original.size + 4096)
        out.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
        blocks.forEachIndexed { idx, (type, body) ->
            val isLast = idx == blocks.lastIndex
            val firstByte = (type and 0x7F) or (if (isLast) 0x80 else 0)
            out.write(firstByte)
            out.write((body.size ushr 16) and 0xFF)
            out.write((body.size ushr 8) and 0xFF)
            out.write(body.size and 0xFF)
            out.write(body)
        }
        out.write(original, audioStart, original.size - audioStart)
        return out.toByteArray()
    }

    private fun buildVorbisCommentBlock(existing: ByteArray?, payload: AudioTagPayload): ByteArray {
        var vendor = "VinChord"
        val preserved = mutableListOf<String>()
        val managedKeys = setOf(
            "TITLE", "ARTIST", "ALBUM", "ALBUMARTIST", "DATE", "YEAR",
            "TRACKNUMBER", "GENRE", "COMPOSER", "LYRICIST", "LYRICS", "UNSYNCEDLYRICS"
        )

        if (existing != null && existing.size >= 8) {
            runCatching {
                val buf = ByteBuffer.wrap(existing).order(ByteOrder.LITTLE_ENDIAN)
                val vLen = buf.int
                if (vLen in 0..4096 && buf.remaining() >= vLen + 4) {
                    val vBytes = ByteArray(vLen)
                    buf.get(vBytes)
                    vendor = String(vBytes, StandardCharsets.UTF_8)
                    val count = buf.int
                    for (i in 0 until count.coerceIn(0, 500)) {
                        if (buf.remaining() < 4) break
                        val cLen = buf.int
                        if (cLen < 0 || cLen > buf.remaining()) break
                        val cBytes = ByteArray(cLen)
                        buf.get(cBytes)
                        val entry = String(cBytes, StandardCharsets.UTF_8)
                        val eq = entry.indexOf('=')
                        val key = if (eq > 0) entry.substring(0, eq).uppercase() else ""
                        if (key !in managedKeys) {
                            preserved.add(entry)
                        }
                    }
                }
            }
        }

        val comments = mutableListOf<String>()
        comments.addAll(preserved)
        if (payload.title.isNotBlank()) comments.add("TITLE=${payload.title}")
        if (payload.artist.isNotBlank()) comments.add("ARTIST=${payload.artist}")
        if (payload.album.isNotBlank()) comments.add("ALBUM=${payload.album}")
        if (payload.albumArtist.isNotBlank()) comments.add("ALBUMARTIST=${payload.albumArtist}")
        if (payload.year > 0) comments.add("DATE=${payload.year}")
        if (payload.trackNumber > 0) comments.add("TRACKNUMBER=${payload.trackNumber}")
        if (payload.genre.isNotBlank()) comments.add("GENRE=${payload.genre}")
        if (payload.composer.isNotBlank()) comments.add("COMPOSER=${payload.composer}")
        if (payload.lyricist.isNotBlank()) comments.add("LYRICIST=${payload.lyricist}")
        if (payload.lyrics.isNotBlank()) comments.add("LYRICS=${payload.lyrics}")

        val out = ByteArrayOutputStream()
        fun writeLeInt(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }
        val vendorBytes = vendor.toByteArray(StandardCharsets.UTF_8)
        writeLeInt(vendorBytes.size)
        out.write(vendorBytes)
        writeLeInt(comments.size)
        comments.forEach { entry ->
            val b = entry.toByteArray(StandardCharsets.UTF_8)
            writeLeInt(b.size)
            out.write(b)
        }
        return out.toByteArray()
    }

    private fun buildFlacPictureBlock(jpegBytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(jpegBytes.size + 64)
        fun writeBeInt(v: Int) {
            out.write((v ushr 24) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write(v and 0xFF)
        }
        val mime = "image/jpeg".toByteArray(StandardCharsets.US_ASCII)
        writeBeInt(3) // Front Cover
        writeBeInt(mime.size)
        out.write(mime)
        writeBeInt(0) // description length
        writeBeInt(0) // width (0 = decoder reads from JPEG)
        writeBeInt(0) // height
        writeBeInt(24) // color depth
        writeBeInt(0) // indexed colors
        writeBeInt(jpegBytes.size)
        out.write(jpegBytes)
        return out.toByteArray()
    }

    // -------------------------------------------------------------------------
    // MP3: ID3v2.3 (UTF-16LE with BOM for text/USLT + APIC for cover art)
    // -------------------------------------------------------------------------
    private fun writeMp3(original: ByteArray, payload: AudioTagPayload): ByteArray? {
        var audioStart = 0
        var existingApicFrame: ByteArray? = null

        if (original.size >= 10 &&
            original[0] == 'I'.code.toByte() &&
            original[1] == 'D'.code.toByte() &&
            original[2] == '3'.code.toByte()
        ) {
            val majorVer = original[3].toInt() and 0xFF
            val tagSize = ((original[6].toInt() and 0x7F) shl 21) or
                ((original[7].toInt() and 0x7F) shl 14) or
                ((original[8].toInt() and 0x7F) shl 7) or
                (original[9].toInt() and 0x7F)
            val end = (10 + tagSize).coerceAtMost(original.size)
            audioStart = end
            if (payload.artworkJpegBytes == null && (majorVer == 3 || majorVer == 4)) {
                existingApicFrame = extractExistingId3Apic(original, majorVer, end)
            }
        }

        if (audioStart >= original.size) return null

        val frames = ByteArrayOutputStream()
        fun addTextFrame(id: String, value: String) {
            if (value.isBlank()) return
            val utf16 = value.toByteArray(StandardCharsets.UTF_16LE)
            val body = ByteArray(3 + utf16.size)
            body[0] = 0x01 // UTF-16 with BOM
            body[1] = 0xFF.toByte()
            body[2] = 0xFE.toByte()
            System.arraycopy(utf16, 0, body, 3, utf16.size)
            writeId3v23Frame(frames, id, body)
        }

        addTextFrame("TIT2", payload.title)
        addTextFrame("TPE1", payload.artist)
        addTextFrame("TALB", payload.album)
        addTextFrame("TPE2", payload.albumArtist)
        if (payload.year > 0) addTextFrame("TYER", payload.year.toString())
        if (payload.trackNumber > 0) addTextFrame("TRCK", payload.trackNumber.toString())
        addTextFrame("TCON", payload.genre)
        addTextFrame("TCOM", payload.composer)
        addTextFrame("TEXT", payload.lyricist)

        if (payload.lyrics.isNotBlank()) {
            val utf16 = payload.lyrics.toByteArray(StandardCharsets.UTF_16LE)
            val body = ByteArrayOutputStream(10 + utf16.size)
            body.write(0x01) // UTF-16 with BOM
            body.write(byteArrayOf('e'.code.toByte(), 'n'.code.toByte(), 'g'.code.toByte()))
            body.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0x00, 0x00)) // empty descriptor
            body.write(byteArrayOf(0xFF.toByte(), 0xFE.toByte()))
            body.write(utf16)
            writeId3v23Frame(frames, "USLT", body.toByteArray())
        }

        if (payload.artworkJpegBytes != null) {
            val mime = "image/jpeg".toByteArray(StandardCharsets.ISO_8859_1)
            val body = ByteArrayOutputStream(mime.size + 4 + payload.artworkJpegBytes.size)
            body.write(0x00) // ISO-8859-1
            body.write(mime)
            body.write(0x00) // null-terminated mime
            body.write(0x03) // Front Cover
            body.write(0x00) // empty description
            body.write(payload.artworkJpegBytes)
            writeId3v23Frame(frames, "APIC", body.toByteArray())
        } else if (existingApicFrame != null) {
            writeId3v23Frame(frames, "APIC", existingApicFrame)
        }

        val frameBytes = frames.toByteArray()
        val padding = 256
        val totalTagBody = frameBytes.size + padding

        val out = ByteArrayOutputStream(10 + totalTagBody + (original.size - audioStart))
        out.write(byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0))
        out.write((totalTagBody ushr 21) and 0x7F)
        out.write((totalTagBody ushr 14) and 0x7F)
        out.write((totalTagBody ushr 7) and 0x7F)
        out.write(totalTagBody and 0x7F)
        out.write(frameBytes)
        out.write(ByteArray(padding))
        out.write(original, audioStart, original.size - audioStart)
        return out.toByteArray()
    }

    private fun writeId3v23Frame(out: ByteArrayOutputStream, id: String, body: ByteArray) {
        out.write(id.toByteArray(StandardCharsets.US_ASCII), 0, 4)
        out.write((body.size ushr 24) and 0xFF)
        out.write((body.size ushr 16) and 0xFF)
        out.write((body.size ushr 8) and 0xFF)
        out.write(body.size and 0xFF)
        out.write(0)
        out.write(0)
        out.write(body)
    }

    private fun extractExistingId3Apic(data: ByteArray, majorVer: Int, end: Int): ByteArray? {
        var pos = 10
        while (pos + 10 <= end) {
            if (data[pos] == 0.toByte()) break
            val id = String(data, pos, 4, StandardCharsets.US_ASCII)
            val size = if (majorVer == 4) {
                ((data[pos + 4].toInt() and 0x7F) shl 21) or
                    ((data[pos + 5].toInt() and 0x7F) shl 14) or
                    ((data[pos + 6].toInt() and 0x7F) shl 7) or
                    (data[pos + 7].toInt() and 0x7F)
            } else {
                ((data[pos + 4].toInt() and 0xFF) shl 24) or
                    ((data[pos + 5].toInt() and 0xFF) shl 16) or
                    ((data[pos + 6].toInt() and 0xFF) shl 8) or
                    (data[pos + 7].toInt() and 0xFF)
            }
            pos += 10
            if (size <= 0 || pos + size > end) break
            if (id == "APIC") {
                return data.copyOfRange(pos, pos + size)
            }
            pos += size
        }
        return null
    }

    // -------------------------------------------------------------------------
    // M4A / MP4: moov -> udta -> meta -> ilst + stco/co64 chunk offset patching
    // -------------------------------------------------------------------------
    private data class Mp4Box(val type: String, val start: Int, val size: Int, val headerSize: Int)

    private fun parseBoxes(data: ByteArray, start: Int, end: Int): List<Mp4Box> {
        val list = mutableListOf<Mp4Box>()
        var pos = start
        while (pos + 8 <= end) {
            val rawSize = readBeInt(data, pos)
            val type = String(data, pos + 4, 4, StandardCharsets.ISO_8859_1)
            val headerSize: Int
            val boxSize: Int
            when {
                rawSize == 0 -> {
                    headerSize = 8
                    boxSize = end - pos
                }
                rawSize == 1 -> {
                    if (pos + 16 > end) break
                    val ext = readBeLong(data, pos + 8)
                    if (ext > Int.MAX_VALUE || ext < 16) break
                    headerSize = 16
                    boxSize = ext.toInt()
                }
                rawSize >= 8 -> {
                    headerSize = 8
                    boxSize = rawSize
                }
                else -> break
            }
            if (pos + boxSize > end) break
            list.add(Mp4Box(type, pos, boxSize, headerSize))
            pos += boxSize
        }
        return list
    }

    private fun writeMp4(original: ByteArray, payload: AudioTagPayload): ByteArray? {
        val topBoxes = parseBoxes(original, 0, original.size)
        val moov = topBoxes.firstOrNull { it.type == "moov" } ?: return null
        val mdat = topBoxes.firstOrNull { it.type == "mdat" }

        val existingCovr = if (payload.artworkJpegBytes == null) {
            extractExistingMp4Covr(original, moov)
        } else null

        val moovChildren = parseBoxes(original, moov.start + moov.headerSize, moov.start + moov.size)
        val newUdta = buildMp4Udta(payload, existingCovr)

        val newMoovBody = ByteArrayOutputStream()
        moovChildren.forEach { child ->
            if (child.type != "udta") {
                newMoovBody.write(original, child.start, child.size)
            }
        }
        newMoovBody.write(newUdta)
        val rawNewMoov = wrapBox("moov", newMoovBody.toByteArray())

        val delta = rawNewMoov.size - moov.size
        val patchedMoov = if (mdat != null && moov.start < mdat.start && delta != 0) {
            patchChunkOffsetsInMoov(rawNewMoov, delta)
        } else {
            rawNewMoov
        }

        val out = ByteArrayOutputStream(original.size + delta.coerceAtLeast(0) + 64)
        topBoxes.forEach { box ->
            if (box.type == "moov") {
                out.write(patchedMoov)
            } else {
                out.write(original, box.start, box.size)
            }
        }
        return out.toByteArray()
    }

    private fun extractExistingMp4Covr(data: ByteArray, moov: Mp4Box): ByteArray? {
        val udta = parseBoxes(data, moov.start + moov.headerSize, moov.start + moov.size)
            .firstOrNull { it.type == "udta" } ?: return null
        val meta = parseBoxes(data, udta.start + udta.headerSize, udta.start + udta.size)
            .firstOrNull { it.type == "meta" } ?: return null
        val ilstStart = meta.start + meta.headerSize + 4 // skip version+flags
        if (ilstStart >= meta.start + meta.size) return null
        val ilst = parseBoxes(data, ilstStart, meta.start + meta.size)
            .firstOrNull { it.type == "ilst" } ?: return null
        val covr = parseBoxes(data, ilst.start + ilst.headerSize, ilst.start + ilst.size)
            .firstOrNull { it.type == "covr" } ?: return null
        return data.copyOfRange(covr.start, covr.start + covr.size)
    }

    private fun buildMp4Udta(payload: AudioTagPayload, existingCovrBox: ByteArray?): ByteArray {
        val ilstBody = ByteArrayOutputStream()
        fun addTextAtom(code: String, text: String) {
            if (text.isBlank()) return
            val utf8 = text.toByteArray(StandardCharsets.UTF_8)
            val dataBody = ByteArrayOutputStream(8 + utf8.size)
            writeBeInt(dataBody, 1) // UTF-8
            writeBeInt(dataBody, 0)
            dataBody.write(utf8)
            ilstBody.write(wrapBox(code, wrapBox("data", dataBody.toByteArray())))
        }

        addTextAtom("\u00A9nam", payload.title)
        addTextAtom("\u00A9ART", payload.artist)
        addTextAtom("\u00A9alb", payload.album)
        addTextAtom("aART", payload.albumArtist)
        if (payload.year > 0) addTextAtom("\u00A9day", payload.year.toString())
        addTextAtom("\u00A9gen", payload.genre)
        addTextAtom("\u00A9wrt", payload.composer)
        addTextAtom("\u00A9lyr", payload.lyrics)

        if (payload.trackNumber > 0) {
            val trknData = ByteArrayOutputStream(16)
            writeBeInt(trknData, 0) // implicit binary
            writeBeInt(trknData, 0)
            trknData.write(0); trknData.write(0)
            trknData.write((payload.trackNumber ushr 8) and 0xFF)
            trknData.write(payload.trackNumber and 0xFF)
            trknData.write(0); trknData.write(0)
            trknData.write(0); trknData.write(0)
            ilstBody.write(wrapBox("trkn", wrapBox("data", trknData.toByteArray())))
        }

        if (payload.artworkJpegBytes != null) {
            val artData = ByteArrayOutputStream(8 + payload.artworkJpegBytes.size)
            writeBeInt(artData, 13) // JPEG
            writeBeInt(artData, 0)
            artData.write(payload.artworkJpegBytes)
            ilstBody.write(wrapBox("covr", wrapBox("data", artData.toByteArray())))
        } else if (existingCovrBox != null) {
            ilstBody.write(existingCovrBox)
        }

        // Standard Apple iTunes metadata hdlr atom
        val hdlrBody = ByteArrayOutputStream(26)
        writeBeInt(hdlrBody, 0) // version + flags
        writeBeInt(hdlrBody, 0) // pre_defined
        hdlrBody.write("mdir".toByteArray(StandardCharsets.ISO_8859_1))
        hdlrBody.write("appl".toByteArray(StandardCharsets.ISO_8859_1))
        writeBeInt(hdlrBody, 0)
        writeBeInt(hdlrBody, 0)
        hdlrBody.write(0)
        val hdlrBox = wrapBox("hdlr", hdlrBody.toByteArray())
        val ilstBox = wrapBox("ilst", ilstBody.toByteArray())

        val metaBody = ByteArrayOutputStream(4 + hdlrBox.size + ilstBox.size)
        writeBeInt(metaBody, 0) // FullBox version + flags
        metaBody.write(hdlrBox)
        metaBody.write(ilstBox)
        return wrapBox("udta", wrapBox("meta", metaBody.toByteArray()))
    }

    private fun patchChunkOffsetsInMoov(moov: ByteArray, delta: Int): ByteArray {
        val copy = moov.copyOf()
        val containerTypes = setOf("moov", "trak", "mdia", "minf", "stbl")
        fun walk(start: Int, end: Int) {
            val boxes = parseBoxes(copy, start, end)
            for (box in boxes) {
                when (box.type) {
                    in containerTypes -> walk(box.start + box.headerSize, box.start + box.size)
                    "stco" -> {
                        val entryCountOffset = box.start + box.headerSize + 4
                        if (entryCountOffset + 4 <= box.start + box.size) {
                            val count = readBeInt(copy, entryCountOffset)
                            var p = entryCountOffset + 4
                            for (i in 0 until count.coerceIn(0, 5_000_000)) {
                                if (p + 4 > box.start + box.size) break
                                val oldOff = readBeInt(copy, p)
                                writeBeIntAt(copy, p, oldOff + delta)
                                p += 4
                            }
                        }
                    }
                    "co64" -> {
                        val entryCountOffset = box.start + box.headerSize + 4
                        if (entryCountOffset + 4 <= box.start + box.size) {
                            val count = readBeInt(copy, entryCountOffset)
                            var p = entryCountOffset + 4
                            for (i in 0 until count.coerceIn(0, 5_000_000)) {
                                if (p + 8 > box.start + box.size) break
                                val oldOff = readBeLong(copy, p)
                                writeBeLongAt(copy, p, oldOff + delta.toLong())
                                p += 8
                            }
                        }
                    }
                }
            }
        }
        walk(8, copy.size)
        return copy
    }

    private fun wrapBox(type: String, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(8 + body.size)
        writeBeInt(out, 8 + body.size)
        out.write(type.toByteArray(StandardCharsets.ISO_8859_1), 0, 4)
        out.write(body)
        return out.toByteArray()
    }

    private fun readBeInt(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    private fun readBeLong(b: ByteArray, o: Int): Long =
        ((readBeInt(b, o).toLong() and 0xFFFFFFFFL) shl 32) or
            (readBeInt(b, o + 4).toLong() and 0xFFFFFFFFL)

    private fun writeBeInt(out: ByteArrayOutputStream, v: Int) {
        out.write((v ushr 24) and 0xFF)
        out.write((v ushr 16) and 0xFF)
        out.write((v ushr 8) and 0xFF)
        out.write(v and 0xFF)
    }

    private fun writeBeIntAt(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v ushr 24) and 0xFF).toByte()
        b[o + 1] = ((v ushr 16) and 0xFF).toByte()
        b[o + 2] = ((v ushr 8) and 0xFF).toByte()
        b[o + 3] = (v and 0xFF).toByte()
    }

    private fun writeBeLongAt(b: ByteArray, o: Int, v: Long) {
        writeBeIntAt(b, o, (v ushr 32).toInt())
        writeBeIntAt(b, o + 4, v.toInt())
    }
}
