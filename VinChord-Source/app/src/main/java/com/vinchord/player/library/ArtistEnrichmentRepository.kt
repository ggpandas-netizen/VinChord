package com.vinchord.player.library

import com.vinchord.player.BuildConfig
import com.vinchord.player.data.local.ArtistArtworkRecordEntity
import com.vinchord.player.data.local.ArtistProfileDao
import com.vinchord.player.data.local.ArtistProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Offline-first Artist Name, Portrait Image & Bio Enrichment Repository.
 *
 * Accuracy pipeline:
 * 1. Always checks Room cache first (30-day TTL on hits, 7-day TTL on misses).
 * 2. Portrait waterfall (catalogue-verified against the user's local track & album titles):
 *    - Tier 1 (Open-Source builds only, gated by BuildConfig.ENABLE_OPEN_SOURCE_ARTIST_SCRAPE):
 *      iTunes catalogue-proof match -> Apple Music public page 1400px portrait.
 *    - Tier 2 (Play-Store-safe): Deezer public API (/search/artist + /artist/{id}/top proof check) -> 1000px portrait.
 *    - Tier 3 (Play-Store-safe): MusicBrainz -> Wikidata -> Wikimedia Commons portrait fallback.
 * 3. Artist Bio (Play-Store-safe):
 *    - MusicBrainz MBID (verified against local releases/tracks) -> Wikidata sitelinks -> Wikipedia REST Summary API.
 */
class ArtistEnrichmentRepository(
    private val artistProfileDao: ArtistProfileDao
) {
    private val inFlightLock = Mutex()
    private val inFlightKeys = HashSet<String>()

    companion object {
        private const val HIT_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val MISS_TTL_MS = 7L * 24L * 60L * 60L * 1000L
    }

    suspend fun ensureArtistEnriched(
        artistName: String,
        localTrackTitles: Collection<String>,
        localAlbumTitles: Collection<String>,
        forceRefresh: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val cleanName = artistName.trim()
        if (cleanName.isBlank() || cleanName.equals("Unknown Artist", ignoreCase = true)) return@withContext
        val canonicalKey = ArtistMetadataParser.normalizeKey(cleanName)
        if (canonicalKey.isBlank()) return@withContext

        val now = System.currentTimeMillis()
        val existingProfile = artistProfileDao.getProfile(canonicalKey)
        val existingArt = artistProfileDao.getArtworkRecord(canonicalKey)

        if (!forceRefresh && existingProfile != null) {
            val hasData = existingProfile.shortBio.isNotBlank() || !existingArt?.originalUrl.isNullOrBlank()
            val age = now - existingProfile.lastAttemptedAt
            val ttl = if (hasData) HIT_TTL_MS else MISS_TTL_MS
            if (age in 0L..ttl) return@withContext
        }

        val acquired = inFlightLock.withLock { inFlightKeys.add(canonicalKey) }
        if (!acquired) return@withContext

        try {
            val localProofs = HashSet<String>().apply {
                localTrackTitles.forEach { OpenSourceAppleArtistPortraitProvider.normalizeTitleKey(it).takeIf { k -> k.isNotEmpty() }?.let(::add) }
                localAlbumTitles.forEach { OpenSourceAppleArtistPortraitProvider.normalizeTitleKey(it).takeIf { k -> k.isNotEmpty() }?.let(::add) }
            }

            // 1. Resolve verified portrait (Open-Source Apple Tier 1 -> Deezer Tier 2)
            var portraitUrl = existingArt?.originalUrl.orEmpty()
            var portraitProvider = existingArt?.providerId.orEmpty()
            var portraitSourcePage = existingArt?.sourcePageUrl.orEmpty()
            var portraitW = existingArt?.widthPx ?: 0
            var portraitH = existingArt?.heightPx ?: 0
            var canonicalDisplayName = existingProfile?.displayName?.ifBlank { cleanName } ?: cleanName

            if (forceRefresh || portraitUrl.isBlank()) {
                // Tier 1: Flag-gated open-source Apple portrait provider
                if (BuildConfig.ENABLE_OPEN_SOURCE_ARTIST_SCRAPE) {
                    val apple = OpenSourceAppleArtistPortraitProvider.fetchVerifiedPortrait(
                        artistName = cleanName,
                        localTrackTitles = localTrackTitles,
                        localAlbumTitles = localAlbumTitles
                    )
                    if (apple != null) {
                        portraitUrl = apple.imageUrl
                        portraitProvider = "apple_public_oss"
                        portraitSourcePage = apple.sourcePageUrl
                        portraitW = apple.widthPx
                        portraitH = apple.heightPx
                        canonicalDisplayName = apple.canonicalName
                    }
                }

                // Tier 2: Play-Store-safe Deezer public artist API with top-track proof check
                if (portraitUrl.isBlank()) {
                    val deezer = fetchVerifiedDeezerPortrait(cleanName, localProofs)
                    if (deezer != null) {
                        portraitUrl = deezer.imageUrl
                        portraitProvider = "deezer_public"
                        portraitSourcePage = deezer.sourcePageUrl
                        portraitW = 1000
                        portraitH = 1000
                        if (deezer.canonicalName.isNotBlank()) canonicalDisplayName = deezer.canonicalName
                    }
                }
            }

            // 2. Resolve verified artist bio (MusicBrainz -> Wikidata -> Wikipedia REST Summary)
            var shortBio = existingProfile?.shortBio.orEmpty()
            var fullBio = existingProfile?.fullBio.orEmpty()
            var bioSource = existingProfile?.bioSource.orEmpty()
            var mbid = existingProfile?.musicBrainzId.orEmpty()
            var wikidataId = existingProfile?.wikidataId.orEmpty()

            if (forceRefresh || shortBio.isBlank() || portraitUrl.isBlank()) {
                val mbBio = fetchVerifiedMusicBrainzWikiBio(cleanName, localProofs)
                if (mbBio != null) {
                    if (mbBio.mbid.isNotBlank()) mbid = mbBio.mbid
                    if (mbBio.wikidataId.isNotBlank()) wikidataId = mbBio.wikidataId
                    if (mbBio.shortBio.isNotBlank()) {
                        shortBio = mbBio.shortBio
                        fullBio = mbBio.fullBio.ifBlank { mbBio.shortBio }
                        bioSource = "Wikipedia"
                    }
                    // Tier 3 portrait fallback from Wikipedia/Wikimedia thumbnail if Tier 1 & 2 missed
                    if (portraitUrl.isBlank() && mbBio.thumbnailUrl.isNotBlank()) {
                        portraitUrl = mbBio.thumbnailUrl
                        portraitProvider = "wikimedia_summary"
                        portraitSourcePage = mbBio.wikipediaUrl
                        portraitW = 800
                        portraitH = 800
                    }
                }
            }

            val succeeded = portraitUrl.isNotBlank() || shortBio.isNotBlank()
            val updatedProfile = (existingProfile ?: ArtistProfileEntity(
                canonicalKey = canonicalKey,
                displayName = canonicalDisplayName
            )).copy(
                displayName = canonicalDisplayName,
                musicBrainzId = mbid,
                wikidataId = wikidataId,
                shortBio = shortBio,
                fullBio = fullBio,
                bioSource = bioSource,
                bioAttribution = if (bioSource == "Wikipedia") "CC BY-SA 4.0 · Wikipedia" else "",
                bioRetrievedAt = if (shortBio.isNotBlank()) now else existingProfile?.bioRetrievedAt ?: 0L,
                identityConfidence = if (succeeded) "CATALOGUE_VERIFIED" else "UNRESOLVED",
                identitySource = portraitProvider.ifBlank { bioSource },
                lastAttemptedAt = now,
                lastSuccessfulAt = if (succeeded) now else existingProfile?.lastSuccessfulAt ?: 0L,
                consecutiveFailures = if (succeeded) 0 else (existingProfile?.consecutiveFailures ?: 0) + 1,
                nextRetryAfterAt = now + if (succeeded) HIT_TTL_MS else MISS_TTL_MS
            )
            artistProfileDao.upsertProfile(updatedProfile)

            if (portraitUrl.isNotBlank()) {
                val updatedArt = (existingArt ?: ArtistArtworkRecordEntity(canonicalKey = canonicalKey)).copy(
                    providerId = portraitProvider,
                    originalUrl = portraitUrl,
                    sourcePageUrl = portraitSourcePage,
                    rightsClass = if (portraitProvider == "apple_public_oss") "OSS_RUNTIME_ONLY" else "PUBLIC_API",
                    widthPx = portraitW,
                    heightPx = portraitH,
                    verifiedAt = now,
                    expiresAt = now + HIT_TTL_MS
                )
                artistProfileDao.upsertArtworkRecord(updatedArt)
            }
        } finally {
            inFlightLock.withLock { inFlightKeys.remove(canonicalKey) }
        }
    }

    private data class DeezerPortrait(
        val imageUrl: String,
        val sourcePageUrl: String,
        val canonicalName: String
    )

    private fun fetchVerifiedDeezerPortrait(
        artistName: String,
        localProofs: Set<String>
    ): DeezerPortrait? {
        val targetKey = OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(artistName)
        if (targetKey.isEmpty()) return null
        return runCatching {
            val encoded = URLEncoder.encode(artistName, "UTF-8")
            val body = httpGet("https://api.deezer.com/search/artist?q=$encoded&limit=5") ?: return null
            val data = JSONObject(body).optJSONArray("data") ?: return null
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(name) != targetKey) continue
                val id = item.optLong("id", -1L)
                if (id <= 0L) continue

                // Catalogue-proof verification via Deezer top tracks when local titles exist
                if (localProofs.isNotEmpty() && !deezerArtistSharesTitle(id, localProofs)) continue

                val pic = item.optString("picture_xl")
                    .ifBlank { item.optString("picture_big") }
                if (pic.startsWith("https://") && !pic.contains("images/artist//")) {
                    return DeezerPortrait(
                        imageUrl = pic,
                        sourcePageUrl = item.optString("link"),
                        canonicalName = name
                    )
                }
            }
            null
        }.getOrNull()
    }

    private fun deezerArtistSharesTitle(artistId: Long, localProofs: Set<String>): Boolean {
        val body = httpGet("https://api.deezer.com/artist/$artistId/top?limit=50") ?: return false
        val data = JSONObject(body).optJSONArray("data") ?: return false
        for (i in 0 until data.length()) {
            val track = data.optJSONObject(i) ?: continue
            val tKey = OpenSourceAppleArtistPortraitProvider.normalizeTitleKey(track.optString("title"))
            val aKey = OpenSourceAppleArtistPortraitProvider.normalizeTitleKey(
                track.optJSONObject("album")?.optString("title").orEmpty()
            )
            if ((tKey.isNotEmpty() && tKey in localProofs) || (aKey.isNotEmpty() && aKey in localProofs)) {
                return true
            }
        }
        return false
    }

    private data class MusicBrainzWikiBio(
        val mbid: String,
        val wikidataId: String,
        val shortBio: String,
        val fullBio: String,
        val thumbnailUrl: String,
        val wikipediaUrl: String
    )

    private fun fetchVerifiedMusicBrainzWikiBio(
        artistName: String,
        localProofs: Set<String>
    ): MusicBrainzWikiBio? {
        val targetKey = OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(artistName)
        if (targetKey.isEmpty()) return null
        return runCatching {
            val q = URLEncoder.encode("artist:\"$artistName\"", "UTF-8")
            val searchBody = httpGet("https://musicbrainz.org/ws/2/artist/?query=$q&fmt=json&limit=5") ?: return null
            val artists = JSONObject(searchBody).optJSONArray("artists") ?: return null

            var matchedMbid: String? = null
            var fallbackExactMbid: String? = null
            var exactNameCount = 0

            for (i in 0 until artists.length()) {
                val a = artists.optJSONObject(i) ?: continue
                val name = a.optString("name").trim()
                if (OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(name) != targetKey) continue
                val id = a.optString("id")
                if (id.isBlank()) continue
                exactNameCount++
                if (fallbackExactMbid == null) fallbackExactMbid = id

                if (localProofs.isNotEmpty() && mbArtistSharesRelease(id, localProofs)) {
                    matchedMbid = id
                    break
                }
            }

            // Accept single unambiguous exact-name MusicBrainz match if no release title overlap was needed
            val mbid = matchedMbid ?: (if (exactNameCount == 1) fallbackExactMbid else null) ?: return null

            // Fetch url-rels to get the verified Wikidata QID (avoids Wikipedia disambiguation mistakes)
            val detailBody = httpGet("https://musicbrainz.org/ws/2/artist/$mbid?inc=url-rels&fmt=json") ?: return null
            val rels = JSONObject(detailBody).optJSONArray("relations") ?: return null
            var wikidataId = ""
            for (i in 0 until rels.length()) {
                val rel = rels.optJSONObject(i) ?: continue
                if (rel.optString("type") == "wikidata") {
                    val resUrl = rel.optJSONObject("url")?.optString("resource").orEmpty()
                    val qid = resUrl.substringAfterLast('/').trim()
                    if (qid.startsWith("Q")) {
                        wikidataId = qid
                        break
                    }
                }
            }
            if (wikidataId.isBlank()) return null

            // Resolve English Wikipedia page title via Wikidata API
            val wdBody = httpGet("https://www.wikidata.org/w/api.php?action=wbgetentities&ids=$wikidataId&props=sitelinks&sitefilter=enwiki&format=json")
                ?: return null
            val wikiTitle = JSONObject(wdBody)
                .optJSONObject("entities")
                ?.optJSONObject(wikidataId)
                ?.optJSONObject("sitelinks")
                ?.optJSONObject("enwiki")
                ?.optString("title")
                .orEmpty()
            if (wikiTitle.isBlank()) return null

            // Fetch concise summary & optional thumbnail from official Wikipedia REST API
            val encodedTitle = URLEncoder.encode(wikiTitle.replace(' ', '_'), "UTF-8")
            val sumBody = httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/$encodedTitle") ?: return null
            val sumJson = JSONObject(sumBody)
            if (sumJson.optString("type") == "disambiguation") return null

            val extract = sumJson.optString("extract").trim()
            val shortExtract = if (extract.length > 260) {
                extract.substring(0, 257).substringBeforeLast(' ') + "…"
            } else extract
            val thumb = sumJson.optJSONObject("originalimage")?.optString("source").orEmpty()
                .ifBlank { sumJson.optJSONObject("thumbnail")?.optString("source").orEmpty() }
            val pageUrl = sumJson.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()

            MusicBrainzWikiBio(
                mbid = mbid,
                wikidataId = wikidataId,
                shortBio = shortExtract,
                fullBio = extract,
                thumbnailUrl = thumb,
                wikipediaUrl = pageUrl
            )
        }.getOrNull()
    }

    private fun mbArtistSharesRelease(mbid: String, localProofs: Set<String>): Boolean {
        val body = httpGet("https://musicbrainz.org/ws/2/release-group?artist=$mbid&fmt=json&limit=50") ?: return false
        val groups = JSONObject(body).optJSONArray("release-groups") ?: return false
        for (i in 0 until groups.length()) {
            val rg = groups.optJSONObject(i) ?: continue
            val key = OpenSourceAppleArtistPortraitProvider.normalizeTitleKey(rg.optString("title"))
            if (key.isNotEmpty() && key in localProofs) return true
        }
        return false
    }

    private fun httpGet(urlString: String): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 9000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VinChord/${BuildConfig.VERSION_NAME} (Android; offline-first player)")
                setRequestProperty("Accept", "application/json")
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
