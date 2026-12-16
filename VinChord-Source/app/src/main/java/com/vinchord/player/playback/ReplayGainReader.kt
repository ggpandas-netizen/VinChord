package com.vinchord.player.playback

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.StandardCharsets

enum class ReplayGainMode(val label: String) {
    OFF("Off"),
    TRACK("Track Gain"),
    ALBUM("Album Gain")
}

data class ReplayGainInfo(
    val trackGainDb: Float? = null,
    val albumGainDb: Float? = null,
    val trackPeak: Float? = null,
    val albumPeak: Float? = null
) {
    fun resolveGainDb(mode: ReplayGainMode, fallbackDb: Float): Float? = when (mode) {
        ReplayGainMode.OFF -> null
        ReplayGainMode.TRACK -> trackGainDb ?: albumGainDb ?: fallbackDb
        ReplayGainMode.ALBUM -> albumGainDb ?: trackGainDb ?: fallbackDb
    }
}

/**
 * Lightweight pure-Kotlin ReplayGain tag reader for FLAC (Vorbis Comment) and MP3 (ID3v2 TXXX).
 * Never runs on the audio callback thread; always called on Dispatchers.IO.
 */
object ReplayGainReader {

    suspend fun read(context: Context, contentUri: Uri): ReplayGainInfo = withContext(Dispatchers.IO) {
        val header = runCatching {
            context.contentResolver.openInputStream(contentUri)?.use { stream ->
                val buf = ByteArray(256 * 1024)
                val read = stream.read(buf)
                if (read > 0) buf.copyOf(read) else null
            }
        }.getOrNull() ?: return@withContext ReplayGainInfo()

        if (header.size < 16) return@withContext ReplayGainInfo()

        return@withContext when {
            header[0] == 'f'.code.toByte() && header[1] == 'L'.code.toByte() &&
                header[2] == 'a'.code.toByte() && header[3] == 'C'.code.toByte() -> parseFlac(header)
            header[0] == 'I'.code.toByte() && header[1] == 'D'.code.toByte() &&
                header[2] == '3'.code.toByte() -> parseId3v2(header)
            else -> ReplayGainInfo()
        }
    }

    private fun parseFlac(data: ByteArray): ReplayGainInfo {
        var pos = 4
        while (pos + 4 <= data.size) {
            val b0 = data[pos].toInt() and 0xFF
            val isLast = (b0 and 0x80) != 0
            val blockType = b0 and 0x7F
            val len = ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            pos += 4
            if (pos + len > data.size) break
            if (blockType == 4) {
                return parseVorbisComments(data, pos, len)
            }
            pos += len
            if (isLast) break
        }
        return ReplayGainInfo()
    }

    private fun parseVorbisComments(data: ByteArray, offset: Int, len: Int): ReplayGainInfo {
        var trackGain: Float? = null
        var albumGain: Float? = null
        var trackPeak: Float? = null
        var albumPeak: Float? = null

        runCatching {
            val buf = ByteBuffer.wrap(data, offset, len).order(ByteOrder.LITTLE_ENDIAN)
            val vendorLen = buf.int
            if (vendorLen < 0 || vendorLen > buf.remaining() - 4) return ReplayGainInfo()
            buf.position(buf.position() + vendorLen)
            val count = buf.int.coerceIn(0, 500)
            for (i in 0 until count) {
                if (buf.remaining() < 4) break
                val cLen = buf.int
                if (cLen < 0 || cLen > buf.remaining()) break
                val bytes = ByteArray(cLen)
                buf.get(bytes)
                val entry = String(bytes, StandardCharsets.UTF_8)
                val eq = entry.indexOf('=')
                if (eq <= 0) continue
                val key = entry.substring(0, eq).trim().uppercase()
                val value = entry.substring(eq + 1).trim()
                when (key) {
                    "REPLAYGAIN_TRACK_GAIN" -> trackGain = parseDb(value)
                    "REPLAYGAIN_ALBUM_GAIN" -> albumGain = parseDb(value)
                    "REPLAYGAIN_TRACK_PEAK" -> trackPeak = value.toFloatOrNull()
                    "REPLAYGAIN_ALBUM_PEAK" -> albumPeak = value.toFloatOrNull()
                }
            }
        }
        return ReplayGainInfo(trackGain, albumGain, trackPeak, albumPeak)
    }

    private fun parseId3v2(data: ByteArray): ReplayGainInfo {
        var trackGain: Float? = null
        var albumGain: Float? = null
        var trackPeak: Float? = null
        var albumPeak: Float? = null

        if (data.size < 10) return ReplayGainInfo()
        val majorVer = data[3].toInt() and 0xFF
        val tagSize = ((data[6].toInt() and 0x7F) shl 21) or
            ((data[7].toInt() and 0x7F) shl 14) or
            ((data[8].toInt() and 0x7F) shl 7) or
            (data[9].toInt() and 0x7F)
        val end = (10 + tagSize).coerceAtMost(data.size)

        var pos = 10
        while (pos + 10 <= end) {
            if (data[pos] == 0.toByte()) break
            val frameId = String(data, pos, 4, StandardCharsets.US_ASCII)
            val frameSize = if (majorVer == 4) {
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
            if (frameSize <= 1 || pos + frameSize > end) break
            if (frameId == "TXXX") {
                val encoding = data[pos].toInt() and 0xFF
                val decoded = decodeTxxx(data, pos + 1, frameSize - 1, encoding)
                if (decoded != null) {
                    val (key, value) = decoded
                    when (key.uppercase()) {
                        "REPLAYGAIN_TRACK_GAIN" -> trackGain = parseDb(value)
                        "REPLAYGAIN_ALBUM_GAIN" -> albumGain = parseDb(value)
                        "REPLAYGAIN_TRACK_PEAK" -> trackPeak = value.toFloatOrNull()
                        "REPLAYGAIN_ALBUM_PEAK" -> albumPeak = value.toFloatOrNull()
                    }
                }
            }
            pos += frameSize
        }
        return ReplayGainInfo(trackGain, albumGain, trackPeak, albumPeak)
    }

    private fun decodeTxxx(data: ByteArray, offset: Int, len: Int, encoding: Int): Pair<String, String>? {
        val raw = when (encoding) {
            0 -> String(data, offset, len, StandardCharsets.ISO_8859_1)
            1 -> String(data, offset, len, StandardCharsets.UTF_16)
            2 -> String(data, offset, len, StandardCharsets.UTF_16BE)
            3 -> String(data, offset, len, StandardCharsets.UTF_8)
            else -> return null
        }
        val sep = raw.indexOf('\u0000')
        if (sep <= 0) return null
        val key = raw.substring(0, sep).trim()
        val value = raw.substring(sep + 1).trim('\u0000', ' ')
        return key to value
    }

    internal fun parseDb(raw: String): Float? {
        return raw.replace("dB", "", ignoreCase = true).trim().toFloatOrNull()
    }
}
