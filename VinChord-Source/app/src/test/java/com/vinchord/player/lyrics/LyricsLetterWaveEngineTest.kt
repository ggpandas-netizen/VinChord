package com.vinchord.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsLetterWaveEngineTest {

    private fun glyph(widthPx: Float, isWhitespace: Boolean = false): GlyphInput {
        return GlyphInput(
            charStart = 0,
            charEnd = 1,
            isWhitespace = isWhitespace,
            widthPx = widthPx
        )
    }

    @Test
    fun emptyLyrics_producesEmptyTimelineWithZeroAmplitude() {
        val timeline = LyricsLetterWaveEngine.compileTimeline(emptyList(), 0L)
        assertEquals(0, timeline.visibleGlyphCount)
        val frame = LyricsLetterWaveEngine.evaluateFrame(timeline, 1_000L)
        assertEquals(0f, frame.amplitude, 0.0001f)
        assertEquals(-1f, frame.waveCenter, 0.0001f)
    }

    @Test
    fun unequalGlyphWidths_receiveProportionalTimingRanges() {
        // Simulate "iW": 'i' = 10px, 'W' = 30px (total 40px -> 0..0.25 and 0.25..1.0)
        val timeline = LyricsLetterWaveEngine.compileTimeline(
            units = listOf(
                LetterWaveUnitInput(
                    startMs = 1_000L,
                    endMs = 2_000L,
                    glyphs = listOf(glyph(10f), glyph(30f), glyph(0f, isWhitespace = true))
                )
            ),
            lineEndMs = 2_000L
        )
        assertEquals(2, timeline.visibleGlyphCount)
        val g0 = timeline.units[0].glyphs[0]
        val g1 = timeline.units[0].glyphs[1]
        assertEquals(0f, g0.progressStart, 0.001f)
        assertEquals(0.25f, g0.progressEnd, 0.001f)
        assertEquals(0.25f, g1.progressStart, 0.001f)
        assertEquals(1.0f, g1.progressEnd, 0.001f)

        // At 25% of word duration, 'i' should be filled while 'W' hasn't started
        val fillI = LyricsLetterWaveEngine.evaluateGlyphFill(0.25f, g0.progressStart, g0.progressEnd)
        val fillW = LyricsLetterWaveEngine.evaluateGlyphFill(0.25f, g1.progressStart, g1.progressEnd)
        assertEquals(1.0f, fillI, 0.001f)
        assertEquals(0.0f, fillW, 0.001f)
    }

    @Test
    fun waveCentre_progressesMonotonicallyAcrossWordsAndNeverReverses() {
        val timeline = LyricsLetterWaveEngine.compileTimeline(
            units = listOf(
                LetterWaveUnitInput(1_000L, 1_300L, listOf(glyph(18f), glyph(18f), glyph(18f))),
                LetterWaveUnitInput(1_300L, 1_900L, listOf(glyph(20f), glyph(20f), glyph(20f), glyph(20f))),
                LetterWaveUnitInput(1_950L, 2_100L, listOf(glyph(15f), glyph(15f)))
            ),
            lineEndMs = 2_100L
        )

        var prevCenter = -10f
        for (t in 950L..2_200L step 10L) {
            val frame = LyricsLetterWaveEngine.evaluateFrame(timeline, t)
            assertTrue(
                "Wave centre reversed at ${t}ms: ${frame.waveCenter} < $prevCenter",
                frame.waveCenter >= prevCenter - 0.0001f
            )
            prevCenter = frame.waveCenter
        }
    }

    @Test
    fun missingFinalDuration_andZeroDurationUnits_handledSafely() {
        val timeline = LyricsLetterWaveEngine.compileTimeline(
            units = listOf(
                LetterWaveUnitInput(1_000L, 1_000L, listOf(glyph(15f), glyph(15f))),
                LetterWaveUnitInput(1_200L, -1L, listOf(glyph(20f), glyph(20f)))
            ),
            lineEndMs = 1_800L
        )
        assertEquals(4, timeline.visibleGlyphCount)
        assertTrue(timeline.units[0].endMs > timeline.units[0].startMs)
        assertEquals(1_800L, timeline.units[1].endMs)
        val frame = LyricsLetterWaveEngine.evaluateFrame(timeline, 1_500L)
        assertTrue(frame.amplitude in 0f..1f)
    }

    @Test
    fun duplicateAndOverlappingTimestamps_doNotProduceNaNOrReversal() {
        val timeline = LyricsLetterWaveEngine.compileTimeline(
            units = listOf(
                LetterWaveUnitInput(1_000L, 1_400L, listOf(glyph(16f), glyph(16f))),
                LetterWaveUnitInput(1_200L, 1_500L, listOf(glyph(16f), glyph(16f)))
            ),
            lineEndMs = 1_600L
        )
        var prev = -10f
        for (t in 1_000L..1_600L step 15L) {
            val frame = LyricsLetterWaveEngine.evaluateFrame(timeline, t)
            assertFalse(frame.waveCenter.isNaN())
            assertFalse(frame.amplitude.isNaN())
            assertTrue(frame.amplitude in 0f..1f)
            assertTrue(frame.waveCenter >= prev - 0.0001f)
            prev = frame.waveCenter
        }
    }

    @Test
    fun criticallyDampedAmplitude_staysWithinZeroToOne_andIsSeekDeterministic() {
        val timeline = LyricsLetterWaveEngine.compileTimeline(
            units = listOf(
                LetterWaveUnitInput(1_000L, 1_400L, listOf(glyph(20f), glyph(20f))),
                LetterWaveUnitInput(1_450L, 2_450L, listOf(glyph(20f), glyph(20f), glyph(20f)))
            ),
            lineEndMs = 2_450L
        )

        val forwardSamples = (800L..2_800L step 25L).map { LyricsLetterWaveEngine.evaluateFrame(timeline, it).amplitude }
        val backwardSamples = (2_800L downTo 800L step 25L).map { LyricsLetterWaveEngine.evaluateFrame(timeline, it).amplitude }.reversed()

        assertEquals(forwardSamples.size, backwardSamples.size)
        for (i in forwardSamples.indices) {
            assertTrue("Amplitude out of [0,1]: ${forwardSamples[i]}", forwardSamples[i] in 0f..1f)
            assertEquals("Seek determinism mismatch at $i", forwardSamples[i], backwardSamples[i], 0.0001f)
        }
    }

    @Test
    fun smoothWaveEnvelope_affectsAtMostThreeNeighboringGlyphs() {
        val amplitude = 1.0f
        // For strength = 1.0, radius = 1.25; at |d| >= 1.25 envelope must be 0
        assertEquals(1.0f, LyricsLetterWaveEngine.smoothWaveEnvelope(0f, amplitude), 0.0001f)
        assertTrue(LyricsLetterWaveEngine.smoothWaveEnvelope(0.8f, amplitude) > 0f)
        assertEquals(0f, LyricsLetterWaveEngine.smoothWaveEnvelope(1.25f, amplitude), 0.0001f)
        assertEquals(0f, LyricsLetterWaveEngine.smoothWaveEnvelope(-1.5f, amplitude), 0.0001f)

        // Check integer glyph indices around waveCenter = 5.0f: only 4, 5, 6 can be > 0
        val activeCount = (0..10).count { idx ->
            LyricsLetterWaveEngine.smoothWaveEnvelope(idx - 5.0f, amplitude) > 0f
        }
        assertTrue("Expected <= 3 active glyphs, got $activeCount", activeCount <= 3)
    }

    @Test
    fun standardWaveEnvelope_andRunAttackRelease_matchSpec() {
        assertEquals(1.0f, LyricsLetterWaveEngine.standardWaveEnvelope(0f), 0.0001f)
        assertEquals(0f, LyricsLetterWaveEngine.standardWaveEnvelope(1.5f), 0.0001f)
        assertEquals(0f, LyricsLetterWaveEngine.standardWaveEnvelope(-1.6f), 0.0001f)

        assertEquals(0f, LyricsLetterWaveEngine.runAttackReleaseAmplitude(990L, 1_000L, 2_000L), 0.0001f)
        assertEquals(1.0f, LyricsLetterWaveEngine.runAttackReleaseAmplitude(1_100L, 1_000L, 2_000L), 0.0001f)
        assertEquals(0f, LyricsLetterWaveEngine.runAttackReleaseAmplitude(2_200L, 1_000L, 2_000L), 0.0001f)
    }

    @Test
    fun connectedScriptGuard_detectsComplexScriptsAndAllowsLatinCjk() {
        assertTrue(LyricsLetterWaveEngine.hasConnectedScript("दिल की बात")) // Devanagari
        assertTrue(LyricsLetterWaveEngine.hasConnectedScript("مرحبا بالعالم")) // Arabic
        assertTrue(LyricsLetterWaveEngine.hasConnectedScript("আমার সোনার বাংলা")) // Bengali
        assertTrue(LyricsLetterWaveEngine.hasConnectedScript("ਸਤਿ ਸ੍ਰੀ ਅਕਾਲ")) // Gurmukhi
        assertFalse(LyricsLetterWaveEngine.hasConnectedScript("Hello world tonight"))
        assertFalse(LyricsLetterWaveEngine.hasConnectedScript("夜に駆ける"))
        assertFalse(LyricsLetterWaveEngine.hasConnectedScript("밤편지"))
    }

    @Test
    fun cohesiveWaveEnvelope_andSustainedHold_behaveAsExpected() {
        // Trails 3.8 glyphs behind and leads 2.2 glyphs ahead
        assertEquals(1.0f, LyricsLetterWaveEngine.cohesiveWaveEnvelope(0f, 1.0f), 0.0001f)
        assertTrue(LyricsLetterWaveEngine.cohesiveWaveEnvelope(-2.5f, 1.0f) > 0f)
        assertEquals(0f, LyricsLetterWaveEngine.cohesiveWaveEnvelope(-3.9f, 1.0f), 0.0001f)
        assertTrue(LyricsLetterWaveEngine.cohesiveWaveEnvelope(1.5f, 1.0f) > 0f)
        assertEquals(0f, LyricsLetterWaveEngine.cohesiveWaveEnvelope(2.3f, 1.0f), 0.0001f)

        // Short word (< 420ms) gets 0 sustained hold; long word (1400ms) gets strong hold
        assertEquals(0f, LyricsLetterWaveEngine.evaluateSustainedHold(1_150L, 1_000L, 1_300L), 0.0001f)
        assertTrue(LyricsLetterWaveEngine.evaluateSustainedHold(1_700L, 1_000L, 2_400L) > 0.8f)
    }

    @Test
    fun rowSweepStates_strictlyIsolatesWrappedRow2UntilRow2Starts() {
        val units = listOf(
            LetterWaveUnitInput(
                startMs = 1000L, endMs = 2000L,
                glyphs = listOf(
                    GlyphInput(charStart = 0, charEnd = 1, isWhitespace = false, widthPx = 20f, leftPx = 0f, topPx = 0f, rightPx = 20f, bottomPx = 36f, baselinePx = 30f, lineIndex = 0, clusterText = "y"),
                    GlyphInput(charStart = 1, charEnd = 2, isWhitespace = false, widthPx = 20f, leftPx = 20f, topPx = 0f, rightPx = 40f, bottomPx = 36f, baselinePx = 30f, lineIndex = 0, clusterText = "o"),
                    GlyphInput(charStart = 2, charEnd = 3, isWhitespace = false, widthPx = 20f, leftPx = 40f, topPx = 0f, rightPx = 60f, bottomPx = 36f, baselinePx = 30f, lineIndex = 0, clusterText = "u")
                )
            ),
            LetterWaveUnitInput(
                startMs = 2200L, endMs = 3000L,
                glyphs = listOf(
                    GlyphInput(charStart = 4, charEnd = 5, isWhitespace = false, widthPx = 18f, leftPx = 0f, topPx = 40f, rightPx = 18f, bottomPx = 76f, baselinePx = 70f, lineIndex = 1, clusterText = "j"),
                    GlyphInput(charStart = 5, charEnd = 6, isWhitespace = false, widthPx = 20f, leftPx = 18f, topPx = 40f, rightPx = 38f, bottomPx = 76f, baselinePx = 70f, lineIndex = 1, clusterText = "u"),
                    GlyphInput(charStart = 6, charEnd = 7, isWhitespace = false, widthPx = 18f, leftPx = 38f, topPx = 40f, rightPx = 56f, bottomPx = 76f, baselinePx = 70f, lineIndex = 1, clusterText = "s"),
                    GlyphInput(charStart = 7, charEnd = 8, isWhitespace = false, widthPx = 16f, leftPx = 56f, topPx = 40f, rightPx = 72f, bottomPx = 76f, baselinePx = 70f, lineIndex = 1, clusterText = "t")
                )
            )
        )
        val timeline = LyricsLetterWaveEngine.compileTimeline(units, 3000L)
        val boxes = listOf(
            LineBox(0, 0f, 0f, 60f, 36f, 30f),
            LineBox(1, 0f, 40f, 72f, 76f, 70f)
        )

        // While Row 1 ("you") is mid-sing at 1500ms, Row 2 ("just") MUST NOT start or bleed
        val midRow1 = LyricsLetterWaveEngine.computeRowSweepStates(timeline, boxes, 1500L, 18f)
        assertTrue(midRow1[0].started)
        assertFalse(midRow1[0].completed)
        assertFalse("Row 2 must remain unstarted while Row 1 is singing", midRow1[1].started)
        assertTrue("Row 2 sweepX must stay safely behind left edge", midRow1[1].sweepX < -18f)

        // Once Row 2 starts at 2500ms, Row 1 is completed and Row 2 sweeps smoothly
        val midRow2 = LyricsLetterWaveEngine.computeRowSweepStates(timeline, boxes, 2500L, 18f)
        assertTrue(midRow2[0].completed)
        assertTrue(midRow2[1].started)
        assertFalse(midRow2[1].completed)
        assertTrue(midRow2[1].sweepX > 0f && midRow2[1].sweepX < 72f)
    }

    @Test
    fun waterfallRowFill_cascadesTopToBottomAcrossWrappedRows() {
        val row0Early = LyricsLetterWaveEngine.evaluateWaterfallRowFill(1200.0, 1000L, 3000L, 0, 2)
        val row1Early = LyricsLetterWaveEngine.evaluateWaterfallRowFill(1200.0, 1000L, 3000L, 1, 2)
        assertTrue("Row 0 should begin filling immediately", row0Early > 0f)
        assertEquals("Row 1 must wait for Row 0 waterfall to reach it", 0f, row1Early, 1e-4f)

        val row0Late = LyricsLetterWaveEngine.evaluateWaterfallRowFill(2600.0, 1000L, 3000L, 0, 2)
        val row1Late = LyricsLetterWaveEngine.evaluateWaterfallRowFill(2600.0, 1000L, 3000L, 1, 2)
        assertEquals(1f, row0Late, 1e-4f)
        assertTrue("Row 1 should be actively filling in second half", row1Late in 0.5f..1f)
    }

    @Test
    fun appleSingMotion_normalWordLiftsCohesivelyAndMelismaCrestsSubtlyHigher() {
        assertFalse(LyricsLetterWaveEngine.isMelismaWord(1000L, 1949L))
        assertTrue(LyricsLetterWaveEngine.isMelismaWord(1000L, 1950L))

        val fontPx = 100f
        val normalBuf = FloatArray(4)
        LyricsLetterWaveEngine.evaluateNormalWordMotion(1400.0, 1000L, 1500L, fontPx, normalBuf)
        assertEquals("Normal word settles at 0.055 * fontSize", 5.5f, normalBuf[0], 0.15f)
        assertTrue("Normal word micro-scale stays subtle", normalBuf[1] in 1.0f..1.015f)

        val melismaBuf = FloatArray(4)
        LyricsLetterWaveEngine.evaluateMelismaGlyphMotion(
            positionMsExact = 1480.0,
            wordStartMs = 1000L,
            wordEndMs = 2300L,
            glyphStartFrac = 0f,
            glyphIndexInWord = 0,
            wordGlyphCount = 6,
            fontSizePx = fontPx,
            outResult = melismaBuf
        )
        assertTrue(
            "Melisma crest (${melismaBuf[0]}) should sit subtly above normal word lift (${normalBuf[0]})",
            melismaBuf[0] > normalBuf[0] && melismaBuf[0] <= fontPx * 0.085f
        )
        assertTrue("Melisma scale stays refined (<= 1.04x)", melismaBuf[1] in 1.0f..1.04f)
    }

    @Test
    fun interludeDots_fillSequentiallyAcrossThreeDots() {
        assertEquals(0f, LyricsLetterWaveEngine.evaluateInterludeDotFill(0f, 0), 1e-4f)
        assertTrue(LyricsLetterWaveEngine.evaluateInterludeDotFill(0.20f, 0) > 0.5f)
        assertEquals(0f, LyricsLetterWaveEngine.evaluateInterludeDotFill(0.20f, 1), 1e-4f)
        assertEquals(1f, LyricsLetterWaveEngine.evaluateInterludeDotFill(0.50f, 0), 1e-4f)
        assertTrue(LyricsLetterWaveEngine.evaluateInterludeDotFill(0.50f, 1) > 0.4f)
        assertEquals(0f, LyricsLetterWaveEngine.evaluateInterludeDotFill(0.50f, 2), 1e-4f)
        assertEquals(1f, LyricsLetterWaveEngine.evaluateInterludeDotFill(1.0f, 2), 1e-4f)
    }

    @Test
    fun wordSweepX_staysIsolatedToWordBoundsAndTracksLinearMidpoint() {
        val feather = 10f
        // Before start: fully behind left edge - feather (zero bleed)
        assertEquals(90f, LyricsLetterWaveEngine.evaluateWordSweepX(999.0, 1000L, 2000L, 100f, 200f, feather), 1e-3f)
        // Exact midpoint: center of word
        assertEquals(150f, LyricsLetterWaveEngine.evaluateWordSweepX(1500.0, 1000L, 2000L, 100f, 200f, feather), 1e-3f)
        // At/after end: right edge + feather (100% lit)
        assertEquals(210f, LyricsLetterWaveEngine.evaluateWordSweepX(2000.0, 1000L, 2000L, 100f, 200f, feather), 1e-3f)
    }

    @Test
    fun melismaIntensity_rejectsOrdinaryLongWordsAndPaddedLineEndings_scalesGenuinelyHeldNotes() {
        // 9-letter word "innocence" in 1150ms (~128 ms/char) is normal singing pace, NOT melisma
        assertEquals(0f, LyricsLetterWaveEngine.evaluateMelismaIntensity(1000L, 2150L, visibleCharCount = 9, isLineEnding = true), 1e-4f)
        // 4-letter line-ending word padded to 1200ms should NOT trigger melisma
        assertEquals(0f, LyricsLetterWaveEngine.evaluateMelismaIntensity(1000L, 2200L, visibleCharCount = 4, isLineEnding = true), 1e-4f)
        // 4-letter word genuinely held for 1600ms at line end gets moderate proportional emphasis
        val moderate = LyricsLetterWaveEngine.evaluateMelismaIntensity(1000L, 2600L, visibleCharCount = 4, isLineEnding = true)
        assertTrue("Expected moderate emphasis, got $moderate", moderate in 0.25f..0.85f)
        // 4-letter word belted for 2600ms gets stronger emphasis than a 1600ms hold
        val strong = LyricsLetterWaveEngine.evaluateMelismaIntensity(1000L, 3600L, visibleCharCount = 4, isLineEnding = true)
        assertTrue("Expected strong ($strong) > moderate ($moderate)", strong > moderate && strong <= 1f)
    }
}
