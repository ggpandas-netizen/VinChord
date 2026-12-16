package com.vinchord.player.lyrics

import com.vinchord.player.BuildConfig

import android.content.Context
import android.net.Uri
import com.vinchord.player.data.local.LyricsDao
import com.vinchord.player.data.local.LyricsEntity
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.library.AudioTagReader
import com.vinchord.player.library.CueUriCodec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.GZIPInputStream
import java.net.URLEncoder
import kotlin.math.abs

data class LyricsCandidate(
    val id: Long,
    val trackName: String,
    val artistName: String,
    val albumName: String,
    val durationSec: Int,
    val syncedLyrics: String,
    val plainLyrics: String,
    val provider: String = "LRCLIB",
    val attribution: String = "",
    val isrc: String = "",
    val matchConfidence: Int = 0
)

class LyricsRepository(
    private val context: Context,
    private val lyricsDao: LyricsDao
) {
    private val userAgent = "VinChord/${BuildConfig.VERSION_NAME} (https://github.com/ggpandas-netizen/VinChord; Vinchord.official@gmail.com)"

    private val providerResolver = LyricsProviderResolver(
        providers = listOf(
            LrcRedLyricsProvider(::httpGetWithStatus),
            LastwaveLyricsProvider(::httpGetWithStatus),
            BetterLyricsProvider(::httpGetWithStatus),
            LrclibLyricsProvider(::httpGetWithStatus),
            AmllTtmlDbLyricsProvider(::httpGetWithStatus)
        )
    )

    data class ExportableLyricsPayload(
        val parsed: ParsedLyrics,
        val rawSynced: String,
        val rawPlain: String,
        val sourceLabel: String,
        val switchedProvider: Boolean = false,
        val restrictedSourceName: String? = null
    )

    fun recentProviderDiagnostics(): List<ProviderDiagnosticEntry> = providerResolver.recentDiagnostics()

    /**
     * Resolves an export-permitted lyrics payload for saving (.ttml/.lrc) or embedding.
     * If the currently displayed lyrics came from a provider that restricts local download/export
     * (e.g., Better Lyrics), automatically falls back to export-allowed providers (lrc.red, LRCLIB, AMLL TTML DB).
     */
    suspend fun resolveForExport(
        track: TrackEntity,
        currentLyrics: ParsedLyrics,
        providerSettings: LyricsProviderSettings
    ): ExportableLyricsPayload? = withContext(Dispatchers.IO) {
        val currentUsable = currentLyrics.lines.isNotEmpty()
        val currentAllowed = LyricsProviderCatalog.isExportAllowed(currentLyrics.providerId, currentLyrics.source)

        if (currentUsable && currentAllowed) {
            val stored = lyricsDao.getForTrack(track.id)
            val rawSynced = stored?.syncedLrc.orEmpty()
            val rawPlain = stored?.plainLyrics.orEmpty()
            return@withContext ExportableLyricsPayload(
                parsed = currentLyrics,
                rawSynced = rawSynced,
                rawPlain = rawPlain,
                sourceLabel = currentLyrics.source.ifBlank { "Local" },
                switchedProvider = false
            )
        }

        // Either current provider restricts local download or no lyrics are loaded yet -> query export-allowed providers
        val recording = RecordingMetadata(
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs
        )
        val cand = providerResolver.resolveExportableBest(
            recording = recording,
            settings = providerSettings,
            requireSynced = false
        ) ?: return@withContext null

        val parsed = LrcParser.parse(
            syncedContent = cand.syncedLyrics,
            plainLyrics = cand.plainLyrics,
            source = cand.provider,
            attribution = cand.attribution,
            syncOffsetMs = currentLyrics.syncOffsetMs
        )
        if (parsed.lines.isEmpty()) return@withContext null

        ExportableLyricsPayload(
            parsed = parsed,
            rawSynced = cand.syncedLyrics,
            rawPlain = cand.plainLyrics,
            sourceLabel = cand.provider,
            switchedProvider = currentUsable && !currentAllowed,
            restrictedSourceName = if (currentUsable && !currentAllowed) currentLyrics.source.ifBlank { "Better Lyrics" } else null
        )
    }

    /**
     * Deterministic local-first lyrics resolver (P0.1 + P1.4):
     * 1. User-selected (`Selected: <provider>`)
     * 2. User-imported (`Imported File` / legacy `Imported`)
     * 3. Embedded word-synced lyrics
     * 4. Embedded line-synced lyrics
     * 5. Valid local sibling sidecar (`.ttml` -> `.lrc`)
     * 6. Valid cached online synced lyrics
     * 7. Embedded plain lyrics (displayed immediately; caller may offer non-blocking synced upgrade)
     * 8. Sequential enabled online providers in user priority order
     */
    suspend fun loadLyricsForTrack(
        track: TrackEntity,
        allowOnline: Boolean,
        providerSettings: LyricsProviderSettings = LyricsProviderSettings(onlineLyricsEnabled = allowOnline)
    ): ParsedLyrics = withContext(Dispatchers.IO) {
        val effectiveSettings = providerSettings.copy(onlineLyricsEnabled = allowOnline && providerSettings.onlineLyricsEnabled)
        val storedEntity = lyricsDao.getForTrack(track.id)
        val storedSnapshot = storedEntity?.let {
            LyricsPrecedenceResolver.StoredLyricsSnapshot(
                syncedContent = it.syncedLrc,
                plainLyrics = it.plainLyrics,
                source = it.source,
                attribution = LyricsSourceId.inferAttribution(it.source),
                syncOffsetMs = it.syncOffsetMs
            )
        }

        // Fast-path: manual user selection or import ALWAYS wins without touching disk/tags/network
        if (storedSnapshot != null && LyricsSourceId.isManualAuthoritative(storedSnapshot.source)) {
            val manualRes = LyricsPrecedenceResolver.resolveLocalAndCache(
                stored = storedSnapshot,
                embeddedRaw = "",
                sidecars = emptyList(),
                allowOnline = false
            )
            if (manualRes != null) {
                if (storedEntity.source == LyricsSourceId.LEGACY_IMPORTED) {
                    runCatching {
                        lyricsDao.upsert(storedEntity.copy(source = LyricsSourceId.CANONICAL_IMPORTED))
                    }
                }
                return@withContext manualRes.lyrics
            }
        }

        // Extract embedded lyrics on-demand without reading artwork bytes
        val embedded = track.embeddedLyrics.ifBlank {
            runCatching {
                AudioTagReader.read(
                    context,
                    Uri.parse(CueUriCodec.stripFragment(track.contentUri)),
                    includeArtwork = false
                ).embeddedLyrics
            }.getOrDefault("")
        }

        val sidecars = findSiblingSidecarSnapshots(track.filePath)

        val localResolution = LyricsPrecedenceResolver.resolveLocalAndCache(
            stored = storedSnapshot,
            embeddedRaw = embedded,
            sidecars = sidecars,
            allowOnline = effectiveSettings.onlineLyricsEnabled
        )
        if (localResolution != null) {
            return@withContext localResolution.lyrics
        }

        // Sequential priority online provider resolution
        if (effectiveSettings.onlineLyricsEnabled) {
            val recording = RecordingMetadata(
                title = track.title,
                artist = track.artist,
                album = track.album,
                durationMs = track.durationMs,
                isrc = track.isrc
            )
            val best = providerResolver.resolveBest(recording, effectiveSettings, requireSynced = false)
            if (best != null) {
                val preservedOffset = storedEntity?.syncOffsetMs ?: 0L
                lyricsDao.upsert(
                    LyricsEntity(
                        trackId = track.id,
                        syncedLrc = best.syncedLyrics,
                        plainLyrics = best.plainLyrics,
                        source = best.provider,
                        syncOffsetMs = preservedOffset
                    )
                )
                return@withContext LrcParser.parse(
                    syncedContent = best.syncedLyrics,
                    plainLyrics = best.plainLyrics,
                    source = best.provider,
                    attribution = LyricsSourceId.inferAttribution(best.provider, best.attribution),
                    syncOffsetMs = preservedOffset,
                    sourceType = LyricsSourceType.ONLINE_PROVIDER,
                    providerId = LyricsSourceId.inferProviderId(best.provider),
                    matchConfidence = best.matchConfidence
                )
            }
        }

        ParsedLyrics(LyricsSyncType.NONE, emptyList(), source = "", sourceType = LyricsSourceType.NONE)
    }

    /**
     * Non-blocking background check for a validated synced online alternative when the track is
     * currently displaying plain embedded lyrics (P0.1 + P1.4).
     */
    suspend fun findBetterSyncedCandidate(
        track: TrackEntity,
        providerSettings: LyricsProviderSettings = LyricsProviderSettings(onlineLyricsEnabled = true)
    ): LyricsCandidate? = withContext(Dispatchers.IO) {
        if (!providerSettings.onlineLyricsEnabled) return@withContext null
        val recording = RecordingMetadata(
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationMs = track.durationMs,
            isrc = track.isrc
        )
        providerResolver.resolveBest(recording, providerSettings, requireSynced = true)
    }

    suspend fun searchCandidatesOnline(
        title: String,
        artist: String,
        providerSettings: LyricsProviderSettings = LyricsProviderSettings(onlineLyricsEnabled = true),
        durationMs: Long = 0L
    ): List<LyricsCandidate> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        val recording = RecordingMetadata(title = title, artist = artist, durationMs = durationMs)
        providerResolver.searchAllEnabled(recording, providerSettings)
    }

    suspend fun applyCandidate(trackId: Long, candidate: LyricsCandidate): ParsedLyrics = withContext(Dispatchers.IO) {
        val cleanSynced = candidate.syncedLyrics.takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
        val cleanPlain = candidate.plainLyrics.takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
        val chosenSource = LyricsSourceId.selectedSourceFor(candidate.provider)
        val existingOffset = lyricsDao.getForTrack(trackId)?.syncOffsetMs ?: 0L
        lyricsDao.upsert(
            LyricsEntity(
                trackId = trackId,
                syncedLrc = cleanSynced,
                plainLyrics = cleanPlain,
                source = chosenSource,
                syncOffsetMs = existingOffset
            )
        )
        LrcParser.parse(
            syncedContent = cleanSynced,
            plainLyrics = cleanPlain,
            source = chosenSource,
            attribution = LyricsSourceId.inferAttribution(chosenSource, candidate.attribution),
            syncOffsetMs = existingOffset,
            sourceType = LyricsSourceType.USER_SELECTED,
            providerId = LyricsSourceId.inferProviderId(chosenSource),
            matchConfidence = candidate.matchConfidence
        )
    }

    suspend fun importLrcUri(trackId: Long, uri: Uri): ParsedLyrics? = withContext(Dispatchers.IO) {
        val content = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val bytes = stream.readBytes()
                if (bytes.isEmpty() || bytes.size > MAX_LYRICS_FILE_BYTES) return@use null
                String(bytes, Charsets.UTF_8)
            }
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return@withContext null

        val existingOffset = lyricsDao.getForTrack(trackId)?.syncOffsetMs ?: 0L
        lyricsDao.upsert(
            LyricsEntity(
                trackId = trackId,
                syncedLrc = content,
                plainLyrics = content,
                source = LyricsSourceId.CANONICAL_IMPORTED,
                syncOffsetMs = existingOffset
            )
        )
        LrcParser.parse(
            syncedContent = content,
            plainLyrics = content,
            source = LyricsSourceId.CANONICAL_IMPORTED,
            syncOffsetMs = existingOffset,
            sourceType = LyricsSourceType.USER_IMPORTED,
            providerId = "local_import"
        )
    }

    suspend fun updateSyncOffset(trackId: Long, offsetMs: Long) = withContext(Dispatchers.IO) {
        val existing = lyricsDao.getForTrack(trackId)
        if (existing != null) {
            lyricsDao.updateSyncOffset(trackId, offsetMs)
        } else {
            lyricsDao.upsert(
                LyricsEntity(
                    trackId = trackId,
                    syncOffsetMs = offsetMs,
                    source = LyricsSourceId.MANUAL_OFFSET_ONLY
                )
            )
        }
    }

    /**
     * Clears cached online lyrics without deleting user-imported or user-selected lyrics (P0.2 / P1.5).
     */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        lyricsDao.clearOnlineCache()
    }

    private fun findSiblingSidecarSnapshots(filePath: String): List<LyricsPrecedenceResolver.SidecarSnapshot> {
        if (filePath.isBlank() || filePath.startsWith("http://") || filePath.startsWith("https://")) {
            return emptyList()
        }
        return runCatching {
            val audioFile = File(filePath)
            val parent = audioFile.parentFile ?: return emptyList()
            if (!parent.exists() || !parent.isDirectory) return emptyList()
            val stem = audioFile.nameWithoutExtension
            if (stem.isBlank()) return emptyList()

            val candidates = listOf(
                File(parent, "$stem.ttml") to LyricsSourceId.SIDECAR_TTML,
                File(parent, "$stem.lrc") to LyricsSourceId.SIDECAR_LRC
            )
            candidates.mapNotNull { (file, label) ->
                if (!file.exists() || !file.isFile || !file.canRead()) return@mapNotNull null
                val len = file.length()
                if (len <= 0L || len > MAX_LYRICS_FILE_BYTES) return@mapNotNull null
                val text = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
                if (text.isBlank()) null else LyricsPrecedenceResolver.SidecarSnapshot(text, label)
            }
        }.getOrDefault(emptyList())
    }

    internal data class HttpResult(
        val code: Int,
        val body: String? = null,
        val retryAfterSec: Long? = null
    )

    private data class CachedHttpEntry(
        val result: HttpResult,
        val expiresAtMs: Long
    )

    private val httpGetCache = ConcurrentHashMap<String, CachedHttpEntry>()

    private fun httpGetWithStatus(urlStr: String): HttpResult {
        val now = System.currentTimeMillis()
        httpGetCache[urlStr]?.let { cached ->
            if (cached.expiresAtMs > now) return cached.result
            httpGetCache.remove(urlStr)
        }

        var currentUrl = urlStr
        var redirects = 0
        while (redirects <= 3) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = true
                connectTimeout = 5_500
                readTimeout = 6_500
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("X-Client-ID", userAgent)
                setRequestProperty("Accept", "application/json, application/xml, text/xml, text/plain, */*")
                setRequestProperty("Accept-Encoding", "gzip")
            }
            try {
                val code = conn.responseCode
                val retryAfter = conn.getHeaderField("Retry-After")?.trim()?.toLongOrNull()
                if (code == HttpURLConnection.HTTP_MOVED_PERM ||
                    code == HttpURLConnection.HTTP_MOVED_TEMP ||
                    code == 307 || code == 308
                ) {
                    val loc = conn.getHeaderField("Location")
                    if (!loc.isNullOrBlank()) {
                        currentUrl = URL(URL(currentUrl), loc).toString()
                        redirects++
                        continue
                    }
                }
                val result = if (code == HttpURLConnection.HTTP_OK) {
                    val rawStream = conn.inputStream
                    val stream = if (conn.contentEncoding.equals("gzip", ignoreCase = true)) {
                        GZIPInputStream(rawStream)
                    } else {
                        rawStream
                    }
                    val text = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    HttpResult(code = code, body = text, retryAfterSec = retryAfter)
                } else {
                    HttpResult(code = code, body = null, retryAfterSec = retryAfter)
                }

                // Cache 200 OK for 10 min and 404 Not Found for 3 min so track switches / retries
                // never spam identical upstream API requests.
                if (code == HttpURLConnection.HTTP_OK || code == HttpURLConnection.HTTP_NOT_FOUND) {
                    if (httpGetCache.size >= 120) {
                        val cutoff = System.currentTimeMillis()
                        httpGetCache.entries.removeIf { it.value.expiresAtMs <= cutoff }
                        if (httpGetCache.size >= 120) httpGetCache.clear()
                    }
                    val ttlMs = if (code == HttpURLConnection.HTTP_OK) 10 * 60_000L else 3 * 60_000L
                    httpGetCache[urlStr] = CachedHttpEntry(result, System.currentTimeMillis() + ttlMs)
                }
                return result
            } catch (_: Exception) {
                return HttpResult(code = 0, body = null, retryAfterSec = null)
            } finally {
                conn.disconnect()
            }
        }
        return HttpResult(code = 0, body = null, retryAfterSec = null)
    }

    companion object {
        private const val MAX_LYRICS_FILE_BYTES = 2 * 1024 * 1024
        private val parensRegex = Regex("\\s*[\\(\\[].*?[\\)\\]]")

        fun normalizeTitle(raw: String): String {
            return parensRegex.replace(raw, "").trim().ifBlank { raw.trim() }
        }

        fun primaryArtistToken(raw: String): String {
            return raw.split(";", ",", "&", " feat.", " ft.", " x ", ignoreCase = true)
                .firstOrNull()
                ?.trim()
                .orEmpty()
        }
    }
}

private fun mapHttpFailure(res: LyricsRepository.HttpResult): ProviderFetchResult {
    val status = when {
        res.code == 429 || res.code == 503 -> ProviderResponseStatus.RATE_LIMITED
        res.code == 401 || res.code == 403 -> ProviderResponseStatus.AUTH_ERROR
        res.code == 404 -> ProviderResponseStatus.NOT_FOUND
        res.code in 500..599 -> ProviderResponseStatus.SERVER_ERROR
        res.code == 0 -> ProviderResponseStatus.NETWORK_ERROR
        else -> ProviderResponseStatus.NOT_FOUND
    }
    return ProviderFetchResult(status = status, httpStatus = res.code, retryAfterSec = res.retryAfterSec)
}

internal class LrcRedLyricsProvider(
    private val httpGet: (String) -> LyricsRepository.HttpResult
) : LyricsProvider {
    override val descriptor: LyricsProviderDescriptor = LyricsProviderCatalog.LRC_RED

    override fun fetchBest(recording: RecordingMetadata, requireSynced: Boolean): ProviderFetchResult {
        val cleanTitle = LyricsRepository.normalizeTitle(recording.title)
        val primaryArtist = LyricsRepository.primaryArtistToken(recording.artist)
        val cleanIsrc = LyricsMatchValidator.normalizeIsrc(recording.isrc)

        if (cleanIsrc.isNotBlank()) {
            val isrcRes = fetchByIsrc(cleanIsrc, cleanTitle, primaryArtist)
            if (isrcRes.status == ProviderResponseStatus.HIT ||
                isrcRes.status == ProviderResponseStatus.RATE_LIMITED ||
                isrcRes.status == ProviderResponseStatus.SERVER_ERROR
            ) {
                return isrcRes
            }
        }

        val targetDurSec = (recording.durationMs / 1000L).toInt()
        val queries = buildSearchQueries(cleanTitle, primaryArtist, recording.artist)
        var lastFailure: ProviderFetchResult? = null

        for (query in queries) {
            val res = querySearchAndResolve(query, cleanTitle, primaryArtist, targetDurSec, maxHits = 1)
            if (res.hits.isNotEmpty()) {
                return ProviderFetchResult(
                    candidate = res.hits.first(),
                    status = ProviderResponseStatus.HIT,
                    httpStatus = 200
                )
            }
            if (res.failure != null) {
                if (res.failure.status == ProviderResponseStatus.RATE_LIMITED) return res.failure
                lastFailure = res.failure
            }
        }
        return lastFailure ?: ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 200)
    }

    override fun searchCandidates(recording: RecordingMetadata): List<LyricsCandidate> {
        val cleanTitle = LyricsRepository.normalizeTitle(recording.title)
        val primaryArtist = LyricsRepository.primaryArtistToken(recording.artist)
        val cleanIsrc = LyricsMatchValidator.normalizeIsrc(recording.isrc)
        val out = mutableListOf<LyricsCandidate>()
        val seenIds = mutableSetOf<String>()

        if (cleanIsrc.isNotBlank()) {
            fetchByIsrc(cleanIsrc, cleanTitle, primaryArtist).candidate?.let {
                if (seenIds.add(it.isrc.ifBlank { "${it.trackName}|${it.artistName}" })) out.add(it)
            }
        }

        val targetDurSec = (recording.durationMs / 1000L).toInt()
        for (query in buildSearchQueries(cleanTitle, primaryArtist, recording.artist)) {
            if (out.size >= 3) break
            val res = querySearchAndResolve(query, cleanTitle, primaryArtist, targetDurSec, maxHits = 3 - out.size)
            for (c in res.hits) {
                val key = c.isrc.ifBlank { "${c.trackName}|${c.artistName}" }
                if (seenIds.add(key)) out.add(c)
            }
            if (out.isNotEmpty()) break
        }
        return out
    }

    private data class SearchBatchResult(
        val hits: List<LyricsCandidate> = emptyList(),
        val failure: ProviderFetchResult? = null
    )

    private fun buildSearchQueries(cleanTitle: String, primaryArtist: String, rawArtist: String): List<String> {
        val queries = mutableListOf<String>()
        val fullArtist = rawArtist.replace(",", " ").replace(";", " ").trim()
        if (cleanTitle.isNotBlank() && primaryArtist.isNotBlank()) {
            queries.add("$cleanTitle $primaryArtist")
        }
        if (cleanTitle.isNotBlank() && fullArtist.isNotBlank() && !fullArtist.equals(primaryArtist, ignoreCase = true)) {
            queries.add("$cleanTitle $fullArtist")
        }
        if (cleanTitle.isNotBlank()) {
            queries.add(cleanTitle)
        }
        return queries.distinct()
    }

    private fun querySearchAndResolve(
        query: String,
        fallbackTitle: String,
        fallbackArtist: String,
        targetDurSec: Int,
        maxHits: Int
    ): SearchBatchResult {
        val q = URLEncoder.encode(query.trim(), "UTF-8").replace("+", "%20")
        val searchHttp = httpGet("https://lrc.red/search.json?q=$q")
        if (searchHttp.code != HttpURLConnection.HTTP_OK || searchHttp.body.isNullOrBlank()) {
            return SearchBatchResult(failure = mapHttpFailure(searchHttp))
        }

        return runCatching {
            val body = searchHttp.body.trim()
            val arr = extractResultArray(body)
            if (arr == null || arr.length() == 0) {
                return@runCatching SearchBatchResult(
                    failure = ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 200)
                )
            }
            val hits = mutableListOf<LyricsCandidate>()
            for (i in 0 until arr.length().coerceAtMost(8)) {
                if (hits.size >= maxHits) break
                val obj = arr.optJSONObject(i) ?: continue
                val isrc = obj.optString("isrc").ifBlank { obj.optString("id") }
                val directUrl = obj.optString("lyricsUrl").ifBlank { obj.optString("ttmlUrl").ifBlank { obj.optString("url") } }
                val durSec = extractDurationSeconds(obj)
                if (targetDurSec > 0 && durSec > 0 && abs(durSec - targetDurSec) > 12) continue

                val itemTitle = obj.optString("title")
                    .ifBlank { obj.optString("name") }
                    .ifBlank { obj.optString("trackName") }
                    .ifBlank { fallbackTitle }
                val itemArtist = extractArtistName(obj).ifBlank { fallbackArtist }
                val itemAlbum = obj.optString("album").ifBlank { obj.optString("albumName") }

                val fetched = when {
                    isrc.isNotBlank() -> fetchByIsrc(isrc, itemTitle, itemArtist, itemAlbum, durSec)
                    directUrl.startsWith("https://lrc.red/") -> fetchByUrl(directUrl, itemTitle, itemArtist, itemAlbum, durSec)
                    else -> continue
                }
                if (fetched.status == ProviderResponseStatus.HIT && fetched.candidate != null) {
                    hits.add(fetched.candidate)
                } else if (fetched.status == ProviderResponseStatus.RATE_LIMITED) {
                    return@runCatching SearchBatchResult(hits = hits, failure = fetched)
                }
            }
            SearchBatchResult(hits = hits)
        }.getOrElse {
            SearchBatchResult(
                failure = ProviderFetchResult(status = ProviderResponseStatus.MALFORMED, httpStatus = searchHttp.code)
            )
        }
    }

    private fun extractResultArray(body: String): JSONArray? {
        if (body.startsWith("[")) return JSONArray(body)
        val root = JSONObject(body)
        return root.optJSONArray("hits")
            ?: root.optJSONArray("results")
            ?: root.optJSONArray("songs")
            ?: root.optJSONArray("tracks")
            ?: root.optJSONArray("items")
            ?: root.optJSONArray("data")
    }

    private fun extractDurationSeconds(obj: JSONObject): Int {
        val raw = when {
            obj.has("duration") -> obj.optDouble("duration", 0.0).toInt()
            obj.has("durationSec") -> obj.optDouble("durationSec", 0.0).toInt()
            obj.has("durationMs") -> (obj.optLong("durationMs", 0L) / 1000L).toInt()
            obj.has("duration_ms") -> (obj.optLong("duration_ms", 0L) / 1000L).toInt()
            else -> 0
        }
        return if (raw > 3600) raw / 1000 else raw
    }

    private fun extractArtistName(obj: JSONObject): String {
        val direct = obj.optString("artist").ifBlank { obj.optString("artistName") }
        if (direct.isNotBlank()) return direct
        val artistsArr = obj.optJSONArray("artists") ?: return ""
        val names = mutableListOf<String>()
        for (idx in 0 until artistsArr.length()) {
            val el = artistsArr.opt(idx)
            when (el) {
                is String -> if (el.isNotBlank()) names.add(el)
                is JSONObject -> el.optString("name").takeIf { it.isNotBlank() }?.let { names.add(it) }
            }
        }
        return names.joinToString(", ")
    }

    private fun fetchByIsrc(
        isrc: String,
        title: String,
        artist: String,
        album: String = "",
        durationSec: Int = 0
    ): ProviderFetchResult {
        val cleanIsrc = LyricsMatchValidator.normalizeIsrc(isrc)
        if (cleanIsrc.isBlank()) return ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND)
        val ttmlRes = fetchByUrl("https://lrc.red/s/$cleanIsrc.ttml", title, artist, album, durationSec, cleanIsrc)
        if (ttmlRes.status == ProviderResponseStatus.HIT || ttmlRes.status == ProviderResponseStatus.RATE_LIMITED) {
            return ttmlRes
        }
        return fetchByUrl("https://lrc.red/s/$cleanIsrc.lrc", title, artist, album, durationSec, cleanIsrc)
    }

    private fun fetchByUrl(
        url: String,
        title: String,
        artist: String,
        album: String = "",
        durationSec: Int = 0,
        cleanIsrc: String = ""
    ): ProviderFetchResult {
        val res = httpGet(url)
        if (res.code != HttpURLConnection.HTTP_OK || res.body.isNullOrBlank()) {
            return mapHttpFailure(res)
        }
        val body = res.body
        val isTtml = body.contains("<p", ignoreCase = true)
        val isLrc = body.contains("[") && body.contains("]")
        if (!isTtml && !isLrc) {
            return ProviderFetchResult(status = ProviderResponseStatus.MALFORMED, httpStatus = 200)
        }
        val keySeed = cleanIsrc.ifBlank { url }
        return ProviderFetchResult(
            candidate = LyricsCandidate(
                id = keySeed.hashCode().toLong(),
                trackName = title,
                artistName = artist,
                albumName = album,
                durationSec = durationSec,
                syncedLyrics = body,
                plainLyrics = "",
                provider = descriptor.displayName,
                attribution = descriptor.attributionText,
                isrc = cleanIsrc
            ),
            status = ProviderResponseStatus.HIT,
            httpStatus = 200
        )
    }
}

internal class LrclibLyricsProvider(
    private val httpGet: (String) -> LyricsRepository.HttpResult
) : LyricsProvider {
    override val descriptor: LyricsProviderDescriptor = LyricsProviderCatalog.LRCLIB

    override fun fetchBest(recording: RecordingMetadata, requireSynced: Boolean): ProviderFetchResult {
        val cleanTitle = LyricsRepository.normalizeTitle(recording.title)
        val primaryArtist = LyricsRepository.primaryArtistToken(recording.artist)
        val fullArtist = recording.artist.trim()
        val durSec = (recording.durationMs / 1000L).toInt()

        // Try exact lookup with full artist + album first, then primary artist without album constraint
        val exactAttempts = buildList {
            if (fullArtist.isNotBlank()) add(Triple(cleanTitle, fullArtist, recording.album))
            if (primaryArtist.isNotBlank() && !primaryArtist.equals(fullArtist, ignoreCase = true)) {
                add(Triple(cleanTitle, primaryArtist, ""))
            } else if (fullArtist.isNotBlank() && recording.album.isNotBlank()) {
                add(Triple(cleanTitle, fullArtist, ""))
            }
        }
        for ((tTitle, tArtist, tAlbum) in exactAttempts) {
            val exactRes = fetchExact(tTitle, tArtist, tAlbum, durSec)
            if (exactRes.status == ProviderResponseStatus.RATE_LIMITED || exactRes.status == ProviderResponseStatus.SERVER_ERROR) {
                return exactRes
            }
            val exactCand = exactRes.candidate
            if (exactCand != null) {
                val valid = LyricsMatchValidator.validate(recording, exactCand)
                if (valid.accepted && (!requireSynced || exactCand.syncedLyrics.isNotBlank())) {
                    return ProviderFetchResult(
                        candidate = exactCand.copy(matchConfidence = valid.confidenceScore),
                        status = ProviderResponseStatus.HIT,
                        httpStatus = 200
                    )
                }
            }
        }

        val hits = searchCandidates(recording)
        val best = LyricsMatchValidator.pickBestValidated(recording, hits, requireSynced = requireSynced)
            ?: if (!requireSynced) LyricsMatchValidator.pickBestValidated(recording, hits, requireSynced = false) else null
        return if (best != null) {
            ProviderFetchResult(
                candidate = best.first.copy(matchConfidence = best.second.confidenceScore),
                status = ProviderResponseStatus.HIT,
                httpStatus = 200
            )
        } else {
            ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 200)
        }
    }

    override fun searchCandidates(recording: RecordingMetadata): List<LyricsCandidate> {
        val cleanTitle = LyricsRepository.normalizeTitle(recording.title)
        val primaryArtist = LyricsRepository.primaryArtistToken(recording.artist)
        if (cleanTitle.isBlank()) return emptyList()

        val enc = { s: String -> URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20") }
        val urls = buildList {
            if (primaryArtist.isNotBlank()) {
                add("https://lrclib.net/api/search?q=${enc("$cleanTitle $primaryArtist")}")
                add("https://lrclib.net/api/search?track_name=${enc(cleanTitle)}&artist_name=${enc(primaryArtist)}")
            }
            add("https://lrclib.net/api/search?q=${enc(cleanTitle)}")
        }.distinct()

        for (url in urls) {
            val res = httpGet(url)
            if (res.code != HttpURLConnection.HTTP_OK || res.body.isNullOrBlank()) continue
            val parsed = parseSearchArray(res.body)
            if (parsed.isNotEmpty()) return parsed
        }
        return emptyList()
    }

    private fun parseSearchArray(body: String): List<LyricsCandidate> {
        return runCatching {
            val arr = JSONArray(body)
            val list = mutableListOf<LyricsCandidate>()
            for (i in 0 until arr.length().coerceAtMost(12)) {
                val obj = arr.optJSONObject(i) ?: continue
                val synced = if (obj.isNull("syncedLyrics")) "" else obj.optString("syncedLyrics", "").takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
                val plain = if (obj.isNull("plainLyrics")) "" else obj.optString("plainLyrics", "").takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
                if (synced.isBlank() && plain.isBlank()) continue
                list.add(
                    LyricsCandidate(
                        id = obj.optLong("id"),
                        trackName = obj.optString("trackName"),
                        artistName = obj.optString("artistName"),
                        albumName = obj.optString("albumName"),
                        durationSec = obj.optDouble("duration", 0.0).toInt(),
                        syncedLyrics = synced,
                        plainLyrics = plain,
                        provider = descriptor.displayName,
                        attribution = descriptor.attributionText
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    private fun fetchExact(title: String, artist: String, album: String, durSec: Int): ProviderFetchResult {
        val enc = { s: String -> URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20") }
        val t = enc(title)
        val a = enc(artist)
        val albParam = if (album.isNotBlank() && !album.equals("Unknown Album", ignoreCase = true)) {
            "&album_name=${enc(album)}"
        } else ""
        val durParam = if (durSec > 0) "&duration=$durSec" else ""
        val res = httpGet("https://lrclib.net/api/get?track_name=$t&artist_name=$a$albParam$durParam")
        if (res.code != HttpURLConnection.HTTP_OK || res.body.isNullOrBlank()) {
            return mapHttpFailure(res)
        }
        return runCatching {
            val obj = JSONObject(res.body)
            val synced = if (obj.isNull("syncedLyrics")) "" else obj.optString("syncedLyrics", "").takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
            val plain = if (obj.isNull("plainLyrics")) "" else obj.optString("plainLyrics", "").takeUnless { it.equals("null", ignoreCase = true) }.orEmpty()
            if (synced.isBlank() && plain.isBlank()) {
                return@runCatching ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 200)
            }
            ProviderFetchResult(
                candidate = LyricsCandidate(
                    id = obj.optLong("id"),
                    trackName = obj.optString("trackName"),
                    artistName = obj.optString("artistName"),
                    albumName = obj.optString("albumName"),
                    durationSec = obj.optDouble("duration", 0.0).toInt(),
                    syncedLyrics = synced,
                    plainLyrics = plain,
                    provider = descriptor.displayName,
                    attribution = descriptor.attributionText
                ),
                status = ProviderResponseStatus.HIT,
                httpStatus = 200
            )
        }.getOrElse {
            ProviderFetchResult(status = ProviderResponseStatus.MALFORMED, httpStatus = res.code)
        }
    }
}

/**
 * Optional, disabled-by-default community CC0-1.0 TTML corpus provider (zero AGPL code).
 * Uses `metadata/raw-lyrics-index.jsonl` from `amll-dev/amll-ttml-db` (cached in memory for 6 hours)
 * to resolve both ISRC and normalized title/artist matches to their exact `raw-lyrics/<file>.ttml`.
 */
internal class AmllTtmlDbLyricsProvider(
    private val httpGet: (String) -> LyricsRepository.HttpResult
) : LyricsProvider {
    override val descriptor: LyricsProviderDescriptor = LyricsProviderCatalog.AMLL_TTML_DB

    private data class AmllIndexEntry(
        val fileName: String,
        val isrcs: List<String>,
        val titles: List<String>,
        val artists: List<String>,
        val album: String
    )

    @Volatile private var cachedIndex: List<AmllIndexEntry>? = null
    @Volatile private var indexFetchedAtMs: Long = 0L

    private fun getOrLoadIndex(): List<AmllIndexEntry> {
        val now = System.currentTimeMillis()
        val existing = cachedIndex
        if (existing != null && (now - indexFetchedAtMs) < 6 * 3600_000L) {
            return existing
        }
        val res = httpGet("https://raw.githubusercontent.com/amll-dev/amll-ttml-db/main/metadata/raw-lyrics-index.jsonl")
        if (res.code != HttpURLConnection.HTTP_OK || res.body.isNullOrBlank()) {
            return existing.orEmpty()
        }
        val parsed = ArrayList<AmllIndexEntry>()
        res.body.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) return@forEach
            runCatching {
                val obj = JSONObject(trimmed)
                val fileName = obj.optString("rawLyricFile")
                if (fileName.isBlank()) return@runCatching
                val metaArr = obj.optJSONArray("metadata") ?: return@runCatching
                val isrcs = mutableListOf<String>()
                val titles = mutableListOf<String>()
                val artists = mutableListOf<String>()
                var album = ""
                for (i in 0 until metaArr.length()) {
                    val pair = metaArr.optJSONArray(i) ?: continue
                    if (pair.length() < 2) continue
                    val key = pair.optString(0)
                    val vals = pair.optJSONArray(1) ?: continue
                    for (j in 0 until vals.length()) {
                        val v = vals.optString(j).trim()
                        if (v.isBlank()) continue
                        when (key) {
                            "isrc" -> isrcs.add(LyricsMatchValidator.normalizeIsrc(v))
                            "musicName" -> titles.add(v)
                            "artists" -> artists.add(v)
                            "album" -> if (album.isBlank()) album = v
                        }
                    }
                }
                if (isrcs.isNotEmpty() || titles.isNotEmpty()) {
                    parsed.add(AmllIndexEntry(fileName, isrcs, titles, artists, album))
                }
            }
        }
        cachedIndex = parsed
        indexFetchedAtMs = now
        return parsed
    }

    private fun findMatches(recording: RecordingMetadata, maxHits: Int): List<AmllIndexEntry> {
        val index = getOrLoadIndex()
        if (index.isEmpty()) return emptyList()
        val cleanIsrc = LyricsMatchValidator.normalizeIsrc(recording.isrc)
        val normTitle = LyricsRepository.normalizeTitle(recording.title).lowercase()
        val normArtist = LyricsRepository.primaryArtistToken(recording.artist).lowercase()

        val hits = mutableListOf<AmllIndexEntry>()
        if (cleanIsrc.isNotBlank()) {
            // Prefer newest submission (later in index) for exact ISRC
            for (i in index.lastIndex downTo 0) {
                val entry = index[i]
                if (cleanIsrc in entry.isrcs) {
                    hits.add(entry)
                    if (hits.size >= maxHits) return hits
                }
            }
        }
        if (normTitle.isNotBlank()) {
            for (i in index.lastIndex downTo 0) {
                val entry = index[i]
                if (entry in hits) continue
                val titleMatch = entry.titles.any { it.lowercase() == normTitle || it.lowercase().contains(normTitle) }
                if (!titleMatch) continue
                val artistMatch = normArtist.isBlank() || entry.artists.any {
                    it.lowercase().contains(normArtist) || normArtist.contains(it.lowercase())
                }
                if (artistMatch) {
                    hits.add(entry)
                    if (hits.size >= maxHits) return hits
                }
            }
        }
        return hits
    }

    private fun fetchEntry(entry: AmllIndexEntry, recording: RecordingMetadata): ProviderFetchResult {
        val encodedFile = URLEncoder.encode(entry.fileName, "UTF-8").replace("+", "%20")
        val res = httpGet("https://raw.githubusercontent.com/amll-dev/amll-ttml-db/main/raw-lyrics/$encodedFile")
        if (res.code != HttpURLConnection.HTTP_OK || res.body.isNullOrBlank()) {
            return mapHttpFailure(res)
        }
        if (!res.body.contains("<p", ignoreCase = true)) {
            return ProviderFetchResult(status = ProviderResponseStatus.MALFORMED, httpStatus = 200)
        }
        return ProviderFetchResult(
            candidate = LyricsCandidate(
                id = entry.fileName.hashCode().toLong(),
                trackName = entry.titles.firstOrNull().orEmpty().ifBlank { recording.title },
                artistName = entry.artists.joinToString(", ").ifBlank { recording.artist },
                albumName = entry.album.ifBlank { recording.album },
                durationSec = (recording.durationMs / 1000L).toInt(),
                syncedLyrics = res.body,
                plainLyrics = "",
                provider = descriptor.displayName,
                attribution = descriptor.attributionText,
                isrc = entry.isrcs.firstOrNull().orEmpty()
            ),
            status = ProviderResponseStatus.HIT,
            httpStatus = 200
        )
    }

    override fun fetchBest(recording: RecordingMetadata, requireSynced: Boolean): ProviderFetchResult {
        val matches = findMatches(recording, maxHits = 2)
        if (matches.isEmpty()) {
            return ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 200)
        }
        for (entry in matches) {
            val res = fetchEntry(entry, recording)
            if (res.status == ProviderResponseStatus.HIT || res.status == ProviderResponseStatus.RATE_LIMITED) {
                return res
            }
        }
        return ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 200)
    }

    override fun searchCandidates(recording: RecordingMetadata): List<LyricsCandidate> {
        return findMatches(recording, maxHits = 3).mapNotNull { entry ->
            fetchEntry(entry, recording).candidate
        }
    }
}

/**
 * Clean-room HTTP client for Better Lyrics public TTML cache (`lyrics-api.boidu.dev` / `api.betterlyrics.org`).
 * Enabled temporarily during open-source testing; isolated here for easy removal prior to commercial Play Store audit.
 */
internal class BetterLyricsProvider(
    private val httpGet: (String) -> LyricsRepository.HttpResult
) : LyricsProvider {
    override val descriptor: LyricsProviderDescriptor = LyricsProviderCatalog.BETTER_LYRICS

    private val hosts = listOf(
        "https://lyrics-api.boidu.dev",
        "https://api.betterlyrics.org"
    )

    override fun fetchBest(recording: RecordingMetadata, requireSynced: Boolean): ProviderFetchResult {
        val cleanTitle = LyricsRepository.normalizeTitle(recording.title)
        val primaryArtist = LyricsRepository.primaryArtistToken(recording.artist)
        val fullArtist = recording.artist.trim()
        if (cleanTitle.isBlank()) return ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND)

        val artistAttempts = buildList {
            if (fullArtist.isNotBlank()) add(fullArtist)
            if (primaryArtist.isNotBlank() && !primaryArtist.equals(fullArtist, ignoreCase = true)) add(primaryArtist)
        }.ifEmpty { listOf("") }

        val enc = { s: String -> URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20") }
        val durSec = (recording.durationMs / 1000L).toInt()
        var lastFailure: ProviderFetchResult? = null

        for (artist in artistAttempts) {
            for (host in hosts) {
                val durParam = if (durSec > 0) "&d=$durSec" else ""
                val albumParam = if (recording.album.isNotBlank() && !recording.album.equals("Unknown Album", ignoreCase = true)) {
                    "&al=${enc(recording.album)}"
                } else ""
                val url = "$host/getLyrics?s=${enc(cleanTitle)}&a=${enc(artist)}$albumParam$durParam"
                val res = httpGet(url)
                if (res.code == 429 || res.code == 503) {
                    return mapHttpFailure(res)
                }
                if (res.code == HttpURLConnection.HTTP_OK && !res.body.isNullOrBlank()) {
                    val parsed = parseResponse(res.body, cleanTitle, artist.ifBlank { recording.artist }, recording.album, durSec)
                    if (parsed != null) {
                        return ProviderFetchResult(candidate = parsed, status = ProviderResponseStatus.HIT, httpStatus = 200)
                    }
                } else {
                    lastFailure = mapHttpFailure(res)
                }
            }
        }
        return lastFailure ?: ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 404)
    }

    override fun searchCandidates(recording: RecordingMetadata): List<LyricsCandidate> {
        return listOfNotNull(fetchBest(recording, requireSynced = false).candidate)
    }

    private fun parseResponse(
        body: String,
        title: String,
        artist: String,
        album: String,
        durSec: Int
    ): LyricsCandidate? {
        val trimmed = body.trim()
        val rawLyrics = if (trimmed.startsWith("{")) {
            runCatching {
                val obj = JSONObject(trimmed)
                obj.optString("ttml").ifBlank { obj.optString("lyrics") }
            }.getOrDefault("")
        } else {
            trimmed
        }
        val isTtml = rawLyrics.contains("<p", ignoreCase = true)
        val isLrc = rawLyrics.contains("[") && rawLyrics.contains("]")
        if (!isTtml && !isLrc) return null
        return LyricsCandidate(
            id = "bl|$title|$artist".hashCode().toLong(),
            trackName = title,
            artistName = artist,
            albumName = album,
            durationSec = durSec,
            syncedLyrics = rawLyrics,
            plainLyrics = "",
            provider = descriptor.displayName,
            attribution = descriptor.attributionText
        )
    }
}


/**
 * Clean-room HTTP client for Lastwave Lyrics API (https://clashgram.org/docs).
 * Uses GET /v1/lyrics (ISRC & title/artist/duration) and GET /v1/search with User-Agent identification,
 * converting structured word/line JSON payloads into standard TTML or LRC for LrcParser.
 */
internal class LastwaveLyricsProvider(
    private val httpGet: (String) -> LyricsRepository.HttpResult
) : LyricsProvider {
    override val descriptor: LyricsProviderDescriptor = LyricsProviderCatalog.LASTWAVE

    private val baseUrl = "https://clashgram.org"

    override fun fetchBest(recording: RecordingMetadata, requireSynced: Boolean): ProviderFetchResult {
        val enc = { s: String -> URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20") }
        val durSec = (recording.durationMs / 1000L).toInt()
        val isrc = recording.isrc.trim()

        if (isrc.isNotBlank()) {
            val isrcRes = httpGet("$baseUrl/v1/lyrics?isrc=${enc(isrc)}")
            if (isrcRes.code == 429 || isrcRes.code == 503) return mapHttpFailure(isrcRes)
            if (isrcRes.code == HttpURLConnection.HTTP_OK && !isrcRes.body.isNullOrBlank()) {
                val cand = parseLyricsObject(isrcRes.body, requireSynced)
                if (cand != null) {
                    return ProviderFetchResult(candidate = cand, status = ProviderResponseStatus.HIT, httpStatus = 200)
                }
            }
        }

        val cleanTitle = LyricsRepository.normalizeTitle(recording.title)
        val primaryArtist = LyricsRepository.primaryArtistToken(recording.artist)
        val fullArtist = recording.artist.trim()
        if (cleanTitle.isBlank()) return ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND)

        val artistAttempts = buildList {
            if (fullArtist.isNotBlank()) add(fullArtist)
            if (primaryArtist.isNotBlank() && !primaryArtist.equals(fullArtist, ignoreCase = true)) add(primaryArtist)
        }.ifEmpty { listOf("") }

        var lastFailure: ProviderFetchResult? = null
        for (artist in artistAttempts) {
            val durParam = if (durSec > 0) "&duration=$durSec" else ""
            val albumParam = if (recording.album.isNotBlank() && !recording.album.equals("Unknown Album", ignoreCase = true)) {
                "&album=${enc(recording.album)}"
            } else ""
            val artistParam = if (artist.isNotBlank()) "&artist=${enc(artist)}" else ""
            val url = "$baseUrl/v1/lyrics?title=${enc(cleanTitle)}$artistParam$albumParam$durParam"
            val res = httpGet(url)
            if (res.code == 429 || res.code == 503) return mapHttpFailure(res)
            if (res.code == HttpURLConnection.HTTP_OK && !res.body.isNullOrBlank()) {
                val cand = parseLyricsObject(res.body, requireSynced)
                if (cand != null) {
                    return ProviderFetchResult(candidate = cand, status = ProviderResponseStatus.HIT, httpStatus = 200)
                }
            } else {
                lastFailure = mapHttpFailure(res)
            }
        }

        return lastFailure ?: ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 404)
    }

    override fun searchCandidates(recording: RecordingMetadata): List<LyricsCandidate> {
        val cleanTitle = LyricsRepository.normalizeTitle(recording.title)
        val primaryArtist = LyricsRepository.primaryArtistToken(recording.artist)
        val q = listOf(cleanTitle, primaryArtist).filter { it.isNotBlank() }.joinToString(" ")
        if (q.isBlank()) return emptyList()
        val enc = { s: String -> URLEncoder.encode(s.trim(), "UTF-8").replace("+", "%20") }
        val res = httpGet("$baseUrl/v1/search?q=${enc(q)}&limit=6")
        if (res.code != HttpURLConnection.HTTP_OK || res.body.isNullOrBlank()) return emptyList()
        val results = runCatching { JSONObject(res.body).optJSONArray("results") }.getOrNull() ?: return emptyList()
        val out = mutableListOf<LyricsCandidate>()
        for (i in 0 until minOf(results.length(), 4)) {
            val item = results.optJSONObject(i) ?: continue
            val t = item.optString("title").trim()
            val a = item.optString("artist").trim()
            if (t.isBlank()) continue
            val dMs = item.optLong("durationMs", 0L)
            val subRes = httpGet("$baseUrl/v1/lyrics?title=${enc(t)}&artist=${enc(a)}" + if (dMs > 0L) "&duration=${dMs / 1000L}" else "")
            if (subRes.code == HttpURLConnection.HTTP_OK && !subRes.body.isNullOrBlank()) {
                parseLyricsObject(subRes.body, requireSynced = false)?.let { out += it }
            }
        }
        return out
    }

    private fun parseLyricsObject(body: String, requireSynced: Boolean): LyricsCandidate? {
        val obj = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val linesArr = obj.optJSONArray("lines") ?: return null
        if (linesArr.length() == 0) return null

        val syncType = obj.optString("syncType").lowercase()
        var hasWords = false
        for (i in 0 until linesArr.length()) {
            val lineObj = linesArr.optJSONObject(i) ?: continue
            val wordsArr = lineObj.optJSONArray("words")
            if (wordsArr != null && wordsArr.length() > 0) {
                hasWords = true
                break
            }
        }

        val syncedPayload = if (hasWords || syncType == "word") {
            buildTtmlFromLines(linesArr)
        } else {
            buildLrcFromLines(linesArr)
        }

        if (syncedPayload.isBlank()) return null
        if (requireSynced && !syncedPayload.contains("<p") && !syncedPayload.contains("[")) return null

        val id = obj.optLong("id", 0L).takeIf { it > 0L }
            ?: "lw|${obj.optString("title")}|${obj.optString("artist")}".hashCode().toLong()
        val durSec = (obj.optLong("durationMs", 0L) / 1000L).toInt()
        return LyricsCandidate(
            id = id,
            trackName = obj.optString("title").ifBlank { "Unknown" },
            artistName = obj.optString("artist"),
            albumName = obj.optString("album"),
            durationSec = durSec,
            syncedLyrics = syncedPayload,
            plainLyrics = "",
            provider = descriptor.displayName,
            attribution = descriptor.attributionText
        )
    }

    private fun buildTtmlFromLines(linesArr: org.json.JSONArray): String {
        val sb = StringBuilder()
        sb.append("<tt xmlns=\"http://www.w3.org/ns/ttml\" xmlns:ttm=\"http://www.w3.org/ns/ttml#metadata\"><body><div>")
        for (i in 0 until linesArr.length()) {
            val lineObj = linesArr.optJSONObject(i) ?: continue
            val startMs = lineObj.optLong("start", -1L)
            val endMs = lineObj.optLong("end", -1L)
            if (startMs < 0L) continue
            val safeEnd = if (endMs > startMs) endMs else startMs + 3000L
            val roleAttr = if (lineObj.optBoolean("isBg", false)) " ttm:role=\"x-bg\"" else ""
            val agent = lineObj.optString("vocalist").trim()
            val agentAttr = if (agent.isNotBlank()) " ttm:agent=\"${escapeXml(agent)}\"" else ""
            sb.append("<p begin=\"${formatTtmlMs(startMs)}\" end=\"${formatTtmlMs(safeEnd)}\"$roleAttr$agentAttr>")
            val wordsArr = lineObj.optJSONArray("words")
            if (wordsArr != null && wordsArr.length() > 0) {
                for (w in 0 until wordsArr.length()) {
                    val wordObj = wordsArr.optJSONObject(w) ?: continue
                    val wText = wordObj.optString("text")
                    if (wText.isEmpty()) continue
                    val wStart = wordObj.optLong("start", startMs)
                    val wEnd = wordObj.optLong("end", wStart + 250L).coerceAtLeast(wStart + 1L)
                    sb.append("<span begin=\"${formatTtmlMs(wStart)}\" end=\"${formatTtmlMs(wEnd)}\">")
                    sb.append(escapeXml(wText))
                    sb.append("</span>")
                }
            } else {
                sb.append(escapeXml(lineObj.optString("text")))
            }
            sb.append("</p>")
        }
        sb.append("</div></body></tt>")
        return sb.toString()
    }

    private fun buildLrcFromLines(linesArr: org.json.JSONArray): String {
        val sb = StringBuilder()
        for (i in 0 until linesArr.length()) {
            val lineObj = linesArr.optJSONObject(i) ?: continue
            val startMs = lineObj.optLong("start", -1L)
            val text = lineObj.optString("text").trim()
            if (startMs < 0L || text.isEmpty()) continue
            val totalSec = startMs / 1000L
            val min = totalSec / 60L
            val sec = totalSec % 60L
            val cs = (startMs % 1000L) / 10L
            sb.append(String.format(java.util.Locale.US, "[%02d:%02d.%02d]%s\n", min, sec, cs, text))
        }
        return sb.toString().trim()
    }

    private fun formatTtmlMs(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val hrs = safe / 3_600_000L
        val mins = (safe % 3_600_000L) / 60_000L
        val secs = (safe % 60_000L) / 1000L
        val remMs = safe % 1000L
        return String.format(java.util.Locale.US, "%02d:%02d:%02d.%03d", hrs, mins, secs, remMs)
    }

    private fun escapeXml(s: String): String = s
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
