package com.vinchord.player.cloud

import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import kotlin.math.abs

/**
 * Clean-room, zero-SDK OpenSubsonic / Subsonic 1.16.1 REST client.
 * Compatible with Navidrome, Gonic, Airsonic, Subsonic, Ampache, and Funkwhale.
 * Uses salted MD5 token auth (t = md5(password + salt)) — never sends plaintext passwords in URLs.
 */
object SubsonicClient {

    private const val API_VERSION = "1.16.1"
    private const val CLIENT_NAME = "VinChord"
    private const val CONNECT_TIMEOUT_MS = 8_000
    private const val READ_TIMEOUT_MS = 12_000
    private val secureRandom = SecureRandom()

    private fun generateSalt(): String {
        val bytes = ByteArray(6)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    internal fun md5Hex(input: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun buildEndpointUrl(
        server: CloudServerConfig,
        endpoint: String,
        extraParams: Map<String, String> = emptyMap()
    ): String {
        val salt = generateSalt()
        val token = md5Hex(server.password + salt)
        val sb = StringBuilder(server.normalizedBaseUrl())
            .append("/rest/")
            .append(endpoint)
            .append("?u=").append(enc(server.username))
            .append("&t=").append(token)
            .append("&s=").append(salt)
            .append("&v=").append(API_VERSION)
            .append("&c=").append(CLIENT_NAME)
            .append("&f=json")
        for ((k, v) in extraParams) {
            sb.append('&').append(enc(k)).append('=').append(enc(v))
        }
        return sb.toString()
    }

    fun buildCoverArtUrl(server: CloudServerConfig, coverArtId: String, sizePx: Int = 512): String {
        if (coverArtId.isBlank()) return ""
        return buildEndpointUrl(
            server = server,
            endpoint = "getCoverArt",
            extraParams = mapOf("id" to coverArtId, "size" to sizePx.toString())
        )
    }

    fun buildStreamUrl(
        server: CloudServerConfig,
        songId: String,
        maxBitrateKbps: Int = 0
    ): String {
        val params = mutableMapOf("id" to songId)
        if (maxBitrateKbps <= 0) {
            // Bit-exact original file (FLAC / ALAC / WAV / DSD) with zero server transcoding
            params["format"] = "raw"
        } else {
            params["maxBitRate"] = maxBitrateKbps.toString()
        }
        return buildEndpointUrl(server, "stream", params)
    }

    private suspend fun executeJsonRequest(urlString: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "VinChord/1.0")
            }
            try {
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val body = stream?.use { s ->
                    BufferedReader(InputStreamReader(s, Charsets.UTF_8)).readText()
                }.orEmpty()
                if (code !in 200..299) {
                    error("HTTP $code from server")
                }
                val root = JSONObject(body)
                val resp = root.optJSONObject("subsonic-response")
                    ?: error("Invalid Subsonic JSON response")
                val status = resp.optString("status")
                if (status != "ok") {
                    val errObj = resp.optJSONObject("error")
                    val errMsg = errObj?.optString("message").orEmpty().ifBlank { "Server returned error" }
                    error(errMsg)
                }
                resp
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun ping(server: CloudServerConfig): CloudConnectionResult {
        val pingRes = executeJsonRequest(buildEndpointUrl(server, "ping"))
        val resp = pingRes.getOrElse { err ->
            return CloudConnectionResult(false, err.message ?: "Connection failed")
        }
        val type = resp.optString("type").ifBlank { "OpenSubsonic" }
        val serverVer = resp.optString("serverVersion").ifBlank { resp.optString("version") }
        val versionLabel = listOf(type, serverVer).filter { it.isNotBlank() }.joinToString(" ")

        // Quick album sample count check
        val albums = getAlbums(server, type = "newest", size = 200).getOrDefault(emptyList())
        val countText = if (albums.size >= 200) "200+ albums" else "${albums.size} albums"
        return CloudConnectionResult(
            success = true,
            message = "Connected · $versionLabel · $countText",
            serverVersion = versionLabel,
            albumCount = albums.size
        )
    }

    suspend fun getAllSongs(
        server: CloudServerConfig,
        maxBitrateKbps: Int = 0,
        offset: Int = 0,
        size: Int = 500
    ): Result<List<TrackEntity>> {
        val url = buildEndpointUrl(
            server = server,
            endpoint = "search3",
            extraParams = mapOf(
                "query" to "",
                "artistCount" to "0",
                "albumCount" to "0",
                "songCount" to size.toString(),
                "songOffset" to offset.toString()
            )
        )
        return executeJsonRequest(url).map { resp ->
            val arr = resp.optJSONObject("searchResult3")?.optJSONArray("song") ?: JSONArray()
            parseTracks(server, arr, maxBitrateKbps)
        }
    }

    suspend fun getAlbums(
        server: CloudServerConfig,
        type: String = "newest",
        size: Int = 50,
        offset: Int = 0
    ): Result<List<CloudAlbum>> {
        val url = buildEndpointUrl(
            server = server,
            endpoint = "getAlbumList2",
            extraParams = mapOf("type" to type, "size" to size.toString(), "offset" to offset.toString())
        )
        return executeJsonRequest(url).map { resp ->
            val arr = resp.optJSONObject("albumList2")?.optJSONArray("album") ?: resp.optJSONObject("albumList")?.optJSONArray("album") ?: JSONArray()
            parseAlbums(server, arr)
        }
    }

    suspend fun getArtists(server: CloudServerConfig): Result<List<CloudArtist>> {
        val url = buildEndpointUrl(server, "getArtists")
        return executeJsonRequest(url).map { resp ->
            val indices = resp.optJSONObject("artists")?.optJSONArray("index") ?: JSONArray()
            val out = ArrayList<CloudArtist>()
            for (i in 0 until indices.length()) {
                val idxObj = indices.optJSONObject(i) ?: continue
                val artists = idxObj.optJSONArray("artist") ?: continue
                for (j in 0 until artists.length()) {
                    val a = artists.optJSONObject(j) ?: continue
                    val id = a.optString("id")
                    val name = a.optString("name")
                    if (id.isNotBlank() && name.isNotBlank()) {
                        out.add(
                            CloudArtist(
                                id = id,
                                serverId = server.id,
                                name = name,
                                albumCount = a.optInt("albumCount", 0),
                                artworkUrl = buildCoverArtUrl(server, a.optString("coverArt"))
                            )
                        )
                    }
                }
            }
            out
        }
    }

    suspend fun getArtistAlbums(server: CloudServerConfig, artistId: String): Result<List<CloudAlbum>> {
        val url = buildEndpointUrl(server, "getArtist", mapOf("id" to artistId))
        return executeJsonRequest(url).map { resp ->
            val arr = resp.optJSONObject("artist")?.optJSONArray("album") ?: JSONArray()
            parseAlbums(server, arr)
        }
    }

    suspend fun getAlbumTracks(
        server: CloudServerConfig,
        albumId: String,
        maxBitrateKbps: Int = 0
    ): Result<List<TrackEntity>> {
        val url = buildEndpointUrl(server, "getAlbum", mapOf("id" to albumId))
        return executeJsonRequest(url).map { resp ->
            val arr = resp.optJSONObject("album")?.optJSONArray("song") ?: JSONArray()
            parseTracks(server, arr, maxBitrateKbps)
        }
    }

    suspend fun getPlaylists(server: CloudServerConfig): Result<List<CloudPlaylist>> {
        val url = buildEndpointUrl(server, "getPlaylists")
        return executeJsonRequest(url).map { resp ->
            val arr = resp.optJSONObject("playlists")?.optJSONArray("playlist") ?: JSONArray()
            val out = ArrayList<CloudPlaylist>(arr.length())
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val id = p.optString("id")
                val name = p.optString("name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    out.add(
                        CloudPlaylist(
                            id = id,
                            serverId = server.id,
                            name = name,
                            songCount = p.optInt("songCount", 0),
                            durationSec = p.optInt("duration", 0),
                            artworkUrl = buildCoverArtUrl(server, p.optString("coverArt"))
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
        val url = buildEndpointUrl(server, "getPlaylist", mapOf("id" to playlistId))
        return executeJsonRequest(url).map { resp ->
            val arr = resp.optJSONObject("playlist")?.optJSONArray("entry") ?: JSONArray()
            parseTracks(server, arr, maxBitrateKbps)
        }
    }

    suspend fun search(
        server: CloudServerConfig,
        query: String,
        maxBitrateKbps: Int = 0
    ): Result<CloudSearchResult> {
        val url = buildEndpointUrl(
            server = server,
            endpoint = "search3",
            extraParams = mapOf(
                "query" to query,
                "artistCount" to "15",
                "albumCount" to "20",
                "songCount" to "40"
            )
        )
        return executeJsonRequest(url).map { resp ->
            val sr = resp.optJSONObject("searchResult3")
            val albums = parseAlbums(server, sr?.optJSONArray("album") ?: JSONArray())
            val tracks = parseTracks(server, sr?.optJSONArray("song") ?: JSONArray(), maxBitrateKbps)
            val artistsArr = sr?.optJSONArray("artist") ?: JSONArray()
            val artists = ArrayList<CloudArtist>(artistsArr.length())
            for (i in 0 until artistsArr.length()) {
                val a = artistsArr.optJSONObject(i) ?: continue
                val id = a.optString("id")
                val name = a.optString("name")
                if (id.isNotBlank() && name.isNotBlank()) {
                    artists.add(
                        CloudArtist(
                            id = id,
                            serverId = server.id,
                            name = name,
                            albumCount = a.optInt("albumCount", 0),
                            artworkUrl = buildCoverArtUrl(server, a.optString("coverArt"))
                        )
                    )
                }
            }
            CloudSearchResult(albums = albums, artists = artists, tracks = tracks)
        }
    }

    private fun parseAlbums(server: CloudServerConfig, arr: JSONArray): List<CloudAlbum> {
        val out = ArrayList<CloudAlbum>(arr.length())
        for (i in 0 until arr.length()) {
            val a = arr.optJSONObject(i) ?: continue
            val id = a.optString("id")
            val title = a.optString("name").ifBlank { a.optString("title") }
            if (id.isNotBlank() && title.isNotBlank()) {
                out.add(
                    CloudAlbum(
                        id = id,
                        serverId = server.id,
                        title = title,
                        artist = a.optString("artist").ifBlank { "Unknown Artist" },
                        year = a.optInt("year", 0),
                        songCount = a.optInt("songCount", 0),
                        durationSec = a.optInt("duration", 0),
                        artworkUrl = buildCoverArtUrl(server, a.optString("coverArt"))
                    )
                )
            }
        }
        return out
    }

    private fun parseTracks(
        server: CloudServerConfig,
        arr: JSONArray,
        maxBitrateKbps: Int
    ): List<TrackEntity> {
        val out = ArrayList<TrackEntity>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            val songId = s.optString("id")
            val title = s.optString("title")
            if (songId.isBlank() || title.isBlank()) continue

            // Deterministic negative ID so cloud tracks never collide with Room local track IDs
            val stableHash = abs("${server.id}:$songId".hashCode().toLong()) + 1_000_000L
            val cloudTrackId = -stableHash

            val suffix = s.optString("suffix").lowercase()
            val bitrate = if (maxBitrateKbps > 0) maxBitrateKbps else s.optInt("bitRate", 0)
            val sampleRate = s.optInt("samplingRate", 44_100).coerceAtLeast(0)
            val bitDepth = s.optInt("bitDepth", 16).coerceAtLeast(0)
            val durationMs = s.optLong("duration", 0L) * 1000L
            val coverArtId = s.optString("coverArt")
            val artUrl = buildCoverArtUrl(server, coverArtId)
            val streamUrl = buildStreamUrl(server, songId, maxBitrateKbps)
            val isLossless = maxBitrateKbps <= 0 && suffix in setOf("flac", "wav", "alac", "aiff", "dsf", "dff", "wv", "ape")

            out.add(
                TrackEntity(
                    id = cloudTrackId,
                    contentUri = streamUrl,
                    title = title,
                    artist = s.optString("artist").ifBlank { "Unknown Artist" },
                    album = s.optString("album").ifBlank { "Cloud Library" },
                    albumArtist = s.optString("albumArtist").ifBlank { s.optString("artist") },
                    genre = s.optString("genre"),
                    trackNumber = s.optInt("track", i + 1),
                    discNumber = s.optInt("discNumber", 1),
                    year = s.optInt("year", 0),
                    durationMs = durationMs,
                    bitrateKbps = bitrate,
                    sampleRateHz = sampleRate,
                    bitDepth = bitDepth,
                    codec = suffix.uppercase().ifBlank { "STREAM" },
                    container = suffix.uppercase().ifBlank { "CLOUD" },
                    artworkUri = artUrl,
                    folderPath = "Cloud · ${server.name}"
                )
            )
        }
        return out
    }
}
