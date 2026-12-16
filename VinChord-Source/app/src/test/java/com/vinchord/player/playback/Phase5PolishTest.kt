package com.vinchord.player.playback

import com.vinchord.player.cloud.CloudCacheStats
import com.vinchord.player.lyrics.LyricLine
import com.vinchord.player.lyrics.LyricVocalRole
import com.vinchord.player.lyrics.LyricWord
import com.vinchord.player.lyrics.LyricsExpressionAnalyzer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase5PolishTest {

    @Test
    fun signalPathAssistant_diagnosesBluetoothAndMixerResampling() {
        val btStatus = AudioOutputStatus(
            route = AudioRouteCapabilities(routeKind = AudioRouteKind.BLUETOOTH, deviceLabel = "WH-1000XM5"),
            sourceFormat = AudioSourceFormat(codec = "FLAC", sampleRateHz = 96_000, bitDepth = 24)
        )
        val btDiag = SignalPathAssistant.analyze(btStatus)
        assertEquals(SignalPathVerdict.RESAMPLED_OR_LIMITED, btDiag.verdict)
        assertNotNull(btDiag.bottleneck)
        assertTrue(btDiag.actionableFixes.isNotEmpty())

        val resampledUsb = AudioOutputStatus(
            route = AudioRouteCapabilities(routeKind = AudioRouteKind.USB_DAC, deviceLabel = "Audiocular D07", isUsb = true),
            sourceFormat = AudioSourceFormat(codec = "FLAC", sampleRateHz = 192_000, bitDepth = 24),
            actualOutputSampleRateHz = 48_000
        )
        val usbDiag = SignalPathAssistant.analyze(resampledUsb)
        assertEquals(SignalPathVerdict.RESAMPLED_OR_LIMITED, usbDiag.verdict)
        assertTrue(usbDiag.headline.contains("192 kHz"))
        assertTrue(usbDiag.headline.contains("48 kHz"))
    }

    @Test
    fun signalPathAssistant_recognizesStandardSourceAndBitPerfectAttempt() {
        val cdStatus = AudioOutputStatus(
            route = AudioRouteCapabilities(routeKind = AudioRouteKind.WIRED_HEADSET, deviceLabel = "Simgot EW300"),
            sourceFormat = AudioSourceFormat(codec = "FLAC", sampleRateHz = 44_100, bitDepth = 16)
        )
        assertEquals(SignalPathVerdict.STANDARD_SOURCE, SignalPathAssistant.analyze(cdStatus).verdict)

        val bpStatus = AudioOutputStatus(
            route = AudioRouteCapabilities(routeKind = AudioRouteKind.USB_DAC, deviceLabel = "Audiocular D07", isUsb = true),
            sourceFormat = AudioSourceFormat(codec = "FLAC", sampleRateHz = 96_000, bitDepth = 24),
            bitPerfectStatus = BitPerfectStatus.REQUESTED_AND_ACCEPTED,
            actualOutputSampleRateHz = 96_000
        )
        assertEquals(SignalPathVerdict.BIT_PERFECT_ATTEMPT, SignalPathAssistant.analyze(bpStatus).verdict)
    }

    @Test
    fun lyricsExpressionAnalyzer_detectsInterludesBackingVocalsDuetsAndHeldWords() {
        val lines = listOf(
            LyricLine(timeMs = 10_000L, endTimeMs = 14_000L, text = "First line"),
            LyricLine(timeMs = 24_000L, endTimeMs = 28_000L, text = "(Ooh yeah)"),
            LyricLine(timeMs = 29_000L, endTimeMs = 33_000L, text = "[V2] Harmony line")
        )

        // Intro interlude (0..10s)
        val introP = LyricsExpressionAnalyzer.interludeProgress(lines, 5_000L)
        assertNotNull(introP)
        assertEquals(0.5f, introP!!, 0.01f)

        // Mid-song interlude (14s..24s)
        val midP = LyricsExpressionAnalyzer.interludeProgress(lines, 19_000L)
        assertNotNull(midP)
        assertEquals(0.5f, midP!!, 0.01f)

        // Active vocal line returns null
        assertNull(LyricsExpressionAnalyzer.interludeProgress(lines, 12_000L))

        val backing = LyricsExpressionAnalyzer.classifyLine(lines[1])
        assertEquals(LyricVocalRole.BACKING_VOCAL, backing.role)

        val duet = LyricsExpressionAnalyzer.classifyLine(lines[2])
        assertEquals(LyricVocalRole.DUET_SECONDARY, duet.role)
        assertEquals("Harmony line", duet.displayText)
        assertTrue(duet.isRightAligned)

        assertTrue(LyricsExpressionAnalyzer.isHeldWord(LyricWord(1000L, 2100L, "forever")))
        assertFalse(LyricsExpressionAnalyzer.isHeldWord(LyricWord(1000L, 1300L, "the")))
    }

    @Test
    fun cloudCacheStats_formatsBytesHumanReadably() {
        assertEquals("0 B", CloudCacheStats.formatBytes(0L))
        assertEquals("512 KB", CloudCacheStats.formatBytes(512L * 1024L))
        assertEquals("1.5 MB", CloudCacheStats.formatBytes((1.5 * 1024 * 1024).toLong()))
    }
}
