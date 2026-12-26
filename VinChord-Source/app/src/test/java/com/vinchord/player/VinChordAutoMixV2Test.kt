package com.vinchord.player

import com.vinchord.player.audio.blend.AutoMixClockSchedule
import com.vinchord.player.audio.blend.AutoMixEnvelope
import com.vinchord.player.audio.blend.AutoMixPlan
import com.vinchord.player.audio.blend.AutoMixTrackSummary
import com.vinchord.player.audio.blend.BlendEligibility
import com.vinchord.player.audio.blend.BlendSettings
import com.vinchord.player.audio.blend.BlendSettingsCodec
import com.vinchord.player.audio.blend.CamelotDjSorter
import com.vinchord.player.audio.blend.CamelotKey
import com.vinchord.player.audio.blend.AutoMixPlannerEngine
import com.vinchord.player.audio.blend.DjCrossover3Band64
import com.vinchord.player.audio.blend.DjSweepFilter64
import com.vinchord.player.audio.blend.SpotifyAutoMixPlanner
import com.vinchord.player.audio.blend.DjMixMode
import com.vinchord.player.audio.blend.FadeCurve
import com.vinchord.player.audio.blend.MixPresetId
import com.vinchord.player.audio.blend.PlannedTransitionKind
import com.vinchord.player.audio.blend.SpotifyMixPresets
import com.vinchord.player.audio.blend.TransitionStyle
import com.vinchord.player.audio.driver.AudioOutputDriver
import com.vinchord.player.data.local.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class VinChordAutoMixV2Test {

    @Test
    fun sineSquaredVolume_hasExactEndpointsAndContinuousUnitySum() {
        val (out0, in0) = AutoMixEnvelope.sineSquaredVolume(0f)
        assertEquals(1f, out0, 1e-4f)
        assertEquals(0f, in0, 1e-4f)

        val (outMid, inMid) = AutoMixEnvelope.sineSquaredVolume(0.5f)
        assertEquals(0.5f, outMid, 1e-3f)
        assertEquals(0.5f, inMid, 1e-3f)

        val (out1, in1) = AutoMixEnvelope.sineSquaredVolume(1f)
        assertEquals(0f, out1, 1e-4f)
        assertEquals(1f, in1, 1e-4f)

        for (step in 0..100) {
            val t = step / 100f
            val (o, i) = AutoMixEnvelope.sineSquaredVolume(t)
            assertEquals("Sine-squared sum should be ~1.0 at t=$t", 1f, o + i, 1e-3f)
        }
    }

    @Test
    fun complementaryBassSwap_avoidsDoubleSubBassMud() {
        val outStart = AutoMixEnvelope.complementaryBassSwap(0.05f, isIncoming = false, bassSwapEnabled = true)
        val inStart = AutoMixEnvelope.complementaryBassSwap(0.05f, isIncoming = true, bassSwapEnabled = true)
        assertTrue(outStart.low > 0.9f)
        assertTrue(inStart.low < 0.25f)

        val outEnd = AutoMixEnvelope.complementaryBassSwap(0.95f, isIncoming = false, bassSwapEnabled = true)
        val inEnd = AutoMixEnvelope.complementaryBassSwap(0.95f, isIncoming = true, bassSwapEnabled = true)
        assertTrue(outEnd.low < 0.25f)
        assertTrue(inEnd.low > 0.9f)

        for (step in 0..20) {
            val t = step / 20f
            val o = AutoMixEnvelope.complementaryBassSwap(t, isIncoming = false, bassSwapEnabled = true)
            val i = AutoMixEnvelope.complementaryBassSwap(t, isIncoming = true, bassSwapEnabled = true)
            assertTrue("Complementary low sum bounded at t=$t", o.low + i.low <= 1.25f)
        }
    }

    @Test
    fun spotifyBezierPresets_areBoundedContinuousAndCleanAtEndpoints() {
        for (presetId in MixPresetId.entries) {
            val preset = SpotifyMixPresets.get(presetId)
            val (outVol0, outEq0) = preset.evaluateDeck(0f, isIncoming = false, bassSwapEnabled = true)
            val (outVol1, _) = preset.evaluateDeck(1f, isIncoming = false, bassSwapEnabled = true)
            val (inVol0, _) = preset.evaluateDeck(0f, isIncoming = true, bassSwapEnabled = true)
            val (inVol1, inEq1) = preset.evaluateDeck(1f, isIncoming = true, bassSwapEnabled = true)

            assertEquals("${presetId.name} outgoing start vol", 1f, outVol0, 1e-3f)
            assertEquals("${presetId.name} outgoing end vol", 0f, outVol1, 1e-3f)
            assertEquals("${presetId.name} incoming start vol", 0f, inVol0, 1e-3f)
            assertEquals("${presetId.name} incoming end vol", 1f, inVol1, 1e-3f)
            assertEquals("${presetId.name} outgoing start low", 1f, outEq0.low, 1e-3f)
            assertEquals("${presetId.name} incoming end low", 1f, inEq1.low, 1e-3f)

            for (step in 0..20) {
                val t = step / 20f
                val (ov, oe) = preset.evaluateDeck(t, isIncoming = false, bassSwapEnabled = true)
                val (iv, ie) = preset.evaluateDeck(t, isIncoming = true, bassSwapEnabled = true)
                assertTrue(ov in 0f..1f && iv in 0f..1f)
                assertTrue("${presetId.name} low sum bounded at t=$t", oe.low + ie.low <= 1.35f)
            }
        }
    }

    @Test
    fun spotifyPresetSelector_andMixabilityGuard_followBlueprint() {
        // Non-beatmatched always uses SimpleFade
        val nonBeat = SpotifyMixPresets.selectAutoMixPreset(isBeatMatched = false, mode = DjMixMode.AUTO_SMART)
        assertEquals(MixPresetId.SIMPLE_FADE, nonBeat)

        // Podcast & very short track rejected by mixability guard
        val podcast = TrackEntity(id = 1L, contentUri = "file:///p.mp3", title = "Ep 1", genre = "Podcast", durationMs = 1_800_000L)
        val interlude = TrackEntity(id = 2L, contentUri = "file:///i.flac", title = "Intro", genre = "Electronic", durationMs = 18_000L)
        val song = TrackEntity(id = 3L, contentUri = "file:///s.flac", title = "Track", genre = "House", durationMs = 240_000L)
        assertFalse(SpotifyMixPresets.isMixable(podcast))
        assertFalse(SpotifyMixPresets.isMixable(interlude))
        assertTrue(SpotifyMixPresets.isMixable(song))
    }

    @Test
    fun camelotDjSorter_parsesKeysScoresHarmonyAndSeparatesArtists() {
        assertEquals(CamelotKey(8, 'A'), CamelotDjSorter.parseKey("Am"))
        assertEquals(CamelotKey(8, 'B'), CamelotDjSorter.parseKey("C"))
        assertEquals(CamelotKey(11, 'A'), CamelotDjSorter.parseKey("F# minor"))
        assertEquals(CamelotKey(9, 'A'), CamelotDjSorter.parseKey("9A"))

        val same = CamelotDjSorter.harmonicCost(CamelotKey(8, 'A'), CamelotKey(8, 'A'))
        val adj = CamelotDjSorter.harmonicCost(CamelotKey(8, 'A'), CamelotKey(9, 'A'))
        val rel = CamelotDjSorter.harmonicCost(CamelotKey(8, 'A'), CamelotKey(8, 'B'))
        val clash = CamelotDjSorter.harmonicCost(CamelotKey(8, 'A'), CamelotKey(2, 'B'))
        assertTrue(same < adj && adj <= rel && rel < clash)

        val t1 = TrackEntity(id = 1L, contentUri = "file:///1.flac", title = "A", artist = "ArtistX", durationMs = 200_000L)
        val t2 = TrackEntity(id = 2L, contentUri = "file:///2.flac", title = "B", artist = "ArtistX", durationMs = 200_000L)
        val t3 = TrackEntity(id = 3L, contentUri = "file:///3.flac", title = "C", artist = "ArtistY", durationMs = 200_000L)
        val summaries = mapOf(
            1L to AutoMixTrackSummary(1L, bpm = 124.0, keyLabel = "Am", loudnessDb = -14.0),
            2L to AutoMixTrackSummary(2L, bpm = 124.0, keyLabel = "Am", loudnessDb = -13.5),
            3L to AutoMixTrackSummary(3L, bpm = 124.0, keyLabel = "Am", loudnessDb = -13.5)
        )
        val sorted = CamelotDjSorter.sortPlaylist(listOf(t1, t2, t3), summaries, anchorFirstTrackId = 1L)
        assertEquals(listOf(1L, 3L, 2L), sorted.map { it.id })
    }

    @Test
    fun tempoGlideRatio_convergesMonotonicallyWithinSixPercentCap() {
        val start = AutoMixEnvelope.tempoGlideRatio(1.05f, 0f)
        val mid = AutoMixEnvelope.tempoGlideRatio(1.05f, 0.5f)
        val end = AutoMixEnvelope.tempoGlideRatio(1.05f, 1f)
        assertEquals(1.05f, start, 1e-4f)
        assertTrue(mid < start && mid > end)
        assertEquals(1.0f, end, 1e-4f)

        val clampedHigh = AutoMixEnvelope.tempoGlideRatio(1.40f, 0f)
        val clampedLow = AutoMixEnvelope.tempoGlideRatio(0.65f, 0f)
        assertTrue(clampedHigh <= 1.061f)
        assertTrue(clampedLow >= 0.939f)
    }

    @Test
    fun clockSchedule_scalesAccuratelyAcrossSampleRates() {
        val plan = AutoMixPlan(
            kind = PlannedTransitionKind.BEATWEAVE_BAR_BLEND,
            fadeDurationMs = 8_000,
            useBassSwap = true,
            preset = MixPresetId.RISE_BASS_SWAP,
            loudnessGainLinear = 1.0f
        )
        val rates = listOf(44_100, 48_000, 96_000)
        for (sr in rates) {
            val sched = AutoMixClockSchedule(plan, FadeCurve.EQUAL_POWER, isIncoming = true, durationMs = 8_000L)
            val total = sched.totalFrames(sr)
            assertEquals((sr * 8L), total)

            val half = sched.evaluateAtFrame(total / 2L, sr)
            assertEquals(0.5f, half.progress, 1e-3f)
            assertFalse(half.isComplete)

            val done = sched.evaluateAtFrame(total, sr)
            assertEquals(1.0f, done.progress, 1e-3f)
            assertTrue(done.isComplete)
        }
    }

    @Test
    fun crossover3Band64_isBitExactNeutralAndAttenuatesBassWhenCut() {
        val crossover = DjCrossover3Band64(220.0, 2800.0)
        crossover.configure(48_000)
        // Allow the documented 10ms gain smoother to settle before measuring attenuation.
        val frames = 8_192
        val neutral = DoubleArray(frames * 2) { idx -> sin(2.0 * PI * 80.0 * (idx / 2) / 48_000.0) * 0.5 }
        val original = neutral.copyOf()

        crossover.processInPlaceFloat64(neutral, frames, 2, 1.0, 1.0, 1.0)
        for (i in neutral.indices) {
            assertEquals(original[i], neutral[i], 0.0)
        }

        val cut = original.copyOf()
        crossover.processInPlaceFloat64(cut, frames, 2, 0.0, 1.0, 1.0)
        val settledTailStart = (frames / 2) * 2
        val tailEnergyOrig = original.drop(settledTailStart).sumOf { abs(it) }
        val tailEnergyCut = cut.drop(settledTailStart).sumOf { abs(it) }
        assertTrue("80Hz sub-bass should be strongly attenuated when lowGain=0", tailEnergyCut < tailEnergyOrig * 0.25)
    }

    @Test
    fun blendEligibility_strictlyBypassesBitPerfectAndUsbExclusive() {
        assertTrue(BlendEligibility.isBlendAllowed(AudioOutputDriver.AAUDIO, isBitPerfectActive = false, isUsbExclusiveActive = false))
        assertFalse(BlendEligibility.isBlendAllowed(AudioOutputDriver.AAUDIO, isBitPerfectActive = true, isUsbExclusiveActive = false))
        assertFalse(BlendEligibility.isBlendAllowed(AudioOutputDriver.USB_EXCLUSIVE, isBitPerfectActive = false, isUsbExclusiveActive = true))
        assertFalse(BlendEligibility.isDriverSupported(AudioOutputDriver.USB_EXCLUSIVE))
    }

    @Test
    fun blendSettingsCodec_roundTripsAndHandlesLegacyDefaults() {
        val original = BlendSettings(
            enabled = true,
            style = TransitionStyle.DJ_SEAMLESS_BLEND,
            fadeCurve = FadeCurve.SMOOTH_S_CURVE,
            durationMs = 8_000,
            bassSwapEnabled = true,
            loudnessMatchEnabled = true,
            tempoMatchEnabled = true,
            djMixMode = DjMixMode.CLUB_BASS_SWAP
        )
        val decoded = BlendSettingsCodec.decode(BlendSettingsCodec.encode(original))
        assertEquals(original, decoded)

        val fallback = BlendSettingsCodec.decode(null)
        assertFalse(fallback.enabled)
    }

    @Test
    fun cytomicSweepFilter64_bypassesNeutralAndSweepsLpHpCleanly() {
        val filter = DjSweepFilter64()
        filter.configure(48_000)
        val frames = 512
        // 8 kHz high-frequency sine wave
        val hiSignal = DoubleArray(frames * 2) { idx -> sin(2.0 * PI * 8000.0 * (idx / 2) / 48_000.0) * 0.5 }
        val neutralCopy = hiSignal.copyOf()
        filter.processInPlaceFloat64(neutralCopy, frames, 2, 0.5)
        for (i in hiSignal.indices) {
            assertEquals("Neutral 0.5 must be bit-exact passthrough", hiSignal[i], neutralCopy[i], 0.0)
        }

        // Low-pass at 0.15 (~160 Hz) must strongly attenuate 8 kHz
        val lpCopy = hiSignal.copyOf()
        filter.processInPlaceFloat64(lpCopy, frames, 2, 0.15)
        val origTail = hiSignal.drop(frames).sumOf { abs(it) }
        val lpTail = lpCopy.drop(frames).sumOf { abs(it) }
        assertTrue("Cytomic LP sweep should attenuate 8 kHz", lpTail < origTail * 0.20)
    }

    @Test
    fun spotifyPlannerHelpers_foldBpmSnapDownbeatAndPreserveCodec() {
        assertEquals(124.0, SpotifyAutoMixPlanner.foldBpmOctave(124.0, 62.0), 1e-3)
        assertEquals(0, SpotifyAutoMixPlanner.camelotTier("Am", "Am"))
        assertEquals(1, SpotifyAutoMixPlanner.camelotTier("Am", "C"))
        assertEquals(16.0, SpotifyAutoMixPlanner.snapToDownbeat(listOf(8.0, 12.0, 16.0, 20.0), 15.6), 1e-3)

        val s = BlendSettings(enabled = true, plannerEngine = AutoMixPlannerEngine.BEATWEAVE_CLASSIC)
        assertEquals(AutoMixPlannerEngine.BEATWEAVE_CLASSIC, BlendSettingsCodec.decode(BlendSettingsCodec.encode(s)).plannerEngine)
    }
}
