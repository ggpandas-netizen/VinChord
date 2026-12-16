package com.vinchord.player.playback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase3ATableStakesTest {

    // ── Headphone Crossfeed DspConfig ───────────────────────────────────────

    @Test
    fun dspConfig_crossfeedActivatesProcessingAndPropagatesToEngineConfig() {
        val disabled = DspConfig(crossfeedEnabled = false, crossfeedStrength = 0.35f)
        assertFalse(disabled.hasActiveProcessing())
        assertFalse(disabled.toEngineConfig().crossfeedEnabled)

        val enabled = DspConfig(crossfeedEnabled = true, crossfeedStrength = 0.55f)
        assertTrue(enabled.hasActiveProcessing())
        val engineCfg = enabled.toEngineConfig()
        assertTrue(engineCfg.crossfeedEnabled)
        assertEquals(0.55f, engineCfg.crossfeedStrength, 0.0001f)
    }

    @Test
    fun dspConfig_crossfeedClampsStrengthAndRespectsBitPerfectBypass() {
        val overMax = DspConfig(crossfeedEnabled = true, crossfeedStrength = 1.5f)
        assertEquals(0.7f, overMax.toEngineConfig().crossfeedStrength, 0.0001f)

        val bypassed = DspConfig(
            bypassedForBitPerfect = true,
            crossfeedEnabled = true,
            crossfeedStrength = 0.35f
        )
        assertFalse(bypassed.hasActiveProcessing())
        assertTrue(bypassed.toEngineConfig().transparentBypass)
    }

    // ── A-B Repeat State Machine ────────────────────────────────────────────

    @Test
    fun abRepeat_cyclesIdleToAToBToCleared() {
        var state = AbRepeatState()
        assertFalse(state.isActive)
        assertFalse(state.isLooping)

        // Tap 1: set Point A at 15s
        state = state.advance(currentTrackId = 42L, currentPositionMs = 15_000L, durationMs = 180_000L)
        assertTrue(state.isActive)
        assertFalse(state.isLooping)
        assertEquals(15_000L, state.pointAMs)
        assertNull(state.pointBMs)
        assertEquals("A 0:15 → Set B", state.formatCompactLabel())

        // Tap 2: set Point B at 45s
        state = state.advance(currentTrackId = 42L, currentPositionMs = 45_000L, durationMs = 180_000L)
        assertTrue(state.isActive)
        assertTrue(state.isLooping)
        assertEquals(15_000L, state.pointAMs)
        assertEquals(45_000L, state.pointBMs)
        assertEquals("A-B 0:15–0:45", state.formatCompactLabel())

        // Loop trigger & approach window
        assertFalse(state.shouldLoopBack(44_000L))
        assertTrue(state.isApproachingLoopEnd(44_000L))
        assertTrue(state.shouldLoopBack(45_000L))
        assertTrue(state.shouldLoopBack(45_120L))

        // Tap 3: clear
        state = state.advance(currentTrackId = 42L, currentPositionMs = 20_000L, durationMs = 180_000L)
        assertFalse(state.isActive)
        assertFalse(state.isLooping)
    }

    @Test
    fun abRepeat_swapsPointsWhenBIsEarlierThanA_andAutoClearsOnTrackChange() {
        var state = AbRepeatState()
            .advance(currentTrackId = 7L, currentPositionMs = 60_000L, durationMs = 200_000L)
            .advance(currentTrackId = 7L, currentPositionMs = 20_000L, durationMs = 200_000L)

        assertTrue(state.isLooping)
        assertEquals(20_000L, state.pointAMs)
        assertEquals(60_000L, state.pointBMs)

        // Same track keeps loop
        assertEquals(state, state.onTrackChanged(7L))

        // New track clears loop
        val afterChange = state.onTrackChanged(8L)
        assertFalse(afterChange.isActive)
        assertNull(afterChange.pointAMs)
        assertNull(afterChange.pointBMs)
    }

    // ── ExternalAudioIntentResolver: M3U8 & CUE Parsing ─────────────────────

    @Test
    fun externalAudio_detectsAudioPlaylistAndCueKinds() {
        assertEquals(
            ExternalAudioSourceKind.AUDIO_TRACK,
            ExternalAudioIntentResolver.detectSourceKind("content://media/external/audio/123.flac", "audio/flac")
        )
        assertEquals(
            ExternalAudioSourceKind.PLAYLIST_M3U,
            ExternalAudioIntentResolver.detectSourceKind("file:///storage/emulated/0/Music/favorites.m3u8", null)
        )
        assertEquals(
            ExternalAudioSourceKind.PLAYLIST_M3U,
            ExternalAudioIntentResolver.detectSourceKind("content://provider/doc/99", "application/vnd.apple.mpegurl")
        )
        assertEquals(
            ExternalAudioSourceKind.CUE_SHEET,
            ExternalAudioIntentResolver.detectSourceKind("file:///storage/emulated/0/Music/album.cue", null)
        )
    }

    @Test
    fun externalAudio_parseM3uEntries_filtersCommentsRemoteUrlsAndTraversal() {
        val m3u = """
            #EXTM3U
            #EXTINF:245,Artist - Track One
            01 - Track One.flac

            https://example.com/stream.mp3
            ../secret/outside.flac
            02 - Track Two.dsf
        """.trimIndent()

        val entries = ExternalAudioIntentResolver.parseM3uEntries(m3u)
        assertEquals(listOf("01 - Track One.flac", "02 - Track Two.dsf"), entries)
    }

    @Test
    fun externalAudio_parseCueAudioFiles_extractsUniqueSafeFiles() {
        val cue = """
            REM GENRE Jazz
            PERFORMER "Miles Davis"
            TITLE "Kind of Blue"
            FILE "01 - So What.flac" WAVE
              TRACK 01 AUDIO
                INDEX 01 00:00:00
            FILE "01 - So What.flac" WAVE
            FILE "../escape.wav" WAVE
            FILE 02_Freddie.wav WAVE
        """.trimIndent()

        val files = ExternalAudioIntentResolver.parseCueAudioFiles(cue)
        assertEquals(listOf("01 - So What.flac", "02_Freddie.wav"), files)
    }
}
