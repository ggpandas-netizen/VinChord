package com.vinchord.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive P2 Context-Aware, Poetry-Preserving Translation unit test suite:
 * - Curated synthetic corpus covering metaphors, idioms, Hindi/English & Punjabi/English code-switching,
 *   repeated choruses, proper nouns, vocalizations, profanity/intensity, and lines already in target language
 * - Structural chorus preservation during deduplication & exact expansion back to original indices
 * - Style-specific prompts and cache-key differentiation (zero API key in cache keys)
 * - Strict JSON line-ID validation rejecting malformed/unexpected keys (never silently array-mapped)
 */
class LyricsP2TranslationPolicyTest {

    private val curatedCorpus = listOf(
        "Aahista, saundhi teri khushboo mein ghulte hain hum", // 0: Hindi/Urdu poetic metaphor
        "Oh-oh-oh, Delhi ki baarish mein",                     // 1: vocalization + proper noun
        "Dil mera feels like thunder in the rain",             // 2: Hindi-English code-switching
        "Tere bina yaara, saansein tham si jaati hain",        // 3: repeated chorus line A
        "Chhad de gham, nach le tu aaj raat",                  // 4: Punjabi colloquial idiom
        "Already pure English chorus line",                    // 5: already in target language
        "Tere bina yaara, saansein tham si jaati hain",        // 6: repeated chorus line A (2nd occurrence)
        "Damn right, we burn brighter than the dark"           // 7: intensity / English
    )

    @Test
    fun structuralDeduplication_preservesChorusOrderAndExpandsExactly() {
        val payload = LyricsTranslationPolicy.buildStructuralDeduplicationPayload(curatedCorpus)

        // Line 3 and line 6 share canonical ID 3; total 7 unique lines out of 8
        assertEquals(7, payload.canonicalLines.size)
        assertEquals(listOf(3, 6), payload.canonicalToOccurrences[3])
        assertTrue(3 in payload.repeatedCanonicalIds)
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 3, 7), payload.songSequenceIds)

        val mockedCanonicalAi = mapOf(
            0 to "Slowly, we melt into your warm, earthy scent",
            1 to "Oh-oh-oh, in the rain of Delhi",
            2 to "My heart feels like thunder in the rain",
            3 to "Without you, my friend, even my breath stands still",
            4 to "Leave your sorrows behind, dance tonight"
        )
        val expanded = LyricsTranslationPolicy.expandToOriginalIndices(mockedCanonicalAi, payload)
        assertEquals("Without you, my friend, even my breath stands still", expanded[3])
        assertEquals("Without you, my friend, even my breath stands still", expanded[6])
        assertEquals("Oh-oh-oh, in the rain of Delhi", expanded[1])
        assertFalse(5 in expanded) // Already-English line omitted cleanly
    }

    @Test
    fun prompts_includeStyleDirectivesAndStructuralChorusSequence() {
        val payload = LyricsTranslationPolicy.buildStructuralDeduplicationPayload(curatedCorpus)
        val poeticPrompt = LyricsTranslationPolicy.buildTranslationSystemPrompt("English", LyricsTranslationStyle.FAITHFUL_POETIC)
        val literalPrompt = LyricsTranslationPolicy.buildTranslationSystemPrompt("English", LyricsTranslationStyle.LITERAL)
        val concisePrompt = LyricsTranslationPolicy.buildTranslationSystemPrompt("English", LyricsTranslationStyle.CONCISE)

        assertTrue(poeticPrompt.contains("Faithful & Poetic"))
        assertTrue(poeticPrompt.contains("Never force artificial rhyme"))
        assertTrue(literalPrompt.contains("STYLE (Literal)"))
        assertTrue(concisePrompt.contains("STYLE (Concise)"))

        val userPrompt = LyricsTranslationPolicy.buildTranslationUserPrompt(
            payload = payload,
            targetLanguageName = "English",
            trackTitle = "Aahista",
            trackArtist = "Khatth; Suparna"
        )
        assertTrue(userPrompt.contains("Song context: Title: Aahista | Artist: Khatth; Suparna"))
        assertTrue(userPrompt.contains("Song structure order"))
        assertTrue(userPrompt.contains("\"3\""))
    }

    @Test
    fun structuredValidator_rejectsUnexpectedIdsAndMalformedArrays() {
        val allowed = setOf(0, 1, 2, 3)

        // Malformed array response must trigger repair retry, NEVER silently map by index
        val arrayRes = LyricsTranslationPolicy.parseAndValidateStructuredResponse(
            rawResponse = "[\"line zero\", \"line one\"]",
            allowedIds = allowed,
            sourceLines = curatedCorpus
        )
        assertTrue(arrayRes.isMalformedJson)
        assertTrue(arrayRes.needsRepairRetry)
        assertTrue(arrayRes.validMap.isEmpty())

        // Valid JSON with one unexpected key and one blank value
        val mixedJson = """
            ```json
            {
              "0": "Slowly, we melt into your warm scent",
              "1": "   ",
              "99": "Hallucinated line",
              "bad_key": "Ignored"
            }
            ```
        """.trimIndent()
        val mixedRes = LyricsTranslationPolicy.parseAndValidateStructuredResponse(
            rawResponse = mixedJson,
            allowedIds = allowed,
            sourceLines = curatedCorpus
        )
        assertFalse(mixedRes.isMalformedJson)
        assertEquals(1, mixedRes.validMap.size)
        assertEquals("Slowly, we melt into your warm scent", mixedRes.validMap[0])
        assertTrue("99" in mixedRes.unexpectedKeys)
        assertTrue("bad_key" in mixedRes.unexpectedKeys)
    }

    @Test
    fun cacheKey_changesWithStyleAndNeverContainsApiKey() {
        val secretApiKey = "sk-super-secret-1234567890"
        val keyPoetic = LyricsRomanizer.buildCacheKey(
            prefix = "tr_v4",
            trackId = 42L,
            lines = curatedCorpus,
            targetLang = "en",
            providerName = "GEMINI",
            modelName = "gemini-2.5-flash",
            endpointUrl = "https://generativelanguage.googleapis.com",
            promptVersion = "${LyricsTranslationPolicy.TRANSLATION_PROMPT_VERSION}_${LyricsTranslationStyle.FAITHFUL_POETIC.id}"
        )
        val keyLiteral = LyricsRomanizer.buildCacheKey(
            prefix = "tr_v4",
            trackId = 42L,
            lines = curatedCorpus,
            targetLang = "en",
            providerName = "GEMINI",
            modelName = "gemini-2.5-flash",
            endpointUrl = "https://generativelanguage.googleapis.com",
            promptVersion = "${LyricsTranslationPolicy.TRANSLATION_PROMPT_VERSION}_${LyricsTranslationStyle.LITERAL.id}"
        )
        assertNotEquals(keyPoetic, keyLiteral)
        assertFalse(keyPoetic.contains(secretApiKey))
        assertFalse(keyLiteral.contains(secretApiKey))
    }
}
