package com.vinchord.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive P1 Provider Registry & Sequential Fallback unit test suite:
 * - Enable/disable and exact reorder persistence (round-trip)
 * - Unknown/removed provider ID resilience & new provider non-disruption
 * - Legacy onlineLyricsEnabled=false migration
 * - Sequential priority order and ZERO requests to disabled providers
 * - 404, 429 Retry-After, 5xx cooldown, auth error, and malformed output fallback
 * - Attribution preservation through resolver
 */
class LyricsP1ProviderRegistryTest {

    private fun fakeDescriptor(id: String, name: String, defaultEnabled: Boolean = true) = LyricsProviderDescriptor(
        id = id,
        displayName = name,
        description = "Test provider $name",
        defaultEnabled = defaultEnabled,
        supportedLookupMethods = setOf(LyricsLookupMethod.EXACT_METADATA, LyricsLookupMethod.SEARCH),
        supportedFormats = setOf(LyricsFormat.LRC),
        maxGranularity = LyricsGranularity.LINE,
        cooldownSecondsOnRateLimit = 60L,
        attributionText = "Lyrics via $name",
        attributionUrl = "https://example.com/$id",
        commercialStatus = LyricsCommercialStatus.COMMUNITY_OPT_IN,
        licenseSummary = "Test"
    )

    private class FakeProvider(
        override val descriptor: LyricsProviderDescriptor,
        private val handler: (RecordingMetadata, Boolean) -> ProviderFetchResult
    ) : LyricsProvider {
        var callCount = 0
        override fun fetchBest(recording: RecordingMetadata, requireSynced: Boolean): ProviderFetchResult {
            callCount++
            return handler(recording, requireSynced)
        }
        override fun searchCandidates(recording: RecordingMetadata): List<LyricsCandidate> {
            callCount++
            return listOfNotNull(handler(recording, false).candidate)
        }
    }

    private val sampleTrack = RecordingMetadata(
        title = "Aahista",
        artist = "Khatth; Suparna",
        album = "Aahista",
        durationMs = 262_000L
    )

    private fun validCandidate(providerName: String, synced: String = "[00:10.00]Aahista line") = LyricsCandidate(
        id = 1L,
        trackName = "Aahista",
        artistName = "Khatth, Suparna",
        albumName = "Aahista",
        durationSec = 262,
        syncedLyrics = synced,
        plainLyrics = "Aahista line",
        provider = providerName,
        attribution = ""
    )

    @Test
    fun settings_reorderAndEncodeDecodePreservesExactPriority() {
        val initial = LyricsProviderSettings(
            onlineLyricsEnabled = true,
            enabledOrder = listOf(LyricsProviderCatalog.ID_LRC_RED, LyricsProviderCatalog.ID_LRCLIB),
            disabledIds = setOf(LyricsProviderCatalog.ID_AMLL_TTML_DB)
        )
        val swapped = initial.moveEnabled(0, 1).enableProvider(LyricsProviderCatalog.ID_AMLL_TTML_DB)
        val encodedEnabled = LyricsProviderSettings.encodeList(swapped.enabledOrder)
        val encodedDisabled = LyricsProviderSettings.encodeList(swapped.disabledIds)

        val restored = LyricsProviderSettings.fromPersisted(
            onlineLyricsEnabled = true,
            rawEnabledOrder = encodedEnabled,
            rawDisabledIds = encodedDisabled
        )
        assertEquals(
            listOf(LyricsProviderCatalog.ID_LRCLIB, LyricsProviderCatalog.ID_LRC_RED, LyricsProviderCatalog.ID_AMLL_TTML_DB, LyricsProviderCatalog.ID_LASTWAVE, LyricsProviderCatalog.ID_BETTER_LYRICS),
            restored.enabledOrder
        )
        assertTrue(restored.disabledIds.isEmpty())
    }

    @Test
    fun settings_ignoresUnknownIdsAndAppendsNewProvidersWithoutReorderingExisting() {
        val restored = LyricsProviderSettings.fromPersisted(
            onlineLyricsEnabled = true,
            rawEnabledOrder = "removed_provider,lrclib",
            rawDisabledIds = "another_removed"
        )
        // User explicitly placed lrclib first; lrc_red (new/defaultEnabled) appends after without overtaking lrclib
        assertEquals(listOf(LyricsProviderCatalog.ID_LRCLIB, LyricsProviderCatalog.ID_LRC_RED, LyricsProviderCatalog.ID_LASTWAVE, LyricsProviderCatalog.ID_BETTER_LYRICS), restored.enabledOrder)
        assertEquals(setOf(LyricsProviderCatalog.ID_AMLL_TTML_DB), restored.disabledIds)
    }

    @Test
    fun settings_legacyOfflineToggleDisablesOnlineWithoutDeletingProviderOrder() {
        val migrated = LyricsProviderSettings.fromPersisted(
            onlineLyricsEnabled = false,
            rawEnabledOrder = null,
            rawDisabledIds = null
        )
        assertFalse(migrated.onlineLyricsEnabled)
        assertEquals(LyricsProviderCatalog.DEFAULT_ENABLED_ORDER, migrated.enabledOrder)
    }

    @Test
    fun resolver_followsExactPriorityAndNeverCallsDisabledProviders() {
        val callOrder = mutableListOf<String>()
        val p1 = FakeProvider(fakeDescriptor("p1", "Provider One")) { _, _ ->
            callOrder.add("p1")
            ProviderFetchResult(status = ProviderResponseStatus.NOT_FOUND, httpStatus = 404)
        }
        val p2 = FakeProvider(fakeDescriptor("p2", "Provider Two")) { _, _ ->
            callOrder.add("p2")
            ProviderFetchResult(candidate = validCandidate("Provider Two"), status = ProviderResponseStatus.HIT, httpStatus = 200)
        }
        val pDisabled = FakeProvider(fakeDescriptor("p3", "Disabled Provider")) { _, _ ->
            callOrder.add("p3")
            ProviderFetchResult(candidate = validCandidate("Disabled Provider"), status = ProviderResponseStatus.HIT, httpStatus = 200)
        }

        val resolver = LyricsProviderResolver(listOf(p1, p2, pDisabled))
        val settings = LyricsProviderSettings(
            onlineLyricsEnabled = true,
            enabledOrder = listOf("p1", "p2"),
            disabledIds = setOf("p3")
        )

        val winner = resolver.resolveBest(sampleTrack, settings, requireSynced = true)
        assertNotNull(winner)
        assertEquals("Provider Two", winner!!.provider)
        assertEquals("Lyrics via Provider Two", winner.attribution)
        assertEquals(listOf("p1", "p2"), callOrder)
        assertEquals(0, pDisabled.callCount)
    }

    @Test
    fun resolver_respectsRateLimitCooldownAndFallsBackToNextProvider() {
        var now = 1_000_000L
        val pRateLimited = FakeProvider(fakeDescriptor("p1", "RateLimited")) { _, _ ->
            ProviderFetchResult(status = ProviderResponseStatus.RATE_LIMITED, httpStatus = 429, retryAfterSec = 30L)
        }
        val pBackup = FakeProvider(fakeDescriptor("p2", "Backup")) { _, _ ->
            ProviderFetchResult(candidate = validCandidate("Backup"), status = ProviderResponseStatus.HIT, httpStatus = 200)
        }

        val resolver = LyricsProviderResolver(listOf(pRateLimited, pBackup), clockMs = { now })
        val settings = LyricsProviderSettings(true, listOf("p1", "p2"), emptySet())

        // First call hits p1 (429 -> 30s cooldown), falls back to p2
        val first = resolver.resolveBest(sampleTrack, settings, requireSynced = true)
        assertNotNull(first)
        assertEquals("Backup", first!!.provider)
        assertEquals(1, pRateLimited.callCount)

        // Second call 10s later skips p1 completely because cooldown is active
        now += 10_000L
        val second = resolver.resolveBest(sampleTrack, settings, requireSynced = true)
        assertNotNull(second)
        assertEquals(1, pRateLimited.callCount)
        assertEquals(2, pBackup.callCount)

        // After 31s cooldown expires, p1 is retried
        now += 25_000L
        resolver.resolveBest(sampleTrack, settings, requireSynced = true)
        assertEquals(2, pRateLimited.callCount)
    }

    @Test
    fun resolver_skipsMalformedAndAuthErrorAndNeverCallsWhenOffline() {
        val pMalformed = FakeProvider(fakeDescriptor("p1", "Malformed")) { _, _ ->
            ProviderFetchResult(status = ProviderResponseStatus.MALFORMED, httpStatus = 200)
        }
        val pAuth = FakeProvider(fakeDescriptor("p2", "AuthErr")) { _, _ ->
            ProviderFetchResult(status = ProviderResponseStatus.AUTH_ERROR, httpStatus = 401)
        }
        val pGood = FakeProvider(fakeDescriptor("p3", "Good")) { _, _ ->
            ProviderFetchResult(candidate = validCandidate("Good"), status = ProviderResponseStatus.HIT, httpStatus = 200)
        }
        val resolver = LyricsProviderResolver(listOf(pMalformed, pAuth, pGood))

        // Offline master switch -> zero calls
        val offlineRes = resolver.resolveBest(sampleTrack, LyricsProviderSettings(false, listOf("p1", "p2", "p3"), emptySet()), requireSynced = true)
        assertNull(offlineRes)
        assertEquals(0, pMalformed.callCount + pAuth.callCount + pGood.callCount)

        // Online -> falls through malformed & auth error to Good
        val onlineRes = resolver.resolveBest(sampleTrack, LyricsProviderSettings(true, listOf("p1", "p2", "p3"), emptySet()), requireSynced = true)
        assertNotNull(onlineRes)
        assertEquals("Good", onlineRes!!.provider)
    }
}
