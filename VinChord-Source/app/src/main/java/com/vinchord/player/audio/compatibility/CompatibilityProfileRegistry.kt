package com.vinchord.player.audio.compatibility

import com.vinchord.player.audio.usb.DiscoveredUsbDac
import com.vinchord.player.audio.usb.UacVersion

/**
 * Declarative compatibility profile entry separating:
 * - Host identity constraints (model / SoC family)
 * - DAC identity constraints (exact VID/PID when known)
 * - Descriptor protocol scope (UAC version)
 * - Scoped quirks & verification evidence
 *
 * Matching is purely data-driven; no hardcoded product-name substring checks or scattered
 * VID/PID conditionals exist in DeviceCompatibilityManager.
 */
data class UsbCompatibilityProfileEntry(
    val profileId: String,
    val revision: Int,
    val verificationLevel: ProfileVerificationLevel,
    val hostModelExact: String? = null,
    val hostSocFamily: SocFamily? = null,
    val dacVendorId: Int? = null,
    val dacProductId: Int? = null,
    val uacVersion: UacVersion? = null,
    val minReconfigDelayMs: Int = 10,
    val coldStartSettleMs: Int = 600,
    val preferSingleAlt24Bit: Boolean = false,
    val sampleRateQuirk: Boolean = false,
    val evidenceNote: String = ""
) {
    /**
     * Specificity score so exact verified host+DAC entries always win over broader heuristics
     * and generic UAC fallbacks.
     */
    val specificity: Int
        get() {
            var score = 0
            if (dacVendorId != null && dacProductId != null) score += 100
            if (hostModelExact != null) score += 50
            if (hostSocFamily != null) score += 20
            if (uacVersion != null) score += 10
            return score
        }

    /**
     * True only when this entry is an unconstrained, device-agnostic generic fallback.
     * Prevents unrelated device-specific or SoC-specific profiles from ever being selected as fallback.
     */
    val isGenericFallback: Boolean
        get() = verificationLevel == ProfileVerificationLevel.GENERIC_FALLBACK &&
            hostModelExact == null &&
            hostSocFamily == null &&
            dacVendorId == null &&
            dacProductId == null &&
            uacVersion == null

    fun matches(host: HostDeviceProfile, dac: DiscoveredUsbDac?): Boolean {
        if (hostModelExact != null && !host.model.equals(hostModelExact, ignoreCase = true)) return false
        if (hostSocFamily != null && host.socFamily != hostSocFamily) return false
        if (dacVendorId != null && (dac == null || dac.vendorId != dacVendorId)) return false
        if (dacProductId != null && (dac == null || dac.productId != dacProductId)) return false
        if (uacVersion != null && (dac == null || dac.capabilities.uacVersion != uacVersion)) return false
        return true
    }

    fun toQuirkProfile(): UsbQuirkProfile = UsbQuirkProfile(
        profileId = profileId,
        verificationLevel = verificationLevel,
        minReconfigDelayMs = minReconfigDelayMs,
        coldStartSettleMs = coldStartSettleMs,
        preferSingleAlt24Bit = preferSingleAlt24Bit,
        sampleRateQuirk = sampleRateQuirk,
        requireSafeFallback = false,
        note = evidenceNote
    )
}

/**
 * Centralized, declarative compatibility profile registry.
 *
 * IMPORTANT VERIFICATION NOTE:
 * Physical testing was previously performed on Realme 11 Pro 5G (`RMX3771`, MediaTek MT6877V,
 * Android 15) + Audiocular Spark UAC 2.0 DAC, but the Audiocular Spark's exact USB VID/PID
 * hex identifiers are NOT recorded in this repository. We deliberately DO NOT invent VID/PID
 * values and DO NOT mark any entry `DEVICE_TESTED` until the developer supplies the exact
 * verified VID/PID pair and adds a dedicated entry below.
 */
object CompatibilityProfileRegistry {

    /**
     * Deterministic, device-agnostic generic fallback used only when a supplied registry
     * contains neither a matching entry nor an unconstrained generic fallback entry.
     */
    val safeGenericFallback: UsbCompatibilityProfileEntry = UsbCompatibilityProfileEntry(
        profileId = "generic_unknown_v4",
        revision = 4,
        verificationLevel = ProfileVerificationLevel.GENERIC_FALLBACK,
        minReconfigDelayMs = 15,
        coldStartSettleMs = 900,
        preferSingleAlt24Bit = false,
        sampleRateQuirk = false,
        evidenceNote = "Conservative default for unknown USB audio descriptors"
    )

    val defaultEntries: List<UsbCompatibilityProfileEntry> = listOf(
        // Conservative MediaTek xHCI UAC2 heuristic (preserves observed xhci_mtk_hcd_v2 quiesce
        // and single-alt 24-bit container safeguard without falsely claiming DEVICE_TESTED).
        UsbCompatibilityProfileEntry(
            profileId = "mtk_heuristic_uac2_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.CONSERVATIVE_HEURISTIC,
            hostSocFamily = SocFamily.MEDIATEK,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 35,
            coldStartSettleMs = 1_500,
            preferSingleAlt24Bit = true,
            sampleRateQuirk = false,
            evidenceNote = "Conservative MediaTek xHCI UAC2 heuristic (35ms quiesce + single-alt 24-bit lock); unverified until exact VID/PID supplied"
        ),
        UsbCompatibilityProfileEntry(
            profileId = "mtk_heuristic_uac1_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.CONSERVATIVE_HEURISTIC,
            hostSocFamily = SocFamily.MEDIATEK,
            uacVersion = UacVersion.UAC1,
            minReconfigDelayMs = 25,
            coldStartSettleMs = 1_200,
            preferSingleAlt24Bit = false,
            sampleRateQuirk = false,
            evidenceNote = "Conservative MediaTek xHCI UAC1 heuristic"
        ),
        UsbCompatibilityProfileEntry(
            profileId = "qualcomm_heuristic_uac2_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.CONSERVATIVE_HEURISTIC,
            hostSocFamily = SocFamily.QUALCOMM,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 15,
            coldStartSettleMs = 800,
            preferSingleAlt24Bit = true,
            sampleRateQuirk = false,
            evidenceNote = "Conservative Qualcomm Snapdragon xHCI UAC2 heuristic"
        ),
        UsbCompatibilityProfileEntry(
            profileId = "exynos_heuristic_uac2_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.CONSERVATIVE_HEURISTIC,
            hostSocFamily = SocFamily.EXYNOS,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 30,
            coldStartSettleMs = 1_200,
            preferSingleAlt24Bit = true,
            sampleRateQuirk = false,
            evidenceNote = "Conservative Samsung Exynos USB host UAC2 heuristic (30ms quiesce)"
        ),
        UsbCompatibilityProfileEntry(
            profileId = "tensor_heuristic_uac2_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.CONSERVATIVE_HEURISTIC,
            hostSocFamily = SocFamily.TENSOR,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 25,
            coldStartSettleMs = 1_100,
            preferSingleAlt24Bit = true,
            sampleRateQuirk = false,
            evidenceNote = "Conservative Google Tensor USB audio offload handoff UAC2 heuristic"
        ),
        UsbCompatibilityProfileEntry(
            profileId = "kirin_heuristic_uac2_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.CONSERVATIVE_HEURISTIC,
            hostSocFamily = SocFamily.KIRIN,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 35,
            coldStartSettleMs = 1_300,
            preferSingleAlt24Bit = true,
            sampleRateQuirk = false,
            evidenceNote = "Conservative HiSilicon Kirin USB host UAC2 heuristic"
        ),
        UsbCompatibilityProfileEntry(
            profileId = "generic_uac2_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.GENERIC_FALLBACK,
            uacVersion = UacVersion.UAC2,
            minReconfigDelayMs = 15,
            coldStartSettleMs = 900,
            preferSingleAlt24Bit = true,
            sampleRateQuirk = false,
            evidenceNote = "Standards-based generic UAC 2.0 capability negotiation"
        ),
        UsbCompatibilityProfileEntry(
            profileId = "generic_uac1_v4",
            revision = 4,
            verificationLevel = ProfileVerificationLevel.GENERIC_FALLBACK,
            uacVersion = UacVersion.UAC1,
            minReconfigDelayMs = 10,
            coldStartSettleMs = 600,
            preferSingleAlt24Bit = false,
            sampleRateQuirk = false,
            evidenceNote = "Standards-based generic UAC 1.0 capability negotiation"
        ),
        safeGenericFallback
    )

    /**
     * Resolves the best profile strictly from the supplied `entries` collection:
     * 1. Highest-specificity matching entry in `entries` (breaking ties by highest revision).
     * 2. Explicit unconstrained generic fallback (`isGenericFallback == true`) in `entries`.
     * 3. Deterministic device-agnostic `safeGenericFallback` when `entries` is empty or
     *    contains no matching entry and no generic fallback (never picks an unrelated device entry).
     */
    fun resolveBestMatch(
        host: HostDeviceProfile,
        dac: DiscoveredUsbDac?,
        entries: List<UsbCompatibilityProfileEntry> = defaultEntries
    ): UsbCompatibilityProfileEntry {
        val bestMatch = entries
            .filter { it.matches(host, dac) }
            .maxWithOrNull(compareBy<UsbCompatibilityProfileEntry> { it.specificity }.thenBy { it.revision })
        if (bestMatch != null) return bestMatch

        return entries.firstOrNull { it.isGenericFallback } ?: safeGenericFallback
    }
}
