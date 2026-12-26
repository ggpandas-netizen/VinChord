package com.vinchord.player.lyrics

/**
 * Commercial clearance status for lyrics providers (P1.1).
 * Open-source code licenses NEVER imply commercial publisher rights for song lyrics.
 */
enum class LyricsCommercialStatus(val badgeLabel: String) {
    APPROVED("Approved"),
    COMMUNITY_OPT_IN("Community Opt-In"),
    PERMISSION_REQUIRED("Permission Required"),
    UNKNOWN("Unverified Terms")
}

enum class LyricsLookupMethod {
    ISRC,
    EXACT_METADATA,
    SEARCH
}

enum class LyricsFormat {
    PLAIN,
    LRC,
    ENHANCED_LRC,
    TTML
}

enum class LyricsGranularity {
    NONE,
    LINE,
    WORD,
    SYLLABLE
}

enum class ProviderResponseStatus {
    HIT,
    NOT_FOUND,
    RATE_LIMITED,
    SERVER_ERROR,
    AUTH_ERROR,
    NETWORK_ERROR,
    MALFORMED,
    SKIPPED_COOLDOWN,
    SKIPPED_UNSUPPORTED
}

data class LyricsProviderDescriptor(
    val id: String,
    val displayName: String,
    val description: String,
    val defaultEnabled: Boolean,
    val supportedLookupMethods: Set<LyricsLookupMethod>,
    val supportedFormats: Set<LyricsFormat>,
    val maxGranularity: LyricsGranularity,
    val requiresAuth: Boolean = false,
    val cooldownSecondsOnRateLimit: Long = 60L,
    val attributionText: String,
    val attributionUrl: String,
    val commercialStatus: LyricsCommercialStatus,
    val licenseSummary: String,
    val allowLocalExport: Boolean = true,
    val version: Int = 1
) {
    val capabilitySummary: String
        get() {
            val syncLabel = when (maxGranularity) {
                LyricsGranularity.SYLLABLE -> "Syllable Sync"
                LyricsGranularity.WORD -> "Word Sync"
                LyricsGranularity.LINE -> "Line Sync"
                LyricsGranularity.NONE -> "Plain Text"
            }
            val fmtLabel = supportedFormats.joinToString("/") {
                when (it) {
                    LyricsFormat.TTML -> "TTML"
                    LyricsFormat.ENHANCED_LRC -> "eLRC"
                    LyricsFormat.LRC -> "LRC"
                    LyricsFormat.PLAIN -> "Plain"
                }
            }
            return "$syncLabel · $fmtLabel"
        }
}

data class ProviderFetchResult(
    val candidate: LyricsCandidate? = null,
    val status: ProviderResponseStatus = ProviderResponseStatus.NOT_FOUND,
    val httpStatus: Int = 0,
    val retryAfterSec: Long? = null,
    val elapsedMs: Long = 0L
)

data class ProviderDiagnosticEntry(
    val providerId: String,
    val status: ProviderResponseStatus,
    val httpStatus: Int,
    val elapsedMs: Long,
    val matched: Boolean
)

/**
 * Contract for any pluggable online lyrics provider (P1.1).
 * Implementations must never log raw lyrics, API keys, or authorization headers.
 */
interface LyricsProvider {
    val descriptor: LyricsProviderDescriptor

    fun supports(recording: RecordingMetadata): Boolean {
        val hasIsrc = LyricsMatchValidator.normalizeIsrc(recording.isrc).isNotBlank()
        val hasMeta = recording.title.isNotBlank()
        return (LyricsLookupMethod.ISRC in descriptor.supportedLookupMethods && hasIsrc) ||
            (LyricsLookupMethod.EXACT_METADATA in descriptor.supportedLookupMethods && hasMeta) ||
            (LyricsLookupMethod.SEARCH in descriptor.supportedLookupMethods && hasMeta)
    }

    fun fetchBest(recording: RecordingMetadata, requireSynced: Boolean): ProviderFetchResult
    fun searchCandidates(recording: RecordingMetadata): List<LyricsCandidate>
}

/**
 * Authoritative catalog of verified, non-scraping lyrics providers (P1.2).
 * Unauthorized scrapers / GPL-locked proxies (Better Lyrics hosted key, LyricsPlus, Genius scraping,
 * QQ/Kugou/NetEase reverse-engineered endpoints) are intentionally excluded.
 */
object LyricsProviderCatalog {
    const val ID_LRC_RED = "lrc_red"
    const val ID_LASTWAVE = "lastwave"
    const val ID_BETTER_LYRICS = "better_lyrics"
    const val ID_LRCLIB = "lrclib"
    const val ID_AMLL_TTML_DB = "amll_ttml_db"

    val LRC_RED = LyricsProviderDescriptor(
        id = ID_LRC_RED,
        displayName = "lrc.red",
        description = "ISRC & search community TTML/LRC catalog with word-level timing",
        defaultEnabled = true,
        supportedLookupMethods = setOf(LyricsLookupMethod.ISRC, LyricsLookupMethod.SEARCH),
        supportedFormats = setOf(LyricsFormat.TTML, LyricsFormat.LRC),
        maxGranularity = LyricsGranularity.WORD,
        requiresAuth = false,
        cooldownSecondsOnRateLimit = 60L,
        attributionText = "Lyrics via lrc.red",
        attributionUrl = "https://lrc.red",
        commercialStatus = LyricsCommercialStatus.COMMUNITY_OPT_IN,
        licenseSummary = "Community-operated service; no formal publisher licensing grant. Client-side opt-in lookup with attribution."
    )

    val BETTER_LYRICS = LyricsProviderDescriptor(
        id = ID_BETTER_LYRICS,
        displayName = "Better Lyrics",
        description = "Community word-synced TTML lyrics cache (temporary open-source tier; review before commercial Play Store release)",
        defaultEnabled = true,
        supportedLookupMethods = setOf(LyricsLookupMethod.EXACT_METADATA, LyricsLookupMethod.SEARCH),
        supportedFormats = setOf(LyricsFormat.TTML, LyricsFormat.LRC),
        maxGranularity = LyricsGranularity.SYLLABLE,
        requiresAuth = false,
        cooldownSecondsOnRateLimit = 60L,
        attributionText = "Lyrics via Better Lyrics",
        attributionUrl = "https://better-lyrics.boidu.dev",
        commercialStatus = LyricsCommercialStatus.COMMUNITY_OPT_IN,
        licenseSummary = "Community-hosted TTML cache endpoint (original client code, zero GPL). Review/remove before closed-source Play Store launch.",
        allowLocalExport = false
    )

    val LASTWAVE = LyricsProviderDescriptor(
        id = ID_LASTWAVE,
        displayName = "Lastwave Lyrics",
        description = "Time-synced line & word-by-word lyrics API (clashgram.org) with ISRC & full-text search",
        defaultEnabled = true,
        supportedLookupMethods = setOf(LyricsLookupMethod.ISRC, LyricsLookupMethod.EXACT_METADATA, LyricsLookupMethod.SEARCH),
        supportedFormats = setOf(LyricsFormat.TTML, LyricsFormat.LRC),
        maxGranularity = LyricsGranularity.WORD,
        requiresAuth = false,
        cooldownSecondsOnRateLimit = 60L,
        attributionText = "Lyrics via Lastwave Lyrics",
        attributionUrl = "https://clashgram.org",
        commercialStatus = LyricsCommercialStatus.COMMUNITY_OPT_IN,
        licenseSummary = "Free public REST API (clashgram.org) with User-Agent identification and attribution. Server code is GPL-3.0; VinChord uses its own clean-room HTTP client."
    )

    val LRCLIB = LyricsProviderDescriptor(
        id = ID_LRCLIB,
        displayName = "LRCLIB",
        description = "Open community database for line-synced LRC and plain lyrics",
        defaultEnabled = true,
        supportedLookupMethods = setOf(LyricsLookupMethod.EXACT_METADATA, LyricsLookupMethod.SEARCH),
        supportedFormats = setOf(LyricsFormat.LRC, LyricsFormat.PLAIN),
        maxGranularity = LyricsGranularity.LINE,
        requiresAuth = false,
        cooldownSecondsOnRateLimit = 45L,
        attributionText = "Lyrics via LRCLIB",
        attributionUrl = "https://lrclib.net",
        commercialStatus = LyricsCommercialStatus.COMMUNITY_OPT_IN,
        licenseSummary = "Open community API (no blanket commercial publisher license). On-demand client lookup with User-Agent identification."
    )

    val AMLL_TTML_DB = LyricsProviderDescriptor(
        id = ID_AMLL_TTML_DB,
        displayName = "AMLL TTML DB",
        description = "Optional community CC0-1.0 hand-timed word-synced TTML corpus (ISRC & title/artist search)",
        defaultEnabled = false,
        supportedLookupMethods = setOf(LyricsLookupMethod.ISRC, LyricsLookupMethod.SEARCH),
        supportedFormats = setOf(LyricsFormat.TTML),
        maxGranularity = LyricsGranularity.SYLLABLE,
        requiresAuth = false,
        cooldownSecondsOnRateLimit = 60L,
        attributionText = "Timing via AMLL TTML DB (CC0-1.0)",
        attributionUrl = "https://github.com/amll-dev/amll-ttml-db",
        commercialStatus = LyricsCommercialStatus.COMMUNITY_OPT_IN,
        licenseSummary = "Database & timing files dedicated CC0-1.0 (zero AGPL code used). Underlying lyric copyrights remain with publishers. Disabled by default."
    )

    val ALL: List<LyricsProviderDescriptor> = listOf(LRC_RED, LASTWAVE, BETTER_LYRICS, LRCLIB, AMLL_TTML_DB)
    val BY_ID: Map<String, LyricsProviderDescriptor> = ALL.associateBy { it.id }

    val DEFAULT_ENABLED_ORDER: List<String> = ALL.filter { it.defaultEnabled }.map { it.id }
    val DEFAULT_DISABLED_IDS: Set<String> = ALL.filter { !it.defaultEnabled }.map { it.id }.toSet()

    fun isExportAllowed(providerId: String, sourceLabel: String = ""): Boolean {
        if (providerId.isNotBlank()) {
            BY_ID[providerId]?.let { return it.allowLocalExport }
        }
        val lower = sourceLabel.lowercase()
        if (lower.contains("better lyrics") || lower.contains("better_lyrics")) return false
        return true
    }
}

/**
 * User-persisted provider enablement and exact priority ordering (P1.3 / P1.5).
 * Kept strictly separate from BYOK AI translation provider settings.
 */
data class LyricsProviderSettings(
    val onlineLyricsEnabled: Boolean = true,
    val enabledOrder: List<String> = LyricsProviderCatalog.DEFAULT_ENABLED_ORDER,
    val disabledIds: Set<String> = LyricsProviderCatalog.DEFAULT_DISABLED_IDS
) {
    fun reconciled(registryIds: List<LyricsProviderDescriptor> = LyricsProviderCatalog.ALL): LyricsProviderSettings {
        val knownById = registryIds.associateBy { it.id }
        val cleanEnabled = enabledOrder.filter { it in knownById && it !in disabledIds }.distinct().toMutableList()
        val cleanDisabled = disabledIds.filter { it in knownById && it !in cleanEnabled }.toMutableSet()

        // Append newly introduced providers without reordering existing user choices
        for (desc in registryIds) {
            if (desc.id !in cleanEnabled && desc.id !in cleanDisabled) {
                if (desc.defaultEnabled) cleanEnabled.add(desc.id) else cleanDisabled.add(desc.id)
            }
        }
        return copy(enabledOrder = cleanEnabled, disabledIds = cleanDisabled)
    }

    fun enableProvider(id: String): LyricsProviderSettings {
        // Apply the user's action to the explicitly persisted order first. Reconciliation is
        // intentionally deferred until persistence/resolution so newly-added default providers
        // cannot jump ahead of a provider the user just enabled.
        if (id !in LyricsProviderCatalog.BY_ID) return this
        if (id in enabledOrder) return copy(disabledIds = disabledIds - id)
        return copy(
            enabledOrder = enabledOrder + id,
            disabledIds = disabledIds - id
        )
    }

    fun disableProvider(id: String): LyricsProviderSettings {
        if (id !in LyricsProviderCatalog.BY_ID) return this
        return copy(
            enabledOrder = enabledOrder.filterNot { it == id },
            disabledIds = disabledIds + id
        )
    }

    fun moveEnabled(fromIndex: Int, toIndex: Int): LyricsProviderSettings {
        // Do not reconcile here: that would append catalog defaults before the user finishes
        // reordering and changes the meaning of the indices they acted on.
        if (fromIndex !in enabledOrder.indices || toIndex !in enabledOrder.indices || fromIndex == toIndex) {
            return this
        }
        val mutable = enabledOrder.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        return copy(enabledOrder = mutable)
    }

    companion object {
        fun encodeList(ids: Collection<String>): String = ids.joinToString(",")

        fun decodeList(raw: String?): List<String>? {
            if (raw == null) return null
            if (raw.isBlank()) return emptyList()
            return raw.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
        }

        fun fromPersisted(
            onlineLyricsEnabled: Boolean,
            rawEnabledOrder: String?,
            rawDisabledIds: String?,
            registry: List<LyricsProviderDescriptor> = LyricsProviderCatalog.ALL
        ): LyricsProviderSettings {
            val enabled = decodeList(rawEnabledOrder) ?: registry.filter { it.defaultEnabled }.map { it.id }
            val disabled = decodeList(rawDisabledIds)?.toSet() ?: registry.filter { !it.defaultEnabled }.map { it.id }.toSet()
            return LyricsProviderSettings(
                onlineLyricsEnabled = onlineLyricsEnabled,
                enabledOrder = enabled,
                disabledIds = disabled
            ).reconciled(registry)
        }
    }
}

/**
 * Sequential priority fallback resolver with per-provider cooldowns, bounded total lookup budget,
 * candidate validation, and sanitized diagnostics (P1.4 / P1.5).
 */
class LyricsProviderResolver(
    private val providers: List<LyricsProvider>,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val maxTotalBudgetMs: Long = 12_000L
) {
    private val providersById: Map<String, LyricsProvider> = providers.associateBy { it.descriptor.id }
    private val cooldownUntilMs = mutableMapOf<String, Long>()
    private val diagnostics = ArrayDeque<ProviderDiagnosticEntry>(32)

    @Synchronized
    fun recentDiagnostics(): List<ProviderDiagnosticEntry> = diagnostics.toList()

    @Synchronized
    fun clearCooldowns() {
        cooldownUntilMs.clear()
    }

    @Synchronized
    private fun isInCooldown(providerId: String, nowMs: Long): Boolean {
        val until = cooldownUntilMs[providerId] ?: return false
        if (nowMs >= until) {
            cooldownUntilMs.remove(providerId)
            return false
        }
        return true
    }

    @Synchronized
    private fun markCooldown(provider: LyricsProvider, retryAfterSec: Long?, nowMs: Long) {
        val sec = (retryAfterSec ?: provider.descriptor.cooldownSecondsOnRateLimit).coerceIn(5L, 600L)
        cooldownUntilMs[provider.descriptor.id] = nowMs + sec * 1000L
    }

    @Synchronized
    private fun recordDiagnostic(entry: ProviderDiagnosticEntry) {
        if (diagnostics.size >= 30) diagnostics.removeFirst()
        diagnostics.addLast(entry)
    }

    /**
     * Resolves the highest-priority valid candidate sequentially according to [settings.enabledOrder].
     * Never invokes disabled providers. Prefers validated synced results; falls back cleanly on errors.
     */
    fun resolveBest(
        recording: RecordingMetadata,
        settings: LyricsProviderSettings,
        requireSynced: Boolean
    ): LyricsCandidate? {
        if (!settings.onlineLyricsEnabled) return null
        val reconciled = settings.reconciled(providers.map { it.descriptor })
        if (reconciled.enabledOrder.isEmpty()) return null

        val startMs = clockMs()
        var bestPlainFallback: LyricsCandidate? = null

        for (providerId in reconciled.enabledOrder) {
            val nowMs = clockMs()
            if (nowMs - startMs >= maxTotalBudgetMs) break

            val provider = providersById[providerId] ?: continue
            if (!provider.supports(recording)) {
                recordDiagnostic(
                    ProviderDiagnosticEntry(providerId, ProviderResponseStatus.SKIPPED_UNSUPPORTED, 0, 0L, false)
                )
                continue
            }
            if (isInCooldown(providerId, nowMs)) {
                recordDiagnostic(
                    ProviderDiagnosticEntry(providerId, ProviderResponseStatus.SKIPPED_COOLDOWN, 0, 0L, false)
                )
                continue
            }

            val reqStart = clockMs()
            val result = runCatching { provider.fetchBest(recording, requireSynced) }.getOrElse {
                ProviderFetchResult(status = ProviderResponseStatus.NETWORK_ERROR, elapsedMs = clockMs() - reqStart)
            }
            val elapsed = if (result.elapsedMs > 0L) result.elapsedMs else (clockMs() - reqStart)

            when (result.status) {
                ProviderResponseStatus.RATE_LIMITED,
                ProviderResponseStatus.SERVER_ERROR -> {
                    markCooldown(provider, result.retryAfterSec, clockMs())
                    recordDiagnostic(ProviderDiagnosticEntry(providerId, result.status, result.httpStatus, elapsed, false))
                    continue
                }
                ProviderResponseStatus.AUTH_ERROR -> {
                    markCooldown(provider, 300L, clockMs())
                    recordDiagnostic(ProviderDiagnosticEntry(providerId, result.status, result.httpStatus, elapsed, false))
                    continue
                }
                ProviderResponseStatus.HIT -> {
                    val cand = result.candidate
                    if (cand == null) {
                        recordDiagnostic(ProviderDiagnosticEntry(providerId, ProviderResponseStatus.MALFORMED, result.httpStatus, elapsed, false))
                        continue
                    }
                    val validation = LyricsMatchValidator.validate(recording, cand)
                    if (!validation.accepted) {
                        recordDiagnostic(ProviderDiagnosticEntry(providerId, ProviderResponseStatus.NOT_FOUND, result.httpStatus, elapsed, false))
                        continue
                    }
                    val parsed = LrcParser.parse(cand.syncedLyrics, cand.plainLyrics)
                    val isValidSynced = LyricsTimelineValidator.isValidSyncedTimeline(parsed)
                    val attributed = cand.copy(
                        provider = provider.descriptor.displayName,
                        attribution = cand.attribution.ifBlank { provider.descriptor.attributionText },
                        matchConfidence = validation.confidenceScore
                    )
                    if (isValidSynced) {
                        recordDiagnostic(ProviderDiagnosticEntry(providerId, ProviderResponseStatus.HIT, result.httpStatus, elapsed, true))
                        return attributed
                    }
                    if (!requireSynced && bestPlainFallback == null && LyricsTimelineValidator.hasUsableContent(parsed)) {
                        bestPlainFallback = attributed
                    }
                    recordDiagnostic(ProviderDiagnosticEntry(providerId, ProviderResponseStatus.HIT, result.httpStatus, elapsed, !requireSynced))
                }
                else -> {
                    recordDiagnostic(ProviderDiagnosticEntry(providerId, result.status, result.httpStatus, elapsed, false))
                }
            }
        }

        return if (requireSynced) null else bestPlainFallback
    }

    /**
     * Resolves the best exportable candidate (skipping any provider where [LyricsProviderDescriptor.allowLocalExport] is false).
     * Tries enabled exportable providers in user order first, then any remaining exportable catalog providers as fallback.
     */
    fun resolveExportableBest(
        recording: RecordingMetadata,
        settings: LyricsProviderSettings,
        requireSynced: Boolean = false
    ): LyricsCandidate? {
        if (!settings.onlineLyricsEnabled) return null
        val reconciled = settings.reconciled(providers.map { it.descriptor })
        val enabledExportable = reconciled.enabledOrder.filter { id ->
            providersById[id]?.descriptor?.allowLocalExport == true
        }
        val fallbackExportable = providers
            .filter { it.descriptor.allowLocalExport && it.descriptor.id !in enabledExportable }
            .map { it.descriptor.id }
        val order = enabledExportable + fallbackExportable
        if (order.isEmpty()) return null
        return resolveBest(
            recording = recording,
            settings = LyricsProviderSettings(
                onlineLyricsEnabled = true,
                enabledOrder = order,
                disabledIds = providers.map { it.descriptor.id }.toSet() - order.toSet()
            ),
            requireSynced = requireSynced
        )
    }

    /**
     * Collects manual-selection candidates sequentially from enabled providers in priority order.
     */
    fun searchAllEnabled(
        recording: RecordingMetadata,
        settings: LyricsProviderSettings
    ): List<LyricsCandidate> {
        if (!settings.onlineLyricsEnabled) return emptyList()
        val reconciled = settings.reconciled(providers.map { it.descriptor })
        val out = mutableListOf<LyricsCandidate>()
        val startMs = clockMs()
        for (providerId in reconciled.enabledOrder) {
            val nowMs = clockMs()
            if (nowMs - startMs >= maxTotalBudgetMs) break
            val provider = providersById[providerId] ?: continue
            if (!provider.supports(recording) || isInCooldown(providerId, nowMs)) continue
            val hits = runCatching { provider.searchCandidates(recording) }.getOrDefault(emptyList())
            out.addAll(
                hits.map { c ->
                    val validation = LyricsMatchValidator.validate(recording, c)
                    c.copy(
                        provider = c.provider.ifBlank { provider.descriptor.displayName },
                        attribution = c.attribution.ifBlank { provider.descriptor.attributionText },
                        matchConfidence = validation.confidenceScore
                    )
                }
            )
        }
        // Rank exact artist + title + duration matches first so mismatched mashups
        // (e.g. wrong-duration DJ remixes) never outrank the true song in manual search.
        return out.sortedWith(
            compareByDescending<LyricsCandidate> { LyricsMatchValidator.validate(recording, it).accepted }
                .thenByDescending { it.syncedLyrics.isNotBlank() }
                .thenByDescending { it.matchConfidence }
        )
    }
}
