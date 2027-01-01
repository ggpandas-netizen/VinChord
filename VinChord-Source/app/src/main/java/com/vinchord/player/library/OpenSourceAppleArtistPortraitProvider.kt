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
 * Open-source-only artist portrait & backdrop provider gated by [BuildConfig.ENABLE_OPEN_SOURCE_ARTIST_SCRAPE].
 *
 * Play Store stripping guide:
 * 1. Set `ENABLE_OPEN_SOURCE_ARTIST_SCRAPE` to `false` in `app/build.gradle.kts`.
 * 2. Optionally delete this single file and remove its call in [ArtistEnrichmentRepository].
 *
 * How it works:
 * - Queries the public keyless iTunes Search API for candidate artists matching [artistName].
 * - Verifies artist identity against the user's local track/album titles via iTunes Lookup
 *   so homonym artists never collide (falling back to a single unambiguous exact-name match
 *   when an artist only appears as a featured/soundtrack vocalist).
 * - Reads the verified artist's public Apple Music web page (`serialized-server-data` or `og:image`)
 *   to extract both a studio portrait and an editorial hero backdrop.
 */
object OpenSourceAppleArtistPortraitProvider {

    private const val PORTRAIT_MAX_PX = 1000
    private const val BACKDROP_MAX_PX = 1400

    data class ApplePortraitResult(
        val portraitUrl: String,
        val backdropUrl: String,
        val bioText: String = "",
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

        runCatching {
            val encoded = URLEncoder.encode(artistName.trim(), "UTF-8")
            val searchBody = httpGet("https://itunes.apple.com/search?term=$encoded&entity=musicArtist&limit=8")
                ?: return@withContext null
            val results = JSONObject(searchBody).optJSONArray("results") ?: return@withContext null

            data class Candidate(val id: Long, val name: String, val pageUrl: String)
            val exactCandidates = ArrayList<Candidate>()
            for (i in 0 until results.length()) {
                val obj = results.optJSONObject(i) ?: continue
                val candidateName = obj.optString("artistName").trim()
                if (normalizeIdentityKey(candidateName) != targetKey) continue
                val artistId = obj.optLong("artistId", -1L)
                if (artistId <= 0L) continue
                val link = obj.optString("artistLinkUrl")
                    .substringBefore('?')
                    .ifBlank { "https://music.apple.com/us/artist/$artistId" }
                exactCandidates.add(Candidate(artistId, candidateName.ifBlank { artistName.trim() }, link))
            }
            if (exactCandidates.isEmpty()) return@withContext null

            var verified: Candidate? = null
            if (localProofs.isNotEmpty()) {
                for (cand in exactCandidates) {
                    if (sharesCatalogueTitle(cand.id, localProofs)) {
                        verified = cand
                        break
                    }
                }
            }
            // If only one exact-name artist exists on iTunes (common for playback singers / lyricists
            // credited on soundtrack compilations rather than as primary artist), accept it unambiguously.
            if (verified == null && exactCandidates.size == 1) {
                verified = exactCandidates.first()
            }

            val chosen = verified ?: return@withContext null
            val html = httpGet(chosen.pageUrl, isHtmlPage = true) ?: return@withContext null
            parsePortraitFromPage(html, chosen.pageUrl, chosen.name)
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
            if (matchesAnyProof(trackKey, localProofs) || matchesAnyProof(albumKey, localProofs)) {
                return true
            }
        }
        return false
    }

    internal fun matchesAnyProof(candidateKey: String, localProofs: Set<String>): Boolean {
        if (candidateKey.isEmpty()) return false
        if (candidateKey in localProofs) return true
        if (candidateKey.length >= 5) {
            for (proof in localProofs) {
                if (proof.length >= 5 && (candidateKey.contains(proof) || proof.contains(candidateKey))) {
                    return true
                }
            }
        }
        return false
    }

    private data class ResolvedImage(val url: String, val widthPx: Int, val heightPx: Int)

    private fun resolveArtworkNode(artworkContainer: JSONObject?, maxPx: Int): ResolvedImage? {
        if (artworkContainer == null) return null
        val dict = artworkContainer.optJSONObject("dictionary") ?: artworkContainer
        val heroW = dict.optInt("width", 0)
        val heroH = dict.optInt("height", 0)
        val templateUrl = dict.optString("url").ifBlank { dict.optString("template") }
        if (templateUrl.isBlank()) return null

        val targetW = if (heroW > 0) minOf(maxPx, heroW) else maxPx
        val targetH = if (heroW > 0 && heroH > 0) {
            ((targetW.toLong() * heroH) / heroW).toInt().coerceAtLeast(1)
        } else {
            targetW
        }
        val resolvedUrl = templateUrl
            .replace("{w}", targetW.toString())
            .replace("{h}", targetH.toString())
            .replace("{f}", "jpg")
            .replace("{c}", "cc")
        if (!resolvedUrl.startsWith("https://")) return null
        return ResolvedImage(resolvedUrl, targetW, targetH)
    }

    private fun parsePortraitFromPage(
        html: String,
        pageUrl: String,
        canonicalName: String
    ): ApplePortraitResult? {
        var portrait: ResolvedImage? = null
        var backdrop: ResolvedImage? = null
        var bioText = "" 

        val marker = html.indexOf("id=\"serialized-server-data\"")
        if (marker >= 0) {
            val start = html.indexOf('>', marker) + 1
            val end = html.indexOf("</script>", start)
            if (start > 0 && end > start) {
                val rawJson = html.substring(start, end).trim()
                val root: Any? = runCatching {
                    when {
                        rawJson.startsWith("[") -> JSONArray(rawJson)
                        rawJson.startsWith("{") -> JSONObject(rawJson)
                        else -> null
                    }
                }.getOrNull()

                if (root != null) {
                    val logoHeader = findFirstObjectWithKey(root, "artistLogo")
                    if (logoHeader != null) {
                        portrait = resolveArtworkNode(logoHeader.optJSONObject("artwork"), PORTRAIT_MAX_PX)
                        backdrop = resolveArtworkNode(logoHeader.optJSONObject("colorBackdropArtwork"), BACKDROP_MAX_PX)
                    }
                    if (backdrop == null) {
                        val backdropHost = findFirstObjectWithKey(root, "colorBackdropArtwork")
                        backdrop = resolveArtworkNode(backdropHost?.optJSONObject("colorBackdropArtwork"), BACKDROP_MAX_PX)
                    }
                    if (portrait == null) {
                        val heroHost = findFirstObjectWithKey(root, "heroArtwork")
                        portrait = resolveArtworkNode(heroHost?.optJSONObject("heroArtwork"), PORTRAIT_MAX_PX)
                    }
                    if (portrait == null && backdrop == null) {
                        val anyArtistArtwork = findFirstMzStaticArtwork(root)
                        portrait = resolveArtworkNode(anyArtistArtwork, PORTRAIT_MAX_PX)
                    }
                    bioText = extractEditorialBio(root)
                }
            }
        }

        // Universal fallback: <meta property="og:image" content="...">
        if (portrait == null && backdrop == null) {
            val ogUrl = extractOgImage(html)
            if (ogUrl != null) {
                val upgraded = upgradeMzStaticSize(ogUrl, PORTRAIT_MAX_PX)
                portrait = ResolvedImage(upgraded, PORTRAIT_MAX_PX, PORTRAIT_MAX_PX)
            }
        }

        val finalPortrait = portrait ?: backdrop ?: return null
        val finalBackdrop = backdrop ?: portrait ?: finalPortrait
        return ApplePortraitResult(
            portraitUrl = finalPortrait.url,
            backdropUrl = finalBackdrop.url,
            bioText = bioText,
            sourcePageUrl = pageUrl,
            canonicalName = canonicalName,
            widthPx = finalPortrait.widthPx,
            heightPx = finalPortrait.heightPx
        )
    }

    private fun extractEditorialBio(root: Any): String {
        val candidates = ArrayList<String>()
        val notesHost = findFirstObjectWithKey(root, "editorialNotes")
        notesHost?.optJSONObject("editorialNotes")?.let { notes ->
            notes.optString("standard").takeIf { it.isNotBlank() }?.let(candidates::add)
            notes.optString("short").takeIf { it.isNotBlank() }?.let(candidates::add)
        }
        val modalHost = findFirstObjectWithKey(root, "paragraphText")
        modalHost?.optString("paragraphText")?.takeIf { it.isNotBlank() }?.let(candidates::add)
        val bioHost = findFirstObjectWithKey(root, "artistBio")
        bioHost?.optString("artistBio")?.takeIf { it.isNotBlank() }?.let(candidates::add)

        val raw = candidates.maxByOrNull { it.length } ?: return ""
        val cleaned = raw
            .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("""<[^>]+>"""), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("""[ \t]+"""), " ")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()
        return if (cleaned.length >= 40) cleaned else ""
    }

    private fun extractOgImage(html: String): String? {
        val regexes = listOf(
            Regex("""<meta[^>]+property=["']og:image["'][^>]+content=["']([^"']+)["']""", RegexOption.IGNORE_CASE),
            Regex("""<meta[^>]+content=["']([^"']+)["'][^>]+property=["']og:image["']""", RegexOption.IGNORE_CASE)
        )
        for (regex in regexes) {
            val match = regex.find(html)?.groupValues?.getOrNull(1)?.trim()
            if (!match.isNullOrBlank() && match.startsWith("https://") && !match.contains("apple-music-logo")) {
                return match
            }
        }
        return null
    }

    private fun upgradeMzStaticSize(url: String, sizePx: Int): String {
        if (!url.contains("mzstatic.com")) return url
        return url.replace(Regex("""/\d+x\d+[a-zA-Z]*\.(jpg|jpeg|png|webp)$"""), "/${sizePx}x${sizePx}cc.jpg")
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

    private fun findFirstMzStaticArtwork(node: Any?): JSONObject? {
        when (node) {
            is JSONObject -> {
                val dict = node.optJSONObject("dictionary")
                if (dict != null) {
                    val u = dict.optString("url")
                    if (u.contains("mzstatic.com") && (u.contains("AMCArtist") || u.contains("Features") || u.contains("Music"))) {
                        return node
                    }
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    findFirstMzStaticArtwork(node.opt(k))?.let { return it }
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    findFirstMzStaticArtwork(node.opt(i))?.let { return it }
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

    private fun httpGet(urlString: String, isHtmlPage: Boolean = false): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 10000
                instanceFollowRedirects = true
                if (isHtmlPage) {
                    setRequestProperty(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
                    )
                    setRequestProperty("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9")
                } else {
                    setRequestProperty("User-Agent", "VinChord/${BuildConfig.VERSION_NAME} (Android)")
                    setRequestProperty("Accept", "application/json")
                }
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
