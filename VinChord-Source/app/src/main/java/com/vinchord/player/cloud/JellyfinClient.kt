package com.vinchord.player.cloud

import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/**
 * Clean-room, zero-SDK Jellyfin Music REST client.
 * Authenticates via /Users/AuthenticateByName, caches AccessToken + UserId,
 * and streams untouched lossless audio via /Audio/{id}/stream?static=true.
 */
object JellyfinClient {

    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 14_000
    private const val AUTH_HEADER_BASE =
        "MediaBrowser Client=\"VinChord\", Device=\"Android\", DeviceId=\"vinchord-android\", Version=\"1.0.0\""

    private fun enc(v: String): String = URLEncoder.encode(v, "UTF-8")

    private fun authHeader(token: String = ""): String =
        if (token.isNotBlank()) "$AUTH_HEADER_BASE, Token=\"$token\"" else AUTH_HEADER_BASE

    fun buildArtworkUrl(server: CloudServerConfig, itemId: String, token: String, maxWidth: Int = 512): String {
        if (itemId.isBlank()) return ""
        val tParam = if (token.isNotBlank()) "&api_key=${enc(token)}" else ""
        return "${server.normalizedBaseUrl()}/Items/${enc(itemId)}/Images/Primary?maxWidth=$maxWidth&quality=90$tParam"
    }

    fun buildStreamUrl(
        server: CloudServerConfig,
        itemId: String,
        token: String,
        maxBitrateKbps: Int = 0
    ): String {
        val base = server.normalizedBaseUrl()
        val keyParam = if (token.isNotBlank()) "&api_key=${enc(token)}" else ""
        return if (maxBitrateKbps <= 0) {
            "$base/Audio/${enc(itemId)}/stream?static=true$keyParam"
        } else {
            val bps = maxBitrateKbps * 1000
            "$base/Audio/${enc(itemId)}/universal?userId=${enc(server.userId)}&deviceId=vinchord-android&container=opus,mp3,aac&audioCodec=opus&maxStreamingBitrate=$bps$keyParam"
        }
    }

    private suspend fun authenticate(server: CloudServerConfig): Result<Pair<String, String>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url = "${server.normalizedBaseUrl()}/Users/AuthenticateByName"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    doOutput = true
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("X-Emby-Authorization", authHeader())
                }
                try {
                    val payload = JSONObject().apply {
                        put("Username", server.username)
                        put("Pw", server.password)
                    }.toString()
                    OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload) }
                    val code = conn.responseCode
                    val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                    val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                    if (code !in 200..299) {
                        error("Jellyfin auth failed (HTTP $code)")
                    }
                    val root = JSONObject(body)
                    val token = root.optString("AccessToken")
                    val userId = root.optJSONObject("User")?.optString("Id").orEmpty()
                    if (token.isBlank() || userId.isBlank()) {
                        error("Invalid Jellyfin authentication response")
                    }
                    Pair(token, userId)
                } finally {
                    conn.disconnect()
                }
            }
        }

    private suspend fun resolveSession(server: CloudServerConfig): Result<Pair<String, String>> {
        if (server.authToken.isNotBlank() && server.userId.isNotBlank()) {
            return Result.success(Pair(server.authToken, server.userId))
        }
        return authenticate(server)
    }

    private suspend fun getJson(urlString: String, token: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Emby-Authorization", authHeader(token))
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.use { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() }.orEmpty()
                if (code !in 200..299) {
                    error("HTTP $code from Jellyfin")
                }
                JSONObject(body)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun ping(server: CloudServerConfig): CloudConnectionResult {
        val authRes = authenticate(server)
        val (token, userId) = authRes.getOrElse { err ->
            return CloudConnectionResult(false, err.message ?: "Jellyfin login failed")
        }
        val sysInfo = getJson("${server.normalizedBaseUrl()}/System/Info", token).getOrNull()
        val version = sysInfo?.optString("Version").orEmpty()
        val serverName = sysInfo?.optString("ServerName").orEmpty().ifBlank { "Jellyfin" }
        val albumsUrl = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items?IncludeItemTypes=MusicAlbum&Recursive=true&Limit=1"
        val albumCount = getJson(albumsUrl, token).getOrNull()?.optInt("TotalRecordCount", 0) ?: 0
        val verLabel = listOf(serverName, version).filter { it.isNotBlank() }.joinToString(" ")
        return CloudConnectionResult(
            success = true,
            message = "Connected · $verLabel · $albumCount albums",
            serverVersion = verLabel,
            albumCount = albumCount,
            authToken = token,
            userId = userId
        )
    }

    suspend fun getAllSongs(
        server: CloudServerConfig,
        maxBitrateKbps: Int = 0,
        offset: Int = 0,
        limit: Int = 500
    ): Result<List<TrackEntity>> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val url = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items" +
            "?IncludeItemTypes=Audio&Recursive=true&SortBy=SortName&SortOrder=Ascending" +
            "&Fields=MediaSources,Genres,AlbumArtist&StartIndex=$offset&Limit=$limit"
        return getJson(url, token).map { root ->
            parseTracks(server.copy(authToken = token, userId = userId), root.optJSONArray("Items") ?: JSONArray(), token, maxBitrateKbps)
        }
    }

    suspend fun getAlbums(
        server: CloudServerConfig,
        offset: Int = 0,
        limit: Int = 500
    ): Result<List<CloudAlbum>> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val url = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items" +
            "?IncludeItemTypes=MusicAlbum&Recursive=true&SortBy=SortName&SortOrder=Ascending" +
            "&StartIndex=$offset&Limit=$limit"
        return getJson(url, token).map { root ->
            parseAlbums(server, root.optJSONArray("Items") ?: JSONArray(), token)
        }
    }

    suspend fun getArtists(server: CloudServerConfig): Result<List<CloudArtist>> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val url = "${server.normalizedBaseUrl()}/Artists/AlbumArtists?UserId=${enc(userId)}&SortBy=SortName&Limit=500"
        return getJson(url, token).map { root ->
            val arr = root.optJSONArray("Items") ?: JSONArray()
            val out = ArrayList<CloudArtist>(arr.length())
            for (i in 0 until arr.length()) {
                val a = arr.optJSONObject(i) ?: continue
                val id = a.optString("Id")
                val name = a.optString("Name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    out.add(
                        CloudArtist(
                            id = id,
                            serverId = server.id,
                            name = name,
                            albumCount = a.optInt("AlbumCount", 0),
                            artworkUrl = buildArtworkUrl(server, id, token)
                        )
                    )
                }
            }
            out
        }
    }

    suspend fun getArtistAlbums(server: CloudServerConfig, artistId: String): Result<List<CloudAlbum>> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val url = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items" +
            "?IncludeItemTypes=MusicAlbum&Recursive=true&AlbumArtistIds=${enc(artistId)}&SortBy=ProductionYear,SortName&Limit=200"
        return getJson(url, token).map { root ->
            parseAlbums(server, root.optJSONArray("Items") ?: JSONArray(), token)
        }
    }

    suspend fun getAlbumTracks(
        server: CloudServerConfig,
        albumId: String,
        maxBitrateKbps: Int = 0
    ): Result<List<TrackEntity>> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val url = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items" +
            "?ParentId=${enc(albumId)}&IncludeItemTypes=Audio&SortBy=ParentIndexNumber,IndexNumber,SortName" +
            "&Fields=MediaSources,Genres,AlbumArtist&Limit=500"
        return getJson(url, token).map { root ->
            parseTracks(server.copy(authToken = token, userId = userId), root.optJSONArray("Items") ?: JSONArray(), token, maxBitrateKbps)
        }
    }

    suspend fun getPlaylists(server: CloudServerConfig): Result<List<CloudPlaylist>> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val url = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items?IncludeItemTypes=Playlist&Recursive=true&SortBy=SortName&Limit=200"
        return getJson(url, token).map { root ->
            val arr = root.optJSONArray("Items") ?: JSONArray()
            val out = ArrayList<CloudPlaylist>(arr.length())
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val id = p.optString("Id")
                val name = p.optString("Name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    out.add(
                        CloudPlaylist(
                            id = id,
                            serverId = server.id,
                            name = name,
                            songCount = p.optInt("ChildCount", 0),
                            durationSec = (p.optLong("RunTimeTicks", 0L) / 10_000_000L).toInt(),
                            artworkUrl = buildArtworkUrl(server, id, token)
                        )
                    )
                }
            }
            out
        }
    }

    suspend fun getPlaylistTracks(
        server: CloudServerConfig,
        playlistId: String,
        maxBitrateKbps: Int = 0
    ): Result<List<TrackEntity>> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val url = "${server.normalizedBaseUrl()}/Playlists/${enc(playlistId)}/Items" +
            "?UserId=${enc(userId)}&Fields=MediaSources,Genres,AlbumArtist&Limit=500"
        return getJson(url, token).map { root ->
            parseTracks(server.copy(authToken = token, userId = userId), root.optJSONArray("Items") ?: JSONArray(), token, maxBitrateKbps)
        }
    }

    suspend fun search(
        server: CloudServerConfig,
        query: String,
        maxBitrateKbps: Int = 0
    ): Result<CloudSearchResult> {
        val (token, userId) = resolveSession(server).getOrElse { return Result.failure(it) }
        val q = enc(query)
        val albumsUrl = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items?IncludeItemTypes=MusicAlbum&Recursive=true&SearchTerm=$q&Limit=25"
        val songsUrl = "${server.normalizedBaseUrl()}/Users/${enc(userId)}/Items?IncludeItemTypes=Audio&Recursive=true&SearchTerm=$q&Fields=MediaSources,Genres,AlbumArtist&Limit=60"
        val albums = getJson(albumsUrl, token).map { parseAlbums(server, it.optJSONArray("Items") ?: JSONArray(), token) }.getOrDefault(emptyList())
        val tracks = getJson(songsUrl, token).map {
            parseTracks(server.copy(authToken = token, userId = userId), it.optJSONArray("Items") ?: JSONArray(), token, maxBitrateKbps)
        }.getOrDefault(emptyList())
        return Result.success(CloudSearchResult(albums = albums, tracks = tracks))
    }

    private fun parseAlbums(server: CloudServerConfig, arr: JSONArray, token: String): List<CloudAlbum> {
        val out = ArrayList<CloudAlbum>(arr.length())
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val id = a.optString("Id")
            val title = a.optString("Name")
            if (id.isNotBlank() && title.isNotBlank()) {
                out.add(
                    CloudAlbum(
                        id = id,
                        serverId = server.id,
                        title = title,
                        artist = a.optString("AlbumArtist").ifBlank { "Unknown Artist" },
                        year = a.optInt("ProductionYear", 0),
                        songCount = a.optInt("ChildCount", 0),
                        durationSec = (a.optLong("RunTimeTicks", 0L) / 10_000_000L).toInt(),
                        artworkUrl = buildArtworkUrl(server, id, token)
                    )
                )
            }
        }
        return out
    }

    private fun parseTracks(
        server: CloudServerConfig,
        arr: JSONArray,
        token: String,
        maxBitrateKbps: Int
    ): List<TrackEntity> {
        val out = ArrayList<TrackEntity>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val id = s.optString("Id")
            val title = s.optString("Name")
            if (id.isBlank() || title.isBlank()) continue

            val stableHash = abs("jf:${server.id}:$id".hashCode().toLong()) + 5_000_000L
            val cloudTrackId = -stableHash

            val artistsArr = s.optJSONArray("Artists")
            val artist = if (artistsArr != null && artistsArr.length() > 0) {
                artistsArr.optString(0).ifBlank { s.optString("AlbumArtist") }
            } else {
                s.optString("AlbumArtist").ifBlank { "Unknown Artist" }
            }
            val albumId = s.optString("AlbumId").ifBlank { id }
            val durationMs = s.optLong("RunTimeTicks", 0L) / 10_000L

            val src0 = s.optJSONArray("MediaSources")?.optJSONObject(0)
            val container = src0?.optString("Container").orEmpty().uppercase().ifBlank { "STREAM" }
            val bitrateKbps = if (maxBitrateKbps > 0) maxBitrateKbps else (src0?.optInt("Bitrate", 0) ?: 0) / 1000
            val genresArr = s.optJSONArray("Genres")
            val genre = if (genresArr != null && genresArr.length() > 0) genresArr.optString(0) else ""

            out.add(
                TrackEntity(
                    id = cloudTrackId,
                    contentUri = buildStreamUrl(server, id, token, maxBitrateKbps),
                    title = title,
                    artist = artist.ifBlank { "Unknown Artist" },
                    album = s.optString("Album").ifBlank { "Jellyfin Library" },
                    albumArtist = s.optString("AlbumArtist").ifBlank { artist },
                    genre = genre,
                    trackNumber = s.optInt("IndexNumber", i + 1),
                    discNumber = s.optInt("ParentIndexNumber", 1),
                    year = s.optInt("ProductionYear", 0),
                    durationMs = durationMs,
                    bitrateKbps = bitrateKbps,
                    sampleRateHz = 44_100,
                    bitDepth = if (container in setOf("FLAC", "ALAC", "WAV", "DSF")) 24 else 16,
                    codec = container,
                    container = container,
                    artworkUri = buildArtworkUrl(server, albumId, token),
                    folderPath = "Jellyfin · ${server.name}"
                )
            )
        }
        return out
    }
}
