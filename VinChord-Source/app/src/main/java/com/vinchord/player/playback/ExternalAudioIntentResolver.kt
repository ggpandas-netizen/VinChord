package com.vinchord.player.playback

import android.content.Context
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import com.vinchord.player.data.local.TrackEntity
import java.io.File
import kotlin.math.abs

enum class ExternalAudioSourceKind {
    AUDIO_TRACK,
    PLAYLIST_M3U,
    CUE_SHEET
}

data class ExternalAudioRequest(
    val uri: Uri,
    val isShareIntent: Boolean,
    val sourceKind: ExternalAudioSourceKind
)

/**
 * Safely validates and resolves external `ACTION_VIEW` ("Open with VinChord") and
 * `ACTION_SEND` ("Share to VinChord") audio/playlist/cue URIs into playable [TrackEntity]
 * entries without risking path traversal or unhandled metadata errors.
 */
object ExternalAudioIntentResolver {

    fun extractExternalAudioRequest(intent: Intent?): ExternalAudioRequest? {
        if (intent == null) return null
        val isShare: Boolean
        val uri: Uri = when (intent.action) {
            Intent.ACTION_VIEW -> {
                isShare = false
                intent.data
                    ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
                    ?: return null
            }

            Intent.ACTION_SEND -> {
                isShare = true
                extractSendStreamUri(intent) ?: return null
            }

            else -> return null
        }

        if (!isSafeUri(uri)) return null
        val kind = detectSourceKind(uri.toString(), intent.type)
        return ExternalAudioRequest(
            uri = uri,
            isShareIntent = isShare,
            sourceKind = kind
        )
    }

    fun extractPlayableAudioUri(intent: Intent?): Uri? =
        extractExternalAudioRequest(intent)?.uri

    @Suppress("DEPRECATION")
    private fun extractSendStreamUri(intent: Intent): Uri? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
    }

    private fun isSafeUri(uri: Uri): Boolean {
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "content" && scheme != "file") return false
        if (scheme == "file") {
            val path = uri.path ?: return false
            if (path.contains("..")) return false
        }
        return true
    }

    fun detectSourceKind(uriString: String, mimeType: String?): ExternalAudioSourceKind {
        val lowerMime = mimeType?.lowercase().orEmpty()
        val cleanPath = uriString.substringBefore('?').substringBefore('#').lowercase()
        return when {
            cleanPath.endsWith(".m3u8") ||
                cleanPath.endsWith(".m3u") ||
                lowerMime == "audio/x-mpegurl" ||
                lowerMime == "application/x-mpegurl" ||
                lowerMime == "application/vnd.apple.mpegurl" -> ExternalAudioSourceKind.PLAYLIST_M3U

            cleanPath.endsWith(".cue") ||
                lowerMime == "application/x-cue" -> ExternalAudioSourceKind.CUE_SHEET

            else -> ExternalAudioSourceKind.AUDIO_TRACK
        }
    }

    /**
     * Parses non-comment, non-blank track paths/URIs from an `.m3u` or `.m3u8` playlist file.
     * Rejects parent-directory traversal (`..`) and remote URLs.
     */
    fun parseM3uEntries(content: String): List<String> {
        return content.lineSequence()
            .map { it.trim().removePrefix("\uFEFF") }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .filter { entry ->
                val lower = entry.lowercase()
                !lower.startsWith("http://") &&
                    !lower.startsWith("https://") &&
                    !entry.contains("..")
            }
            .toList()
    }

    /**
     * Parses referenced audio filenames from `FILE "..."` directives inside a `.cue` sheet.
     * Rejects path traversal entries.
     */
    fun parseCueAudioFiles(content: String): List<String> {
        val results = mutableListOf<String>()
        val seen = HashSet<String>()
        val quotedRegex = Regex("""(?i)^\s*FILE\s+"([^"]+)"\s+""")
        val unquotedRegex = Regex("""(?i)^\s*FILE\s+(\S+)\s+""")
        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim().removePrefix("\uFEFF")
            val match = quotedRegex.find(line)?.groupValues?.getOrNull(1)
                ?: unquotedRegex.find(line)?.groupValues?.getOrNull(1)
            val cleaned = match?.trim().orEmpty()
            if (cleaned.isNotEmpty() && !cleaned.contains("..") && seen.add(cleaned)) {
                results.add(cleaned)
            }
        }
        return results
    }

    fun resolveTracks(context: Context, request: ExternalAudioRequest): List<TrackEntity> {
        return when (request.sourceKind) {
            ExternalAudioSourceKind.AUDIO_TRACK -> {
                resolveTrack(context, request.uri)?.let(::listOf) ?: emptyList()
            }

            ExternalAudioSourceKind.PLAYLIST_M3U -> {
                resolveReferencedFiles(context, request.uri, isCue = false)
            }

            ExternalAudioSourceKind.CUE_SHEET -> {
                resolveReferencedFiles(context, request.uri, isCue = true)
            }
        }
    }

    private fun resolveReferencedFiles(
        context: Context,
        sourceUri: Uri,
        isCue: Boolean
    ): List<TrackEntity> {
        val rawText = runCatching {
            when (sourceUri.scheme?.lowercase()) {
                "file" -> sourceUri.path?.let { File(it) }?.takeIf { it.isFile }?.readText()
                "content" -> context.contentResolver.openInputStream(sourceUri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                else -> null
            }
        }.getOrNull().orEmpty()

        if (rawText.isBlank()) return emptyList()
        val entries = if (isCue) parseCueAudioFiles(rawText) else parseM3uEntries(rawText)
        if (entries.isEmpty()) return emptyList()

        val parentDir = if (sourceUri.scheme.equals("file", ignoreCase = true)) {
            sourceUri.path?.let { File(it).parentFile }
        } else {
            null
        }

        val resolved = mutableListOf<TrackEntity>()
        for (entry in entries) {
            val targetUri: Uri? = when {
                entry.startsWith("content://", ignoreCase = true) ||
                    entry.startsWith("file://", ignoreCase = true) -> {
                    val parsed = Uri.parse(entry)
                    parsed.takeIf { isSafeUri(it) }
                }

                else -> {
                    val directFile = File(entry)
                    val candidate = when {
                        directFile.isAbsolute && directFile.isFile -> directFile
                        parentDir != null -> File(parentDir, entry).takeIf { it.isFile }
                        else -> null
                    }
                    candidate?.let { Uri.fromFile(it) }
                }
            }
            if (targetUri != null) {
                resolveTrack(context, targetUri)?.let { resolved.add(it) }
            }
        }
        return resolved
    }

    fun resolveTrack(context: Context, uri: Uri): TrackEntity? {
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "content" && scheme != "file") return null

        var displayName: String? = null
        var fileSize = 0L
        if (scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) fileSize = cursor.getLong(sizeIdx)
                    }
                }
            }
        } else {
            val file = uri.path?.let { File(it) }
            if (file != null && file.exists() && file.isFile) {
                displayName = file.name
                fileSize = file.length()
            }
        }

        val fallbackName = (displayName ?: uri.lastPathSegment ?: "Audio Track")
            .substringAfterLast('/')
            .substringBeforeLast('.')
            .ifBlank { "Audio Track" }

        var title = fallbackName
        var artist = "Unknown Artist"
        var album = "External Audio"
        var durationMs = 0L
        var bitrateKbps = 0
        var sampleRateHz = 0
        var mimeType = runCatching { context.contentResolver.getType(uri).orEmpty() }.getOrDefault("")

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { artist = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.trim()?.takeIf { it.isNotBlank() }?.let { album = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.takeIf { it > 0L }?.let { durationMs = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toIntOrNull()?.takeIf { it > 0 }?.let { bitrateKbps = it / 1000 }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                ?.toIntOrNull()?.takeIf { it > 0 }?.let { sampleRateHz = it }
            if (mimeType.isBlank()) {
                mimeType = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            }
        } catch (_: Throwable) {
            // Keep safe filename-derived fallback metadata if the file uses a custom container (e.g. DSF/DFF)
        } finally {
            runCatching { retriever.release() }
        }

        val ext = (displayName ?: uri.lastPathSegment.orEmpty())
            .substringAfterLast('.', "")
            .uppercase()
        val codec = ext.ifBlank {
            mimeType.substringAfter('/', "").uppercase()
        }
        // Negative deterministic ID prevents any collision with Room auto-generated positive track IDs
        val syntheticId = -(abs(uri.toString().hashCode().toLong()) + 10_000L)

        return TrackEntity(
            id = syntheticId,
            contentUri = uri.toString(),
            filePath = if (scheme == "file") uri.path.orEmpty() else "",
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            codec = codec,
            container = ext,
            bitrateKbps = bitrateKbps,
            sampleRateHz = sampleRateHz,
            fileSizeBytes = fileSize
        )
    }
}
