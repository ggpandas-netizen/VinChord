package com.vinchord.player.library

import com.vinchord.player.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale

/**
 * Open-source-only artist portrait provider gated by [BuildConfig.ENABLE_OPEN_SOURCE_ARTIST_SCRAPE].
 *
 * Play Store stripping guide:
 * 1. Set `ENABLE_OPEN_SOURCE_ARTIST_SCRAPE` to `false` in `app/build.gradle.kts`.
 * 2. Optionally delete this single file and remove its call in [ArtistEnrichmentRepository].
 *
 * How it works:
 * - Queries the public keyless iTunes Search API for candidate artists matching [artistName].
 * - Verifies artist identity against the user's local track/album titles via iTunes Lookup
 *   so homonym artists never collide.
 * - Reads the verified artist's public Apple Music web page for the high-resolution studio portrait.
 */
object OpenSourceAppleArtistPortraitProvider {

    private const val PORTRAIT_MAX_PX = 1400

    data class ApplePortraitResult(
        val imageUrl: String,
        val sourcePageUrl: String,
        val canonicalName: String,
        val widthPx: Int,
        val heightPx: Int
    )

    suspend fun fetchVerifiedPortrait(
        artistName: String,
        localTrackTitles: Collection<String>,
        localAlbumTitles: Collection<String>
    ): ApplePortraitResult? = withContext(Dispatchers.IO) {
        if (!BuildConfig.ENABLE_OPEN_SOURCE_ARTIST_SCRAPE) return@withContext null
        val targetKey = normalizeIdentityKey(artistName)
        if (targetKey.isEmpty()) return@withContext null

        val localProofs = HashSet<String>().apply {
            localTrackTitles.forEach { normalizeTitleKey(it).takeIf { k -> k.isNotEmpty() }?.let(::add) }
            localAlbumTitles.forEach { normalizeTitleKey(it).takeIf { k -> k.isNotEmpty() }?.let(::add) }
        }
        if (localProofs.isEmpty()) return@withContext null

        runCatching {
            val encoded = URLEncoder.encode(artistName.trim(), "UTF-8")
            val searchBody = httpGet("https://itunes.apple.com/search?term=$encoded&entity=musicArtist&limit=6")
                ?: return@withContext null
            val results = JSONObject(searchBody).optJSONArray("results") ?: return@withContext null

            var verifiedPageUrl: String? = null
            var verifiedCanonicalName: String = artistName.trim()

            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val candidateName = obj.optString("artistName").trim()
                if (normalizeIdentityKey(candidateName) != targetKey) continue
                val artistId = obj.optLong("artistId", -1L)
                if (artistId <= 0L) continue

                if (!sharesCatalogueTitle(artistId, localProofs)) continue

                val link = obj.optString("artistLinkUrl")
                    .substringBefore('?')
                    .ifBlank { "https://music.apple.com/us/artist/$artistId" }
                verifiedPageUrl = link
                verifiedCanonicalName = candidateName.ifBlank { artistName.trim() }
                break
            }

            val pageUrl = verifiedPageUrl ?: return@withContext null
            val html = httpGet(pageUrl) ?: return@withContext null
            parsePortraitFromPage(html, pageUrl, verifiedCanonicalName)
        }.getOrNull()
    }

    private fun sharesCatalogueTitle(artistId: Long, localProofs: Set<String>): Boolean {
        val lookupBody = httpGet("https://itunes.apple.com/lookup?id=$artistId&entity=song&limit=200")
            ?: return false
        val rows = JSONObject(lookupBody).optJSONArray("results") ?: return false
        for (i in 0 until rows.length()) {
            val row = rows.optJSONObject(i) ?: continue
            val trackKey = normalizeTitleKey(row.optString("trackName"))
            val albumKey = normalizeTitleKey(row.optString("collectionName"))
            if ((trackKey.isNotEmpty() && trackKey in localProofs) ||
                (albumKey.isNotEmpty() && albumKey in localProofs)
            ) {
                return true
            }
        }
        return false
    }

    private fun parsePortraitFromPage(
        html: String,
        pageUrl: String,
        canonicalName: String
    ): ApplePortraitResult? {
        val marker = html.indexOf("id=\"serialized-server-data\"")
        if (marker < 0) return null
        val start = html.indexOf('>', marker) + 1
        val end = html.indexOf("</script>", start)
        if (start <= 0 || end <= start) return null

        val rawJson = html.substring(start, end).trim()
        val root: Any = when {
            rawJson.startsWith("[") -> JSONArray(rawJson)
            rawJson.startsWith("{") -> JSONObject(rawJson)
            else -> return null
        }

        val header = findFirstObjectWithKey(root, "artistLogo") ?: return null
        val artworkContainer = header.optJSONObject("artwork")
            ?: header.optJSONObject("colorBackdropArtwork")
            ?: return null
        val dict = artworkContainer.optJSONObject("dictionary") ?: return null
        val heroW = dict.optInt("width", 0)
        val heroH = dict.optInt("height", 0)
        val templateUrl = dict.optString("url")
        if (heroW <= 0 || heroH <= 0 || templateUrl.isBlank()) return null

        val targetW = minOf(PORTRAIT_MAX_PX, heroW)
        val targetH = ((targetW.toLong() * heroH) / heroW).toInt().coerceAtLeast(1)
        val resolvedUrl = templateUrl
            .replace("{w}", targetW.toString())
            .replace("{h}", targetH.toString())
            .replace("{f}", "jpg")
            .replace("{c}", "cc")

        if (!resolvedUrl.startsWith("https://")) return null
        return ApplePortraitResult(
            imageUrl = resolvedUrl,
            sourcePageUrl = pageUrl,
            canonicalName = canonicalName,
            widthPx = targetW,
            heightPx = targetH
        )
    }

    private fun findFirstObjectWithKey(node: Any?, key: String): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.has(key)) return node
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    findFirstObjectWithKey(node.opt(k), key)?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findFirstObjectWithKey(node.opt(i), key)?.let { return it }
                }
            }
        }
        return null
    }

    internal fun normalizeIdentityKey(raw: String): String {
        val decomposed = Normalizer.normalize(raw.lowercase(Locale.ROOT), Normalizer.Form.NFKD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.isLetterOrDigit(ch)) sb.append(ch)
        }
        return sb.toString()
    }

    internal fun normalizeTitleKey(raw: String): String {
        val cleaned = raw
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace(Regex("\\[[^\\]]*]"), " ")
            .substringBefore(" - ")
            .trim()
        return normalizeIdentityKey(cleaned)
    }

    private fun httpGet(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 9000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VinChord/${BuildConfig.VERSION_NAME} (Android)")
                setRequestProperty("Accept", "application/json,text/html;q=0.9,*/*;q=0.8")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}
