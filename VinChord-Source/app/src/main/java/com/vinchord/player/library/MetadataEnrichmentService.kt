package com.vinchord.player.library

import com.vinchord.player.BuildConfig

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class OnlineMetadataCandidate(
    val recordingId: String,
    val title: String,
    val artist: String,
    val album: String,
    val releaseDate: String,
    val releaseId: String,
    val coverArtUrl: String,
    val genre: String = "",
    val trackNumber: Int = 0,
    val source: String = "MusicBrainz"
)

class MetadataEnrichmentService {

    suspend fun searchAll(title: String, artist: String): List<OnlineMetadataCandidate> = withContext(Dispatchers.IO) {
        if (title.isBlank() && artist.isBlank()) return@withContext emptyList()
        coroutineScope {
            val itunesJob = async { runCatching { searchItunes(title, artist) }.getOrDefault(emptyList()) }
            val deezerJob = async { runCatching { searchDeezer(title, artist) }.getOrDefault(emptyList()) }
            val mbJob = async { runCatching { searchMusicBrainz(title, artist) }.getOrDefault(emptyList()) }
            val combined = itunesJob.await() + deezerJob.await() + mbJob.await()
            combined.distinctBy { "${it.title.lowercase()}|${it.artist.lowercase()}|${it.album.lowercase()}|${it.coverArtUrl}" }
        }
    }

    suspend fun searchItunes(title: String, artist: String): List<OnlineMetadataCandidate> = withContext(Dispatchers.IO) {
        val rawTerm = listOf(title, if (artist != "Unknown Artist") artist else "")
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (rawTerm.isBlank()) return@withContext emptyList()
        runCatching {
            val encoded = URLEncoder.encode(rawTerm, "UTF-8")
            val url = URL("https://itunes.apple.com/search?term=$encoded&entity=song&limit=8")
            val body = httpGet(url) ?: return@withContext emptyList()
            val root = JSONObject(body)
            val results = root.optJSONArray("results") ?: return@withContext emptyList()
            val out = mutableListOf<OnlineMetadataCandidate>()
            for (i in 0 until results.length()) {
                val item = results.getJSONObject(i)
                val art100 = item.optString("artworkUrl100")
                val highResArt = if (art100.isNotBlank()) {
                    art100.replace("100x100bb", "1200x1200bb")
                } else ""
                val releaseDate = item.optString("releaseDate").take(4)
                out.add(
                    OnlineMetadataCandidate(
                        recordingId = "itunes_${item.optLong("trackId")}",
                        title = item.optString("trackName"),
                        artist = item.optString("artistName"),
                        album = item.optString("collectionName"),
                        releaseDate = releaseDate,
                        releaseId = item.optLong("collectionId").toString(),
                        coverArtUrl = highResArt,
                        genre = item.optString("primaryGenreName"),
                        trackNumber = item.optInt("trackNumber", 0),
                        source = "iTunes"
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun searchDeezer(title: String, artist: String): List<OnlineMetadataCandidate> = withContext(Dispatchers.IO) {
        val rawTerm = listOf(title, if (artist != "Unknown Artist") artist else "")
            .filter { it.isNotBlank() }
            .joinToString(" ")
        if (rawTerm.isBlank()) return@withContext emptyList()
        runCatching {
            val encoded = URLEncoder.encode(rawTerm, "UTF-8")
            val url = URL("https://api.deezer.com/search?q=$encoded&limit=8")
            val body = httpGet(url) ?: return@withContext emptyList()
            val root = JSONObject(body)
            val data = root.optJSONArray("data") ?: return@withContext emptyList()
            val out = mutableListOf<OnlineMetadataCandidate>()
            for (i in 0 until data.length()) {
                val item = data.getJSONObject(i)
                val artistObj = item.optJSONObject("artist")
                val albumObj = item.optJSONObject("album")
                val cover = albumObj?.optString("cover_xl").orEmpty()
                    .ifBlank { albumObj?.optString("cover_big").orEmpty() }
                out.add(
                    OnlineMetadataCandidate(
                        recordingId = "deezer_${item.optLong("id")}",
                        title = item.optString("title"),
                        artist = artistObj?.optString("name").orEmpty(),
                        album = albumObj?.optString("title").orEmpty(),
                        releaseDate = "",
                        releaseId = albumObj?.optLong("id")?.toString().orEmpty(),
                        coverArtUrl = cover,
                        trackNumber = item.optInt("track_position", 0),
                        source = "Deezer"
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun searchMusicBrainz(title: String, artist: String): List<OnlineMetadataCandidate> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        runCatching {
            val queryParts = buildString {
                append("recording:\"").append(title.replace("\"", "")).append("\"")
                if (artist.isNotBlank() && artist != "Unknown Artist") {
                    append(" AND artist:\"").append(artist.replace("\"", "")).append("\"")
                }
            }
            val encoded = URLEncoder.encode(queryParts, "UTF-8")
            val url = URL("https://musicbrainz.org/ws/2/recording/?query=$encoded&fmt=json&limit=5")
            val body = httpGet(url) ?: return@withContext emptyList()

            val root = JSONObject(body)
            val recordings = root.optJSONArray("recordings") ?: return@withContext emptyList()
            val out = mutableListOf<OnlineMetadataCandidate>()
            for (i in 0 until recordings.length()) {
                val rec = recordings.getJSONObject(i)
                val recId = rec.optString("id")
                val recTitle = rec.optString("title")
                val credits = rec.optJSONArray("artist-credit")
                val recArtist = if (credits != null && credits.length() > 0) {
                    credits.getJSONObject(0).optString("name")
                } else {
                    artist
                }
                val releases = rec.optJSONArray("releases")
                val firstRelease = if (releases != null && releases.length() > 0) releases.getJSONObject(0) else null
                val releaseId = firstRelease?.optString("id").orEmpty()
                val releaseTitle = firstRelease?.optString("title").orEmpty()
                val releaseDate = firstRelease?.optString("date").orEmpty().take(4)
                val coverUrl = if (releaseId.isNotBlank()) {
                    "https://coverartarchive.org/release/$releaseId/front-1200"
                } else ""
                out.add(
                    OnlineMetadataCandidate(
                        recordingId = recId,
                        title = recTitle,
                        artist = recArtist,
                        album = releaseTitle,
                        releaseDate = releaseDate,
                        releaseId = releaseId,
                        coverArtUrl = coverUrl,
                        source = "MusicBrainz"
                    )
                )
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun downloadArtworkBytes(imageUrl: String): ByteArray? = withContext(Dispatchers.IO) {
        if (imageUrl.isBlank()) return@withContext null
        runCatching {
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 10_000
                readTimeout = 12_000
                setRequestProperty("User-Agent", "VinChord/${BuildConfig.VERSION_NAME} (https://github.com/ggpandas-netizen/VinChord; Vinchord.official@gmail.com)")
            }
            try {
                if (conn.responseCode !in 200..299) return@withContext null
                conn.inputStream.use { it.readBytes() }
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun httpGet(url: URL): String? {
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = true
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "VinChord/${BuildConfig.VERSION_NAME} (https://github.com/ggpandas-netizen/VinChord; Vinchord.official@gmail.com)")
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
