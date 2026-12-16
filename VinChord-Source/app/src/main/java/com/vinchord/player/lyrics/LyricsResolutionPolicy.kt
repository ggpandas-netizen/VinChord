package com.vinchord.player.lyrics

import java.text.Normalizer
import kotlin.math.abs

/**
 * Deterministic source classification for VinChord's local-first lyrics resolution policy (P0.1).
 * Lower [precedenceRank] wins automatically when selecting between local/authoritative sources.
 */
enum class LyricsSourceType(val precedenceRank: Int) {
    USER_SELECTED(1),
    USER_IMPORTED(2),
    EMBEDDED_WORD_SYNCED(3),
    EMBEDDED_LINE_SYNCED(4),
    SIDECAR_FILE(5),
    CACHED_ONLINE(6),
    ONLINE_PROVIDER(7),
    EMBEDDED_PLAIN(8),
    NONE(99)
}

/**
 * Canonical source identifiers and backward-compatible legacy row classifiers (P0.2).
 * Recognizes both canonical `"Imported File"` and legacy `"Imported"` Room rows seamlessly.
 */
object LyricsSourceId {
    const val CANONICAL_IMPORTED = "Imported File"
    const val LEGACY_IMPORTED = "Imported"
    const val SELECTED_PREFIX = "Selected: "
    const val EMBEDDED = "Embedded"
    const val SIDECAR_TTML = "Local File (.ttml)"
    const val SIDECAR_LRC = "Local File (.lrc)"
    const val MANUAL_OFFSET_ONLY = "Manual"

    fun isUserImported(source: String): Boolean {
        val trimmed = source.trim()
        return trimmed.equals(CANONICAL_IMPORTED, ignoreCase = true) ||
            trimmed.equals(LEGACY_IMPORTED, ignoreCase = true)
    }

    fun isUserSelected(source: String): Boolean {
        return source.trim().startsWith("Selected:", ignoreCase = true)
    }

    fun isManualAuthoritative(source: String): Boolean {
        return isUserSelected(source) || isUserImported(source)
    }

    fun normalizeSourceId(source: String): String {
        val trimmed = source.trim()
        return when {
            isUserImported(trimmed) -> CANONICAL_IMPORTED
            isUserSelected(trimmed) -> {
                val provider = trimmed.substringAfter(':').trim()
                if (provider.isBlank()) "Selected: Online" else "$SELECTED_PREFIX$provider"
            }
            else -> trimmed
        }
    }

    fun selectedSourceFor(providerId: String): String {
        val clean = providerId.trim().ifBlank { "Online" }
        return "$SELECTED_PREFIX$clean"
    }

    fun inferProviderId(source: String): String {
        val trimmed = source.trim()
        return when {
            isUserSelected(trimmed) -> trimmed.substringAfter(':').trim().lowercase()
            isUserImported(trimmed) -> "local_import"
            trimmed.equals(EMBEDDED, ignoreCase = true) -> "embedded"
            trimmed.startsWith("Local File", ignoreCase = true) -> "local_sidecar"
            trimmed.contains("lrc.red", ignoreCase = true) -> "lrc_red"
            trimmed.contains("lastwave", ignoreCase = true) || trimmed.contains("clashgram", ignoreCase = true) -> "lastwave"
            trimmed.contains("better lyrics", ignoreCase = true) -> "better_lyrics"
            trimmed.contains("lrclib", ignoreCase = true) -> "lrclib"
            trimmed.isBlank() -> ""
            else -> trimmed.lowercase().replace(Regex("[^a-z0-9_]+"), "_")
        }
    }

    fun inferAttribution(source: String, explicitAttribution: String = ""): String {
        if (explicitAttribution.isNotBlank()) return explicitAttribution
        return when {
            source.contains("lrc.red", ignoreCase = true) -> "Lyrics via lrc.red"
            source.contains("lastwave", ignoreCase = true) || source.contains("clashgram", ignoreCase = true) -> "Lyrics via Lastwave Lyrics"
            source.contains("better lyrics", ignoreCase = true) -> "Lyrics via Better Lyrics"
            source.contains("lrclib", ignoreCase = true) -> "Lyrics via LRCLIB"
            else -> ""
        }
    }
}

/**
 * Validates parsed timelines before an embedded or sidecar synced source is accepted (P0.1 / P0.3).
 */
object LyricsTimelineValidator {
    private const val MAX_REASONABLE_TIMESTAMP_MS = 24L * 60L * 60L * 1000L

    fun isValidSyncedTimeline(parsed: ParsedLyrics): Boolean {
        if (parsed.syncType != LyricsSyncType.WORD_SYNCED && parsed.syncType != LyricsSyncType.LINE_SYNCED) {
            return false
        }
        if (parsed.lines.isEmpty()) return false
        var hasNonBlankLine = false
        var prevTimeMs = -1L
        for (line in parsed.lines) {
            if (line.timeMs < 0L || line.timeMs > MAX_REASONABLE_TIMESTAMP_MS) return false
            if (prevTimeMs >= 0L && line.timeMs < prevTimeMs) return false
            prevTimeMs = line.timeMs
            if (line.text.isNotBlank()) hasNonBlankLine = true
            if (line.words.isNotEmpty()) {
                var prevWordMs = -1L
                for (w in line.words) {
                    if (w.timeMs < 0L || w.timeMs > MAX_REASONABLE_TIMESTAMP_MS) return false
                    if (prevWordMs >= 0L && w.timeMs < prevWordMs) return false
                    if (w.endTimeMs >= 0L && w.endTimeMs < w.timeMs) return false
                    prevWordMs = w.timeMs
                }
            }
        }
        return hasNonBlankLine
    }

    fun hasUsableContent(parsed: ParsedLyrics): Boolean {
        if (parsed.lines.isEmpty()) return false
        return parsed.lines.any { it.text.isNotBlank() }
    }
}

/**
 * Metadata snapshot used for recording identity validation (P0.6).
 */
data class RecordingMetadata(
    val title: String,
    val artist: String,
    val album: String = "",
    val durationMs: Long = 0L,
    val isrc: String = ""
)

data class MatchValidationResult(
    val accepted: Boolean,
    val confidenceScore: Int,
    val isExactIsrcMatch: Boolean,
    val versionMismatch: Boolean,
    val durationDiffSec: Int?,
    val reason: String
)

/**
 * Recording match validator (P0.6): validates ISRC, normalized title, primary/featured artist,
 * album, duration tolerance, and substantive version qualifiers (live, acoustic, remix, karaoke,
 * instrumental, sped-up/slowed, acapella) so mismatched recordings never silently win.
 */
object LyricsMatchValidator {
    private val parensRegex = Regex("\\s*[\\(\\[].*?[\\)\\]]")
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}\\s]+")
    private val multiSpaceRegex = Regex("\\s+")

    // Version qualifiers that materially change lyrical timing or content
    private val substantiveQualifiers = listOf(
        "live",
        "acoustic",
        "remix",
        "instrumental",
        "karaoke",
        "sped up",
        "slowed",
        "acapella",
        "a cappella",
        "unplugged",
        "demo",
        "radio edit",
        "extended"
    )

    fun normalizeCoreTitle(raw: String): String {
        val stripped = parensRegex.replace(raw, " ")
        return normalizeText(stripped).ifBlank { normalizeText(raw) }
    }

    fun normalizeText(raw: String): String {
        if (raw.isBlank()) return ""
        val decomposed = Normalizer.normalize(raw.lowercase(), Normalizer.Form.NFKD)
        val noDiacritics = decomposed.replace(Regex("\\p{M}+"), "")
        return multiSpaceRegex.replace(nonWordRegex.replace(noDiacritics, " "), " ").trim()
    }

    fun normalizeIsrc(raw: String): String {
        val clean = raw.trim().uppercase().replace("-", "").replace(" ", "")
        return if (clean.length == 12 && clean.all { it.isLetterOrDigit() }) clean else ""
    }

    fun extractArtistTokens(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return raw.split(Regex("(?i)\\s*(?:;|,|&|\\bfeat\\.?\\b|\\bft\\.?\\b|\\bfeaturing\\b|\\bx\\b)\\s*"))
            .map { normalizeText(it) }
            .filter { it.isNotBlank() }
            .distinct()
    }

    fun extractVersionQualifiers(rawTitle: String, rawAlbum: String = ""): Set<String> {
        val combined = "${rawTitle.lowercase()} ${rawAlbum.lowercase()}"
        val found = LinkedHashSet<String>()
        for (q in substantiveQualifiers) {
            val pattern = Regex("(?i)(?:^|[\\s\\(\\[\\-/])${Regex.escape(q)}(?:$|[\\s\\)\\]\\-/])")
            if (pattern.containsMatchIn(combined)) {
                found.add(if (q == "a cappella") "acapella" else q)
            }
        }
        return found
    }

    fun validate(recording: RecordingMetadata, candidate: LyricsCandidate): MatchValidationResult {
        val recIsrc = normalizeIsrc(recording.isrc)
        val candIsrc = normalizeIsrc(candidate.isrc)
        val exactIsrc = recIsrc.isNotBlank() && candIsrc.isNotBlank() && recIsrc == candIsrc

        val recTitle = normalizeCoreTitle(recording.title)
        val candTitle = normalizeCoreTitle(candidate.trackName)
        val recArtists = extractArtistTokens(recording.artist)
        val candArtists = extractArtistTokens(candidate.artistName)
        val recPrimaryArtist = recArtists.firstOrNull().orEmpty()
        val candArtistNorm = normalizeText(candidate.artistName)

        val recDurSec = if (recording.durationMs > 0L) (recording.durationMs / 1000L).toInt() else 0
        val durDiff = if (recDurSec > 0 && candidate.durationSec > 0) abs(candidate.durationSec - recDurSec) else null

        val recQuals = extractVersionQualifiers(recording.title, recording.album)
        val candQuals = extractVersionQualifiers(candidate.trackName, candidate.albumName)
        val versionMismatch = recQuals != candQuals && (recQuals.isNotEmpty() || candQuals.isNotEmpty())

        if (exactIsrc) {
            return MatchValidationResult(
                accepted = true,
                confidenceScore = 100,
                isExactIsrcMatch = true,
                versionMismatch = false,
                durationDiffSec = durDiff,
                reason = "Exact ISRC match"
            )
        }

        var score = 0
        val titleMatched: Boolean
        when {
            recTitle.isNotBlank() && candTitle == recTitle -> {
                score += 50
                titleMatched = true
            }
            recTitle.isNotBlank() && candTitle.isNotBlank() &&
                (candTitle.contains(recTitle) || recTitle.contains(candTitle)) -> {
                score += 28
                titleMatched = true
            }
            else -> titleMatched = false
        }

        if (!titleMatched) {
            return MatchValidationResult(
                accepted = false,
                confidenceScore = 0,
                isExactIsrcMatch = false,
                versionMismatch = versionMismatch,
                durationDiffSec = durDiff,
                reason = "Title mismatch"
            )
        }

        // Artist verification (primary + featured overlap)
        val artistMatched = when {
            recPrimaryArtist.isNotBlank() && candArtists.any { it == recPrimaryArtist } -> {
                score += 36
                true
            }
            recPrimaryArtist.isNotBlank() && candArtistNorm.contains(recPrimaryArtist) -> {
                score += 28
                true
            }
            recArtists.isNotEmpty() && candArtists.any { ca -> recArtists.any { ra -> ca == ra || ca.contains(ra) } } -> {
                score += 22
                true
            }
            recArtists.isEmpty() -> true
            else -> {
                score -= 25
                false
            }
        }

        // Album confirmation bonus
        val recAlbum = normalizeText(recording.album)
        val candAlbum = normalizeText(candidate.albumName)
        if (recAlbum.isNotBlank() && candAlbum.isNotBlank() &&
            !recAlbum.equals("unknown album", ignoreCase = true)
        ) {
            if (recAlbum == candAlbum || candAlbum.contains(recAlbum) || recAlbum.contains(candAlbum)) {
                score += 12
            }
        }

        // Duration verification
        if (durDiff != null) {
            when {
                durDiff <= 2 -> score += 26
                durDiff <= 5 -> score += 14
                durDiff <= 10 -> score += 0
                durDiff <= 18 -> score -= 30
                else -> {
                    return MatchValidationResult(
                        accepted = false,
                        confidenceScore = (score - 50).coerceAtLeast(0),
                        isExactIsrcMatch = false,
                        versionMismatch = versionMismatch,
                        durationDiffSec = durDiff,
                        reason = "Duration mismatch (${durDiff}s)"
                    )
                }
            }
        }

        // Version qualifier guard (prevents Live / Remix / Instrumental / Karaoke from silently winning)
        if (versionMismatch) {
            score -= 48
        }

        val accepted = score >= 52 && artistMatched && !versionMismatch
        val reason = when {
            versionMismatch -> "Version qualifier mismatch"
            !artistMatched -> "Artist mismatch"
            accepted -> "Validated match"
            else -> "Low confidence ($score)"
        }
        return MatchValidationResult(
            accepted = accepted,
            confidenceScore = score.coerceIn(0, 100),
            isExactIsrcMatch = false,
            versionMismatch = versionMismatch,
            durationDiffSec = durDiff,
            reason = reason
        )
    }

    fun pickBestValidated(
        recording: RecordingMetadata,
        candidates: List<LyricsCandidate>,
        requireSynced: Boolean
    ): Pair<LyricsCandidate, MatchValidationResult>? {
        val pool = if (requireSynced) candidates.filter { it.syncedLyrics.isNotBlank() } else candidates
        if (pool.isEmpty()) return null
        return pool
            .map { cand -> cand to validate(recording, cand) }
            .filter { (_, res) -> res.accepted }
            .maxByOrNull { (cand, res) ->
                val syncBonus = if (cand.syncedLyrics.isNotBlank()) 12 else 0
                res.confidenceScore + syncBonus
            }
    }
}

/**
 * Pure-Kotlin deterministic source resolver (P0.1) so all precedence rules are unit-testable
 * without Android Context or Room dependencies.
 */
object LyricsPrecedenceResolver {
    data class StoredLyricsSnapshot(
        val syncedContent: String,
        val plainLyrics: String,
        val source: String,
        val attribution: String = "",
        val syncOffsetMs: Long = 0L
    )

    data class SidecarSnapshot(
        val content: String,
        val sourceLabel: String
    )

    data class ResolutionResult(
        val lyrics: ParsedLyrics,
        val shouldCheckOnlineForBetterSync: Boolean = false
    )

    fun resolveLocalAndCache(
        stored: StoredLyricsSnapshot?,
        embeddedRaw: String,
        sidecars: List<SidecarSnapshot>,
        allowOnline: Boolean
    ): ResolutionResult? {
        val preservedOffset = stored?.syncOffsetMs ?: 0L

        // 1 & 2. User-selected or user-imported lyrics ALWAYS win over embedded, sidecar, and cache
        if (stored != null && LyricsSourceId.isManualAuthoritative(stored.source) &&
            (stored.syncedContent.isNotBlank() || stored.plainLyrics.isNotBlank())
        ) {
            val normalizedSource = LyricsSourceId.normalizeSourceId(stored.source)
            val sourceType = if (LyricsSourceId.isUserSelected(normalizedSource)) {
                LyricsSourceType.USER_SELECTED
            } else {
                LyricsSourceType.USER_IMPORTED
            }
            val parsed = LrcParser.parse(
                syncedContent = stored.syncedContent,
                plainLyrics = stored.plainLyrics,
                source = normalizedSource,
                attribution = LyricsSourceId.inferAttribution(normalizedSource, stored.attribution),
                syncOffsetMs = stored.syncOffsetMs,
                sourceType = sourceType,
                providerId = LyricsSourceId.inferProviderId(normalizedSource)
            )
            if (LyricsTimelineValidator.hasUsableContent(parsed)) {
                return ResolutionResult(lyrics = parsed, shouldCheckOnlineForBetterSync = false)
            }
        }

        // Parse embedded lyrics once if present
        val embeddedParsed = if (embeddedRaw.isNotBlank()) {
            val rawParsed = LrcParser.parse(
                syncedContent = embeddedRaw,
                plainLyrics = embeddedRaw,
                source = LyricsSourceId.EMBEDDED,
                syncOffsetMs = preservedOffset,
                providerId = "embedded"
            )
            val validSynced = LyricsTimelineValidator.isValidSyncedTimeline(rawParsed)
            when {
                validSynced && rawParsed.syncType == LyricsSyncType.WORD_SYNCED ->
                    rawParsed.copy(sourceType = LyricsSourceType.EMBEDDED_WORD_SYNCED)
                validSynced && rawParsed.syncType == LyricsSyncType.LINE_SYNCED ->
                    rawParsed.copy(sourceType = LyricsSourceType.EMBEDDED_LINE_SYNCED)
                LyricsTimelineValidator.hasUsableContent(rawParsed) ->
                    rawParsed.copy(
                        syncType = LyricsSyncType.PLAIN,
                        sourceType = LyricsSourceType.EMBEDDED_PLAIN,
                        syncOffsetMs = 0L
                    )
                else -> null
            }
        } else null

        // 3 & 4. Valid embedded word-synced or line-synced lyrics win over sidecars and online
        if (embeddedParsed != null &&
            (embeddedParsed.sourceType == LyricsSourceType.EMBEDDED_WORD_SYNCED ||
                embeddedParsed.sourceType == LyricsSourceType.EMBEDDED_LINE_SYNCED)
        ) {
            return ResolutionResult(lyrics = embeddedParsed, shouldCheckOnlineForBetterSync = false)
        }

        // 5. Local sibling sidecars (.ttml before .lrc); validate each so a malformed file falls through
        var bestPlainSidecar: ParsedLyrics? = null
        for (sidecar in sidecars) {
            if (sidecar.content.isBlank()) continue
            val parsed = LrcParser.parse(
                syncedContent = sidecar.content,
                plainLyrics = sidecar.content,
                source = sidecar.sourceLabel,
                syncOffsetMs = preservedOffset,
                sourceType = LyricsSourceType.SIDECAR_FILE,
                providerId = "local_sidecar"
            )
            if (LyricsTimelineValidator.isValidSyncedTimeline(parsed)) {
                return ResolutionResult(lyrics = parsed, shouldCheckOnlineForBetterSync = false)
            }
            if (bestPlainSidecar == null && LyricsTimelineValidator.hasUsableContent(parsed)) {
                bestPlainSidecar = parsed
            }
        }

        // 6. Valid cached online lyrics (if synced, prefer over plain embedded; if plain, keep embedded plain)
        if (stored != null && !LyricsSourceId.isManualAuthoritative(stored.source) &&
            stored.source != LyricsSourceId.MANUAL_OFFSET_ONLY &&
            (stored.syncedContent.isNotBlank() || stored.plainLyrics.isNotBlank())
        ) {
            val cachedSource = stored.source.ifBlank { "Cached" }
            val cachedParsed = LrcParser.parse(
                syncedContent = stored.syncedContent,
                plainLyrics = stored.plainLyrics,
                source = cachedSource,
                attribution = LyricsSourceId.inferAttribution(cachedSource, stored.attribution),
                syncOffsetMs = stored.syncOffsetMs,
                sourceType = LyricsSourceType.CACHED_ONLINE,
                providerId = LyricsSourceId.inferProviderId(cachedSource)
            )
            if (LyricsTimelineValidator.isValidSyncedTimeline(cachedParsed)) {
                return ResolutionResult(lyrics = cachedParsed, shouldCheckOnlineForBetterSync = false)
            }
            if (embeddedParsed == null && bestPlainSidecar == null && LyricsTimelineValidator.hasUsableContent(cachedParsed)) {
                return ResolutionResult(lyrics = cachedParsed, shouldCheckOnlineForBetterSync = allowOnline)
            }
        }

        // Embedded plain lyrics: display immediately (never empty!) and allow non-blocking background lookup for better sync
        if (embeddedParsed != null) {
            return ResolutionResult(lyrics = embeddedParsed, shouldCheckOnlineForBetterSync = allowOnline)
        }

        if (bestPlainSidecar != null) {
            return ResolutionResult(lyrics = bestPlainSidecar, shouldCheckOnlineForBetterSync = allowOnline)
        }

        return null
    }
}
