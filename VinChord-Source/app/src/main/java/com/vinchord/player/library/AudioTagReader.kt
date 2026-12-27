package com.vinchord.player.library

import android.content.Context
import android.net.Uri
import android.util.Base64
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.security.MessageDigest

data class ParsedAudioTags(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val year: Int = 0,
    val trackNumber: Int = 0,
    val composer: String = "",
    val lyricist: String = "",
    val isrc: String = "",
    val embeddedLyrics: String = "",
    val durationMs: Long = 0L,
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val artworkBytes: ByteArray? = null
)

/**
 * Pure-Kotlin universal audio tag, embedded artwork, and embedded lyrics reader
 * for FLAC (Vorbis Comments + PICTURE), MP3/AIFF/WAV (ID3v2.2/2.3/2.4 USLT/SYLT/APIC),
 * MP4/M4A/ALAC (moov/udta/meta/ilst ©lyr/covr), and OGG/Opus.
 * Works seamlessly over Android SAF content:// URIs with zero external dependencies.
 */
object AudioTagReader {

    private const val MAX_ART_BYTES = 8 * 1024 * 1024

    private val lrcLinePattern = Regex("""\[\d{1,3}:\d{2}(?:[.:]\d{1,3})?]""")
    private val enhancedWordPattern = Regex("""<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")

    fun read(context: Context, uri: Uri, includeArtwork: Boolean = true): ParsedAudioTags {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { raw ->
                readStream(raw, includeArtwork)
            } ?: ParsedAudioTags()
        }.getOrDefault(ParsedAudioTags())
    }

    /**
     * Parses audio tags directly from an InputStream without mutating the source file.
     * Exposed for deterministic unit testing and non-Context callers.
     */
    fun readStream(raw: InputStream, includeArtwork: Boolean = false): ParsedAudioTags {
        return runCatching {
            val bis = if (raw is BufferedInputStream) raw else BufferedInputStream(raw, 64 * 1024)
            bis.mark(16)
            val header = ByteArray(12)
            val n = readFully(bis, header, 0, 12)
            bis.reset()
            if (n < 4) return@runCatching ParsedAudioTags()

            when {
                header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                    header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte() ->
                    parseFlac(bis, includeArtwork)

                header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() &&
                    header[2] == '3'.code.toByte() ->
                    parseId3v2(bis, includeArtwork)

                n >= 8 && header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
                    header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte() ->
                    parseMp4(bis, includeArtwork)

                header[0] == 'O'.code.toByte() && header[1] == 'g'.code.toByte() &&
                    header[2] == 'g'.code.toByte() && header[3] == 'S'.code.toByte() ->
                    parseOgg(bis, includeArtwork)

                else -> ParsedAudioTags()
            }
        }.getOrDefault(ParsedAudioTags())
    }

    private fun lyricsSyncRank(text: String?): Int {
        val raw = text.orEmpty().trim()
        if (raw.isBlank()) return 0
        if ((raw.contains("<tt", ignoreCase = true) || raw.contains("<p ", ignoreCase = true)) &&
            raw.contains("begin=", ignoreCase = true)
        ) return 4
        if (lrcLinePattern.containsMatchIn(raw) && enhancedWordPattern.containsMatchIn(raw)) return 3
        if (lrcLinePattern.containsMatchIn(raw)) return 2
        return 1
    }

    private fun selectBestEmbeddedLyrics(existing: String, candidates: List<String?>): String {
        var best = existing.trim()
        var bestRank = lyricsSyncRank(best)
        for (cand in candidates) {
            val clean = cand.orEmpty().trim()
            if (clean.isBlank()) continue
            val rank = lyricsSyncRank(clean)
            if (rank > bestRank || (rank == bestRank && clean.length > best.length && best.isBlank())) {
                best = clean
                bestRank = rank
            }
        }
        return best
    }

    private fun extractVorbisLyricsCandidates(comments: Map<String, String>): List<String> {
        val orderedKeys = listOf(
            "SYNCEDLYRICS", "SYNCED_LYRICS", "SYNCHRONIZEDLYRICS",
            "LYRICS", "UNSYNCEDLYRICS", "UNSYNCED_LYRICS", "LYRIC"
        )
        val out = mutableListOf<String>()
        for (k in orderedKeys) {
            comments[k]?.takeIf { it.isNotBlank() }?.let { out.add(it) }
        }
        // Also support normalized variants like "LYRICS-ENG" while excluding metadata keys like LYRICIST
        for ((k, v) in comments) {
            if (v.isBlank() || k in orderedKeys) continue
            val norm = k.replace("_", "").replace("-", "").replace(" ", "")
            if ((norm.startsWith("LYRICS") || norm.startsWith("SYNCEDLYRICS") || norm.startsWith("UNSYNCEDLYRICS")) &&
                !norm.startsWith("LYRICIST")
            ) {
                out.add(v)
            }
        }
        return out
    }

    fun isValidImageBytes(bytes: ByteArray?): Boolean {
        if (bytes == null || bytes.size < 32 || bytes.size > MAX_ART_BYTES) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val isJpeg = b0 == 0xFF && b1 == 0xD8 && b2 == 0xFF
        val isPng = b0 == 0x89 && b1 == 0x50 && b2 == 0x4E && b3 == 0x47
        val isGif = b0 == 0x47 && b1 == 0x49 && b2 == 0x46
        val isBmp = b0 == 0x42 && b1 == 0x4D
        val isWebp = bytes.size >= 12 &&
            b0 == 0x52 && b1 == 0x49 && b2 == 0x46 && b3 == 0x46 &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() && bytes[11] == 'P'.code.toByte()
        return isJpeg || isPng || isWebp || isGif || isBmp
    }

    fun isStaleMediaStoreAlbumArt(uriStr: String): Boolean {
        return uriStr.startsWith("content://media/", ignoreCase = true) &&
            uriStr.contains("albumart", ignoreCase = true)
    }

    fun isCachedArtworkHealthy(uriStr: String): Boolean {
        if (uriStr.isBlank()) return false
        val parsed = runCatching { java.net.URI(uriStr) }.getOrNull() ?: return false
        return when (parsed.scheme?.lowercase()) {
            "http", "https" -> true
            "file" -> runCatching {
                val path = parsed.path ?: return@runCatching false
                val f = File(path)
                if (!f.exists() || !f.isFile || f.length() < 32L) return@runCatching false
                val head = ByteArray(32)
                f.inputStream().use { inp ->
                    if (readFully(inp, head, 0, 32) < 12) return@runCatching false
                }
                isValidImageBytes(head)
            }.getOrDefault(false)
            // Content-provider URIs cannot be validated without a Context/ContentResolver;
            // stale MediaStore album-art URIs are handled separately by isStaleMediaStoreAlbumArt.
            "content" -> true
            else -> false
        }
    }

    fun cacheArtworkBytes(context: Context, bytes: ByteArray?): String {
        if (!isValidImageBytes(bytes)) return ""
        val valid = bytes!!
        return runCatching {
            val digest = MessageDigest.getInstance("SHA-256").digest(valid)
            val hash = digest.take(12).joinToString("") { "%02x".format(it) }
            val ext = when {
                valid[0] == 0x89.toByte() && valid[1] == 0x50.toByte() -> "png"
                valid[0] == 0x52.toByte() && valid[8] == 'W'.code.toByte() -> "webp"
                else -> "jpg"
            }
            val dir = File(context.filesDir, "art_cache").apply { mkdirs(); ArtPyramidCache.ensureNoMedia(this) }
            val target = File(dir, "$hash.$ext")
            if (!target.exists() || target.length() < 32L) {
                target.writeBytes(valid)
            }
            ArtPyramidCache.ensurePyramidAsync(target)
            Uri.fromFile(target).toString()
        }.getOrDefault("")
    }

    private fun parseFlac(stream: InputStream, includeArtwork: Boolean): ParsedAudioTags {
        val dis = DataInputStream(stream)
        val magic = ByteArray(4)
        if (readFully(dis, magic, 0, 4) < 4) return ParsedAudioTags()

        var title = ""
        var artist = ""
        var album = ""
        var albumArtist = ""
        var genre = ""
        var year = 0
        var trackNumber = 0
        var composer = ""
        var lyricist = ""
        var isrc = ""
        var lyrics = ""
        var durationMs = 0L
        var sampleRate = 0
        var channels = 0
        var artwork: ByteArray? = null

        var isLast = false
        var blocksRead = 0
        while (!isLast && blocksRead < 64) {
            blocksRead++
            val b0 = dis.read()
            if (b0 < 0) break
            isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val len = ((dis.read() and 0xFF) shl 16) or ((dis.read() and 0xFF) shl 8) or (dis.read() and 0xFF)
            if (len < 0 || len > 16 * 1024 * 1024) break

            when (blockType) {
                0 -> { // STREAMINFO
                    val data = ByteArray(len)
                    if (readFully(dis, data, 0, len) == len && len >= 18) {
                        val b10 = data[10].toInt() and 0xFF
                        val b11 = data[11].toInt() and 0xFF
                        val b12 = data[12].toInt() and 0xFF
                        val b13 = data[13].toInt() and 0xFF
                        sampleRate = (b10 shl 12) or (b11 shl 4) or (b12 ushr 4)
                        channels = ((b12 ushr 1) and 0x07) + 1
                        val totalSamples = ((b13.toLong() and 0x0F) shl 32) or
                            ((data[14].toLong() and 0xFF) shl 24) or
                            ((data[15].toLong() and 0xFF) shl 16) or
                            ((data[16].toLong() and 0xFF) shl 8) or
                            (data[17].toLong() and 0xFF)
                        if (sampleRate > 0 && totalSamples > 0L) {
                            durationMs = (totalSamples * 1000L) / sampleRate
                        }
                    }
                }

                4 -> { // VORBIS_COMMENT
                    val data = ByteArray(len)
                    if (readFully(dis, data, 0, len) == len) {
                        val comments = parseVorbisCommentBytes(data)
                        title = comments["TITLE"].orEmpty().ifBlank { title }
                        artist = comments["ARTIST"].orEmpty().ifBlank { artist }
                        album = comments["ALBUM"].orEmpty().ifBlank { album }
                        albumArtist = (comments["ALBUMARTIST"] ?: comments["ALBUM ARTIST"]).orEmpty().ifBlank { albumArtist }
                        genre = comments["GENRE"].orEmpty().ifBlank { genre }
                        composer = comments["COMPOSER"].orEmpty().ifBlank { composer }
                        lyricist = (comments["LYRICIST"] ?: comments["WRITER"]).orEmpty().ifBlank { lyricist }
                        isrc = normalizeIsrc(comments["ISRC"].orEmpty()).ifBlank { isrc }
                        val rawYear = comments["DATE"] ?: comments["YEAR"]
                        if (year == 0 && !rawYear.isNullOrBlank()) {
                            year = parseYearInt(rawYear)
                        }
                        val rawTrack = comments["TRACKNUMBER"]
                        if (trackNumber == 0 && !rawTrack.isNullOrBlank()) {
                            trackNumber = rawTrack.substringBefore('/').trim().toIntOrNull() ?: 0
                        }
                        lyrics = selectBestEmbeddedLyrics(lyrics, extractVorbisLyricsCandidates(comments))
                        if (includeArtwork && artwork == null) {
                            comments["METADATA_BLOCK_PICTURE"]?.let { b64 ->
                                runCatching {
                                    val picBytes = Base64.decode(b64, Base64.DEFAULT)
                                    artwork = extractFlacPicturePayload(picBytes)
                                }
                            }
                        }
                    }
                }

                6 -> { // PICTURE
                    if (includeArtwork && artwork == null && len <= MAX_ART_BYTES + 1024) {
                        val data = ByteArray(len)
                        if (readFully(dis, data, 0, len) == len) {
                            artwork = extractFlacPicturePayload(data)
                        }
                    } else {
                        skipFully(dis, len.toLong())
                    }
                }

                else -> skipFully(dis, len.toLong())
            }
        }

        return ParsedAudioTags(
            title = title.trim(),
            artist = artist.trim(),
            album = album.trim(),
            albumArtist = albumArtist.trim(),
            genre = genre.trim(),
            year = year,
            trackNumber = trackNumber,
            composer = composer.trim(),
            lyricist = lyricist.trim(),
            isrc = isrc.trim(),
            embeddedLyrics = lyrics.trim(),
            durationMs = durationMs,
            sampleRateHz = sampleRate,
            channelCount = channels,
            artworkBytes = artwork
        )
    }

    private fun extractFlacPicturePayload(data: ByteArray): ByteArray? {
        if (data.size < 32) return null
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        buf.int // picture type
        val mimeLen = buf.int
        if (mimeLen < 0 || mimeLen > data.size - buf.position()) return null
        buf.position(buf.position() + mimeLen)
        if (buf.remaining() < 4) return null
        val descLen = buf.int
        if (descLen < 0 || descLen > data.size - buf.position()) return null
        buf.position(buf.position() + descLen)
        if (buf.remaining() < 20) return null
        buf.position(buf.position() + 16) // width, height, depth, colors
        val imgLen = buf.int
        if (imgLen <= 0 || imgLen > buf.remaining()) return null
        val out = ByteArray(imgLen)
        buf.get(out)
        return out
    }

    private fun parseVorbisCommentBytes(data: ByteArray): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        val buf = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.remaining() < 4) return map
        val vendorLen = buf.int
        if (vendorLen < 0 || vendorLen > buf.remaining()) return map
        buf.position(buf.position() + vendorLen)
        if (buf.remaining() < 4) return map
        val count = buf.int.coerceIn(0, 512)
        for (i in 0 until count) {
            if (buf.remaining() < 4) break
            val entryLen = buf.int
            if (entryLen < 0 || entryLen > buf.remaining()) break
            val entryBytes = ByteArray(entryLen)
            buf.get(entryBytes)
            val entry = String(entryBytes, Charsets.UTF_8)
            val eq = entry.indexOf('=')
            if (eq > 0) {
                val key = entry.substring(0, eq).uppercase().trim()
                val value = entry.substring(eq + 1).trim()
                if (value.isNotBlank()) {
                    val prev = map[key]
                    map[key] = if (prev == null || key == "METADATA_BLOCK_PICTURE") {
                        value
                    } else if (key == "ARTIST") {
                        "$prev, $value"
                    } else {
                        prev
                    }
                }
            }
        }
        return map
    }

    private fun parseId3v2(stream: InputStream, includeArtwork: Boolean): ParsedAudioTags {
        val header = ByteArray(10)
        if (readFully(stream, header, 0, 10) < 10) return ParsedAudioTags()
        val version = header[3].toInt() and 0xFF
        val flags = header[5].toInt() and 0xFF
        val tagSize = syncSafeInt(header, 6)
        if (tagSize <= 0 || tagSize > 20 * 1024 * 1024) return ParsedAudioTags()

        val body = ByteArray(tagSize)
        val read = readFully(stream, body, 0, tagSize)
        if (read <= 0) return ParsedAudioTags()

        var pos = 0
        if ((flags and 0x40) != 0 && read >= 4) {
            val extSize = if (version == 4) syncSafeInt(body, 0) else bigEndianInt(body, 0)
            pos += extSize.coerceIn(0, read)
        }

        var title = ""
        var artist = ""
        var album = ""
        var albumArtist = ""
        var genre = ""
        var year = 0
        var trackNumber = 0
        var composer = ""
        var lyricist = ""
        var isrc = ""
        var unsyncedLyrics = ""
        var syncedLyrics = ""
        var artwork: ByteArray? = null

        val frameHeaderLen = if (version == 2) 6 else 10
        while (pos + frameHeaderLen <= read) {
            if (body[pos] == 0.toByte()) break
            val frameId: String
            val frameSize: Int
            if (version == 2) {
                frameId = String(body, pos, 3, Charsets.ISO_8859_1)
                frameSize = ((body[pos + 3].toInt() and 0xFF) shl 16) or
                    ((body[pos + 4].toInt() and 0xFF) shl 8) or
                    (body[pos + 5].toInt() and 0xFF)
            } else {
                frameId = String(body, pos, 4, Charsets.ISO_8859_1)
                frameSize = if (version == 4) syncSafeInt(body, pos + 4) else bigEndianInt(body, pos + 4)
            }
            pos += frameHeaderLen
            if (frameSize <= 0 || pos + frameSize > read) break

            val frameData = body.copyOfRange(pos, pos + frameSize)
            pos += frameSize

            when (frameId) {
                "TIT2", "TT2" -> title = decodeId3Text(frameData).ifBlank { title }
                "TPE1", "TP1" -> artist = decodeId3Text(frameData).ifBlank { artist }
                "TALB", "TAL" -> album = decodeId3Text(frameData).ifBlank { album }
                "TPE2", "TP2" -> albumArtist = decodeId3Text(frameData).ifBlank { albumArtist }
                "TCON", "TCO" -> genre = cleanId3Genre(decodeId3Text(frameData)).ifBlank { genre }
                "TYER", "TDRC", "TYE" -> if (year == 0) year = parseYearInt(decodeId3Text(frameData))
                "TRCK", "TRK" -> if (trackNumber == 0) {
                    trackNumber = decodeId3Text(frameData).substringBefore('/').trim().toIntOrNull() ?: 0
                }
                "TCOM", "TCM" -> composer = decodeId3Text(frameData).ifBlank { composer }
                "TEXT", "TXT" -> lyricist = decodeId3Text(frameData).ifBlank { lyricist }
                "TSRC", "TRC" -> isrc = normalizeIsrc(decodeId3Text(frameData)).ifBlank { isrc }
                "USLT", "ULT" -> {
                    val text = decodeUslt(frameData)
                    unsyncedLyrics = selectBestEmbeddedLyrics(unsyncedLyrics, listOf(text))
                }
                "SYLT", "SLT" -> {
                    val lrc = decodeSylt(frameData)
                    if (lrc.isNotBlank()) syncedLyrics = lrc
                }
                "APIC", "PIC" -> {
                    if (includeArtwork && artwork == null) {
                        artwork = decodeApic(frameData, isV22 = (version == 2))
                    }
                }
            }
        }

        val finalLyrics = when {
            syncedLyrics.isNotBlank() -> syncedLyrics
            unsyncedLyrics.isNotBlank() -> unsyncedLyrics
            else -> ""
        }

        return ParsedAudioTags(
            title = title.trim(),
            artist = artist.trim(),
            album = album.trim(),
            albumArtist = albumArtist.trim(),
            genre = genre.trim(),
            year = year,
            trackNumber = trackNumber,
            composer = composer.trim(),
            lyricist = lyricist.trim(),
            isrc = isrc.trim(),
            embeddedLyrics = finalLyrics.trim(),
            artworkBytes = artwork
        )
    }

    private fun decodeId3Text(data: ByteArray): String {
        if (data.size <= 1) return ""
        val enc = data[0].toInt() and 0xFF
        return decodeStringByEncoding(data, 1, data.size - 1, enc)
            .replace("\u0000", ", ")
            .trim()
            .trimEnd(',')
            .trim()
    }

    private fun decodeUslt(data: ByteArray): String {
        if (data.size <= 4) return ""
        val enc = data[0].toInt() and 0xFF
        // Bytes 1..3 are language code; byte 4+ is content descriptor terminated by null (1 or 2 bytes)
        val descEnd = findNullTerminator(data, 4, enc)
        if (descEnd < 0 || descEnd >= data.size) return ""
        return decodeStringByEncoding(data, descEnd, data.size - descEnd, enc)
            .replace("\u0000", "")
            .trim()
    }

    private fun decodeSylt(data: ByteArray): String {
        if (data.size <= 6) return ""
        val enc = data[0].toInt() and 0xFF
        val timestampFormat = data[4].toInt() and 0xFF // 2 = milliseconds
        if (timestampFormat != 2) return ""
        var offset = findNullTerminator(data, 6, enc)
        if (offset < 0 || offset >= data.size) return ""

        val sb = StringBuilder()
        while (offset < data.size) {
            val nextNull = findNullTerminator(data, offset, enc)
            if (nextNull < 0) break
            val nullWidth = if (enc == 1 || enc == 2) 2 else 1
            val textEnd = (nextNull - nullWidth).coerceAtLeast(offset)
            val text = decodeStringByEncoding(data, offset, textEnd - offset, enc).replace("\u0000", "").trim()
            if (nextNull + 4 > data.size) break
            val tsMs = bigEndianInt(data, nextNull).toLong() and 0xFFFFFFFFL
            offset = nextNull + 4
            if (text.isNotBlank()) {
                val mins = tsMs / 60_000L
                val secs = (tsMs % 60_000L) / 1000L
                val cs = (tsMs % 1000L) / 10L
                sb.append("[%02d:%02d.%02d]%s\n".format(mins, secs, cs, text))
            }
        }
        return sb.toString().trim()
    }

    private fun decodeApic(data: ByteArray, isV22: Boolean): ByteArray? {
        if (data.size < 16) return null
        val enc = data[0].toInt() and 0xFF
        var offset = 1
        if (isV22) {
            offset += 3 // 3-char image format
        } else {
            while (offset < data.size && data[offset] != 0.toByte()) offset++
            offset++ // skip null after MIME
        }
        if (offset >= data.size) return null
        offset++ // skip picture type byte
        offset = findNullTerminator(data, offset, enc)
        if (offset < 0 || offset >= data.size) return null
        return data.copyOfRange(offset, data.size)
    }

    private fun findNullTerminator(data: ByteArray, start: Int, enc: Int): Int {
        if (enc == 1 || enc == 2) {
            var i = start
            while (i + 1 < data.size) {
                if (data[i] == 0.toByte() && data[i + 1] == 0.toByte()) return i + 2
                i += 2
            }
            return -1
        } else {
            var i = start
            while (i < data.size) {
                if (data[i] == 0.toByte()) return i + 1
                i++
            }
            return -1
        }
    }

    private fun decodeStringByEncoding(data: ByteArray, offset: Int, len: Int, enc: Int): String {
        if (len <= 0 || offset >= data.size) return ""
        val safeLen = len.coerceAtMost(data.size - offset)
        val charset: Charset = when (enc) {
            0 -> Charsets.ISO_8859_1
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.UTF_8
        }
        return runCatching { String(data, offset, safeLen, charset) }.getOrDefault("")
    }

    private fun cleanId3Genre(raw: String): String {
        val trimmed = raw.trim()
        // Strip numeric ID3v1 prefix like "(17)Rock" -> "Rock"
        val cleaned = trimmed.replace(Regex("^\\(\\d+\\)\\s*"), "").trim()
        return if (cleaned.matches(Regex("^\\d+$"))) "" else cleaned
    }

    private fun parseMp4(stream: InputStream, includeArtwork: Boolean): ParsedAudioTags {
        val state = Mp4TagBuilder()
        parseMp4Boxes(stream, Long.MAX_VALUE, state, includeArtwork, depth = 0)
        return state.build()
    }

    private class Mp4TagBuilder {
        var title = ""
        var artist = ""
        var album = ""
        var albumArtist = ""
        var genre = ""
        var year = 0
        var trackNumber = 0
        var composer = ""
        var isrc = ""
        var lyrics = ""
        var artwork: ByteArray? = null

        fun build() = ParsedAudioTags(
            title = title.trim(),
            artist = artist.trim(),
            album = album.trim(),
            albumArtist = albumArtist.trim(),
            genre = genre.trim(),
            year = year,
            trackNumber = trackNumber,
            composer = composer.trim(),
            isrc = isrc.trim(),
            embeddedLyrics = lyrics.trim(),
            artworkBytes = artwork
        )
    }

    private fun parseMp4Boxes(
        stream: InputStream,
        limit: Long,
        out: Mp4TagBuilder,
        includeArtwork: Boolean,
        depth: Int
    ) {
        if (depth > 8) return
        var consumed = 0L
        val hdr = ByteArray(8)
        while (consumed + 8 <= limit) {
            val n = readFully(stream, hdr, 0, 8)
            if (n < 8) break
            var size = (bigEndianInt(hdr, 0).toLong() and 0xFFFFFFFFL)
            val type = String(hdr, 4, 4, Charsets.ISO_8859_1)
            var headerLen = 8L
            if (size == 1L) {
                val ext = ByteArray(8)
                if (readFully(stream, ext, 0, 8) < 8) break
                size = ByteBuffer.wrap(ext).order(ByteOrder.BIG_ENDIAN).long
                headerLen = 16L
            } else if (size == 0L) {
                size = limit - consumed
            }
            if (size < headerLen) break
            val payloadSize = (size - headerLen).coerceAtMost(limit - consumed - headerLen)
            consumed += headerLen + payloadSize

            when (type) {
                "moov", "udta", "ilst" -> parseMp4Boxes(stream, payloadSize, out, includeArtwork, depth + 1)
                "meta" -> {
                    // FullBox has 4-byte version/flags before children
                    if (payloadSize > 4) {
                        skipFully(stream, 4)
                        parseMp4Boxes(stream, payloadSize - 4, out, includeArtwork, depth + 1)
                    } else {
                        skipFully(stream, payloadSize)
                    }
                }
                "----" -> {
                    if (payloadSize <= 64 * 1024) {
                        val boxBytes = ByteArray(payloadSize.toInt())
                        if (readFully(stream, boxBytes, 0, boxBytes.size) == boxBytes.size) {
                            val rawTxt = String(boxBytes, Charsets.UTF_8)
                            if (rawTxt.contains("ISRC", ignoreCase = true)) {
                                val dataPayload = extractMp4DataAtom(boxBytes)
                                if (dataPayload != null) {
                                    out.isrc = normalizeIsrc(String(dataPayload, Charsets.UTF_8)).ifBlank { out.isrc }
                                }
                            }
                        }
                    } else {
                        skipFully(stream, payloadSize)
                    }
                }
                "\u00A9nam", "\u00A9ART", "\u00A9alb", "aART", "\u00A9gen", "\u00A9day", "\u00A9wrt", "\u00A9lyr", "trkn", "covr", "isrc" -> {
                    if (payloadSize <= MAX_ART_BYTES + 1024) {
                        val boxBytes = ByteArray(payloadSize.toInt())
                        if (readFully(stream, boxBytes, 0, boxBytes.size) == boxBytes.size) {
                            val dataPayload = extractMp4DataAtom(boxBytes)
                            if (dataPayload != null) {
                                when (type) {
                                    "\u00A9nam" -> out.title = String(dataPayload, Charsets.UTF_8)
                                    "\u00A9ART" -> out.artist = String(dataPayload, Charsets.UTF_8)
                                    "\u00A9alb" -> out.album = String(dataPayload, Charsets.UTF_8)
                                    "aART" -> out.albumArtist = String(dataPayload, Charsets.UTF_8)
                                    "\u00A9gen" -> out.genre = String(dataPayload, Charsets.UTF_8)
                                    "\u00A9day" -> out.year = parseYearInt(String(dataPayload, Charsets.UTF_8))
                                    "\u00A9wrt" -> out.composer = String(dataPayload, Charsets.UTF_8)
                                    "\u00A9lyr" -> out.lyrics = String(dataPayload, Charsets.UTF_8)
                                    "isrc" -> out.isrc = normalizeIsrc(String(dataPayload, Charsets.UTF_8)).ifBlank { out.isrc }
                                    "trkn" -> if (dataPayload.size >= 4) {
                                        out.trackNumber = ((dataPayload[2].toInt() and 0xFF) shl 8) or (dataPayload[3].toInt() and 0xFF)
                                    }
                                    "covr" -> if (includeArtwork && out.artwork == null) {
                                        out.artwork = dataPayload
                                    }
                                }
                            }
                        }
                    } else {
                        skipFully(stream, payloadSize)
                    }
                }
                else -> skipFully(stream, payloadSize)
            }
        }
    }

    private fun extractMp4DataAtom(boxBytes: ByteArray): ByteArray? {
        var i = 0
        while (i + 16 <= boxBytes.size) {
            val size = bigEndianInt(boxBytes, i)
            val type = String(boxBytes, i + 4, 4, Charsets.ISO_8859_1)
            if (size < 16 || i + size > boxBytes.size) break
            if (type == "data") {
                return boxBytes.copyOfRange(i + 16, i + size)
            }
            i += size
        }
        return null
    }

    private fun parseOgg(stream: InputStream, includeArtwork: Boolean): ParsedAudioTags {
        // Read first 128 KB to find Vorbis/Opus comment header cleanly
        val buf = ByteArray(128 * 1024)
        val n = readFully(stream, buf, 0, buf.size)
        if (n < 32) return ParsedAudioTags()
        val markers = listOf(
            byteArrayOf(0x03, 'v'.code.toByte(), 'o'.code.toByte(), 'r'.code.toByte(), 'b'.code.toByte(), 'i'.code.toByte(), 's'.code.toByte()),
            "OpusTags".toByteArray(Charsets.US_ASCII)
        )
        for (marker in markers) {
            val idx = indexOfBytes(buf, n, marker)
            if (idx >= 0) {
                val start = idx + marker.size
                val comments = parseVorbisCommentBytes(buf.copyOfRange(start, n))
                var art: ByteArray? = null
                if (includeArtwork) {
                    comments["METADATA_BLOCK_PICTURE"]?.let { b64 ->
                        runCatching { art = extractFlacPicturePayload(Base64.decode(b64, Base64.DEFAULT)) }
                    }
                }
                return ParsedAudioTags(
                    title = comments["TITLE"].orEmpty().trim(),
                    artist = comments["ARTIST"].orEmpty().trim(),
                    album = comments["ALBUM"].orEmpty().trim(),
                    albumArtist = (comments["ALBUMARTIST"] ?: comments["ALBUM ARTIST"]).orEmpty().trim(),
                    genre = comments["GENRE"].orEmpty().trim(),
                    year = parseYearInt(comments["DATE"] ?: comments["YEAR"] ?: ""),
                    trackNumber = comments["TRACKNUMBER"]?.substringBefore('/')?.trim()?.toIntOrNull() ?: 0,
                    composer = comments["COMPOSER"].orEmpty().trim(),
                    lyricist = (comments["LYRICIST"] ?: comments["WRITER"]).orEmpty().trim(),
                    isrc = normalizeIsrc(comments["ISRC"].orEmpty()),
                    embeddedLyrics = selectBestEmbeddedLyrics("", extractVorbisLyricsCandidates(comments)),
                    artworkBytes = art
                )
            }
        }
        return ParsedAudioTags()
    }

    private fun indexOfBytes(haystack: ByteArray, length: Int, needle: ByteArray): Int {
        outer@ for (i in 0..(length - needle.size)) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return -1
    }

    private fun normalizeIsrc(raw: String): String {
        val cleaned = raw.replace("-", "").replace(" ", "").trim().uppercase()
        return if (cleaned.length == 12 && cleaned.all { it.isLetterOrDigit() }) cleaned else ""
    }

    private fun parseYearInt(raw: String): Int {
        val m = Regex("(19|20)\\d{2}").find(raw)
        return m?.value?.toIntOrNull() ?: 0
    }

    private fun syncSafeInt(b: ByteArray, offset: Int): Int {
        return ((b[offset].toInt() and 0x7F) shl 21) or
            ((b[offset + 1].toInt() and 0x7F) shl 14) or
            ((b[offset + 2].toInt() and 0x7F) shl 7) or
            (b[offset + 3].toInt() and 0x7F)
    }

    private fun bigEndianInt(b: ByteArray, offset: Int): Int {
        return ((b[offset].toInt() and 0xFF) shl 24) or
            ((b[offset + 1].toInt() and 0xFF) shl 16) or
            ((b[offset + 2].toInt() and 0xFF) shl 8) or
            (b[offset + 3].toInt() and 0xFF)
    }

    private fun readFully(stream: InputStream, dst: ByteArray, offset: Int, len: Int): Int {
        var total = 0
        while (total < len) {
            val r = stream.read(dst, offset + total, len - total)
            if (r <= 0) break
            total += r
        }
        return total
    }

    private fun skipFully(stream: InputStream, bytes: Long) {
        var rem = bytes
        val scratch = ByteArray(4096)
        while (rem > 0L) {
            val skipped = stream.skip(rem)
            if (skipped > 0L) {
                rem -= skipped
            } else {
                val r = stream.read(scratch, 0, minOf(rem, scratch.size.toLong()).toInt())
                if (r <= 0) break
                rem -= r
            }
        }
    }
}
