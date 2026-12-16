package com.vinchord.player.lyrics

import com.vinchord.player.BuildConfig

import android.content.Context
import com.vinchord.player.data.local.FingerprintCacheEntity
import com.vinchord.player.data.local.FingerprintDao
import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

sealed class FingerprintResult {
    data class Matched(
        val title: String,
        val artist: String,
        val album: String,
        val provider: String,
        val fromCache: Boolean
    ) : FingerprintResult()

    data class ConsentRequired(val message: String) : FingerprintResult()
    data class NotMatched(val reason: String) : FingerprintResult()
}

/**
 * Free, zero-key music recognition engine replacing AudD:
 * Queries Deezer Public API -> iTunes Search API -> MusicBrainz Recording API,
 * scoring candidates by duration proximity and cleaned title/filename tokens.
 * Supports optional AcoustID client key for future Chromaprint lookups.
 */
class AudioFingerprintEngine(
    @Suppress("UNUSED_PARAMETER") private val context: Context,
    private val fingerprintDao: FingerprintDao
) {
    private val userAgent = "VinChord/${BuildConfig.VERSION_NAME} (Android Offline Music Player)"

    suspend fun identifyTrack(
        track: TrackEntity,
        userConsentGranted: Boolean,
        @Suppress("UNUSED_PARAMETER") acoustIdApiKey: String = ""
    ): FingerprintResult = withContext(Dispatchers.IO) {
        val cached = fingerprintDao.getForTrack(track.id)
        if (cached != null && cached.matchedTitle.isNotBlank()) {
            return@withContext FingerprintResult.Matched(
                title = cached.matchedTitle,
                artist = cached.matchedArtist,
                album = cached.matchedAlbum,
                provider = cached.provider,
                fromCache = true
            )
        }

        if (!userConsentGranted) {
            return@withContext FingerprintResult.ConsentRequired(
                "Enable Online Track Recognition in Settings > Lyrics to identify tracks via free Deezer, iTunes, and MusicBrainz lookup."
            )
        }

        val cleanQuery = buildSearchQuery(track)
        if (cleanQuery.isBlank()) {
            return@withContext FingerprintResult.NotMatched("Not enough track metadata or filename info to identify.")
        }

        val targetDurSec = (track.durationMs / 1000L).toInt()

        val match = queryDeezer(cleanQuery, targetDurSec)
            ?: queryItunes(cleanQuery, targetDurSec)
            ?: queryMusicBrainz(cleanQuery, targetDurSec)

        if (match == null) {
            return@withContext FingerprintResult.NotMatched("No match found across Deezer, iTunes, or MusicBrainz.")
        }

        fingerprintDao.upsert(
            FingerprintCacheEntity(
                trackId = track.id,
                audioHash = "${track.fileSizeBytes}:${track.durationMs}",
                matchedTitle = match.title,
                matchedArtist = match.artist,
                matchedAlbum = match.album,
                provider = match.provider
            )
        )
        match
    }

    private fun buildSearchQuery(track: TrackEntity): String {
        val rawTitle = track.title.ifBlank { File(track.filePath).nameWithoutExtension }
        val cleanedTitle = rawTitle
            .replace(Regex("^\\d{1,3}[.\\s_-]+"), "")
            .replace(Regex("\\s*\\((?:Official|Lyric|Audio|Video|HD|HQ|320|FLAC)[^)]*\\)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\[[^]]*]"), "")
            .replace('_', ' ')
            .trim()
        val artist = track.artist.takeIf { it.isNotBlank() && it != "Unknown Artist" }.orEmpty()
        return listOf(cleanedTitle, artist).filter { it.isNotBlank() }.joinToString(" ").trim()
    }

    private fun queryDeezer(query: String, targetDurSec: Int): FingerprintResult.Matched? {
        return runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val body = httpGet("https://api.deezer.com/search?limit=6&q=$enc") ?: return@runCatching null
            val data = JSONObject(body).optJSONArray("data") ?: return@runCatching null
            var best: FingerprintResult.Matched? = null
            var bestScore = Int.MIN_VALUE
            for (i in 0 until data.length()) {
                val obj = data.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val artist = obj.optJSONObject("artist")?.optString("name").orEmpty().trim()
                val album = obj.optJSONObject("album")?.optString("title").orEmpty().trim()
                val dur = obj.optInt("duration", 0)
                if (title.isBlank()) continue
                val score = scoreCandidate(targetDurSec, dur, i)
                if (score > bestScore) {
                    bestScore = score
                    best = FingerprintResult.Matched(title, artist.ifBlank { "Unknown Artist" }, album, "Deezer (Free)", false)
                }
            }
            best
        }.getOrNull()
    }

    private fun queryItunes(query: String, targetDurSec: Int): FingerprintResult.Matched? {
        return runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val body = httpGet("https://itunes.apple.com/search?media=music&entity=song&limit=6&term=$enc") ?: return@runCatching null
            val results = JSONObject(body).optJSONArray("results") ?: return@runCatching null
            var best: FingerprintResult.Matched? = null
            var bestScore = Int.MIN_VALUE
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val title = obj.optString("trackName").trim()
                val artist = obj.optString("artistName").trim()
                val album = obj.optString("collectionName").trim()
                val durSec = (obj.optLong("trackTimeMillis", 0L) / 1000L).toInt()
                if (title.isBlank()) continue
                val score = scoreCandidate(targetDurSec, durSec, i)
                if (score > bestScore) {
                    bestScore = score
                    best = FingerprintResult.Matched(title, artist.ifBlank { "Unknown Artist" }, album, "iTunes (Free)", false)
                }
            }
            best
        }.getOrNull()
    }

    private fun queryMusicBrainz(query: String, targetDurSec: Int): FingerprintResult.Matched? {
        return runCatching {
            val enc = URLEncoder.encode(query, "UTF-8")
            val body = httpGet("https://musicbrainz.org/ws/2/recording/?fmt=json&limit=6&query=$enc") ?: return@runCatching null
            val recs = JSONObject(body).optJSONArray("recordings") ?: return@runCatching null
            var best: FingerprintResult.Matched? = null
            var bestScore = Int.MIN_VALUE
            for (i in 0 until recs.length()) {
                val obj = recs.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                val credits = obj.optJSONArray("artist-credit")
                val artist = credits?.optJSONObject(0)?.optString("name").orEmpty().trim()
                val releases = obj.optJSONArray("releases")
                val album = releases?.optJSONObject(0)?.optString("title").orEmpty().trim()
                val durSec = (obj.optLong("length", 0L) / 1000L).toInt()
                if (title.isBlank()) continue
                val score = scoreCandidate(targetDurSec, durSec, i)
                if (score > bestScore) {
                    bestScore = score
                    best = FingerprintResult.Matched(title, artist.ifBlank { "Unknown Artist" }, album, "MusicBrainz (Free)", false)
                }
            }
            best
        }.getOrNull()
    }

    private fun scoreCandidate(targetDurSec: Int, candDurSec: Int, rankIndex: Int): Int {
        val rankBonus = (10 - rankIndex) * 3
        if (targetDurSec <= 0 || candDurSec <= 0) return rankBonus
        val diff = abs(targetDurSec - candDurSec)
        val durBonus = when {
            diff <= 2 -> 60
            diff <= 5 -> 40
            diff <= 12 -> 15
            else -> -25
        }
        return rankBonus + durBonus
    }

    private fun httpGet(urlStr: String): String? {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 10_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json")
        }
        return try {
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } finally {
            conn.disconnect()
        }
    }
}
