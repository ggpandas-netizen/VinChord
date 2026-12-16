package com.vinchord.player.audio.eq

import androidx.compose.runtime.Immutable
import com.vinchord.player.audio.dsp.BiquadFilterType
import com.vinchord.player.playback.AudioRouteKind
import kotlin.math.abs

enum class EqMode(val wireName: String, val label: String) {
    SIMPLE_TONE("tone", "Tone"),
    GRAPHIC_10("graphic_10", "10-Band"),
    GRAPHIC_15("graphic_15", "15-Band"),
    GRAPHIC_31("graphic_31", "31-Band"),
    PARAMETRIC("parametric", "Parametric");

    companion object {
        fun fromWire(value: String?): EqMode = entries.firstOrNull {
            it.wireName.equals(value, ignoreCase = true) || it.name.equals(value, ignoreCase = true)
        } ?: GRAPHIC_31
    }
}

enum class EqPresetCategory(val label: String) {
    FACTORY("Factory"),
    USER("My Presets"),
    IMPORTED("Imported"),
    HEADPHONE("Headphone Profiles")
}

enum class EqChannel(val wireName: String) {
    BOTH("both"),
    LEFT("left"),
    RIGHT("right");

    companion object {
        fun fromWire(value: String?): EqChannel = entries.firstOrNull {
            it.wireName.equals(value, ignoreCase = true)
        } ?: BOTH
    }
}

data class EqPresetFilter(
    val frequencyHz: Double,
    val gainDb: Double,
    val q: Double = 1.0,
    val type: BiquadFilterType = BiquadFilterType.PEAKING,
    val enabled: Boolean = true,
    val channel: EqChannel = EqChannel.BOTH
)

@Immutable
data class EqPreset(
    val id: String,
    val name: String,
    val author: String = "VinChord",
    val description: String = "",
    val createdAtIso: String = "2026-12-05",
    val category: EqPresetCategory = EqPresetCategory.USER,
    val mode: EqMode = EqMode.GRAPHIC_31,
    val preampDb: Double = 0.0,
    val bassDb: Double = 0.0,
    val trebleDb: Double = 0.0,
    val bands31: List<Double> = List(31) { 0.0 },
    val parametricFilters: List<EqPresetFilter> = emptyList(),
    val headphoneManufacturer: String = "",
    val headphoneModel: String = "",
    val targetCurve: String = "",
    val sourceFormat: String = "vineq",
    val sourceUrl: String = "",
    val attribution: String = "",
    val isFavourite: Boolean = false,
    val isFactory: Boolean = false
)

@Immutable
data class HeadphoneProfile(
    val id: String,
    val manufacturer: String,
    val model: String,
    val notes: String = "",
    val defaultPresetId: String,
    val boundRouteKind: AudioRouteKind? = null,
    val boundDeviceId: String = "",
    val boundDeviceLabel: String = "",
    val autoSwitchEnabled: Boolean = false
)

sealed class EqImportOutcome {
    data class Success(
        val preset: EqPreset,
        val detectedFormat: String,
        val warnings: List<String> = emptyList(),
        val conversionApplied: Boolean = false,
        val recommendedPreampDb: Double = preset.preampDb
    ) : EqImportOutcome()

    data class Failure(
        val reason: String,
        val detectedFormat: String = "Unknown"
    ) : EqImportOutcome()
}

object EqStudioConstants {
    const val VINEQ_SCHEMA_VERSION = 1
    const val MAX_IMPORT_BYTES = 512 * 1024
    const val MIN_FREQ_HZ = 10.0
    const val MAX_FREQ_HZ = 24_000.0
    const val MIN_GAIN_DB = -24.0
    const val MAX_GAIN_DB = 24.0
    const val MIN_Q = 0.1
    const val MAX_Q = 20.0

    const val BASS_SHELF_HZ = 110.0
    const val TREBLE_SHELF_HZ = 6_500.0
    const val TONE_SHELF_Q = 0.707

    val ISO_10_FREQS = listOf(31.5, 63.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    val ISO_10_INDICES_IN_31 = listOf(2, 5, 8, 11, 14, 17, 20, 23, 26, 29)

    val ISO_15_FREQS = listOf(25.0, 40.0, 63.0, 100.0, 160.0, 250.0, 400.0, 630.0, 1000.0, 1600.0, 2500.0, 4000.0, 6300.0, 10000.0, 16000.0)
    val ISO_15_INDICES_IN_31 = listOf(1, 3, 5, 7, 9, 11, 13, 15, 17, 19, 21, 23, 25, 27, 29)

    val ISO_31_FREQS = listOf(
        20.0, 25.0, 31.5, 40.0, 50.0, 63.0, 80.0, 100.0, 125.0, 160.0,
        200.0, 250.0, 315.0, 400.0, 500.0, 630.0, 800.0, 1000.0, 1250.0, 1600.0,
        2000.0, 2500.0, 3150.0, 4000.0, 5000.0, 6300.0, 8000.0, 10000.0, 12500.0, 16000.0, 20000.0
    )

    fun sanitizeGain(gainDb: Double): Double? {
        if (!gainDb.isFinite()) return null
        return gainDb.coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
    }

    fun sanitizeFreq(freqHz: Double): Double? {
        if (!freqHz.isFinite() || freqHz < MIN_FREQ_HZ || freqHz > MAX_FREQ_HZ) return null
        return freqHz
    }

    fun sanitizeQ(q: Double): Double? {
        if (!q.isFinite() || q < MIN_Q || q > MAX_Q) return null
        return q
    }

    fun computeRecommendedPreampDb(gainsDb: List<Double>, bassDb: Double = 0.0, trebleDb: Double = 0.0): Double {
        val peak = (gainsDb + listOf(bassDb, trebleDb)).maxOrNull() ?: 0.0
        return if (peak > 0.1) (-peak).coerceAtLeast(MIN_GAIN_DB) else 0.0
    }

    fun isNeutral(preset: EqPreset): Boolean {
        if (abs(preset.bassDb) > 0.05 || abs(preset.trebleDb) > 0.05) return false
        return when (preset.mode) {
            EqMode.SIMPLE_TONE -> true
            EqMode.PARAMETRIC -> preset.parametricFilters.none {
                it.enabled && (it.type == BiquadFilterType.LOW_PASS || it.type == BiquadFilterType.HIGH_PASS || abs(it.gainDb) > 0.05)
            }
            else -> preset.bands31.none { abs(it) > 0.05 }
        }
    }
}

object EqStudioFactoryPresets {
    fun builtInPresets(): List<EqPreset> = listOf(
        EqPreset(
            id = "factory_reference_flat",
            name = "Reference Flat",
            description = "Uncolored transparent curve with zero boost or cut",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.GRAPHIC_31,
            preampDb = 0.0,
            bands31 = List(31) { 0.0 },
            isFactory = true
        ),
        EqPreset(
            id = "factory_warm_audiophile",
            name = "Warm Audiophile",
            description = "Rich sub-bass weight with relaxed upper treble",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.GRAPHIC_31,
            preampDb = -2.6,
            bands31 = listOf(
                2.4, 2.5, 2.6, 2.4, 2.1, 1.8, 1.5, 1.2, 0.8, 0.5,
                0.2, 0.0, 0.0, -0.2, -0.3, -0.3, -0.2, 0.0, 0.2, 0.4,
                0.6, 0.5, 0.3, 0.0, -0.4, -0.7, -1.0, -1.2, -1.3, -1.4, -1.5
            ),
            isFactory = true,
            isFavourite = true
        ),
        EqPreset(
            id = "factory_vinyl_analog",
            name = "Vinyl Analog",
            description = "Gentle mid-bass bloom and silky high-frequency roll-off",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.PARAMETRIC,
            preampDb = -2.2,
            parametricFilters = listOf(
                EqPresetFilter(85.0, 2.2, 0.72, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(380.0, 0.7, 1.1, BiquadFilterType.PEAKING),
                EqPresetFilter(3400.0, -1.1, 1.8, BiquadFilterType.PEAKING),
                EqPresetFilter(11000.0, -1.8, 0.71, BiquadFilterType.HIGH_SHELF)
            ),
            isFactory = true
        ),
        EqPreset(
            id = "factory_vocal_intimacy",
            name = "Vocal Intimacy",
            description = "Forward midrange clarity for acoustic and vocal records",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.PARAMETRIC,
            preampDb = -2.0,
            parametricFilters = listOf(
                EqPresetFilter(110.0, -1.0, 0.8, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(1250.0, 1.8, 1.2, BiquadFilterType.PEAKING),
                EqPresetFilter(2800.0, 2.0, 1.6, BiquadFilterType.PEAKING),
                EqPresetFilter(7500.0, -0.8, 1.4, BiquadFilterType.PEAKING)
            ),
            isFactory = true
        ),
        EqPreset(
            id = "factory_deep_sub_bass",
            name = "Deep Sub-Bass",
            description = "Clean sub-60 Hz extension without mid-bass muddiness",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.PARAMETRIC,
            preampDb = -4.2,
            parametricFilters = listOf(
                EqPresetFilter(55.0, 4.2, 0.75, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(190.0, -1.4, 1.5, BiquadFilterType.PEAKING),
                EqPresetFilter(9500.0, 0.8, 0.71, BiquadFilterType.HIGH_SHELF)
            ),
            isFactory = true
        ),
        EqPreset(
            id = "factory_late_night",
            name = "Late Night Loudness",
            description = "Fletcher-Munson contour for balanced low-volume listening",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.PARAMETRIC,
            preampDb = -3.5,
            parametricFilters = listOf(
                EqPresetFilter(75.0, 3.5, 0.70, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(1000.0, -1.0, 0.90, BiquadFilterType.PEAKING),
                EqPresetFilter(9000.0, 2.4, 0.70, BiquadFilterType.HIGH_SHELF)
            ),
            isFactory = true
        ),
        EqPreset(
            id = "factory_acoustic_jazz",
            name = "Acoustic & Jazz",
            description = "Natural upright bass body and crisp cymbal air",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.PARAMETRIC,
            preampDb = -1.8,
            parametricFilters = listOf(
                EqPresetFilter(90.0, 1.4, 0.8, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(620.0, -0.6, 1.2, BiquadFilterType.PEAKING),
                EqPresetFilter(3200.0, 1.2, 1.5, BiquadFilterType.PEAKING),
                EqPresetFilter(10500.0, 1.6, 0.75, BiquadFilterType.HIGH_SHELF)
            ),
            isFactory = true
        ),
        EqPreset(
            id = "factory_classical_stage",
            name = "Classical Stage",
            description = "Open orchestral soundstage with delicate upper harmonics",
            category = EqPresetCategory.FACTORY,
            mode = EqMode.PARAMETRIC,
            preampDb = -1.5,
            parametricFilters = listOf(
                EqPresetFilter(65.0, 1.1, 0.75, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(2200.0, 0.8, 1.2, BiquadFilterType.PEAKING),
                EqPresetFilter(12000.0, 1.5, 0.72, BiquadFilterType.HIGH_SHELF)
            ),
            isFactory = true
        ),
        // Curated starter AutoEQ-style headphone profiles (MIT-attributed target curves)
        EqPreset(
            id = "hp_sennheiser_hd560s",
            name = "HD 560S · Reference Harman",
            author = "AutoEq Community",
            description = "Sub-bass extension and 4.5 kHz presence smoothing for Sennheiser HD 560S",
            category = EqPresetCategory.HEADPHONE,
            mode = EqMode.PARAMETRIC,
            preampDb = -4.2,
            parametricFilters = listOf(
                EqPresetFilter(105.0, 4.2, 0.70, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(240.0, -0.9, 1.40, BiquadFilterType.PEAKING),
                EqPresetFilter(1450.0, 0.8, 1.80, BiquadFilterType.PEAKING),
                EqPresetFilter(4450.0, -2.8, 3.20, BiquadFilterType.PEAKING),
                EqPresetFilter(10000.0, 0.9, 0.71, BiquadFilterType.HIGH_SHELF)
            ),
            headphoneManufacturer = "Sennheiser",
            headphoneModel = "HD 560S",
            targetCurve = "Harman Over-Ear 2018",
            sourceFormat = "autoeq_peq",
            attribution = "AutoEq (MIT License)",
            isFactory = true
        ),
        EqPreset(
            id = "hp_sony_wh1000xm5",
            name = "WH-1000XM5 · Balanced Clean",
            author = "AutoEq Community",
            description = "Tames mid-bass bloat and restores upper-mid clarity for Sony WH-1000XM5",
            category = EqPresetCategory.HEADPHONE,
            mode = EqMode.PARAMETRIC,
            preampDb = -2.8,
            parametricFilters = listOf(
                EqPresetFilter(180.0, -3.8, 0.85, BiquadFilterType.PEAKING),
                EqPresetFilter(650.0, 1.4, 1.30, BiquadFilterType.PEAKING),
                EqPresetFilter(2900.0, 2.6, 1.60, BiquadFilterType.PEAKING),
                EqPresetFilter(8200.0, 1.8, 1.90, BiquadFilterType.PEAKING)
            ),
            headphoneManufacturer = "Sony",
            headphoneModel = "WH-1000XM5",
            targetCurve = "Harman Over-Ear 2018",
            sourceFormat = "autoeq_peq",
            attribution = "AutoEq (MIT License)",
            isFactory = true
        ),
        EqPreset(
            id = "hp_moondrop_blessing3",
            name = "Blessing 3 · Warm Neutral IEM",
            author = "AutoEq Community",
            description = "Sub-bass lift and gentle 6 kHz treble polish for Moondrop Blessing 3",
            category = EqPresetCategory.HEADPHONE,
            mode = EqMode.PARAMETRIC,
            preampDb = -3.4,
            parametricFilters = listOf(
                EqPresetFilter(95.0, 3.4, 0.71, BiquadFilterType.LOW_SHELF),
                EqPresetFilter(280.0, -0.7, 1.20, BiquadFilterType.PEAKING),
                EqPresetFilter(5800.0, -1.6, 2.80, BiquadFilterType.PEAKING),
                EqPresetFilter(11500.0, 0.8, 0.75, BiquadFilterType.HIGH_SHELF)
            ),
            headphoneManufacturer = "Moondrop",
            headphoneModel = "Blessing 3",
            targetCurve = "IEF Neutral + Bass",
            sourceFormat = "autoeq_peq",
            attribution = "AutoEq (MIT License)",
            isFactory = true
        )
    )
}
