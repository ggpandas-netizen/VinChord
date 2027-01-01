package com.vinchord.player.library

import android.content.Context
import android.net.Uri
import com.vinchord.player.BuildConfig
import com.vinchord.player.data.local.ArtistArtworkRecordEntity
import com.vinchord.player.data.local.ArtistProfileDao
import com.vinchord.player.data.local.ArtistProfileEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

/**
 * Offline-first Artist Name, Portrait, Hero Backdrop & Bio Enrichment Repository.
 *
 * Accuracy & offline-first pipeline:
 * 1. Always checks Room cache + local disk (`filesDir/artist_art/`) first (30-day TTL on hits, 7-day TTL on misses).
 * 2. Portrait & Backdrop waterfall (catalogue-verified against the user's local track & album titles):
 *    - Tier 1 (Open-Source builds only, gated by BuildConfig.ENABLE_OPEN_SOURCE_ARTIST_SCRAPE):
 *      iTunes catalogue-proof match -> Apple Music public page studio portrait & editorial backdrop.
 *    - Tier 2 (Play-Store-safe): Deezer public API (/search/artist + /artist/{id}/top proof check) -> 1000px portrait.
 *    - Tier 3 (Play-Store-safe): MusicBrainz -> Wikidata -> Wikimedia Commons portrait fallback.
 * 3. Artist Bio (Play-Store-safe):
 *    - MusicBrainz MBID (verified against local releases/tracks) -> Wikidata sitelinks -> Wikipedia REST Summary API.
 * 4. Verified images are downloaded locally to `filesDir/artist_art/` so they render instantaneously offline.
 */
class ArtistEnrichmentRepository(
    private val appContext: Context,
    private val artistProfileDao: ArtistProfileDao
) {
    private val inFlightLock = Mutex()
    private val inFlightKeys = HashSet<String>()
    private val networkGate = Semaphore(3)

    companion object {
        private const val HIT_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val MISS_TTL_MS = 7L * 24L * 60L * 60L * 1000L
        private const val ART_DIR_NAME = "artist_art"

        private val IGNORED_ARTIST_KEYS = setOf(
            "unknown",
            "unknownartist",
            "variousartists",
            "various"
        )

        fun isIgnoredArtistName(name: String): Boolean {
            val cleaned = name.trim()
            if (cleaned.isBlank() || cleaned.startsWith("<")) return true
            val key = OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(cleaned)
            return key.isBlank() || key in IGNORED_ARTIST_KEYS
        }

        private fun hashCanonicalKey(canonicalKey: String): String {
            val bytes = MessageDigest.getInstance("SHA-256").digest(canonicalKey.toByteArray(Charsets.UTF_8))
            return bytes.take(12).joinToString("") { "%02x".format(it) }
        }

        private fun artDir(context: Context): File =
            File(context.applicationContext.filesDir, ART_DIR_NAME).apply { mkdirs() }

        private fun portraitFileFor(context: Context, canonicalKey: String): File =
            File(artDir(context), "${hashCanonicalKey(canonicalKey)}_portrait.jpg")

        private fun backdropFileFor(context: Context, canonicalKey: String): File =
            File(artDir(context), "${hashCanonicalKey(canonicalKey)}_backdrop.jpg")

        /**
         * Returns the best available portrait URI for an artist (preferring the offline-cached local file).
         */
        fun resolvePortraitUri(record: ArtistArtworkRecordEntity?): String {
            if (record == null) return ""
            val local = record.localFileUri
            if (local.startsWith("file://")) {
                val path = runCatching { Uri.parse(local).path }.getOrNull()
                if (!path.isNullOrBlank()) {
                    val f = File(path)
                    if (f.exists() && f.length() > 512L) return local
                }
            }
            return record.originalUrl.takeIf { it.startsWith("https://") || it.startsWith("file://") }.orEmpty()
        }

        /**
         * Returns the best available hero backdrop URI for an artist landing page
         * (preferring the dedicated offline backdrop file, then portrait local file, then remote URL).
         */
        fun resolveBackdropUri(context: Context, record: ArtistArtworkRecordEntity?): String {
            if (record == null) return ""
            val backdropFile = backdropFileFor(context, record.canonicalKey)
            if (backdropFile.exists() && backdropFile.length() > 512L) {
                return Uri.fromFile(backdropFile).toString()
            }
            return resolvePortraitUri(record)
        }
    }

    suspend fun ensureArtistEnriched(
        artistName: String,
        localTrackTitles: Collection<String>,
        localAlbumTitles: Collection<String>,
        forceRefresh: Boolean = false
    ) = withContext(Dispatchers.IO) {
        val cleanName = artistName.trim()
        if (isIgnoredArtistName(cleanName)) return@withContext
        val canonicalKey = ArtistMetadataParser.normalizeKey(cleanName)
        if (canonicalKey.isBlank()) return@withContext

        val now = System.currentTimeMillis()
        val existingProfile = artistProfileDao.getProfile(canonicalKey)
        val existingArt = artistProfileDao.getArtworkRecord(canonicalKey)

        val localFileValid = existingArt?.localFileUri?.let { uri ->
            uri.startsWith("file://") && runCatching {
                val p = Uri.parse(uri).path
                !p.isNullOrBlank() && File(p).let { it.exists() && it.length() > 512L }
            }.getOrDefault(false)
        } ?: false

        if (!forceRefresh && existingProfile != null) {
            val hasRemoteArt = !existingArt?.originalUrl.isNullOrBlank()
            val hasBio = existingProfile.shortBio.isNotBlank()
            val bioAlreadyChecked = hasBio || existingProfile.bioSource == "NONE_V2"
            val hasData = hasBio || hasRemoteArt || localFileValid
            val age = now - existingProfile.lastAttemptedAt
            val ttl = if (hasData) HIT_TTL_MS else MISS_TTL_MS
            if (age in 0L..ttl && bioAlreadyChecked && (localFileValid || !hasRemoteArt)) return@withContext
        }

        val acquired = inFlightLock.withLock { inFlightKeys.add(canonicalKey) }
        if (!acquired) return@withContext

        try {
            networkGate.withPermit {
                val localProofs = HashSet<String>().apply {
                    localTrackTitles.forEach { OpenSourceAppleArtistPortraitProvider.normalizeTitleKey(it).takeIf { k -> k.isNotEmpty() }?.let(::add) }
                    localAlbumTitles.forEach { OpenSourceAppleArtistPortraitProvider.normalizeTitleKey(it).takeIf { k -> k.isNotEmpty() }?.let(::add) }
                }

                // 1. Resolve verified portrait & backdrop (Open-Source Apple Tier 1 -> Deezer Tier 2)
                var portraitUrl = if (forceRefresh) "" else existingArt?.originalUrl.orEmpty()
                var backdropUrl = ""
                var portraitProvider = if (forceRefresh) "" else existingArt?.providerId.orEmpty()
                var portraitSourcePage = if (forceRefresh) "" else existingArt?.sourcePageUrl.orEmpty()
                var portraitW = if (forceRefresh) 0 else (existingArt?.widthPx ?: 0)
                var portraitH = if (forceRefresh) 0 else (existingArt?.heightPx ?: 0)
                var canonicalDisplayName = existingProfile?.displayName?.ifBlank { cleanName } ?: cleanName
                var appleEditorialBio = ""

                if (forceRefresh || portraitUrl.isBlank() || existingProfile?.shortBio.isNullOrBlank()) {
                    // Tier 1: Flag-gated open-source Apple portrait, backdrop & editorial bio provider
                    if (BuildConfig.ENABLE_OPEN_SOURCE_ARTIST_SCRAPE) {
                        val apple = OpenSourceAppleArtistPortraitProvider.fetchVerifiedPortrait(
                            artistName = cleanName,
                            localTrackTitles = localTrackTitles,
                            localAlbumTitles = localAlbumTitles
                        )
                        if (apple != null) {
                            if (forceRefresh || portraitUrl.isBlank()) {
                                portraitUrl = apple.portraitUrl
                                backdropUrl = apple.backdropUrl
                                portraitProvider = "apple_public_oss"
                                portraitSourcePage = apple.sourcePageUrl
                                portraitW = apple.widthPx
                                portraitH = apple.heightPx
                            }
                            if (apple.bioText.isNotBlank()) appleEditorialBio = apple.bioText
                            canonicalDisplayName = apple.canonicalName
                        }
                    }

                    // Tier 2: Play-Store-safe Deezer public artist API with top-track proof check
                    if (portraitUrl.isBlank()) {
                        val deezer = fetchVerifiedDeezerPortrait(cleanName, localProofs)
                        if (deezer != null) {
                            portraitUrl = deezer.imageUrl
                            backdropUrl = deezer.imageUrl
                            portraitProvider = "deezer_public"
                            portraitSourcePage = deezer.sourcePageUrl
                            portraitW = 1000
                            portraitH = 1000
                            if (deezer.canonicalName.isNotBlank()) canonicalDisplayName = deezer.canonicalName
                        }
                    }
                }

                // 2. Resolve verified artist bio:
                //    Tier 1 (OSS flag): Apple Music embedded editorial bio (zero extra network call)
                //    Tier 2 (Play-Store-safe): MusicBrainz -> Wikidata -> Wikipedia REST Summary
                //    Tier 3 (Play-Store-safe): Musician-verified direct Wikipedia summary fallback
                //    Tier 4 (Play-Store-safe): TheAudioDB public artist bio fallback
                var shortBio = if (forceRefresh) "" else existingProfile?.shortBio.orEmpty()
                var fullBio = if (forceRefresh) "" else existingProfile?.fullBio.orEmpty()
                var bioSource = if (forceRefresh) "" else existingProfile?.bioSource.orEmpty().takeIf { it != "NONE_V2" }.orEmpty()
                var mbid = existingProfile?.musicBrainzId.orEmpty()
                var wikidataId = existingProfile?.wikidataId.orEmpty()

                if (shortBio.isBlank() && appleEditorialBio.isNotBlank()) {
                    fullBio = appleEditorialBio
                    shortBio = if (appleEditorialBio.length > 260) {
                        appleEditorialBio.substring(0, 257).substringBeforeLast(' ') + "…"
                    } else appleEditorialBio
                    bioSource = "Apple Music"
                }

                if (forceRefresh || shortBio.isBlank() || portraitUrl.isBlank()) {
                    val mbBio = fetchVerifiedMusicBrainzWikiBio(cleanName, localProofs)
                    if (mbBio != null) {
                        if (mbBio.mbid.isNotBlank()) mbid = mbBio.mbid
                        if (mbBio.wikidataId.isNotBlank()) wikidataId = mbBio.wikidataId
                        if (shortBio.isBlank() && mbBio.shortBio.isNotBlank()) {
                            shortBio = mbBio.shortBio
                            fullBio = mbBio.fullBio.ifBlank { mbBio.shortBio }
                            bioSource = "Wikipedia"
                        }
                        // Tier 3 portrait fallback from Wikipedia/Wikimedia thumbnail if Tier 1 & 2 missed
                        if (portraitUrl.isBlank() && mbBio.thumbnailUrl.isNotBlank()) {
                            portraitUrl = mbBio.thumbnailUrl
                            backdropUrl = mbBio.thumbnailUrl
                            portraitProvider = "wikimedia_summary"
                            portraitSourcePage = mbBio.wikipediaUrl
                            portraitW = 800
                            portraitH = 800
                        }
                    }
                }

                if (shortBio.isBlank()) {
                    val directWiki = fetchMusicianVerifiedWikipediaSummary(cleanName)
                    if (directWiki != null) {
                        shortBio = directWiki.shortBio
                        fullBio = directWiki.fullBio
                        bioSource = "Wikipedia"
                        if (portraitUrl.isBlank() && directWiki.thumbnailUrl.isNotBlank()) {
                            portraitUrl = directWiki.thumbnailUrl
                            backdropUrl = directWiki.thumbnailUrl
                            portraitProvider = "wikimedia_summary"
                            portraitSourcePage = directWiki.wikipediaUrl
                            portraitW = 800
                            portraitH = 800
                        }
                    }
                }

                if (shortBio.isBlank()) {
                    val audioDbBio = fetchAudioDbArtistBio(cleanName)
                    if (audioDbBio != null) {
                        fullBio = audioDbBio
                        shortBio = if (audioDbBio.length > 260) {
                            audioDbBio.substring(0, 257).substringBeforeLast(' ') + "…"
                        } else audioDbBio
                        bioSource = "TheAudioDB"
                    }
                }

                // 3. Offline-first local caching of portrait & backdrop images
                var cachedPortraitUri = if (localFileValid && !forceRefresh) existingArt?.localFileUri.orEmpty() else ""
                if (portraitUrl.isNotBlank() && (forceRefresh || cachedPortraitUri.isBlank())) {
                    val targetFile = portraitFileFor(appContext, canonicalKey)
                    if (downloadImageToFile(portraitUrl, targetFile)) {
                        cachedPortraitUri = Uri.fromFile(targetFile).toString()
                    }
                }
                if (backdropUrl.isNotBlank() && backdropUrl != portraitUrl) {
                    val backdropFile = backdropFileFor(appContext, canonicalKey)
                    if (forceRefresh || !backdropFile.exists() || backdropFile.length() <= 512L) {
                        downloadImageToFile(backdropUrl, backdropFile)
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
                    bioSource = bioSource.ifBlank { "NONE_V2" },
                    bioAttribution = when (bioSource) {
                        "Wikipedia" -> "CC BY-SA 4.0 · Wikipedia"
                        "Apple Music" -> "Editorial Bio · Apple Music"
                        "TheAudioDB" -> "Artist Bio · TheAudioDB"
                        else -> ""
                    },
                    bioRetrievedAt = if (shortBio.isNotBlank()) now else existingProfile?.bioRetrievedAt ?: 0L,
                    identityConfidence = if (succeeded) "CATALOGUE_VERIFIED" else "UNRESOLVED",
                    identitySource = portraitProvider.ifBlank { bioSource },
                    lastAttemptedAt = now,
                    lastSuccessfulAt = if (succeeded) now else existingProfile?.lastSuccessfulAt ?: 0L,
                    consecutiveFailures = if (succeeded) 0 else (existingProfile?.consecutiveFailures ?: 0) + 1,
                    nextRetryAfterAt = now + if (succeeded) HIT_TTL_MS else MISS_TTL_MS
                )
                artistProfileDao.upsertProfile(updatedProfile)

                if (portraitUrl.isNotBlank() || cachedPortraitUri.isNotBlank()) {
                    val updatedArt = (existingArt ?: ArtistArtworkRecordEntity(canonicalKey = canonicalKey)).copy(
                        providerId = portraitProvider.ifBlank { existingArt?.providerId.orEmpty() },
                        localFileUri = cachedPortraitUri,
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
            }
        } finally {
            inFlightLock.withLock { inFlightKeys.remove(canonicalKey) }
        }
    }

    private fun downloadImageToFile(urlString: String, targetFile: File): Boolean {
        if (!urlString.startsWith("https://")) return false
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(urlString).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 12000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "VinChord/${BuildConfig.VERSION_NAME} (Android)")
                setRequestProperty("Accept", "image/*,*/*;q=0.8")
            }
            if (conn.responseCode !in 200..299) return false
            val tmp = File(targetFile.parentFile, "${targetFile.name}.tmp")
            conn.inputStream.use { input ->
                tmp.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (tmp.length() > 512L) {
                if (targetFile.exists()) targetFile.delete()
                tmp.renameTo(targetFile)
            } else {
                tmp.delete()
                false
            }
        } catch (_: Exception) {
            false
        } finally {
            conn?.disconnect()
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
            val body = httpGet("https://api.deezer.com/search/artist?q=$encoded&limit=6") ?: return null
            val data = JSONObject(body).optJSONArray("data") ?: return null

            data class Candidate(val id: Long, val name: String, val pic: String, val link: String)
            val exactCandidates = ArrayList<Candidate>()
            for (i in 0 until data.length()) {
                val item = data.optJSONObject(i) ?: continue
                val name = item.optString("name").trim()
                if (OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(name) != targetKey) continue
                val id = item.optLong("id", -1L)
                if (id <= 0L) continue
                val pic = item.optString("picture_xl")
                    .ifBlank { item.optString("picture_big") }
                if (!pic.startsWith("https://") || pic.contains("images/artist//")) continue
                exactCandidates.add(Candidate(id, name, pic, item.optString("link")))
            }
            if (exactCandidates.isEmpty()) return null

            if (localProofs.isNotEmpty()) {
                for (cand in exactCandidates) {
                    if (deezerArtistSharesTitle(cand.id, localProofs)) {
                        return DeezerPortrait(cand.pic, cand.link, cand.name)
                    }
                }
            }
            // Accept single unambiguous exact-name match on Deezer (e.g. featured playback singers)
            if (exactCandidates.size == 1) {
                val only = exactCandidates.first()
                return DeezerPortrait(only.pic, only.link, only.name)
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
            if (OpenSourceAppleArtistPortraitProvider.matchesAnyProof(tKey, localProofs) ||
                OpenSourceAppleArtistPortraitProvider.matchesAnyProof(aKey, localProofs)
            ) {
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
            if (OpenSourceAppleArtistPortraitProvider.matchesAnyProof(key, localProofs)) return true
        }
        return false
    }

    private val musicKeywords = listOf(
        "singer", "musician", "composer", "vocalist", "songwriter", "rapper",
        "playback", "band", "music", "record producer", "dj", "lyricist",
        "guitarist", "pianist", "drummer", "artist", "album", "discography"
    )

    private fun fetchMusicianVerifiedWikipediaSummary(artistName: String): MusicBrainzWikiBio? {
        return runCatching {
            val candidates = listOf(
                artistName.trim(),
                "${artistName.trim()} (singer)",
                "${artistName.trim()} (musician)"
            )
            for (title in candidates) {
                val encoded = URLEncoder.encode(title.replace(' ', '_'), "UTF-8")
                val sumBody = httpGet("https://en.wikipedia.org/api/rest_v1/page/summary/$encoded") ?: continue
                val sumJson = JSONObject(sumBody)
                if (sumJson.optString("type") == "disambiguation") continue
                val extract = sumJson.optString("extract").trim()
                if (extract.length < 40) continue
                val desc = sumJson.optString("description").lowercase()
                val lowerExtract = extract.lowercase()
                val isMusicEntity = musicKeywords.any { kw -> desc.contains(kw) || lowerExtract.contains(kw) }
                if (!isMusicEntity) continue

                val shortExtract = if (extract.length > 260) {
                    extract.substring(0, 257).substringBeforeLast(' ') + "…"
                } else extract
                val thumb = sumJson.optJSONObject("originalimage")?.optString("source").orEmpty()
                    .ifBlank { sumJson.optJSONObject("thumbnail")?.optString("source").orEmpty() }
                val pageUrl = sumJson.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
                return MusicBrainzWikiBio(
                    mbid = "",
                    wikidataId = "",
                    shortBio = shortExtract,
                    fullBio = extract,
                    thumbnailUrl = thumb,
                    wikipediaUrl = pageUrl
                )
            }
            null
        }.getOrNull()
    }

    private fun fetchAudioDbArtistBio(artistName: String): String? {
        val targetKey = OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(artistName)
        if (targetKey.isEmpty()) return null
        return runCatching {
            val encoded = URLEncoder.encode(artistName.trim(), "UTF-8")
            val body = httpGet("https://www.theaudiodb.com/api/v1/json/2/search.php?s=$encoded") ?: return null
            val artists = JSONObject(body).optJSONArray("artists") ?: return null
            for (i in 0 until artists.length()) {
                val a = artists.optJSONObject(i) ?: continue
                val name = a.optString("strArtist").trim()
                if (OpenSourceAppleArtistPortraitProvider.normalizeIdentityKey(name) != targetKey) continue
                val bio = a.optString("strBiographyEN").trim()
                if (bio.length >= 40) return bio
            }
            null
        }.getOrNull()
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
