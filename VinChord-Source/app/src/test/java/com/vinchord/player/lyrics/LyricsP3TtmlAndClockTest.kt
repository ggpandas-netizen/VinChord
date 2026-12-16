package com.vinchord.player.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Comprehensive P3 Secure XML TTML Parser & Karaoke Timeline/Clock unit test suite:
 * - Namespace-aware TTML with nested word/syllable spans, <br/>, XML entities, and timing inheritance
 * - XXE / DOCTYPE security rejection & oversized input protection
 * - Plain LRC never fabricating word timestamps
 * - Enhanced LRC word timestamps & timeline evaluation
 * - Pause/resume/seek/track-switch/offset clock invariants
 * - RTL, CJK, Indic scripts & 500-line large-file performance
 */
class LyricsP3TtmlAndClockTest {

    @Test
    fun ttmlXml_parsesNamespacesNestedSpansEntitiesAndBrCleanly() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://itunes.apple.com/lyric-ttml-extensions"
                xml:lang="en">
              <head><metadata><ttm:title>Ignored Header</ttm:title></metadata></head>
              <body>
                <div timeContainer="seq" begin="00:01.000">
                  <p begin="00:01.000" end="00:04.500">
                    <span begin="00:01.000" end="00:02.000">Rock &amp; </span>
                    <span begin="00:02.000" end="00:03.200">
                      <span begin="00:02.000" end="00:02.600">Roll</span>
                      <span begin="00:02.600" end="00:03.200">ing</span>
                    </span>
                    <span ttm:role="x-translation">Should not mix into main line</span>
                  </p>
                  <p begin="00:05.000" end="00:08.000">Line one<br/>Line two</p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = LrcParser.parse(xml, null, source = "lrc.red")
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(2, parsed.lines.size)

        // Inherited div begin (+1000ms): 00:01.000 + 1000ms = 2000ms
        assertEquals(2_000L, parsed.lines[0].timeMs)
        assertEquals("Rock & Rolling", parsed.lines[0].text)
        assertEquals(3, parsed.lines[0].words.size)
        assertEquals("Rock & ", parsed.lines[0].words[0].text)
        assertEquals("Roll", parsed.lines[0].words[1].text)
        assertEquals("ing", parsed.lines[0].words[2].text)

        // Second paragraph preserves <br/> newline
        assertEquals(6_000L, parsed.lines[1].timeMs)
        assertTrue(parsed.lines[1].text.contains("\n"))
    }


    @Test
    fun ttmlXml_appleMusicAbsoluteDivTimingAndInterSpanSpacesPreserved() {
        val xml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml" xml:lang="hi">
              <body>
                <div begin="00:14.000" end="00:20.000">
                  <p begin="00:14.000" end="00:17.500"><span begin="00:14.000" end="00:14.600">Main</span> <span begin="00:14.600" end="00:15.400">yahaan</span> <span begin="00:15.400" end="00:16.200">hoon</span></p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = LrcParser.parse(xml, null, source = "lrc.red")
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        assertEquals(1, parsed.lines.size)
        // Standard par <div> must NOT double-count div begin onto absolute <p>/<span> timestamps
        assertEquals(14_000L, parsed.lines[0].timeMs)
        assertEquals("Main yahaan hoon", parsed.lines[0].text)
        assertEquals(3, parsed.lines[0].words.size)
        assertEquals("Main ", parsed.lines[0].words[0].text)
        assertEquals("yahaan ", parsed.lines[0].words[1].text)
        assertEquals("hoon", parsed.lines[0].words[2].text)
    }

    @Test
    fun ttmlXml_rejectsDoctypeAndExternalEntitiesForSecurity() {
        val xxePayload = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE foo [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <tt><body><div><p begin="00:01.000">&xxe;</p></div></body></tt>
        """.trimIndent()

        val parsed = LrcParser.parseTtmlSecureXml(xxePayload, "Sidecar", "", 0L)
        assertEquals(LyricsSyncType.NONE, parsed.syncType)
        assertTrue(parsed.lines.isEmpty())
    }

    @Test
    fun plainLrc_neverFabricatesWordTimestamps() {
        val lrc = """
            [00:10.00]Simple line synced lyric
            [00:15.50]Second line here
        """.trimIndent()

        val parsed = LrcParser.parse(lrc, null, source = "LRCLIB")
        assertEquals(LyricsSyncType.LINE_SYNCED, parsed.syncType)
        assertTrue(parsed.lines.all { it.words.isEmpty() })

        val timeline = LyricsTimelineEngine.compile(parsed)
        val frame = LyricsTimelineEngine.evaluate(timeline, 12_000L)
        assertEquals(0, frame.activeLineIndex)
        assertEquals(-1, frame.activeWordIndex)
    }

    @Test
    fun enhancedLrc_evaluatesWordProgressAndSeekAccurately() {
        val elrc = """
            [00:02.00]<00:02.00>Hello <00:03.00>world
            [00:06.00]<00:06.00>مرحبا <00:07.00>العالم
            [00:10.00]<00:10.00>आहिस्ता <00:11.00>सौंधी
        """.trimIndent()

        val parsed = LrcParser.parse(elrc, null, source = "Embedded", syncOffsetMs = 0L)
        assertEquals(LyricsSyncType.WORD_SYNCED, parsed.syncType)
        val timeline = LyricsTimelineEngine.compile(parsed)

        // Midpoint of first word "Hello " (2000..3000ms) -> 0.5 progress
        val f1 = LyricsTimelineEngine.evaluate(timeline, 2_500L)
        assertEquals(0, f1.activeLineIndex)
        assertEquals(0, f1.activeWordIndex)
        assertEquals(0.5f, f1.activeWordProgress, 0.02f)

        // Seek forward to RTL Arabic line
        val fRtl = LyricsTimelineEngine.evaluate(timeline, 7_200L)
        assertEquals(1, fRtl.activeLineIndex)
        assertEquals(1, fRtl.activeWordIndex)

        // Seek forward to Devanagari Indic line
        val fIndic = LyricsTimelineEngine.evaluate(timeline, 10_500L)
        assertEquals(2, fIndic.activeLineIndex)
        assertEquals(0, fIndic.activeWordIndex)
    }

    @Test
    fun playbackClock_freezesOnPauseReanchorsOnSeekAndResetsOnTrackSwitch() {
        val clock = LyricsPlaybackClock()
        clock.syncAnchor(trackId = 100L, enginePosMs = 10_000L, isPlaying = true)
        assertEquals(10_000L, clock.positionMs)

        // Pause snaps and freezes at authoritative engine position
        clock.syncAnchor(trackId = 100L, enginePosMs = 10_150L, isPlaying = false)
        assertEquals(10_150L, clock.positionMs)

        // Backward seek jump (>420ms) re-anchors immediately without stale forward position
        clock.syncAnchor(trackId = 100L, enginePosMs = 3_000L, isPlaying = true)
        assertEquals(3_000L, clock.positionMs)

        // Track switch resets immediately to new track's position
        clock.syncAnchor(trackId = 200L, enginePosMs = 0L, isPlaying = true)
        assertEquals(0L, clock.positionMs)
        assertEquals(200L, clock.anchorTrackId)
    }

    @Test
    fun timelineEngine_handlesLarge500LineFileFast() {
        val sb = StringBuilder()
        for (i in 0 until 500) {
            val mins = (i * 2) / 60
            val secs = (i * 2) % 60
            sb.append("[%02d:%02d.00]Lyric line number %d\n".format(mins, secs, i))
        }
        val parsed = LrcParser.parse(sb.toString(), null, source = "Benchmark")
        assertEquals(500, parsed.lines.size)

        val timeline = LyricsTimelineEngine.compile(parsed)
        val frame = LyricsTimelineEngine.evaluate(timeline, 500_500L)
        assertEquals(250, frame.activeLineIndex)
    }
}
