package com.vinchord.player.cloud

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.abs

object CloudTrackHelper {
    fun isCloudTrack(track: TrackEntity): Boolean {
        if (track.id < 0L) return true
        val uri = track.contentUri
        if (uri.startsWith("http://", ignoreCase = true) || uri.startsWith("https://", ignoreCase = true)) {
            return true
        }
        val fp = track.folderPath
        return fp.startsWith("Cloud ·") || fp.startsWith("Jellyfin ·") || fp.startsWith("WebDAV ·")
    }

    fun serverNameFor(track: TrackEntity): String {
        val fp = track.folderPath
        return when {
            fp.startsWith("Cloud · ") -> fp.removePrefix("Cloud · ").trim()
            fp.startsWith("Jellyfin · ") -> fp.removePrefix("Jellyfin · ").trim()
            fp.startsWith("WebDAV · ") -> fp.removePrefix("WebDAV · ").trim()
            else -> "Cloud Server"
        }.ifBlank { "Cloud Server" }
    }

    fun protocolBadgeFor(track: TrackEntity): String {
        val fp = track.folderPath
        return when {
            fp.startsWith("Jellyfin ·") -> "Jellyfin"
            fp.startsWith("WebDAV ·") -> "WebDAV"
            fp.startsWith("Cloud ·") -> "Subsonic"
            else -> "Cloud"
        }
    }

    fun isNetworkConnected(context: Context): Boolean {
        return runCatching {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        }.getOrDefault(true)
    }

    /**
     * Returns true if the track can currently be played:
     * - Local tracks: always playable.
     * - Cloud tracks downloaded/cached offline: always playable (ungreyed even when cloud is disconnected).
     * - Uncached cloud tracks: playable only when network is available and the track's server is enabled.
     */
    fun isTrackPlayable(
        track: TrackEntity,
        enabledServerNames: Set<String>,
        downloadedIds: Set<Long>,
        isNetworkAvailable: Boolean = true
    ): Boolean {
        if (!isCloudTrack(track)) return true
        if (track.id in downloadedIds) return true
        if (!isNetworkAvailable) return false
        if (enabledServerNames.isEmpty()) return false
        val srvName = serverNameFor(track)
        return enabledServerNames.any { it.equals(srvName, ignoreCase = true) }
    }

    fun filterPlayableQueue(
        tracks: List<TrackEntity>,
        startIndex: Int,
        enabledServerNames: Set<String>,
        downloadedIds: Set<Long>,
        isNetworkAvailable: Boolean = true
    ): Pair<List<TrackEntity>, Int>? {
        val targetTrack = tracks.getOrNull(startIndex)
        val playable = tracks.filter {
            isTrackPlayable(it, enabledServerNames, downloadedIds, isNetworkAvailable)
        }
        if (playable.isEmpty()) return null
        val mappedIdx = if (targetTrack != null) {
            playable.indexOfFirst { it.id == targetTrack.id }.coerceAtLeast(0)
        } else 0
        return playable to mappedIdx
    }
}

data class CloudCacheStats(
    val cachedTrackCount: Int,
    val totalBytes: Long
) {
    val formattedSize: String
        get() = formatBytes(totalBytes)

    companion object {
        fun formatBytes(bytes: Long): String {
            val safe = bytes.coerceAtLeast(0L)
            return when {
                safe < 1024L -> "$safe B"
                safe < 1024L * 1024L -> "${safe / 1024L} KB"
                safe < 1024L * 1024L * 1024L -> String.format("%.1f MB", safe / (1024.0 * 1024.0))
                else -> String.format("%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            }
        }
    }
}

class CloudOfflineCache(context: Context) {
    private val appContext = context.applicationContext
    private val cacheDir = File(appContext.filesDir, "cloud_offline").apply { mkdirs() }

    private val _downloadedIds = MutableStateFlow<Set<Long>>(scanExistingIds())
    val downloadedIds: StateFlow<Set<Long>> = _downloadedIds.asStateFlow()

    private val _downloadingIds = MutableStateFlow<Set<Long>>(emptySet())
    val downloadingIds: StateFlow<Set<Long>> = _downloadingIds.asStateFlow()

    private fun scanExistingIds(): Set<Long> {
        val files = cacheDir.listFiles() ?: return emptySet()
        return files.mapNotNull { file ->
            val name = file.name
            if (!name.startsWith("track_") || name.endsWith(".part") || file.length() <= 0L) return@mapNotNull null
            val numStr = name.removePrefix("track_").substringBefore('.')
            numStr.toLongOrNull()?.let { -abs(it) }
        }.toSet()
    }

    fun localFileFor(trackId: Long): File? {
        val prefix = "track_${abs(trackId)}."
        return cacheDir.listFiles()?.firstOrNull {
            it.name.startsWith(prefix) && !it.name.endsWith(".part") && it.length() > 0L
        }
    }

    fun isDownloaded(trackId: Long): Boolean = localFileFor(trackId) != null

    fun resolvePlayableTrack(track: TrackEntity): TrackEntity {
        val cached = localFileFor(track.id) ?: return track
        repairZeroFlacTotalSamplesIfNeeded(cached, track.durationMs)
        return track.copy(contentUri = Uri.fromFile(cached).toString())
    }

    /**
     * Subsonic/Jellyfin/FFmpeg streamed FLACs can arrive with STREAMINFO.totalSamples == 0,
     * which causes Media3's FlacExtractor to treat the local file as Unseekable (every seek
     * resets to 0:00). Patching only the 36-bit totalSamples field when it is literally 0
     * restores exact frame-accurate seeking on already-downloaded FLAC files.
     */
    private fun repairZeroFlacTotalSamplesIfNeeded(file: File, durationMs: Long) {
        if (durationMs <= 0L || !file.canWrite() || file.length() < 42L) return
        runCatching {
            RandomAccessFile(file, "rw").use { raf ->
                val header = ByteArray(26)
                if (raf.read(header) != 26) return
                // Verify "fLaC" magic + STREAMINFO block type (0)
                if (header[0] != 'f'.code.toByte() || header[1] != 'L'.code.toByte() ||
                    header[2] != 'a'.code.toByte() || header[3] != 'C'.code.toByte()
                ) return
                val blockType = header[4].toInt() and 0x7F
                if (blockType != 0) return

                // Bytes 18..25: 20-bit sampleRate | 3-bit channels-1 | 5-bit bps-1 | 36-bit totalSamples
                val b18 = header[18].toInt() and 0xFF
                val b19 = header[19].toInt() and 0xFF
                val b20 = header[20].toInt() and 0xFF
                val b21 = header[21].toInt() and 0xFF
                val sampleRate = (b18 shl 12) or (b19 shl 4) or (b20 ushr 4)
                if (sampleRate <= 0) return

                val existingTotalSamples =
                    ((b21.toLong() and 0x0FL) shl 32) or
                    ((header[22].toLong() and 0xFFL) shl 24) or
                    ((header[23].toLong() and 0xFFL) shl 16) or
                    ((header[24].toLong() and 0xFFL) shl 8) or
                    (header[25].toLong() and 0xFFL)
                if (existingTotalSamples > 0L) return

                val computedSamples = ((durationMs.toDouble() / 1000.0) * sampleRate.toDouble())
                    .toLong()
                    .coerceIn(1L, (1L shl 36) - 1L)
                header[21] = ((b21 and 0xF0) or ((computedSamples ushr 32).toInt() and 0x0F)).toByte()
                header[22] = ((computedSamples ushr 24) and 0xFFL).toByte()
                header[23] = ((computedSamples ushr 16) and 0xFFL).toByte()
                header[24] = ((computedSamples ushr 8) and 0xFFL).toByte()
                header[25] = (computedSamples and 0xFFL).toByte()
                raf.seek(21L)
                raf.write(header, 21, 5)
            }
        }
    }

    private fun buildPreferredDownloadUrls(streamUrl: String): List<String> {
        if (!streamUrl.contains("/rest/stream")) return listOf(streamUrl)
        val uri = runCatching { Uri.parse(streamUrl) }.getOrNull() ?: return listOf(streamUrl)
        val builder = uri.buildUpon().path(uri.path?.replace("/rest/stream", "/rest/download")).clearQuery()
        uri.queryParameterNames.forEach { key ->
            if (key != "maxBitRate" && key != "format") {
                uri.getQueryParameter(key)?.let { value -> builder.appendQueryParameter(key, value) }
            }
        }
        val downloadUrl = builder.build().toString()
        return if (downloadUrl != streamUrl) listOf(downloadUrl, streamUrl) else listOf(streamUrl)
    }

    suspend fun downloadTrack(
        track: TrackEntity,
        cloudMusicManager: CloudMusicManager
    ): Result<File> = withContext(Dispatchers.IO) {
        val urlStr = track.contentUri
        if (!urlStr.startsWith("http://", ignoreCase = true) && !urlStr.startsWith("https://", ignoreCase = true)) {
            val existing = localFileFor(track.id)
            return@withContext if (existing != null) Result.success(existing)
            else Result.failure(IllegalArgumentException("Track does not have a remote cloud URL"))
        }

        _downloadingIds.update { it + track.id }
        try {
            val ext = track.container.lowercase().ifBlank { track.codec.lowercase() }
                .replace(Regex("[^a-z0-9]"), "")
                .ifBlank { "audio" }
            val finalFile = File(cacheDir, "track_${abs(track.id)}.$ext")
            val partFile = File(cacheDir, "track_${abs(track.id)}.$ext.part")

            val candidateUrls = buildPreferredDownloadUrls(urlStr)
            var lastErrorCode = -1
            var downloadedOk = false
            for (candidateUrl in candidateUrls) {
                val conn = (URL(candidateUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 60_000
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "VinChord/1.0")
                    cloudMusicManager.resolveAuthHeadersForUrl(candidateUrl).forEach { (k, v) ->
                        setRequestProperty(k, v)
                    }
                }
                try {
                    val code = conn.responseCode
                    if (code !in 200..299) {
                        lastErrorCode = code
                        continue
                    }
                    conn.inputStream.use { input ->
                        FileOutputStream(partFile).use { output ->
                            input.copyTo(output, bufferSize = 32 * 1024)
                        }
                    }
                    downloadedOk = true
                    break
                } finally {
                    conn.disconnect()
                }
            }
            if (!downloadedOk) {
                return@withContext Result.failure(IllegalStateException("HTTP $lastErrorCode downloading ${track.title}"))
            }
            if (finalFile.exists()) finalFile.delete()
            if (!partFile.renameTo(finalFile)) {
                partFile.copyTo(finalFile, overwrite = true)
                partFile.delete()
            }
            repairZeroFlacTotalSamplesIfNeeded(finalFile, track.durationMs)
            runCatching { exportToPublicDownloads(track, finalFile, ext) }
            _downloadedIds.update { it + track.id }
            Result.success(finalFile)
        } catch (t: Throwable) {
            runCatching {
                cacheDir.listFiles()?.filter { it.name.startsWith("track_${abs(track.id)}.") && it.name.endsWith(".part") }?.forEach { it.delete() }
            }
            Result.failure(t)
        } finally {
            _downloadingIds.update { it - track.id }
        }
    }

    fun getCacheStats(): CloudCacheStats {
        val files = cacheDir.listFiles()?.filter { it.isFile && !it.name.endsWith(".part") }.orEmpty()
        val total = files.sumOf { it.length().coerceAtLeast(0L) }
        return CloudCacheStats(cachedTrackCount = files.size, totalBytes = total)
    }

    fun clearAllDownloads(): Int {
        var removed = 0
        cacheDir.listFiles()?.forEach { f ->
            if (f.isFile && f.delete()) removed++
        }
        _downloadedIds.value = emptySet()
        return removed
    }

    fun removeDownload(trackId: Long): Boolean {
        val file = localFileFor(trackId) ?: return false
        val deleted = file.delete()
        if (deleted) {
            _downloadedIds.update { it - trackId }
        }
        return deleted
    }

    private fun exportToPublicDownloads(track: TrackEntity, sourceFile: File, ext: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cloudFolder = extractCloudFolderName(track)
        val safeArtist = sanitizeFileName(track.artist.ifBlank { "Unknown Artist" })
        val safeTitle = sanitizeFileName(track.title.ifBlank { "Track_${abs(track.id)}" })
        val displayName = "$safeArtist - $safeTitle.$ext"
        val relativePath = "${Environment.DIRECTORY_DOWNLOADS}/$cloudFolder"
        val mimeType = when (ext.lowercase()) {
            "flac" -> "audio/flac"
            "mp3" -> "audio/mpeg"
            "m4a", "aac", "alac" -> "audio/mp4"
            "opus", "ogg" -> "audio/ogg"
            "wav" -> "audio/wav"
            else -> "audio/*"
        }
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, relativePath)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val resolver = appContext.contentResolver
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
        try {
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { inp -> inp.copyTo(out, bufferSize = 32 * 1024) }
            }
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (_: Exception) {
            runCatching { resolver.delete(uri, null, null) }
        }
    }

    private fun extractCloudFolderName(track: TrackEntity): String {
        val fromHelper = CloudTrackHelper.serverNameFor(track)
        val raw = if (fromHelper != "Cloud Server") fromHelper else {
            track.folderPath.removePrefix("cloud://").substringBefore('/').trim()
        }
        val cleaned = sanitizeFileName(raw)
        return cleaned.ifBlank { "VinChord Cloud" }
    }

    private fun sanitizeFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().take(64)
    }
}
