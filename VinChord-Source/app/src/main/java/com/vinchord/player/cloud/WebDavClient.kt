package com.vinchord.player.cloud

import android.util.Base64
import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import kotlin.math.abs

/**
 * Clean-room, zero-SDK WebDAV folder & lossless audio browser.
 * Supports Nextcloud, Synology/QNAP NAS, Koofr, pCloud, InfiniCloud, and any RFC 4918 WebDAV server.
 */
object WebDavClient {

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 14_000

    private val AUDIO_EXTS = setOf("flac", "m4a", "alac", "wav", "dsf", "dff", "mp3", "opus", "ogg", "aac", "aiff", "wv")
    private val COVER_NAMES = setOf("cover.jpg", "cover.jpeg", "cover.png", "folder.jpg", "folder.png", "front.jpg", "front.png")

    fun buildBasicAuthHeader(username: String, password: String): String {
        val raw = "$username:$password".toByteArray(Charsets.UTF_8)
        val encoded = Base64.encodeToString(raw, Base64.NO_WRAP)
        return "Basic $encoded"
    }

    suspend fun ping(server: CloudServerConfig): CloudConnectionResult {
        val res = listFolder(server, server.normalizedBaseUrl())
        return res.fold(
            onSuccess = { listing ->
                CloudConnectionResult(
                    success = true,
                    message = "Connected · WebDAV · ${listing.folders.size} folders, ${listing.tracks.size} audio files",
                    serverVersion = "WebDAV"
                )
            },
            onFailure = { err ->
                CloudConnectionResult(false, err.message ?: "WebDAV connection failed")
            }
        )
    }

    suspend fun listFolder(server: CloudServerConfig, folderUrl: String): Result<CloudFolderListing> =
        withContext(Dispatchers.IO) {
            runCatching {
                val targetUrl = folderUrl.trimEnd('/') + "/"
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "PROPFIND"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Depth", "1")
                    setRequestProperty("Content-Type", "application/xml; charset=utf-8")
                    setRequestProperty("Authorization", buildBasicAuthHeader(server.username, server.password))
                }
                try {
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val xml = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                    if (code !in 200..299) {
                        error("WebDAV PROPFIND failed (HTTP $code)")
                    }
                    parsePropfindXml(server, targetUrl, xml)
                } finally {
                    conn.disconnect()
                }
            }
        }

    internal fun parsePropfindXml(server: CloudServerConfig, currentUrl: String, xml: String): CloudFolderListing {
        val baseUri = URI(currentUrl)
        val origin = "${baseUri.scheme}://${baseUri.authority}"
        val normalizedCurrentPath = baseUri.rawPath.trimEnd('/')

        val responseRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?response\\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?response>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val hrefRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?href\\b[^>]*>(.*?)</(?:[a-zA-Z0-9_-]+:)?href>", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        val collectionRegex = Regex("<(?:[a-zA-Z0-9_-]+:)?collection\\s*/?>", RegexOption.IGNORE_CASE)

        val folders = mutableListOf<CloudFolderItem>()
        val audioEntries = mutableListOf<Pair<String, String>>() // (fullUrl, decodedName)
        var detectedCoverUrl = ""

        for (match in responseRegex.findAll(xml)) {
            val block = match.groupValues[1]
            val rawHref = hrefRegex.find(block)?.groupValues?.get(1)?.trim() ?: continue
            val resolvedUrl = when {
                rawHref.startsWith("http://", ignoreCase = true) || rawHref.startsWith("https://", ignoreCase = true) -> rawHref
                rawHref.startsWith("/") -> origin + rawHref
                else -> currentUrl.trimEnd('/') + "/" + rawHref
            }
            val itemPath = runCatching { URI(resolvedUrl).rawPath.trimEnd('/') }.getOrDefault("")
            if (itemPath == normalizedCurrentPath) continue // skip self directory

            val rawName = itemPath.substringAfterLast('/')
            val decodedName = runCatching { URLDecoder.decode(rawName, "UTF-8") }.getOrDefault(rawName)
            if (decodedName.isBlank()) continue

            val isDir = collectionRegex.containsMatchIn(block) || rawHref.endsWith("/")
            if (isDir) {
                folders.add(CloudFolderItem(pathUrl = resolvedUrl, name = decodedName))
            } else {
                val lower = decodedName.lowercase()
                if (lower in COVER_NAMES && detectedCoverUrl.isEmpty()) {
                    detectedCoverUrl = resolvedUrl
                } else {
                    val ext = lower.substringAfterLast('.', "")
                    if (ext in AUDIO_EXTS) {
                        audioEntries.add(Pair(resolvedUrl, decodedName))
                    }
                }
            }
        }

        val folderLabel = runCatching {
            URLDecoder.decode(normalizedCurrentPath.substringAfterLast('/'), "UTF-8")
        }.getOrDefault("").ifBlank { server.name }

        val tracks = audioEntries.sortedBy { it.second.lowercase() }.mapIndexed { idx, (fileUrl, fileName) ->
            val ext = fileName.substringAfterLast('.', "").uppercase()
            val title = fileName.substringBeforeLast('.')
            val stableHash = abs("dav:${server.id}:$fileUrl".hashCode().toLong()) + 9_000_000L
            TrackEntity(
                id = -stableHash,
                contentUri = fileUrl,
                title = title,
                artist = folderLabel,
                album = folderLabel,
                albumArtist = folderLabel,
                trackNumber = idx + 1,
                codec = ext.ifBlank { "AUDIO" },
                container = ext.ifBlank { "WEBDAV" },
                artworkUri = detectedCoverUrl,
                folderPath = "WebDAV · ${server.name}"
            )
        }

        return CloudFolderListing(
            currentPathUrl = currentUrl,
            folders = folders.sortedBy { it.name.lowercase() },
            tracks = tracks
        )
    }
}
