package com.vinchord.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsMotionEngineTest {

    private fun sampleWordSynced(): ParsedLyrics {
        val lrc = """
            [00:10.00]<00:10.00>Hello <00:10.50>world <00:11.00>tonight
            [00:13.00]<00:13.00>Fast <00:13.15>rap <00:13.30>bars <00:13.45>flow
            [00:16.00]<00:16.00>Hello <00:16.50>world <00:17.00>tonight
        """.trimIndent()
        return LrcParser.parse(syncedContent = lrc, plainLyrics = null, source = "Test")
    }

    @Test
    fun wordProgress_interpolatesContinuouslyWithinWord() {
        val timeline = LyricsTimelineEngine.compile(sampleWordSynced())
        val start = LyricsTimelineEngine.evaluate(timeline, 10_000L)
        val mid = LyricsTimelineEngine.evaluate(timeline, 10_250L)
        val end = LyricsTimelineEngine.evaluate(timeline, 10_499L)

        assertEquals(0, start.activeLineIndex)
        assertEquals(0, start.activeWordIndex)
        assertEquals(0f, start.activeWordProgress, 0.01f)

        assertEquals(0, mid.activeWordIndex)
        assertEquals(0.5f, mid.activeWordProgress, 0.02f)

        assertEquals(0, end.activeWordIndex)
        assertTrue(end.activeWordProgress > 0.98f)
    }

    @Test
    fun rapidSuccessiveWords_trackAccuratelyWithoutDrift() {
        val timeline = LyricsTimelineEngine.compile(sampleWordSynced())
        val w0 = LyricsTimelineEngine.evaluate(timeline, 13_050L)
        val w1 = LyricsTimelineEngine.evaluate(timeline, 13_200L)
        val w2 = LyricsTimelineEngine.evaluate(timeline, 13_350L)
        val w3 = LyricsTimelineEngine.evaluate(timeline, 13_500L)

        assertEquals(1, w0.activeLineIndex)
        assertEquals(0, w0.activeWordIndex)
        assertEquals(1, w1.activeWordIndex)
        assertEquals(2, w2.activeWordIndex)
        assertEquals(3, w3.activeWordIndex)
    }

    @Test
    fun repeatedChorusAndSeeking_resolveImmediately() {
        val timeline = LyricsTimelineEngine.compile(sampleWordSynced())
        // Seek forward to repeated chorus
        val chorus = LyricsTimelineEngine.evaluate(timeline, 16_500L)
        assertEquals(2, chorus.activeLineIndex)
        assertEquals(1, chorus.activeWordIndex)

        // Seek backward into first verse mid-word
        val back = LyricsTimelineEngine.evaluate(timeline, 10_750L)
        assertEquals(0, back.activeLineIndex)
        assertEquals(1, back.activeWordIndex)
        assertEquals(0.5f, back.activeWordProgress, 0.02f)
    }

    @Test
    fun beforeFirstLineAndPlainLyrics_returnNegativeOne() {
        val timeline = LyricsTimelineEngine.compile(sampleWordSynced())
        assertEquals(-1, LyricsTimelineEngine.evaluate(timeline, 5_000L).activeLineIndex)

        val plain = LrcParser.parse(null, "Line one\nLine two", "Plain")
        val plainTimeline = LyricsTimelineEngine.compile(plain)
        assertEquals(-1, LyricsTimelineEngine.evaluate(plainTimeline, 10_000L).activeLineIndex)
    }

    @Test
    fun playbackClock_freezesOnPauseAndSnapsOnSeek() {
        val clock = LyricsPlaybackClock()
        clock.syncAnchor(trackId = 1L, enginePosMs = 12_000L, isPlaying = true)
        assertEquals(12_000L, clock.positionMs)

        // Pause freezes exact position
        clock.syncAnchor(trackId = 1L, enginePosMs = 12_450L, isPlaying = false)
        assertEquals(12_450L, clock.positionMs)

        // Backward seek snaps immediately
        clock.syncAnchor(trackId = 1L, enginePosMs = 4_000L, isPlaying = true)
        assertEquals(4_000L, clock.positionMs)
    }
}
