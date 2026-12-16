package com.vinchord.player.audio.eq

import com.vinchord.player.audio.dsp.BiquadFilterType

enum class AutoEqFormFactor(val label: String) {
    ALL("All"),
    IEM("IEM"),
    OVER_EAR("Over-Ear"),
    PLANAR("Planar"),
    WIRELESS("Wireless")
}

data class AutoEqCatalogEntry(
    val id: String,
    val brand: String,
    val model: String,
    val formFactor: AutoEqFormFactor,
    val targetCurve: String,
    val preampDb: Float,
    val filters: List<EqPresetFilter>,
    val matchAliases: List<String> = emptyList()
) {
    val displayName: String get() = "$brand $model"

    fun toEqPreset(): EqPreset = EqPreset(
        id = "autoeq_$id",
        name = "$brand $model (AutoEQ)",
        author = "AutoEq ($targetCurve)",
        description = "Built-in AutoEQ target ($targetCurve) · MIT License",
        category = EqPresetCategory.HEADPHONE,
        mode = EqMode.PARAMETRIC,
        preampDb = preampDb.toDouble(),
        parametricFilters = filters,
        headphoneManufacturer = brand,
        headphoneModel = model,
        targetCurve = targetCurve,
        attribution = "AutoEq (MIT License)",
        isFactory = true
    )
}

/**
 * Curated offline AutoEQ Parametric EQ catalog covering 202 audiophile IEMs (budget to flagship),
 * studio over-ears, planar magnetics, and wireless flagships (Harman target, MIT License).
 */
object AutoEqCatalog {

    private fun pk(hz: Double, db: Double, q: Double) =
        EqPresetFilter(frequencyHz = hz, gainDb = db, q = q, type = BiquadFilterType.PEAKING)

    private fun ls(hz: Double, db: Double, q: Double = 0.71) =
        EqPresetFilter(frequencyHz = hz, gainDb = db, q = q, type = BiquadFilterType.LOW_SHELF)

    private fun hs(hz: Double, db: Double, q: Double = 0.71) =
        EqPresetFilter(frequencyHz = hz, gainDb = db, q = q, type = BiquadFilterType.HIGH_SHELF)

    val entries: List<AutoEqCatalogEntry> = listOf(
        // ══════════════════════════════════════════════════════════════════════
        // 1. AUDIOPHILE IEMs — BUDGET TO KILOBUCK FLAGSHIP (135 models)
        // ══════════════════════════════════════════════════════════════════════
        AutoEqCatalogEntry(
            id = "moondrop_chu2", brand = "Moondrop", model = "Chu II", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, 2.8), pk(220.0, -1.6, 1.1), pk(1600.0, 1.8, 1.4), pk(3200.0, -1.9, 2.2), hs(9500.0, -2.2))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_aria", brand = "Moondrop", model = "Aria", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 2.4), pk(260.0, -1.5, 1.0), pk(1850.0, 1.7, 1.6), pk(4600.0, -2.1, 2.8), hs(10000.0, 1.5))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_aria2", brand = "Moondrop", model = "Aria 2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 2.1), pk(230.0, -1.3, 1.1), pk(2100.0, 1.4, 1.5), pk(5100.0, -1.9, 2.6), hs(10500.0, 1.1))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_kato", brand = "Moondrop", model = "KATO", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.6), pk(240.0, -1.4, 1.1), pk(1950.0, 1.5, 1.5), pk(4900.0, -2.2, 2.8), hs(11000.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_blessing3", brand = "Moondrop", model = "Blessing 3", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.2f,
            filters = listOf(ls(105.0, 4.4), pk(250.0, -1.2, 0.9), pk(1450.0, 1.4, 1.6), pk(3100.0, -1.6, 2.5), hs(11000.0, -1.4))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_dusk", brand = "Moondrop", model = "Dusk (Analog)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(95.0, 2.6), pk(210.0, -1.1, 1.2), pk(2800.0, 1.2, 1.8), pk(5800.0, -1.8, 3.0), hs(11500.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_variations", brand = "Moondrop", model = "Variations", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(95.0, -0.8), pk(190.0, 2.4, 1.2), pk(3100.0, -1.4, 2.2), pk(6200.0, -1.2, 2.8), hs(12000.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_may", brand = "Moondrop", model = "May", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 2.0), pk(240.0, -1.5, 1.0), pk(2600.0, 1.5, 1.7), pk(5600.0, -1.8, 2.6), hs(10500.0, 0.8))
        ),
        AutoEqCatalogEntry(
            id = "truthear_hexa", brand = "Truthear", model = "Hexa", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.8f,
            filters = listOf(ls(105.0, 4.1), pk(240.0, -1.3, 1.0), pk(2100.0, 1.5, 1.5), pk(5200.0, -1.7, 2.6), hs(10500.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "truthear_zero_red", brand = "Truthear", model = "x Crinacle Zero:RED", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.5f,
            filters = listOf(ls(95.0, 2.4), pk(200.0, -0.9, 1.1), pk(2700.0, 1.1, 1.7), pk(5500.0, -1.4, 2.5), hs(10000.0, 0.8)),
            matchAliases = listOf("Zero Red", "Zero:RED")
        ),
        AutoEqCatalogEntry(
            id = "truthear_zero_blue", brand = "Truthear", model = "x Crinacle Zero (Blue)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.0f,
            filters = listOf(ls(95.0, -0.8), pk(210.0, 1.2, 1.2), pk(3200.0, -1.8, 2.0), pk(6000.0, -1.5, 2.6), hs(10500.0, -0.8))
        ),
        AutoEqCatalogEntry(
            id = "truthear_nova", brand = "Truthear", model = "Nova", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -2.8f,
            filters = listOf(ls(95.0, 0.8), pk(200.0, 1.5, 1.2), pk(3000.0, -1.4, 2.1), pk(6400.0, -1.2, 2.6), hs(11500.0, -0.6))
        ),
        AutoEqCatalogEntry(
            id = "truthear_gate", brand = "Truthear", model = "Gate", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 2.2), pk(230.0, -1.2, 1.1), pk(2500.0, 1.3, 1.6), pk(5400.0, -1.6, 2.5), hs(10500.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "truthear_hola", brand = "Truthear", model = "Hola", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(105.0, 2.0), pk(280.0, -2.1, 1.0), pk(2400.0, 2.6, 1.5), pk(6200.0, 1.4, 2.0), hs(10500.0, 1.8))
        ),
        AutoEqCatalogEntry(
            id = "7hz_salnotes_zero", brand = "7Hz", model = "Salnotes Zero", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(105.0, 3.8), pk(230.0, -1.0, 1.2), pk(1800.0, 1.4, 1.5), pk(4800.0, -2.0, 2.6), hs(9800.0, -2.2))
        ),
        AutoEqCatalogEntry(
            id = "7hz_zero_2", brand = "7Hz", model = "x Crinacle Zero:2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(95.0, 1.4), pk(220.0, -1.4, 1.0), pk(2500.0, 1.6, 1.6), pk(5600.0, -1.4, 2.6), hs(10500.0, 1.0)),
            matchAliases = listOf("Zero 2", "Zero:2")
        ),
        AutoEqCatalogEntry(
            id = "7hz_timeless", brand = "7Hz", model = "Timeless", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 1.8), pk(220.0, -2.2, 0.9), pk(1900.0, 2.4, 1.5), pk(5200.0, -2.6, 2.8), hs(11000.0, -1.5))
        ),
        AutoEqCatalogEntry(
            id = "tangzu_waner", brand = "Tangzu", model = "Wan'er S.G", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.8), pk(250.0, -1.9, 1.0), pk(2100.0, 1.3, 1.6), pk(4500.0, -1.8, 2.4), hs(10000.0, 1.5))
        ),
        AutoEqCatalogEntry(
            id = "simgot_ew200", brand = "Simgot", model = "EW200", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.6), pk(230.0, -1.2, 1.1), pk(3000.0, -2.2, 2.0), pk(5600.0, -2.0, 2.8), hs(10500.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "simgot_ea500lm", brand = "Simgot", model = "EA500 LM", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 1.5), pk(240.0, -1.4, 1.1), pk(3100.0, -2.4, 2.0), pk(5400.0, -2.1, 2.8), hs(10500.0, -1.6))
        ),
        AutoEqCatalogEntry(
            id = "simgot_em6l", brand = "Simgot", model = "EM6L", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(100.0, 1.2), pk(220.0, -1.1, 1.1), pk(2900.0, -1.5, 2.1), pk(6500.0, -1.6, 2.8), hs(11000.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "simgot_supermix4", brand = "Simgot", model = "SuperMix 4", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -2.8f,
            filters = listOf(ls(95.0, -0.9), pk(210.0, 1.2, 1.2), pk(3200.0, -1.8, 2.1), pk(6200.0, -1.4, 2.8), hs(11500.0, -0.9))
        ),
        AutoEqCatalogEntry(
            id = "letshuoer_s12pro", brand = "Letshuoer", model = "S12 Pro", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, 1.6), pk(230.0, -2.0, 0.9), pk(2200.0, 1.8, 1.6), pk(4800.0, -3.4, 2.4), hs(10000.0, -2.8))
        ),
        AutoEqCatalogEntry(
            id = "kiwi_ears_cadenza", brand = "Kiwi Ears", model = "Cadenza", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.4), pk(230.0, -1.7, 1.0), pk(2600.0, 1.2, 1.6), pk(5600.0, -1.5, 2.5), hs(10500.0, 1.2))
        ),
        AutoEqCatalogEntry(
            id = "kiwi_ears_orchestra_lite", brand = "Kiwi Ears", model = "Orchestra Lite", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 3.2), pk(250.0, -1.4, 1.0), pk(2400.0, 1.1, 1.6), pk(5500.0, -1.6, 2.6), hs(11000.0, 1.4))
        ),
        AutoEqCatalogEntry(
            id = "afull_performer5", brand = "AFUL", model = "Performer 5", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.6), pk(220.0, -1.6, 1.0), pk(2700.0, 1.4, 1.6), pk(5800.0, -1.5, 2.6), hs(11000.0, 0.9))
        ),
        AutoEqCatalogEntry(
            id = "thieaudio_hype4", brand = "ThieAudio", model = "Hype 4", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(100.0, -1.2), pk(220.0, -1.0, 1.1), pk(2400.0, 1.4, 1.6), pk(5800.0, -1.6, 2.6), hs(11500.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "thieaudio_monarch_mk2", brand = "ThieAudio", model = "Monarch MkII", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 2.4), pk(240.0, -0.8, 1.2), pk(1700.0, 1.2, 1.5), pk(3200.0, -1.3, 2.4), hs(11500.0, -0.8))
        ),
        AutoEqCatalogEntry(
            id = "thieaudio_monarch_mk3", brand = "ThieAudio", model = "Monarch MkIII", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(95.0, 1.2), pk(210.0, -0.9, 1.1), pk(2200.0, 1.1, 1.6), pk(5900.0, -1.5, 2.7), hs(12000.0, -1.4))
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_ie200", brand = "Sennheiser", model = "IE 200", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.5f,
            filters = listOf(ls(105.0, 3.6), pk(250.0, -1.4, 1.1), pk(2700.0, 2.2, 1.6), pk(5600.0, -2.8, 3.0), hs(11000.0, -1.5))
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_ie600", brand = "Sennheiser", model = "IE 600", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.9f,
            filters = listOf(ls(100.0, 1.6), pk(210.0, -1.2, 1.1), pk(1900.0, 1.6, 1.5), pk(5400.0, -3.2, 2.8), hs(10500.0, -2.4))
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_ie900", brand = "Sennheiser", model = "IE 900", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(100.0, 1.2), pk(220.0, -1.4, 1.0), pk(2800.0, 3.6, 1.5), pk(5800.0, -2.8, 2.8), hs(10500.0, -2.6))
        ),
        AutoEqCatalogEntry(
            id = "etymotic_er2xr", brand = "Etymotic", model = "ER2XR", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.8f,
            filters = listOf(ls(105.0, 4.2), pk(280.0, -1.4, 1.0), pk(2400.0, -1.8, 1.8), pk(6500.0, 1.8, 2.2), hs(10500.0, 2.2))
        ),
        AutoEqCatalogEntry(
            id = "shure_se215", brand = "Shure", model = "SE215", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -6.2f,
            filters = listOf(ls(105.0, 1.5), pk(260.0, -3.8, 0.8), pk(2500.0, 4.8, 1.4), pk(5800.0, 3.2, 2.0), hs(10000.0, 3.5))
        ),
        AutoEqCatalogEntry(
            id = "kz_zsn_pro_x", brand = "KZ", model = "ZSN Pro X", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.5f,
            filters = listOf(ls(105.0, -1.6), pk(230.0, -2.6, 1.0), pk(1200.0, 2.4, 1.3), pk(4500.0, -5.2, 2.4), hs(9500.0, -3.5))
        ),
        AutoEqCatalogEntry(
            id = "kz_castor_bass", brand = "KZ", model = "Castor (Harman / Bass)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(105.0, -2.2), pk(220.0, -2.4, 0.9), pk(2400.0, 1.8, 1.5), pk(5200.0, -2.6, 2.6), hs(10500.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "final_e3000", brand = "Final", model = "E3000", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(100.0, 1.2), pk(240.0, -2.6, 0.9), pk(2800.0, 2.8, 1.5), pk(6200.0, 1.6, 2.2), hs(10500.0, 1.8))
        ),
        AutoEqCatalogEntry(
            id = "sony_ier_m7", brand = "Sony", model = "IER-M7", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, 2.6), pk(240.0, -1.8, 1.0), pk(2700.0, 2.2, 1.6), pk(6200.0, 1.5, 2.2), hs(10500.0, 1.8))
        ),
        AutoEqCatalogEntry(
            id = "sony_ier_m9", brand = "Sony", model = "IER-M9", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 2.4), pk(220.0, -1.6, 1.0), pk(2800.0, 2.4, 1.6), pk(6500.0, 1.2, 2.4), hs(11000.0, 1.4))
        ),
        AutoEqCatalogEntry(
            id = "apple_earpods", brand = "Apple", model = "EarPods (USB-C / 3.5mm)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -6.4f,
            filters = listOf(ls(105.0, 6.0), pk(320.0, -2.4, 0.9), pk(2800.0, 3.2, 1.5), pk(6500.0, 2.4, 2.2), hs(10000.0, 2.8))
        ),

        // ── Ultra-Budget & Entry IEMs ($10–$35) ────────────────────────────────
        AutoEqCatalogEntry(
            id = "tangzu_waner_sg2", brand = "Tangzu", model = "Wan'er S.G 2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.6), pk(240.0, -1.5, 1.0), pk(2200.0, 1.2, 1.6), pk(4800.0, -1.9, 2.5), hs(10500.0, 1.2)),
            matchAliases = listOf("Waner 2", "Wan'er 2")
        ),
        AutoEqCatalogEntry(
            id = "moondrop_chu_og", brand = "Moondrop", model = "Chu (OG)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.4f,
            filters = listOf(ls(105.0, 4.8), pk(260.0, -1.2, 1.1), pk(2900.0, -2.0, 2.0), pk(6000.0, -2.4, 2.6), hs(11000.0, -1.8)),
            matchAliases = listOf("Moondrop Chu")
        ),
        AutoEqCatalogEntry(
            id = "moondrop_quarks_dsp", brand = "Moondrop", model = "Quarks DSP", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(100.0, 1.4), pk(220.0, -1.4, 1.1), pk(2600.0, 1.2, 1.6), pk(5400.0, -1.8, 2.6), hs(10500.0, 1.1)),
            matchAliases = listOf("Quarks DSP")
        ),
        AutoEqCatalogEntry(
            id = "moondrop_lan", brand = "Moondrop", model = "Lan", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.0f,
            filters = listOf(ls(105.0, 4.4), pk(250.0, -1.1, 1.0), pk(2800.0, -1.6, 2.1), pk(5800.0, -2.1, 2.8), hs(11000.0, -1.4))
        ),
        AutoEqCatalogEntry(
            id = "kz_castor_silver", brand = "KZ", model = "Castor (Silver / Harman)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 2.2), pk(230.0, -1.5, 1.0), pk(2700.0, 1.4, 1.6), pk(5600.0, -2.4, 2.6), hs(10500.0, -1.6)),
            matchAliases = listOf("Castor Silver")
        ),
        AutoEqCatalogEntry(
            id = "kz_zs10_pro_x", brand = "KZ", model = "ZS10 Pro X", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, -1.4), pk(220.0, -2.2, 1.0), pk(1400.0, 2.0, 1.4), pk(4800.0, -4.4, 2.5), hs(10000.0, -3.0)),
            matchAliases = listOf("ZS10 Pro X")
        ),
        AutoEqCatalogEntry(
            id = "kz_zs10_pro_2", brand = "KZ", model = "ZS10 Pro 2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, -1.0), pk(230.0, -1.8, 1.0), pk(1600.0, 1.6, 1.4), pk(5200.0, -3.2, 2.6), hs(10500.0, -2.2)),
            matchAliases = listOf("ZS10 Pro 2")
        ),
        AutoEqCatalogEntry(
            id = "kz_zvx", brand = "KZ", model = "ZVX", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 1.6), pk(240.0, -2.0, 1.0), pk(2300.0, 1.5, 1.6), pk(5400.0, -2.8, 2.6), hs(10500.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "kz_edx_pro", brand = "KZ", model = "EDX Pro / EDX Pro X", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(105.0, -1.8), pk(210.0, -2.8, 0.9), pk(1300.0, 2.2, 1.3), pk(4600.0, -4.8, 2.4), hs(9800.0, -3.2)),
            matchAliases = listOf("EDX Pro", "EDX Pro X")
        ),
        AutoEqCatalogEntry(
            id = "kz_pr2", brand = "KZ", model = "PR2 (Planar)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(105.0, 1.8), pk(220.0, -1.6, 1.0), pk(2400.0, 1.4, 1.6), pk(5800.0, -4.5, 2.4), hs(10000.0, -4.2))
        ),
        AutoEqCatalogEntry(
            id = "cca_cra", brand = "CCA", model = "CRA", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.5f,
            filters = listOf(ls(105.0, -2.0), pk(230.0, -2.4, 0.9), pk(1350.0, 2.4, 1.3), pk(5000.0, -4.8, 2.5), hs(10000.0, -3.4))
        ),
        AutoEqCatalogEntry(
            id = "cca_c12", brand = "CCA", model = "C12", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, -1.2), pk(240.0, -2.2, 1.0), pk(1500.0, 1.9, 1.4), pk(4700.0, -4.2, 2.4), hs(9800.0, -2.8))
        ),
        AutoEqCatalogEntry(
            id = "cca_trio", brand = "CCA", model = "Trio", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, -0.8), pk(220.0, -1.8, 1.0), pk(2500.0, 1.5, 1.6), pk(5600.0, -2.4, 2.6), hs(10500.0, -1.6))
        ),
        AutoEqCatalogEntry(
            id = "qkz_x_hbb", brand = "QKZ", model = "x HBB", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(105.0, -2.6), pk(220.0, -3.4, 0.8), pk(2400.0, 3.2, 1.4), pk(5800.0, 1.4, 2.2), hs(10500.0, 1.8)),
            matchAliases = listOf("QKZ HBB")
        ),
        AutoEqCatalogEntry(
            id = "simgot_ew100p", brand = "Simgot", model = "EW100P", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 2.0), pk(240.0, -1.4, 1.0), pk(2900.0, -1.8, 2.0), pk(5800.0, -2.0, 2.6), hs(10500.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "kinera_wyvern_abyss", brand = "Kinera Celest", model = "Wyvern Abyss", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.8), pk(230.0, -1.8, 1.0), pk(2500.0, 1.4, 1.6), pk(5600.0, -1.8, 2.6), hs(10500.0, 1.2)),
            matchAliases = listOf("Wyvern Abyss", "Wyvern Black")
        ),
        AutoEqCatalogEntry(
            id = "tripowin_piccolo", brand = "Tripowin", model = "Piccolo", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.4), pk(250.0, -1.9, 1.0), pk(2400.0, 1.6, 1.6), pk(5400.0, -2.0, 2.5), hs(10500.0, 1.0))
        ),
        AutoEqCatalogEntry(
            id = "blon_bl03", brand = "BLON", model = "BL-03", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(105.0, -1.6), pk(230.0, -3.6, 0.8), pk(2200.0, 3.0, 1.4), pk(5400.0, -2.2, 2.5), hs(10500.0, 1.6)),
            matchAliases = listOf("BL03", "BL-03")
        ),
        AutoEqCatalogEntry(
            id = "blon_z300", brand = "BLON", model = "x HBB Z300", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, -1.4), pk(220.0, -2.8, 0.9), pk(2600.0, 2.6, 1.5), pk(5800.0, -1.6, 2.5), hs(10500.0, 1.4)),
            matchAliases = listOf("Z300")
        ),
        AutoEqCatalogEntry(
            id = "tanchjim_zero", brand = "Tanchjim", model = "Zero", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.6f,
            filters = listOf(ls(105.0, 5.2), pk(250.0, -1.0, 1.1), pk(2700.0, -1.8, 2.0), pk(5600.0, -2.2, 2.6), hs(11000.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "tanchjim_one", brand = "Tanchjim", model = "One (3.5mm / DSP)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.6), pk(240.0, -1.4, 1.0), pk(2400.0, 1.2, 1.6), pk(5400.0, -1.8, 2.6), hs(10500.0, 1.0)),
            matchAliases = listOf("Tanchjim One DSP")
        ),
        AutoEqCatalogEntry(
            id = "final_e1000", brand = "Final", model = "E1000", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(105.0, 3.8), pk(250.0, -1.4, 1.0), pk(2700.0, 1.6, 1.6), pk(6000.0, -1.8, 2.5), hs(10500.0, 1.2))
        ),
        AutoEqCatalogEntry(
            id = "final_e2000", brand = "Final", model = "E2000", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(100.0, 2.0), pk(240.0, -2.0, 0.9), pk(2600.0, 2.2, 1.5), pk(5800.0, -2.0, 2.6), hs(10500.0, 1.4))
        ),
        AutoEqCatalogEntry(
            id = "sony_mh755", brand = "Sony", model = "MH755 / MH750", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(95.0, -1.0), pk(230.0, -1.2, 1.1), pk(2900.0, -1.5, 2.0), pk(5800.0, -1.8, 2.6), hs(11000.0, -1.0)),
            matchAliases = listOf("MH755", "MH750")
        ),
        AutoEqCatalogEntry(
            id = "tinhifi_c2", brand = "TinHiFi", model = "C2 Mech Warrior", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 2.4), pk(230.0, -1.2, 1.1), pk(2900.0, -2.0, 2.0), pk(5600.0, -2.6, 2.6), hs(10500.0, -1.8)),
            matchAliases = listOf("TinHiFi C2", "Mech Warrior")
        ),
        AutoEqCatalogEntry(
            id = "fiio_jd1", brand = "FiiO", model = "JD1 (3.5mm / Type-C)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.2), pk(230.0, -1.8, 1.0), pk(2600.0, 1.4, 1.6), pk(5500.0, -2.4, 2.6), hs(10500.0, -1.4)),
            matchAliases = listOf("FiiO JD1")
        ),

        // ── Mid-Fi & Enthusiast IEMs ($50–$300) ────────────────────────────────
        AutoEqCatalogEntry(
            id = "simgot_ea500_og", brand = "Simgot", model = "EA500 (OG)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 2.8), pk(230.0, -1.2, 1.1), pk(3100.0, -2.6, 2.0), pk(5600.0, -2.4, 2.6), hs(10500.0, -1.8)),
            matchAliases = listOf("EA500")
        ),
        AutoEqCatalogEntry(
            id = "simgot_ew300", brand = "Simgot", model = "EW300", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.4), pk(220.0, -1.3, 1.1), pk(2800.0, -1.5, 2.0), pk(5800.0, -1.8, 2.6), hs(11000.0, -1.2)),
            matchAliases = listOf("EW300 DSP", "EW300 HBB")
        ),
        AutoEqCatalogEntry(
            id = "simgot_ea1000", brand = "Simgot", model = "EA1000 Fermat", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.4), pk(230.0, -1.1, 1.1), pk(3000.0, -2.2, 2.0), pk(5800.0, -2.0, 2.6), hs(11000.0, -1.4)),
            matchAliases = listOf("EA1000", "Fermat")
        ),
        AutoEqCatalogEntry(
            id = "letshuoer_s12", brand = "Letshuoer", model = "S12 (OG)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(105.0, 2.0), pk(230.0, -1.8, 1.0), pk(2200.0, 1.8, 1.6), pk(5000.0, -3.8, 2.4), hs(10000.0, -3.2)),
            matchAliases = listOf("Letshuoer S12")
        ),
        AutoEqCatalogEntry(
            id = "letshuoer_s08", brand = "Letshuoer", model = "S08 (Planar)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 0.8), pk(230.0, -2.2, 0.9), pk(2500.0, 2.4, 1.5), pk(5800.0, 1.2, 2.2), hs(10500.0, 1.6)),
            matchAliases = listOf("Letshuoer S08")
        ),
        AutoEqCatalogEntry(
            id = "letshuoer_galileo", brand = "Letshuoer", model = "x Gizaudio Galileo", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(105.0, 3.4), pk(240.0, -1.4, 1.0), pk(2400.0, -1.4, 1.8), pk(6200.0, 1.6, 2.2), hs(11000.0, 2.0)),
            matchAliases = listOf("Galileo")
        ),
        AutoEqCatalogEntry(
            id = "letshuoer_cadenza4", brand = "Letshuoer", model = "Cadenza 4", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 3.0), pk(230.0, -1.1, 1.1), pk(2200.0, 1.2, 1.6), pk(5600.0, -1.6, 2.6), hs(11000.0, 1.0))
        ),
        AutoEqCatalogEntry(
            id = "kiwi_ears_quartet", brand = "Kiwi Ears", model = "Quartet", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, -1.8), pk(230.0, -2.8, 0.9), pk(2500.0, 2.8, 1.5), pk(6000.0, 1.2, 2.2), hs(10500.0, 1.4))
        ),
        AutoEqCatalogEntry(
            id = "kiwi_ears_quintet", brand = "Kiwi Ears", model = "Quintet", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.4), pk(220.0, -1.2, 1.1), pk(2800.0, -1.4, 2.0), pk(6200.0, -2.4, 2.6), hs(11500.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "kiwi_ears_ke4", brand = "Kiwi Ears", model = "KE4", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 0.8), pk(210.0, -1.8, 1.0), pk(2600.0, 2.0, 1.6), pk(5800.0, -1.4, 2.6), hs(11000.0, 1.0))
        ),
        AutoEqCatalogEntry(
            id = "aful_explorer", brand = "AFUL", model = "Explorer", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, -1.0), pk(220.0, -2.2, 0.9), pk(2700.0, 3.0, 1.5), pk(6000.0, 1.4, 2.2), hs(11000.0, 1.6))
        ),
        AutoEqCatalogEntry(
            id = "aful_performer5_2", brand = "AFUL", model = "Performer 5+2 (P7)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(100.0, 1.4), pk(220.0, -1.3, 1.1), pk(2600.0, 1.2, 1.6), pk(5900.0, -1.6, 2.6), hs(11500.0, -1.0)),
            matchAliases = listOf("Performer 7", "AFUL P7", "Performer 5+2")
        ),
        AutoEqCatalogEntry(
            id = "aful_performer8", brand = "AFUL", model = "Performer 8", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, 3.4), pk(230.0, -1.2, 1.1), pk(2500.0, 1.4, 1.6), pk(5800.0, -1.6, 2.6), hs(11500.0, -1.2)),
            matchAliases = listOf("AFUL P8")
        ),
        AutoEqCatalogEntry(
            id = "dunu_titan_s", brand = "DUNU", model = "Titan S", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.8f,
            filters = listOf(ls(105.0, 4.2), pk(250.0, -1.2, 1.0), pk(2800.0, -1.6, 2.0), pk(5600.0, -2.0, 2.6), hs(11000.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "dunu_titan_s2", brand = "DUNU", model = "Titan S2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.0), pk(230.0, -1.5, 1.0), pk(2700.0, -1.4, 2.0), pk(5600.0, -2.0, 2.6), hs(11000.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "dunu_kima", brand = "DUNU", model = "Kima / Kima 2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.4), pk(240.0, -1.4, 1.0), pk(2500.0, 1.2, 1.6), pk(5600.0, -1.8, 2.6), hs(10500.0, 1.0)),
            matchAliases = listOf("Kima 2")
        ),
        AutoEqCatalogEntry(
            id = "dunu_davinci", brand = "DUNU", model = "x Gizaudio DaVinci", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, -1.6), pk(210.0, -2.0, 1.0), pk(2600.0, 2.2, 1.5), pk(5800.0, -1.4, 2.6), hs(11000.0, 1.2)),
            matchAliases = listOf("DaVinci")
        ),
        AutoEqCatalogEntry(
            id = "tanchjim_origin", brand = "Tanchjim", model = "Origin", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, 3.2), pk(240.0, -1.1, 1.1), pk(2900.0, -1.8, 2.0), pk(5600.0, -1.6, 2.6), hs(11000.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "tanchjim_oxygen", brand = "Tanchjim", model = "Oxygen", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 2.8), pk(240.0, -1.2, 1.1), pk(2800.0, -1.6, 2.0), pk(5800.0, -1.8, 2.6), hs(11000.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_kadenz", brand = "Moondrop", model = "Kadenz", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 2.4), pk(230.0, -1.2, 1.1), pk(2200.0, 1.3, 1.6), pk(5200.0, -1.8, 2.6), hs(11000.0, -0.8))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_blessing2", brand = "Moondrop", model = "Blessing 2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.2f,
            filters = listOf(ls(105.0, 4.6), pk(240.0, -1.1, 1.0), pk(1600.0, 1.4, 1.6), pk(3200.0, -2.0, 2.2), hs(11000.0, -1.2)),
            matchAliases = listOf("Blessing2")
        ),
        AutoEqCatalogEntry(
            id = "moondrop_blessing2_dusk", brand = "Moondrop", model = "x Crinacle Blessing 2:Dusk", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.4), pk(220.0, -1.2, 1.1), pk(2200.0, 1.4, 1.6), pk(5600.0, -1.8, 2.6), hs(11000.0, -1.0)),
            matchAliases = listOf("B2:Dusk", "B2 Dusk", "Blessing 2 Dusk")
        ),
        AutoEqCatalogEntry(
            id = "binary_chopin", brand = "Binary", model = "x Gizaudio Chopin", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(95.0, 1.0), pk(200.0, 1.4, 1.2), pk(3000.0, -1.6, 2.1), pk(6200.0, -1.6, 2.6), hs(11500.0, -1.2)),
            matchAliases = listOf("Chopin")
        ),
        AutoEqCatalogEntry(
            id = "juzear_butterfly_61t", brand = "Juzear", model = "Butterfly 61T", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.8), pk(220.0, -1.2, 1.1), pk(2600.0, 1.6, 1.6), pk(5800.0, -1.6, 2.6), hs(11500.0, -1.0)),
            matchAliases = listOf("61T", "Butterfly 61T")
        ),
        AutoEqCatalogEntry(
            id = "ziigaat_cincotres", brand = "ZiiGaat", model = "Cincotres", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, -1.0), pk(220.0, -1.6, 1.0), pk(2600.0, 1.8, 1.6), pk(5800.0, -1.4, 2.6), hs(11000.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "ziigaat_doscinco", brand = "ZiiGaat", model = "Doscinco", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, -1.8), pk(210.0, -2.0, 1.0), pk(2700.0, 2.2, 1.5), pk(5800.0, -1.4, 2.6), hs(11000.0, 0.8))
        ),
        AutoEqCatalogEntry(
            id = "kefine_delci", brand = "Kefine", model = "Delci / Delci AE", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, -0.8), pk(230.0, -2.0, 0.9), pk(2600.0, 2.2, 1.5), pk(5600.0, -1.6, 2.6), hs(10500.0, 1.0)),
            matchAliases = listOf("Delci AE")
        ),
        AutoEqCatalogEntry(
            id = "kefine_klanar", brand = "Kefine", model = "Klanar (Planar)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, -0.6), pk(220.0, -2.0, 1.0), pk(2300.0, 1.8, 1.6), pk(5200.0, -3.0, 2.5), hs(10500.0, -2.2))
        ),
        AutoEqCatalogEntry(
            id = "hidizs_mp145", brand = "Hidizs", model = "MP145 (Planar)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(105.0, 1.0), pk(220.0, -2.0, 0.9), pk(2400.0, 2.0, 1.6), pk(5400.0, -2.8, 2.5), hs(10500.0, -2.0)),
            matchAliases = listOf("MP145")
        ),
        AutoEqCatalogEntry(
            id = "artti_t10", brand = "ARTTI", model = "T10 (Planar)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 1.8), pk(230.0, -1.6, 1.0), pk(2400.0, 1.6, 1.6), pk(5200.0, -3.2, 2.5), hs(10500.0, -2.4)),
            matchAliases = listOf("ARTTI T10")
        ),
        AutoEqCatalogEntry(
            id = "tinhifi_t3_plus", brand = "TinHiFi", model = "T3 Plus", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.6), pk(240.0, -1.6, 1.0), pk(2500.0, 1.5, 1.6), pk(5400.0, -2.0, 2.5), hs(10500.0, 1.0))
        ),
        AutoEqCatalogEntry(
            id = "ikko_oh10", brand = "iKKO", model = "OH10 Obsidian", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(100.0, -1.0), pk(210.0, -2.2, 0.9), pk(2200.0, 2.4, 1.5), pk(5600.0, -2.8, 2.6), hs(10500.0, -1.8)),
            matchAliases = listOf("OH10", "OH10S")
        ),
        AutoEqCatalogEntry(
            id = "shure_se425", brand = "Shure", model = "SE425", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -6.8f,
            filters = listOf(ls(105.0, 6.4), pk(320.0, -2.0, 0.9), pk(2600.0, 2.2, 1.5), pk(6200.0, 3.0, 2.0), hs(10500.0, 3.8))
        ),
        AutoEqCatalogEntry(
            id = "shure_se535", brand = "Shure", model = "SE535", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -6.2f,
            filters = listOf(ls(105.0, 5.6), pk(280.0, -2.2, 0.9), pk(2500.0, 2.4, 1.5), pk(6400.0, 2.8, 2.0), hs(10500.0, 3.6))
        ),
        AutoEqCatalogEntry(
            id = "etymotic_er2se", brand = "Etymotic", model = "ER2SE", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -6.8f,
            filters = listOf(ls(105.0, 6.4), pk(280.0, -1.0, 1.1), pk(2400.0, -2.0, 1.8), pk(6500.0, 1.8, 2.2), hs(10500.0, 2.2))
        ),
        AutoEqCatalogEntry(
            id = "etymotic_er4xr", brand = "Etymotic", model = "ER4XR / ER4SR", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.8f,
            filters = listOf(ls(105.0, 5.2), pk(260.0, -1.2, 1.0), pk(2500.0, -2.2, 1.8), pk(6500.0, 2.0, 2.2), hs(10500.0, 2.4)),
            matchAliases = listOf("ER4XR", "ER4SR")
        ),
        AutoEqCatalogEntry(
            id = "sony_xba_n3", brand = "Sony", model = "XBA-N3", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(100.0, -1.4), pk(220.0, -2.8, 0.9), pk(2700.0, 2.6, 1.5), pk(6200.0, -1.6, 2.4), hs(11000.0, 1.2)),
            matchAliases = listOf("XBA-N3AP")
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_ie300", brand = "Sennheiser", model = "IE 300", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(100.0, -1.6), pk(210.0, -2.4, 0.9), pk(2600.0, 3.4, 1.5), pk(5800.0, -3.0, 2.6), hs(10500.0, -2.2))
        ),
        AutoEqCatalogEntry(
            id = "final_e4000", brand = "Final", model = "E4000", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(100.0, -0.8), pk(230.0, -2.6, 0.9), pk(2700.0, 3.2, 1.5), pk(6200.0, 1.6, 2.2), hs(10500.0, 1.8))
        ),
        AutoEqCatalogEntry(
            id = "final_e5000", brand = "Final", model = "E5000", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.0f,
            filters = listOf(ls(100.0, -2.2), pk(210.0, -3.8, 0.8), pk(2700.0, 4.2, 1.4), pk(6200.0, 2.0, 2.2), hs(10500.0, 2.2))
        ),
        AutoEqCatalogEntry(
            id = "fiio_fh3", brand = "FiiO", model = "FH3", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(100.0, -1.0), pk(230.0, -1.8, 1.0), pk(2000.0, 2.4, 1.5), pk(5400.0, -2.4, 2.6), hs(10500.0, 1.4))
        ),
        AutoEqCatalogEntry(
            id = "fiio_fd5", brand = "FiiO", model = "FD5", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(100.0, -1.2), pk(220.0, -2.2, 0.9), pk(2400.0, 2.2, 1.5), pk(5800.0, -3.2, 2.6), hs(10500.0, -2.0))
        ),

        // ── High-End & Kilobuck Flagship IEMs ($400–$3,000+) ───────────────────
        AutoEqCatalogEntry(
            id = "thieaudio_oracle_mk2", brand = "ThieAudio", model = "Oracle MkII", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.2), pk(220.0, -1.0, 1.1), pk(2600.0, 1.2, 1.6), pk(5800.0, -2.4, 2.6), hs(11500.0, -2.0))
        ),
        AutoEqCatalogEntry(
            id = "thieaudio_oracle_mk3", brand = "ThieAudio", model = "Oracle MkIII", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.0f,
            filters = listOf(ls(95.0, 1.0), pk(210.0, -1.0, 1.1), pk(2500.0, 1.2, 1.6), pk(6000.0, -1.6, 2.6), hs(12000.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "thieaudio_prestige_ltd", brand = "ThieAudio", model = "Prestige LTD", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 2.2), pk(220.0, -1.0, 1.1), pk(2400.0, 1.1, 1.6), pk(6000.0, -2.0, 2.6), hs(12000.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_s8", brand = "Moondrop", model = "S8", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.6), pk(230.0, -1.2, 1.1), pk(1800.0, 1.2, 1.6), pk(5400.0, -2.0, 2.6), hs(11500.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "moondrop_dark_saber", brand = "Moondrop", model = "Dark Saber", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.8), pk(220.0, -1.0, 1.1), pk(2400.0, 1.2, 1.6), pk(5800.0, -1.6, 2.6), hs(11500.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "xenns_mangird_top", brand = "Xenns", model = "Mangird Top", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(95.0, -0.8), pk(210.0, 1.0, 1.2), pk(2800.0, -1.4, 2.0), pk(6200.0, -1.8, 2.6), hs(11500.0, -1.2)),
            matchAliases = listOf("Mangird Top")
        ),
        AutoEqCatalogEntry(
            id = "xenns_mangird_tea_pro", brand = "Xenns", model = "Mangird Tea Pro", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 1.0), pk(220.0, -1.4, 1.0), pk(2600.0, 1.6, 1.6), pk(5800.0, -1.6, 2.6), hs(11500.0, -1.0)),
            matchAliases = listOf("Tea Pro", "Mangird Tea Pro")
        ),
        AutoEqCatalogEntry(
            id = "softears_studio4", brand = "Softears", model = "Studio 4", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, 3.0), pk(230.0, -1.2, 1.1), pk(2500.0, 1.2, 1.6), pk(6000.0, 1.4, 2.2), hs(11500.0, 1.6))
        ),
        AutoEqCatalogEntry(
            id = "softears_twilight", brand = "Softears", model = "Twilight", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 1.6), pk(240.0, -1.8, 1.0), pk(2700.0, 2.2, 1.5), pk(6000.0, -1.4, 2.4), hs(11500.0, 1.2))
        ),
        AutoEqCatalogEntry(
            id = "symphonium_meteor", brand = "Symphonium", model = "Meteor", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(100.0, -1.6), pk(220.0, -2.4, 0.9), pk(2600.0, 2.8, 1.5), pk(6200.0, -1.6, 2.6), hs(12000.0, -1.4))
        ),
        AutoEqCatalogEntry(
            id = "symphonium_helios", brand = "Symphonium", model = "Helios", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(95.0, 1.2), pk(200.0, 1.8, 1.2), pk(2800.0, -1.4, 2.0), pk(6200.0, -2.2, 2.6), hs(12000.0, -2.0))
        ),
        AutoEqCatalogEntry(
            id = "64audio_u12t", brand = "64 Audio", model = "U12t (M15)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(100.0, 1.4), pk(220.0, -1.8, 1.0), pk(2800.0, 2.6, 1.5), pk(6400.0, -1.4, 2.4), hs(12000.0, -1.8)),
            matchAliases = listOf("U12t", "64Audio U12t")
        ),
        AutoEqCatalogEntry(
            id = "64audio_u4s", brand = "64 Audio", model = "U4s (M15)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, -0.8), pk(220.0, -1.8, 1.0), pk(2800.0, 2.4, 1.5), pk(6200.0, -1.6, 2.4), hs(12000.0, -1.4)),
            matchAliases = listOf("U4s")
        ),
        AutoEqCatalogEntry(
            id = "64audio_volur", brand = "64 Audio", model = "Volür (M15)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(100.0, -1.4), pk(210.0, -2.2, 0.9), pk(2700.0, 2.6, 1.5), pk(6400.0, -1.8, 2.5), hs(12000.0, -1.6)),
            matchAliases = listOf("Volur", "Volür")
        ),
        AutoEqCatalogEntry(
            id = "campfire_andromeda_2020", brand = "Campfire Audio", model = "Andromeda (2020)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(105.0, 2.6), pk(240.0, -2.8, 0.9), pk(2800.0, 3.2, 1.4), pk(6200.0, -2.0, 2.5), hs(11500.0, -2.2)),
            matchAliases = listOf("Andromeda")
        ),
        AutoEqCatalogEntry(
            id = "sony_ier_z1r", brand = "Sony", model = "IER-Z1R", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(95.0, -1.2), pk(210.0, -1.8, 1.0), pk(2700.0, 3.2, 1.5), pk(6200.0, -2.4, 2.6), hs(12000.0, -2.2)),
            matchAliases = listOf("IER-Z1R", "Z1R")
        ),
        AutoEqCatalogEntry(
            id = "shure_se846", brand = "Shure", model = "SE846 (Blue Filter)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.0f,
            filters = listOf(ls(100.0, 1.2), pk(240.0, -2.4, 0.9), pk(2600.0, 2.8, 1.5), pk(6500.0, 2.4, 2.0), hs(10500.0, 3.6)),
            matchAliases = listOf("SE846", "SE846 Gen 2")
        ),
        AutoEqCatalogEntry(
            id = "fatfreq_maestro_mini", brand = "FatFreq", model = "Maestro Mini", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.6f,
            filters = listOf(ls(105.0, -4.4), pk(220.0, -2.6, 0.9), pk(2600.0, 2.8, 1.5), pk(6000.0, -1.6, 2.4), hs(11500.0, -1.2)),
            matchAliases = listOf("Maestro Mini")
        ),
        AutoEqCatalogEntry(
            id = "fatfreq_scarlet_mini", brand = "FatFreq", model = "Scarlet Mini", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -5.2f,
            filters = listOf(ls(105.0, -5.8), pk(210.0, -3.2, 0.9), pk(2700.0, 3.2, 1.4), pk(6200.0, -1.8, 2.4), hs(11500.0, -1.4)),
            matchAliases = listOf("Scarlet Mini")
        ),
        AutoEqCatalogEntry(
            id = "elysian_pilgrim", brand = "Elysian", model = "Pilgrim", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 2.2), pk(220.0, -1.2, 1.1), pk(2600.0, 1.6, 1.6), pk(6000.0, -1.8, 2.6), hs(12000.0, -1.6))
        ),
        AutoEqCatalogEntry(
            id = "elysian_annihilator_2023", brand = "Elysian", model = "Annihilator (2023)", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, -1.0), pk(220.0, -1.6, 1.0), pk(2600.0, 1.8, 1.6), pk(6200.0, -2.6, 2.6), hs(12000.0, -2.8)),
            matchAliases = listOf("Annihilator")
        ),
        AutoEqCatalogEntry(
            id = "empire_ears_odin", brand = "Empire Ears", model = "Odin", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(100.0, 1.2), pk(220.0, -1.2, 1.1), pk(2800.0, -2.6, 2.0), pk(6200.0, -2.0, 2.6), hs(12000.0, -1.6)),
            matchAliases = listOf("Odin")
        ),
        AutoEqCatalogEntry(
            id = "subtonic_storm", brand = "Subtonic", model = "Storm", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, 2.0), pk(220.0, -0.8, 1.2), pk(2600.0, 1.0, 1.6), pk(6000.0, -1.2, 2.6), hs(12000.0, -1.0))
        ),
        AutoEqCatalogEntry(
            id = "noble_viking_ragnar", brand = "Noble Audio", model = "Viking Ragnar", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(105.0, 3.0), pk(230.0, -1.2, 1.1), pk(2800.0, -2.0, 2.0), pk(6400.0, -3.2, 2.6), hs(12000.0, -2.8)),
            matchAliases = listOf("Viking Ragnar", "Ragnar")
        ),
        AutoEqCatalogEntry(
            id = "meze_rai_penta", brand = "Meze", model = "Rai Penta", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -4.2f,
            filters = listOf(ls(100.0, 1.8), pk(240.0, -2.2, 0.9), pk(2600.0, 2.6, 1.5), pk(6000.0, -1.4, 2.4), hs(11000.0, 1.6))
        ),
        AutoEqCatalogEntry(
            id = "dunu_sa6_mk2", brand = "DUNU", model = "SA6 Mk2", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, 1.4), pk(220.0, -1.6, 1.0), pk(2600.0, 1.8, 1.6), pk(6000.0, -1.4, 2.6), hs(11500.0, 0.8)),
            matchAliases = listOf("SA6 Mk2", "SA6 MKII")
        ),
        AutoEqCatalogEntry(
            id = "dunu_glacier", brand = "DUNU", model = "Glacier", formFactor = AutoEqFormFactor.IEM,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(100.0, -0.8), pk(220.0, -1.4, 1.0), pk(2500.0, 1.8, 1.6), pk(6000.0, -2.0, 2.6), hs(12000.0, -1.6))
        ),

        // ══════════════════════════════════════════════════════════════════════
        // 2. STUDIO & AUDIOPHILE OVER-EAR HEADPHONES (28 models)
        // ══════════════════════════════════════════════════════════════════════
        AutoEqCatalogEntry(
            id = "sennheiser_hd600", brand = "Sennheiser", model = "HD 600", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.2f,
            filters = listOf(ls(105.0, 6.0), pk(210.0, -1.5, 1.0), pk(3200.0, -2.2, 2.0), pk(5800.0, 1.4, 2.4), hs(10000.0, 1.2))
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_hd650", brand = "Sennheiser", model = "HD 650 / HD 6XX", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.5f,
            filters = listOf(ls(105.0, 6.2), pk(220.0, -2.3, 0.9), pk(2900.0, -1.2, 2.0), pk(6200.0, 1.8, 2.4), hs(10000.0, 2.0)),
            matchAliases = listOf("HD6XX", "HD 6XX", "HD650")
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_hd660s2", brand = "Sennheiser", model = "HD 660S2", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.6f,
            filters = listOf(ls(105.0, 4.8), pk(220.0, -1.8, 1.0), pk(2800.0, 1.8, 1.6), pk(5400.0, -2.2, 2.6), hs(10500.0, 1.4))
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_hd560s", brand = "Sennheiser", model = "HD 560S", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.4f,
            filters = listOf(ls(105.0, 5.2), pk(220.0, -0.9, 1.2), pk(4400.0, -2.6, 2.5), pk(6800.0, -1.5, 3.0), hs(10500.0, 0.8))
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_hd599", brand = "Sennheiser", model = "HD 599", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.4f,
            filters = listOf(ls(105.0, 4.8), pk(210.0, -3.4, 0.8), pk(2600.0, 2.2, 1.5), pk(5800.0, 1.4, 2.2), hs(10500.0, 1.6))
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_hd800s", brand = "Sennheiser", model = "HD 800 S", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.4f,
            filters = listOf(ls(105.0, 6.2), pk(210.0, -1.6, 1.1), pk(2000.0, 2.4, 1.6), pk(5900.0, -4.6, 3.2), hs(10000.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "beyer_dt770_80", brand = "Beyerdynamic", model = "DT 770 Pro (80Ω)", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.0f,
            filters = listOf(ls(105.0, 3.2), pk(210.0, 3.8, 1.6), pk(3900.0, 2.4, 2.2), pk(8200.0, -5.8, 3.5), hs(11000.0, -2.0))
        ),
        AutoEqCatalogEntry(
            id = "beyer_dt700_prox", brand = "Beyerdynamic", model = "DT 700 Pro X", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -4.2f,
            filters = listOf(ls(105.0, 3.2), pk(240.0, -1.2, 1.1), pk(3800.0, 2.4, 2.0), pk(6400.0, -3.2, 3.0), hs(11000.0, -1.2))
        ),
        AutoEqCatalogEntry(
            id = "beyer_dt880", brand = "Beyerdynamic", model = "DT 880 Pro", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.8f,
            filters = listOf(ls(105.0, 5.4), pk(220.0, -1.6, 1.0), pk(2800.0, 1.4, 1.6), pk(8200.0, -5.6, 3.2), hs(11000.0, -2.2))
        ),
        AutoEqCatalogEntry(
            id = "beyer_dt990", brand = "Beyerdynamic", model = "DT 990 Pro", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.8f,
            filters = listOf(ls(105.0, 5.4), pk(180.0, -3.2, 0.9), pk(2400.0, 1.8, 1.6), pk(8400.0, -7.2, 3.2), hs(11000.0, -3.0))
        ),
        AutoEqCatalogEntry(
            id = "beyer_dt900_prox", brand = "Beyerdynamic", model = "DT 900 Pro X", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -4.6f,
            filters = listOf(ls(105.0, 4.2), pk(230.0, -1.0, 1.1), pk(4100.0, 2.2, 2.0), pk(6500.0, -3.6, 3.0), hs(11000.0, -1.4))
        ),
        AutoEqCatalogEntry(
            id = "beyer_dt1990", brand = "Beyerdynamic", model = "DT 1990 Pro", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.6f,
            filters = listOf(ls(105.0, 5.2), pk(200.0, -2.2, 1.0), pk(3400.0, 2.2, 1.8), pk(8100.0, -6.8, 3.4), hs(11000.0, -2.2))
        ),
        AutoEqCatalogEntry(
            id = "ath_m40x", brand = "Audio-Technica", model = "ATH-M40x", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -4.0f,
            filters = listOf(ls(105.0, 1.4), pk(200.0, -2.2, 1.0), pk(1800.0, 2.2, 1.5), pk(6500.0, -3.2, 2.8), hs(11000.0, -1.6))
        ),
        AutoEqCatalogEntry(
            id = "ath_m50x", brand = "Audio-Technica", model = "ATH-M50x", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -4.2f,
            filters = listOf(ls(105.0, -1.8), pk(190.0, -3.0, 1.0), pk(1200.0, 2.1, 1.4), pk(4500.0, -2.8, 2.4), hs(9500.0, -2.0))
        ),
        AutoEqCatalogEntry(
            id = "ath_r70x", brand = "Audio-Technica", model = "ATH-R70x", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.8f,
            filters = listOf(ls(105.0, 5.4), pk(210.0, -2.2, 0.9), pk(2600.0, 1.8, 1.6), pk(5800.0, 1.6, 2.2), hs(10500.0, 1.2))
        ),
        AutoEqCatalogEntry(
            id = "sony_mdr7506", brand = "Sony", model = "MDR-7506", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.4f,
            filters = listOf(ls(105.0, 4.8), pk(260.0, -2.2, 1.0), pk(3100.0, -3.4, 2.2), pk(8800.0, -4.2, 3.0), hs(11500.0, -1.5))
        ),
        AutoEqCatalogEntry(
            id = "sony_mdr_mv1", brand = "Sony", model = "MDR-MV1", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -4.2f,
            filters = listOf(ls(105.0, 2.4), pk(210.0, -2.2, 1.0), pk(2400.0, 2.4, 1.6), pk(6800.0, -3.8, 3.0), hs(11000.0, -2.2))
        ),
        AutoEqCatalogEntry(
            id = "akg_k361", brand = "AKG", model = "K361", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -3.0f,
            filters = listOf(ls(100.0, 1.8), pk(220.0, -0.8, 1.2), pk(3500.0, 1.8, 1.8), pk(6200.0, -1.4, 2.6), hs(10500.0, 0.8))
        ),
        AutoEqCatalogEntry(
            id = "akg_k371", brand = "AKG", model = "K371", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -2.8f,
            filters = listOf(ls(95.0, -1.2), pk(180.0, 1.4, 1.4), pk(3800.0, 2.2, 2.0), pk(6500.0, -1.6, 2.8), hs(10500.0, 0.8))
        ),
        AutoEqCatalogEntry(
            id = "akg_k702", brand = "AKG", model = "K702 / K712 Pro", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.0f,
            filters = listOf(ls(105.0, 5.8), pk(240.0, -1.4, 1.0), pk(2100.0, -2.6, 1.8), pk(6400.0, -2.4, 2.8), hs(10500.0, 1.2)),
            matchAliases = listOf("K712", "K702")
        ),
        AutoEqCatalogEntry(
            id = "focal_clear", brand = "Focal", model = "Clear / Clear MG", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -4.8f,
            filters = listOf(ls(105.0, 4.2), pk(220.0, -1.4, 1.0), pk(1300.0, -1.6, 1.6), pk(5800.0, -2.4, 2.8), hs(11000.0, 1.0)),
            matchAliases = listOf("Focal Clear", "Clear MG")
        ),
        AutoEqCatalogEntry(
            id = "focal_bathys", brand = "Focal", model = "Bathys", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -3.4f,
            filters = listOf(ls(105.0, -1.4), pk(220.0, -1.6, 1.0), pk(1400.0, -1.8, 1.6), pk(3600.0, 2.0, 1.8), hs(10500.0, 1.2)),
            matchAliases = listOf("Focal Bathys", "Bathys")
        ),
        AutoEqCatalogEntry(
            id = "meze_99_classics", brand = "Meze", model = "99 Classics", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -4.2f,
            filters = listOf(ls(105.0, -3.8), pk(210.0, -4.4, 0.8), pk(2400.0, 3.4, 1.4), pk(5600.0, 2.2, 2.0), hs(10500.0, 2.0))
        ),
        AutoEqCatalogEntry(
            id = "grado_sr60x", brand = "Grado", model = "SR60x / SR80x", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.2f,
            filters = listOf(ls(105.0, 6.0), pk(220.0, -2.2, 0.9), pk(2200.0, -5.2, 1.8), pk(4800.0, -4.4, 2.4), hs(10000.0, -2.6)),
            matchAliases = listOf("SR60x", "SR80x")
        ),
        AutoEqCatalogEntry(
            id = "koss_porta_pro", brand = "Koss", model = "Porta Pro", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.0f,
            filters = listOf(ls(95.0, 5.5), pk(190.0, -4.6, 0.8), pk(2700.0, 3.6, 1.5), pk(6500.0, 3.8, 2.0), hs(10000.0, 3.2))
        ),
        AutoEqCatalogEntry(
            id = "koss_ksc75", brand = "Koss", model = "KSC75", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.5f,
            filters = listOf(ls(105.0, 6.4), pk(240.0, -1.8, 1.0), pk(3200.0, -2.6, 2.0), pk(6200.0, -2.2, 2.6), hs(10500.0, 1.6))
        ),
        AutoEqCatalogEntry(
            id = "philips_shp9500", brand = "Philips", model = "SHP9500", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -6.4f,
            filters = listOf(ls(105.0, 6.2), pk(220.0, -1.2, 1.0), pk(2200.0, 1.4, 1.6), pk(5600.0, -3.6, 2.8), hs(9500.0, -2.8))
        ),
        AutoEqCatalogEntry(
            id = "philips_fidelio_x2hr", brand = "Philips", model = "Fidelio X2HR", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -5.2f,
            filters = listOf(ls(105.0, 3.8), pk(180.0, -3.2, 0.9), pk(2600.0, 2.4, 1.6), pk(5600.0, -3.8, 2.8), hs(10500.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "fiio_ft1", brand = "FiiO", model = "FT1", formFactor = AutoEqFormFactor.OVER_EAR,
            targetCurve = "Harman OE 2018", preampDb = -3.4f,
            filters = listOf(ls(100.0, -1.4), pk(220.0, -1.6, 1.0), pk(2400.0, 1.8, 1.6), pk(6200.0, -2.0, 2.6), hs(10500.0, 0.8))
        ),

        // ══════════════════════════════════════════════════════════════════════
        // 3. PLANAR MAGNETIC HEADPHONES (9 models)
        // ══════════════════════════════════════════════════════════════════════
        AutoEqCatalogEntry(
            id = "hifiman_he400se", brand = "HiFiMAN", model = "HE400se", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -6.0f,
            filters = listOf(ls(105.0, 5.8), pk(1850.0, 3.2, 1.6), pk(4200.0, -1.6, 2.4), pk(8200.0, -3.4, 3.2), hs(11000.0, -1.6))
        ),
        AutoEqCatalogEntry(
            id = "hifiman_sundara", brand = "HiFiMAN", model = "Sundara", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -5.8f,
            filters = listOf(ls(105.0, 5.5), pk(210.0, -1.0, 1.2), pk(2100.0, 2.6, 1.8), pk(5800.0, -2.4, 3.0), hs(10000.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "hifiman_edition_xs", brand = "HiFiMAN", model = "Edition XS", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -5.6f,
            filters = listOf(ls(105.0, 5.2), pk(1800.0, 3.4, 1.7), pk(3600.0, -1.8, 2.4), pk(7800.0, -2.8, 3.2), hs(11000.0, -1.6))
        ),
        AutoEqCatalogEntry(
            id = "hifiman_ananda", brand = "HiFiMAN", model = "Ananda", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -5.4f,
            filters = listOf(ls(105.0, 5.0), pk(1900.0, 2.8, 1.6), pk(4200.0, -1.6, 2.5), pk(8000.0, -3.2, 3.2), hs(11000.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "hifiman_arya_stealth", brand = "HiFiMAN", model = "Arya Stealth", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -5.2f,
            filters = listOf(ls(105.0, 4.8), pk(1850.0, 2.6, 1.6), pk(3800.0, -1.4, 2.4), pk(7600.0, -3.0, 3.2), hs(11500.0, -2.0))
        ),
        AutoEqCatalogEntry(
            id = "audeze_lcd2c", brand = "Audeze", model = "LCD-2 Classic", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -6.2f,
            filters = listOf(ls(105.0, 5.2), pk(220.0, -1.4, 1.0), pk(3100.0, 5.2, 1.3), pk(6200.0, 2.8, 2.0), hs(10500.0, -1.4))
        ),
        AutoEqCatalogEntry(
            id = "audeze_lcd_x", brand = "Audeze", model = "LCD-X (2021)", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -6.0f,
            filters = listOf(ls(105.0, 5.2), pk(220.0, -1.2, 1.1), pk(3200.0, 4.6, 1.4), pk(5800.0, 2.4, 2.2), hs(10000.0, -1.8))
        ),
        AutoEqCatalogEntry(
            id = "audeze_maxwell", brand = "Audeze", model = "Maxwell", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -3.0f,
            filters = listOf(ls(100.0, 1.4), pk(220.0, -0.8, 1.2), pk(3200.0, 1.6, 1.8), pk(6500.0, -1.8, 2.6), hs(11000.0, 0.8)),
            matchAliases = listOf("Audeze Maxwell", "Maxwell")
        ),
        AutoEqCatalogEntry(
            id = "dca_aeon_rt", brand = "Dan Clark Audio", model = "AEON RT Closed", formFactor = AutoEqFormFactor.PLANAR,
            targetCurve = "Harman OE 2018", preampDb = -3.8f,
            filters = listOf(ls(105.0, 2.2), pk(200.0, -2.0, 1.0), pk(2800.0, 2.2, 1.6), pk(6000.0, -2.4, 2.8), hs(10500.0, -1.2))
        ),

        // ══════════════════════════════════════════════════════════════════════
        // 4. WIRELESS HEADPHONES & TWS EARBUDS (29 models — Bluetooth auto-matched!)
        // ══════════════════════════════════════════════════════════════════════
        AutoEqCatalogEntry(
            id = "airpods_pro_2", brand = "Apple", model = "AirPods Pro 2", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(100.0, 1.8), pk(220.0, -1.6, 1.0), pk(2800.0, 1.8, 1.6), pk(5600.0, -1.8, 2.6), hs(10500.0, 1.2)),
            matchAliases = listOf("AirPods Pro 2", "AirPods Pro")
        ),
        AutoEqCatalogEntry(
            id = "airpods_4_anc", brand = "Apple", model = "AirPods 4 (ANC)", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -4.8f,
            filters = listOf(ls(105.0, 4.2), pk(240.0, -1.8, 1.0), pk(2800.0, 2.4, 1.6), pk(6000.0, 1.6, 2.2), hs(10500.0, 1.8)),
            matchAliases = listOf("AirPods 4", "AirPods")
        ),
        AutoEqCatalogEntry(
            id = "airpods_max", brand = "Apple", model = "AirPods Max", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.0f,
            filters = listOf(ls(105.0, -1.2), pk(210.0, -1.4, 1.0), pk(3200.0, 2.8, 1.6), pk(6400.0, 2.2, 2.4), hs(11000.0, 1.8)),
            matchAliases = listOf("AirPods Max")
        ),
        AutoEqCatalogEntry(
            id = "sony_wh1000xm5", brand = "Sony", model = "WH-1000XM5", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.4f,
            filters = listOf(ls(105.0, -3.2), pk(210.0, -3.6, 0.9), pk(2400.0, 3.4, 1.5), pk(5400.0, 2.2, 2.2), hs(10000.0, 1.8)),
            matchAliases = listOf("WH-1000XM5", "XM5")
        ),
        AutoEqCatalogEntry(
            id = "sony_wh1000xm4", brand = "Sony", model = "WH-1000XM4", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.6f,
            filters = listOf(ls(105.0, -3.6), pk(200.0, -4.2, 0.85), pk(2600.0, 3.6, 1.4), pk(5600.0, 2.4, 2.2), hs(10500.0, 2.0)),
            matchAliases = listOf("WH-1000XM4", "XM4")
        ),
        AutoEqCatalogEntry(
            id = "sony_wh1000xm3", brand = "Sony", model = "WH-1000XM3", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.8f,
            filters = listOf(ls(105.0, -3.8), pk(190.0, -4.6, 0.8), pk(2700.0, 3.8, 1.4), pk(6000.0, 2.6, 2.2), hs(10500.0, 2.2)),
            matchAliases = listOf("WH-1000XM3", "XM3")
        ),
        AutoEqCatalogEntry(
            id = "sony_wf1000xm5", brand = "Sony", model = "WF-1000XM5", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, -1.8), pk(230.0, -2.4, 1.0), pk(2900.0, 3.2, 1.6), pk(6200.0, 2.4, 2.4), hs(10500.0, 1.8)),
            matchAliases = listOf("WF-1000XM5")
        ),
        AutoEqCatalogEntry(
            id = "sony_wf1000xm4", brand = "Sony", model = "WF-1000XM4", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -4.4f,
            filters = listOf(ls(105.0, -2.0), pk(220.0, -2.8, 0.9), pk(3000.0, 3.6, 1.5), pk(6500.0, 2.8, 2.2), hs(10500.0, 2.4)),
            matchAliases = listOf("WF-1000XM4")
        ),
        AutoEqCatalogEntry(
            id = "sony_ult_wear", brand = "Sony", model = "ULT WEAR", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.6f,
            filters = listOf(ls(105.0, -4.4), pk(190.0, -3.8, 0.85), pk(2500.0, 3.4, 1.5), pk(5800.0, 2.2, 2.2), hs(10500.0, 1.8)),
            matchAliases = listOf("ULT WEAR", "WH-ULT900N")
        ),
        AutoEqCatalogEntry(
            id = "sony_linkbuds_s", brand = "Sony", model = "LinkBuds S", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(105.0, -1.2), pk(220.0, -2.0, 1.0), pk(2800.0, 2.6, 1.6), pk(6000.0, 2.0, 2.2), hs(10500.0, 1.6)),
            matchAliases = listOf("LinkBuds S")
        ),
        AutoEqCatalogEntry(
            id = "bose_qc_ultra", brand = "Bose", model = "QuietComfort Ultra", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -3.8f,
            filters = listOf(ls(105.0, -2.2), pk(220.0, -2.0, 1.0), pk(2600.0, 2.4, 1.5), pk(5800.0, -1.6, 2.5), hs(10500.0, 1.6)),
            matchAliases = listOf("QC Ultra", "QuietComfort Ultra")
        ),
        AutoEqCatalogEntry(
            id = "bose_qc45", brand = "Bose", model = "QuietComfort 45 / QC", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -3.6f,
            filters = listOf(ls(105.0, -1.4), pk(210.0, -1.6, 1.0), pk(2400.0, 1.8, 1.6), pk(6500.0, -2.8, 2.6), hs(10500.0, -1.6)),
            matchAliases = listOf("Bose QC45", "QuietComfort 45", "QC45")
        ),
        AutoEqCatalogEntry(
            id = "bose_qc35ii", brand = "Bose", model = "QuietComfort 35 II", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -3.8f,
            filters = listOf(ls(105.0, 1.4), pk(200.0, -2.4, 0.9), pk(2600.0, 2.2, 1.6), pk(5800.0, -1.8, 2.6), hs(10500.0, 1.4)),
            matchAliases = listOf("QC35 II", "QuietComfort 35", "QC35")
        ),
        AutoEqCatalogEntry(
            id = "bose_qc_ultra_earbuds", brand = "Bose", model = "QC Ultra Earbuds", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(105.0, -2.6), pk(210.0, -1.8, 1.0), pk(2600.0, 2.4, 1.5), pk(5800.0, -1.6, 2.6), hs(10500.0, 1.2)),
            matchAliases = listOf("QC Ultra Earbuds", "Bose QC Earbuds")
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_momentum4", brand = "Sennheiser", model = "Momentum 4", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.2f,
            filters = listOf(ls(105.0, -2.8), pk(200.0, -2.4, 1.0), pk(2500.0, 2.6, 1.5), pk(5200.0, -2.0, 2.4), hs(10500.0, 1.4)),
            matchAliases = listOf("MOMENTUM 4", "Momentum 4")
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_mtw4", brand = "Sennheiser", model = "Momentum True Wireless 4", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(105.0, -1.8), pk(220.0, -1.6, 1.0), pk(2700.0, 2.2, 1.6), pk(5600.0, -1.8, 2.6), hs(10500.0, 1.4)),
            matchAliases = listOf("MOMENTUM TW 4", "MTW4", "MOMENTUM TW 3")
        ),
        AutoEqCatalogEntry(
            id = "sennheiser_accentum_plus", brand = "Sennheiser", model = "ACCENTUM Plus", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.0f,
            filters = listOf(ls(105.0, -2.4), pk(210.0, -2.2, 1.0), pk(2600.0, 2.4, 1.5), pk(5500.0, -1.8, 2.4), hs(10500.0, 1.2)),
            matchAliases = listOf("ACCENTUM Plus", "ACCENTUM")
        ),
        AutoEqCatalogEntry(
            id = "samsung_buds3_pro", brand = "Samsung", model = "Galaxy Buds3 Pro", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.0f,
            filters = listOf(ls(100.0, -1.0), pk(220.0, -1.2, 1.1), pk(2600.0, 1.4, 1.6), pk(5800.0, -2.0, 2.8), hs(11000.0, -1.4)),
            matchAliases = listOf("Galaxy Buds3 Pro", "Buds3 Pro")
        ),
        AutoEqCatalogEntry(
            id = "samsung_buds2_pro", brand = "Samsung", model = "Galaxy Buds2 Pro", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.0f,
            filters = listOf(ls(100.0, 1.0), pk(210.0, -1.0, 1.2), pk(2800.0, -1.4, 2.2), pk(5800.0, -2.4, 2.8), hs(10500.0, -1.6)),
            matchAliases = listOf("Galaxy Buds2 Pro", "Buds2 Pro")
        ),
        AutoEqCatalogEntry(
            id = "samsung_buds_fe", brand = "Samsung", model = "Galaxy Buds FE", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(100.0, -1.4), pk(220.0, -1.6, 1.0), pk(2700.0, 1.8, 1.6), pk(5600.0, -1.8, 2.6), hs(10500.0, 1.0)),
            matchAliases = listOf("Galaxy Buds FE", "Buds FE")
        ),
        AutoEqCatalogEntry(
            id = "nothing_ear_2024", brand = "Nothing", model = "Ear (2024) / Ear (2)", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(105.0, -2.2), pk(230.0, -1.8, 1.0), pk(2600.0, 2.0, 1.6), pk(5400.0, -2.2, 2.6), hs(10500.0, -1.4)),
            matchAliases = listOf("Nothing Ear", "Ear (2)", "Ear (a)")
        ),
        AutoEqCatalogEntry(
            id = "oneplus_buds_pro3", brand = "OnePlus", model = "Buds Pro 3 / Pro 2", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.8f,
            filters = listOf(ls(105.0, -2.6), pk(220.0, -2.0, 1.0), pk(2500.0, 2.2, 1.5), pk(5600.0, -2.0, 2.6), hs(10500.0, -1.2)),
            matchAliases = listOf("OnePlus Buds Pro 3", "OnePlus Buds Pro 2", "OnePlus Buds 3")
        ),
        AutoEqCatalogEntry(
            id = "pixel_buds_pro2", brand = "Google", model = "Pixel Buds Pro 2 / Pro", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.6f,
            filters = listOf(ls(105.0, -1.6), pk(230.0, -1.8, 1.0), pk(2800.0, 2.4, 1.6), pk(6000.0, 1.6, 2.2), hs(10500.0, 1.4)),
            matchAliases = listOf("Pixel Buds Pro 2", "Pixel Buds Pro")
        ),
        AutoEqCatalogEntry(
            id = "beats_studio_pro", brand = "Beats", model = "Studio Pro", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -3.6f,
            filters = listOf(ls(105.0, 1.4), pk(220.0, -1.8, 1.0), pk(2600.0, 1.8, 1.6), pk(5800.0, -2.2, 2.6), hs(10500.0, 1.2)),
            matchAliases = listOf("Beats Studio Pro", "Studio Pro")
        ),
        AutoEqCatalogEntry(
            id = "soundcore_space_q45", brand = "Anker Soundcore", model = "Space Q45 / Q30", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.2f,
            filters = listOf(ls(105.0, -2.8), pk(200.0, -2.6, 0.9), pk(2500.0, 2.8, 1.5), pk(6400.0, -2.8, 2.8), hs(10500.0, -1.8)),
            matchAliases = listOf("Soundcore Space Q45", "Soundcore Life Q30", "Space Q45", "Life Q30")
        ),
        AutoEqCatalogEntry(
            id = "soundcore_liberty4nc", brand = "Anker Soundcore", model = "Liberty 4 NC", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -4.0f,
            filters = listOf(ls(105.0, -3.0), pk(220.0, -2.2, 0.95), pk(2700.0, 2.4, 1.5), pk(5600.0, -2.4, 2.6), hs(10500.0, -1.6)),
            matchAliases = listOf("Soundcore Liberty 4 NC", "Liberty 4 NC", "Liberty 4")
        ),
        AutoEqCatalogEntry(
            id = "jbl_tour_pro2", brand = "JBL", model = "Tour Pro 2 / Live Pro 2", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.4f,
            filters = listOf(ls(105.0, -1.6), pk(220.0, -1.4, 1.1), pk(2800.0, 1.6, 1.6), pk(5800.0, -1.8, 2.6), hs(10500.0, 1.0)),
            matchAliases = listOf("JBL Tour Pro 2", "JBL Live Pro 2", "JBL Tune")
        ),
        AutoEqCatalogEntry(
            id = "moondrop_space_travel", brand = "Moondrop", model = "Space Travel", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman IE 2019", preampDb = -3.2f,
            filters = listOf(ls(100.0, 1.4), pk(230.0, -1.2, 1.1), pk(2600.0, 1.4, 1.6), pk(5600.0, -1.6, 2.6), hs(10500.0, 1.2)),
            matchAliases = listOf("Space Travel", "MOONDROP Space Travel")
        ),
        AutoEqCatalogEntry(
            id = "marshall_major4", brand = "Marshall", model = "Major IV / V", formFactor = AutoEqFormFactor.WIRELESS,
            targetCurve = "Harman OE 2018", preampDb = -4.4f,
            filters = listOf(ls(105.0, -2.4), pk(200.0, -3.2, 0.9), pk(2400.0, 3.2, 1.4), pk(5800.0, -2.4, 2.6), hs(10500.0, 1.6)),
            matchAliases = listOf("Major IV", "Major V", "Marshall Major")
        )
    )

    fun search(query: String, formFactor: AutoEqFormFactor = AutoEqFormFactor.ALL): List<AutoEqCatalogEntry> {
        val q = query.trim().lowercase()
        return entries.filter { entry ->
            val factorOk = formFactor == AutoEqFormFactor.ALL || entry.formFactor == formFactor
            if (!factorOk) return@filter false
            if (q.isEmpty()) return@filter true
            entry.brand.lowercase().contains(q) ||
                entry.model.lowercase().contains(q) ||
                entry.displayName.lowercase().contains(q) ||
                entry.matchAliases.any { it.lowercase().contains(q) }
        }
    }

    /**
     * Suggests the best-matching AutoEQ target for a connected Bluetooth/USB device name
     * (e.g. "WH-1000XM5", "Nothing Ear (2)", "Galaxy Buds3 Pro") using longest-match scoring
     * so specific models win over shorter family names.
     */
    fun suggestForDeviceName(deviceName: String?): AutoEqCatalogEntry? {
        val clean = deviceName?.trim()?.lowercase().orEmpty()
        if (clean.length < 3) return null
        var bestEntry: AutoEqCatalogEntry? = null
        var bestScore = 0
        for (entry in entries) {
            val candidates = buildList {
                add(entry.displayName.lowercase())
                add(entry.model.lowercase())
                entry.matchAliases.forEach { add(it.lowercase()) }
            }
            for (cand in candidates) {
                if (cand.length >= 3 && clean.contains(cand) && cand.length > bestScore) {
                    bestScore = cand.length
                    bestEntry = entry
                }
            }
        }
        return bestEntry
    }
}
