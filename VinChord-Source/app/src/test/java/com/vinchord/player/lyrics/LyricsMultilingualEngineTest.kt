package com.vinchord.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMultilingualEngineTest {

    @Test
    fun offlineRomanizer_handlesKoreanRevisedRomanization() {
        val res = LyricsRomanizer.romanizeLineOffline("사랑해")
        assertEquals(RomanizationScriptClass.LOCAL_SUPPORTED, res.scriptClass)
        assertEquals("ko", res.scriptTag)
        assertEquals("saranghae", res.text)
    }

    @Test
    fun offlineRomanizer_handlesJapaneseKanaHepburnAndFlagsKanjiForAi() {
        val kana = LyricsRomanizer.romanizeLineOffline("ありがとう きっと")
        assertEquals(RomanizationScriptClass.LOCAL_SUPPORTED, kana.scriptClass)
        assertEquals("ja", kana.scriptTag)
        assertEquals("arigatou kitto", kana.text)

        val kanji = LyricsRomanizer.romanizeLineOffline("東京の夜")
        assertEquals(RomanizationScriptClass.NEEDS_AI_CONTEXT, kanji.scriptClass)
        assertEquals("ja", kanji.scriptTag)
        assertNull(kanji.text)
    }

    @Test
    fun offlineRomanizer_handlesDevanagariGurmukhiAndCyrillic() {
        val hi = LyricsRomanizer.romanizeLineOffline("दिल से")
        assertEquals(RomanizationScriptClass.LOCAL_SUPPORTED, hi.scriptClass)
        assertEquals("hi", hi.scriptTag)
        assertEquals("dil se", hi.text)

        val pa = LyricsRomanizer.romanizeLineOffline("ਪੰਜਾਬ")
        assertEquals(RomanizationScriptClass.LOCAL_SUPPORTED, pa.scriptClass)
        assertEquals("pa", pa.scriptTag)
        assertNotNull(pa.text)
        assertTrue(pa.text!!.contains("nj"))

        val ru = LyricsRomanizer.romanizeLineOffline("Привет")
        assertEquals(RomanizationScriptClass.LOCAL_SUPPORTED, ru.scriptClass)
        assertEquals("ru", ru.scriptTag)
        assertEquals("Privet", ru.text)
    }

    @Test
    fun offlineRomanizer_passesThroughLatinAndFlagsContextScriptsForAi() {
        val en = LyricsRomanizer.romanizeLineOffline("Dancing in the moonlight")
        assertEquals(RomanizationScriptClass.ALREADY_LATIN, en.scriptClass)
        assertNull(en.text)

        val ar = LyricsRomanizer.romanizeLineOffline("عياني الشوق")
        assertEquals(RomanizationScriptClass.NEEDS_AI_CONTEXT, ar.scriptClass)
        assertEquals("ar", ar.scriptTag)
        assertNull(ar.text)
    }

    @Test
    fun deduplicateLines_collapsesRepeatedChorusAndRestoresAllIndices() {
        val lines = listOf(
            "Verse line one",
            "Chorus line A",
            "Chorus line B",
            "Verse line two",
            "Chorus line A",
            "Chorus line B"
        )
        val batch = LyricsRomanizer.deduplicateLines(lines)
        assertEquals(4, batch.canonicalLines.size)
        assertEquals(listOf(0, 1, 2, 3), batch.canonicalLines.map { it.first })

        val canonicalTranslated = mapOf(
            0 to "Translated V1",
            1 to "Translated CA",
            2 to "Translated CB",
            3 to "Translated V2"
        )
        val expanded = LyricsRomanizer.expandDeduplicatedResult(canonicalTranslated, batch)
        assertEquals(6, expanded.size)
        assertEquals("Translated CA", expanded[1])
        assertEquals("Translated CA", expanded[4])
        assertEquals("Translated CB", expanded[2])
        assertEquals("Translated CB", expanded[5])
    }

    @Test
    fun cacheKey_invalidatesOnContentOrConfigChangeAndNeverContainsSecrets() {
        val linesA = listOf("Line 1", "Line 2")
        val linesB = listOf("Line 1", "Line 2 edited")

        val k1 = LyricsRomanizer.buildCacheKey("tr_v3", 42L, linesA, "en", "GEMINI", "gemini-3.5-flash-lite", "https://api.example", "p3")
        val k2 = LyricsRomanizer.buildCacheKey("tr_v3", 42L, linesB, "en", "GEMINI", "gemini-3.5-flash-lite", "https://api.example", "p3")
        val k3 = LyricsRomanizer.buildCacheKey("tr_v3", 42L, linesA, "es", "GEMINI", "gemini-3.5-flash-lite", "https://api.example", "p3")
        val k4 = LyricsRomanizer.buildCacheKey("tr_v3", 42L, linesA, "en", "ANTHROPIC", "claude-3-5-haiku-latest", "https://api.anthropic.com/v1", "p3")

        assertNotEquals(k1, k2)
        assertNotEquals(k1, k3)
        assertNotEquals(k1, k4)
        assertFalse(k1.contains("AIza"))
        assertFalse(k4.contains("sk-ant"))
    }
}
