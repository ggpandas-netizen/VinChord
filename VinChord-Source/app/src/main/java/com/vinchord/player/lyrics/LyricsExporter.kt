package com.vinchord.player.lyrics

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.CueUriCodec
import java.io.File
import java.util.Locale

enum class LyricsExportFormat(
    val extension: String,
    val mimeType: String,
    val title: String,
    val subtitle: String
) {
    TTML(
        extension = "ttml",
        mimeType = "application/ttml+xml",
        title = "Save TTML (.ttml)",
        subtitle = "Word/syllable-synced XML for Apple-style karaoke players"
    ),
    ENHANCED_LRC(
        extension = "lrc",
        mimeType = "text/plain",
        title = "Save Enhanced LRC (.lrc)",
        subtitle = "Word-timed [mm:ss.xx]<mm:ss.xx> karaoke LRC in song folder"
    ),
    STANDARD_LRC(
        extension = "lrc",
        mimeType = "text/plain",
        title = "Save Standard LRC (.lrc)",
        subtitle = "Classic line-synced [mm:ss.xx] LRC compatible with all players"
    )
}

sealed class LyricsSaveResult {
    data class Saved(val locationLabel: String) : LyricsSaveResult()
    data class NeedsPicker(
        val suggestedFileName: String,
        val mimeType: String,
        val content: String
    ) : LyricsSaveResult()
    data class Error(val message: String) : LyricsSaveResult()
}

object LyricsExporter {

    fun suggestedFileName(track: TrackEntity, format: LyricsExportFormat): String {
        val rawStem = when {
            track.filePath.isNotBlank() -> {
                val base = File(track.filePath).name
                val dot = base.lastIndexOf('.')
                if (dot > 0) base.substring(0, dot) else base
            }
            else -> "${track.artist} - ${track.title}"
        }.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "lyrics_${track.id}" }
        return "$rawStem.${format.extension}"
    }

    fun formatContent(
        parsed: ParsedLyrics,
        rawSynced: String,
        rawPlain: String,
        track: TrackEntity,
        format: LyricsExportFormat
    ): String {
        return when (format) {
            LyricsExportFormat.TTML -> {
                val trimmedRaw = rawSynced.trim()
                if (trimmedRaw.startsWith("<") && trimmedRaw.contains("<tt", ignoreCase = true) && parsed.syncOffsetMs == 0L) {
                    trimmedRaw
                } else {
                    serializeTtml(parsed, track)
                }
            }
            LyricsExportFormat.ENHANCED_LRC -> serializeEnhancedLrc(parsed, track)
            LyricsExportFormat.STANDARD_LRC -> {
                if (parsed.syncType == LyricsSyncType.PLAIN && rawPlain.isNotBlank()) {
                    buildLrcHeader(track, parsed) + rawPlain.trim() + "\n"
                } else {
                    serializeStandardLrc(parsed, track)
                }
            }
        }
    }

    fun serializeStandardLrc(parsed: ParsedLyrics, track: TrackEntity): String {
        val sb = StringBuilder()
        sb.append(buildLrcHeader(track, parsed))
        val offset = parsed.syncOffsetMs
        for (line in parsed.lines) {
            val text = line.text.trim()
            if (line.timeMs >= 0L) {
                val ts = formatLrcTimestamp((line.timeMs + offset).coerceAtLeast(0L))
                sb.append('[').append(ts).append(']').append(text).append('\n')
            } else if (text.isNotBlank()) {
                sb.append(text).append('\n')
            }
        }
        return sb.toString()
    }

    fun serializeEnhancedLrc(parsed: ParsedLyrics, track: TrackEntity): String {
        val sb = StringBuilder()
        sb.append(buildLrcHeader(track, parsed))
        val offset = parsed.syncOffsetMs
        for (line in parsed.lines) {
            if (line.timeMs >= 0L && line.words.isNotEmpty()) {
                val lineTs = formatLrcTimestamp((line.timeMs + offset).coerceAtLeast(0L))
                sb.append('[').append(lineTs).append(']')
                for (w in line.words) {
                    val wTs = formatLrcTimestamp((w.timeMs + offset).coerceAtLeast(0L))
                    sb.append('<').append(wTs).append('>').append(w.text)
                }
                sb.append('\n')
            } else if (line.timeMs >= 0L) {
                val ts = formatLrcTimestamp((line.timeMs + offset).coerceAtLeast(0L))
                sb.append('[').append(ts).append(']').append(line.text.trim()).append('\n')
            } else if (line.text.isNotBlank()) {
                sb.append(line.text.trim()).append('\n')
            }
        }
        return sb.toString()
    }

    fun serializeTtml(parsed: ParsedLyrics, track: TrackEntity): String {
        val offset = parsed.syncOffsetMs
        val timeline = LyricsTimelineEngine.compile(parsed)
        val totalDur = formatTtmlTimestamp(track.durationMs.coerceAtLeast(0L))
        val timingAttr = if (parsed.syncType == LyricsSyncType.WORD_SYNCED) "Word" else "Line"
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        sb.append("""<tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" xmlns:itunes="http://itunes.apple.com/lyric-ttml-extensions" itunes:timing="$timingAttr">""").append('\n')
        sb.append("  <head>\n    <metadata>\n")
        if (track.title.isNotBlank()) {
            sb.append("      <ttm:title>").append(escapeXml(track.title)).append("</ttm:title>\n")
        }
        if (parsed.attribution.isNotBlank()) {
            sb.append("      <ttm:copyright>").append(escapeXml(parsed.attribution)).append("</ttm:copyright>\n")
        }
        val hasMultiAgent = timeline.lines.any {
            !it.agentId.isNullOrBlank() || it.agentRole != LyricAgentRole.PRIMARY
        }
        if (hasMultiAgent) {
            sb.append("      <ttm:agent xml:id=\"v1\" type=\"person\"/>\n")
            sb.append("      <ttm:agent xml:id=\"v2\" type=\"person\"/>\n")
            sb.append("      <ttm:agent xml:id=\"v1000\" type=\"group\"/>\n")
        }
        sb.append("    </metadata>\n  </head>\n")
        sb.append("""  <body dur="$totalDur">""").append('\n')
        sb.append("    <div>\n")
        for (line in timeline.lines) {
            val beginMs = (line.startMs + offset).coerceAtLeast(0L)
            val endMs = (line.endMs + offset).coerceAtLeast(beginMs + 100L)
            val agentAttr = when {
                !line.agentId.isNullOrBlank() -> " ttm:agent=\"${escapeXml(line.agentId)}\""
                line.agentRole == LyricAgentRole.SECONDARY -> " ttm:agent=\"v2\""
                line.agentRole == LyricAgentRole.GROUP_CHORUS -> " ttm:agent=\"v1000\""
                hasMultiAgent -> " ttm:agent=\"v1\""
                else -> ""
            }
            val roleAttr = if (line.isBackgroundVocal) " ttm:role=\"x-bg\"" else ""
            sb.append("""      <p begin="${formatTtmlTimestamp(beginMs)}" end="${formatTtmlTimestamp(endMs)}"$agentAttr$roleAttr>""")
            if (line.words.isNotEmpty()) {
                for (w in line.words) {
                    val wb = (w.startMs + offset).coerceAtLeast(0L)
                    val we = (w.endMs + offset).coerceAtLeast(wb + 10L)
                    sb.append("""<span begin="${formatTtmlTimestamp(wb)}" end="${formatTtmlTimestamp(we)}">${escapeXml(w.text)}</span>""")
                }
            } else {
                sb.append(escapeXml(line.text))
            }
            sb.append("</p>\n")
        }
        sb.append("    </div>\n  </body>\n</tt>\n")
        return sb.toString()
    }

    /**
     * Attempts to save the lyrics file directly into the song's folder:
     * 1. Direct filesystem write (if parent folder is writable)
     * 2. Persisted writable SAF folder tree (if user granted tree write access)
     * 3. MediaStore.Files with matching RELATIVE_PATH (Android 10+ / API 29+)
     * 4. Returns [LyricsSaveResult.NeedsPicker] so caller can launch CreateDocument pre-filled with filename.
     */
    fun saveToSongFolder(
        context: Context,
        track: TrackEntity,
        format: LyricsExportFormat,
        content: String
    ): LyricsSaveResult {
        val fileName = suggestedFileName(track, format)
        val bytes = content.toByteArray(Charsets.UTF_8)

        // 1. Direct file write into track's parent directory
        if (track.filePath.isNotBlank() && !track.filePath.startsWith("http://") && !track.filePath.startsWith("https://")) {
            val parent = File(track.filePath).parentFile
            if (parent != null && parent.exists() && parent.isDirectory && parent.canWrite()) {
                val saved = runCatching {
                    val outFile = File(parent, fileName)
                    outFile.writeBytes(bytes)
                    outFile.absolutePath
                }.getOrNull()
                if (saved != null) {
                    return LyricsSaveResult.Saved(saved)
                }
            }
        }

        // 2. Persisted writable SAF tree URI matching track's folder
        val safSaved = trySaveViaPersistedSafTree(context, track, fileName, format.mimeType, bytes)
        if (safSaved != null) {
            return LyricsSaveResult.Saved(safSaved)
        }

        // 3. MediaStore.Files in the exact RELATIVE_PATH of the audio track (API 29+)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val mediaSaved = trySaveViaMediaStore(context, track, fileName, format.mimeType, bytes)
            if (mediaSaved != null) {
                return LyricsSaveResult.Saved(mediaSaved)
            }
        }

        // 4. Clean system Save-As fallback
        return LyricsSaveResult.NeedsPicker(
            suggestedFileName = fileName,
            mimeType = format.mimeType,
            content = content
        )
    }

    private fun trySaveViaPersistedSafTree(
        context: Context,
        track: TrackEntity,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): String? {
        val trackParentName = File(track.filePath).parentFile?.name?.takeIf { it.isNotBlank() }
        val perms = context.contentResolver.persistedUriPermissions.filter { it.isWritePermission }
        for (perm in perms) {
            val tree = runCatching { DocumentFile.fromTreeUri(context, perm.uri) }.getOrNull() ?: continue
            val targetDir = if (trackParentName == null || tree.name.equals(trackParentName, ignoreCase = true)) {
                tree
            } else {
                tree.findFile(trackParentName)?.takeIf { it.isDirectory }
            } ?: continue
            val ok = runCatching {
                targetDir.findFile(fileName)?.delete()
                val created = targetDir.createFile(mimeType, fileName) ?: return@runCatching false
                context.contentResolver.openOutputStream(created.uri, "wt")?.use { it.write(bytes) } ?: return@runCatching false
                true
            }.getOrDefault(false)
            if (ok) return "${targetDir.name ?: "Song Folder"}/$fileName"
        }
        return null
    }

    private fun trySaveViaMediaStore(
        context: Context,
        track: TrackEntity,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val contentUri = runCatching { Uri.parse(CueUriCodec.stripFragment(track.contentUri)) }.getOrNull() ?: return null
        if (contentUri.authority != MediaStore.AUTHORITY) return null

        val relPath = runCatching {
            context.contentResolver.query(
                contentUri,
                arrayOf(MediaStore.MediaColumns.RELATIVE_PATH),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return null

        return runCatching {
            val filesUri = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            runCatching {
                context.contentResolver.delete(
                    filesUri,
                    "${MediaStore.MediaColumns.DISPLAY_NAME} = ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} = ?",
                    arrayOf(fileName, relPath)
                )
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val inserted = context.contentResolver.insert(filesUri, values) ?: return@runCatching null
            context.contentResolver.openOutputStream(inserted, "wt")?.use { out ->
                out.write(bytes)
            } ?: run {
                runCatching { context.contentResolver.delete(inserted, null, null) }
                return@runCatching null
            }
            val finalizeValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            context.contentResolver.update(inserted, finalizeValues, null, null)
            "$relPath$fileName"
        }.getOrNull()
    }

    private fun buildLrcHeader(track: TrackEntity, parsed: ParsedLyrics): String {
        val sb = StringBuilder()
        if (track.title.isNotBlank()) sb.append("[ti:").append(track.title.replace("\n", " ")).append("]\n")
        if (track.artist.isNotBlank()) sb.append("[ar:").append(track.artist.replace("\n", " ")).append("]\n")
        if (track.album.isNotBlank()) sb.append("[al:").append(track.album.replace("\n", " ")).append("]\n")
        val credit = parsed.attribution.ifBlank { parsed.source }.ifBlank { "VinChord" }
        sb.append("[by:").append(credit.replace("\n", " ")).append("]\n")
        return sb.toString()
    }

    private fun formatLrcTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val minutes = safe / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val centis = (safe % 1_000L) / 10L
        return String.format(Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
    }

    private fun formatTtmlTimestamp(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hours = safe / 3_600_000L
        val minutes = (safe % 3_600_000L) / 60_000L
        val seconds = (safe % 60_000L) / 1_000L
        val millis = safe % 1_000L
        return if (hours > 0L) {
            String.format(Locale.US, "%02d:%02d:%02d.%03d", hours, minutes, seconds, millis)
        } else {
            String.format(Locale.US, "%02d:%02d.%03d", minutes, seconds, millis)
        }
    }

    private fun escapeXml(input: String): String = input
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
