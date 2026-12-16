package com.vinchord.player.audio.eq

import com.vinchord.player.audio.dsp.BiquadFilterType
import com.vinchord.player.playback.DspConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EqStudioCodecTest {

    @Test
    fun nativeVineqRoundTripPreservesMetadataAnd31Bands() {
        val original = EqStudioFactoryPresets.builtInPresets().first { it.id == "factory_warm_audiophile" }
        val exported = EqPresetCodec.exportVineqJson(original)
        val outcome = EqPresetCodec.importAuto(exported.toByteArray(), "Warm_Audiophile.vineq")
        assertTrue(outcome is EqImportOutcome.Success)
        val imported = (outcome as EqImportOutcome.Success).preset
        assertEquals(original.name, imported.name)
        assertEquals(original.preampDb, imported.preampDb, 0.01)
        assertEquals(31, imported.bands31.size)
        assertEquals(original.bands31[2], imported.bands31[2], 0.05)
    }

    @Test
    fun autoEqGraphicLogInterpolationMapsArbitraryFrequencyCounts() {
        val txt = "GraphicEQ: 20 4.0; 100 2.0; 1000 0.0; 10000 -2.0; 20000 -4.0"
        val outcome = EqPresetCodec.importAuto(txt.toByteArray(), "HD560S_GraphicEQ.txt")
        assertTrue(outcome is EqImportOutcome.Success)
        val success = outcome as EqImportOutcome.Success
        assertTrue(success.conversionApplied)
        assertEquals(31, success.preset.bands31.size)
        assertEquals(4.0, success.preset.bands31.first(), 0.1)
        assertEquals(0.0, success.preset.bands31[17], 0.1) // 1000 Hz
        assertEquals(-4.0, success.preset.bands31.last(), 0.1)
        assertTrue(success.recommendedPreampDb <= -3.9)
    }

    @Test
    fun equalizerApoParametricPreservesNativeFiltersAndHandlesDisabledAndUnsupported() {
        val apo = """
            # Sample AutoEQ APO config
            Preamp: -4.2 dB
            Filter 1: ON LSC Fc 105.0 Hz Gain 4.2 dB Q 0.70
            Filter 2: ON PK Fc 4450.0 Hz Gain -2.8 dB Q 3.20
            Filter 3: OFF HSC Fc 10000.0 Hz Gain 1.5 dB Q 0.71
            Filter 4: ON NO Fc 60.0 Hz
        """.trimIndent()
        val outcome = EqPresetCodec.importAuto(apo.toByteArray(), "HD560S_ParametricEQ.txt")
        assertTrue(outcome is EqImportOutcome.Success)
        val success = outcome as EqImportOutcome.Success
        assertFalse(success.conversionApplied)
        assertEquals(EqMode.PARAMETRIC, success.preset.mode)
        assertEquals(-4.2, success.preset.preampDb, 0.01)
        assertEquals(3, success.preset.parametricFilters.size)
        assertEquals(BiquadFilterType.LOW_SHELF, success.preset.parametricFilters[0].type)
        assertFalse(success.preset.parametricFilters[2].enabled)
        assertTrue(success.warnings.any { it.contains("NO") })

        val dspBands = EqPresetCodec.toDspBands(success.preset)
        assertEquals(2, dspBands.size) // Disabled filter excluded from real-time DSP
    }

    @Test
    fun powerampJsonImportsCleanlyAndBinaryPeqSettingsRejectedSafely() {
        val json = """
            [{
              "name": "Sony XM5 PEQ",
              "preamp": -3.5,
              "parametric": true,
              "bands": [
                {"type": 4, "channels": 0, "frequency": 90, "q": 0.71, "gain": 3.5},
                {"type": 3, "channels": 0, "frequency": 2500, "q": 1.8, "gain": -2.0}
              ]
            }]
        """.trimIndent()
        val ok = EqPresetCodec.importAuto(json.toByteArray(), "Sony_XM5.json")
        assertTrue(ok is EqImportOutcome.Success)
        val preset = (ok as EqImportOutcome.Success).preset
        assertEquals("Sony XM5 PEQ", preset.name)
        assertEquals(2, preset.parametricFilters.size)

        val rejected = EqPresetCodec.importAuto(byteArrayOf(0, 1, 2, 3), "backup.peq-settings")
        assertTrue(rejected is EqImportOutcome.Failure)
    }

    @Test
    fun corruptEmptyAndOversizedFilesFailSafelyWithoutThrowing() {
        assertTrue(EqPresetCodec.importAuto(ByteArray(0), "empty.vineq") is EqImportOutcome.Failure)
        assertTrue(EqPresetCodec.importAuto(ByteArray(EqStudioConstants.MAX_IMPORT_BYTES + 16) { 65 }, "huge.txt") is EqImportOutcome.Failure)
        assertTrue(EqPresetCodec.importAuto("{\"format\":\"vineq\",\"version\":99}".toByteArray(), "future.vineq") is EqImportOutcome.Failure)
    }

    @Test
    fun bassTrebleShelvesAndBitPerfectBypassBehaveCorrectly() {
        val tonePreset = EqPreset(
            id = "tone_test",
            name = "Warm Tone",
            mode = EqMode.SIMPLE_TONE,
            bassDb = 3.5,
            trebleDb = -1.5
        )
        val bands = EqPresetCodec.toDspBands(tonePreset)
        assertEquals(2, bands.size)
        assertEquals(BiquadFilterType.LOW_SHELF, bands[0].type)
        assertEquals(BiquadFilterType.HIGH_SHELF, bands[1].type)

        val normalDsp = DspConfig(bypassedForBitPerfect = false, parametricEqBands = bands)
        assertTrue(normalDsp.hasActiveProcessing())

        val bpDsp = DspConfig(bypassedForBitPerfect = true, parametricEqBands = bands)
        assertFalse(bpDsp.hasActiveProcessing())
        assertTrue(bpDsp.toEngineConfig().transparentBypass)
    }
}
