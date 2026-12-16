package com.vinchord.player.audio.compatibility

import android.content.Context
import android.os.Build
import com.vinchord.player.audio.usb.DiscoveredUsbDac
import org.json.JSONArray
import org.json.JSONObject

enum class SocFamily(val label: String) {
    MEDIATEK("MediaTek"),
    QUALCOMM("Qualcomm Snapdragon"),
    EXYNOS("Samsung Exynos"),
    TENSOR("Google Tensor"),
    KIRIN("HiSilicon Kirin"),
    UNKNOWN("Generic / Unknown")
}

enum class ProfileVerificationLevel(val label: String) {
    DEVICE_TESTED("Hardware-Tested on Exact Host + DAC Pair"),
    CONSERVATIVE_HEURISTIC("Conservative SoC/UAC Heuristic"),
    GENERIC_FALLBACK("Generic Fallback")
}

data class HostDeviceProfile(
    val apiLevel: Int,
    val manufacturer: String,
    val model: String,
    val primaryAbi: String,
    val socModel: String,
    val socFamily: SocFamily,
    val supportsUsbPreferredMixerApi: Boolean,
    val supportsAAudioApi: Boolean,
    val runtimeUsbPreferredMixerConfirmed: Boolean = false
)

data class UsbQuirkProfile(
    val profileId: String,
    val verificationLevel: ProfileVerificationLevel,
    val minReconfigDelayMs: Int = 0,
    val coldStartSettleMs: Int = 1_500,
    val preferSingleAlt24Bit: Boolean = false,
    val sampleRateQuirk: Boolean = false,
    val requireSafeFallback: Boolean = false,
    val note: String = ""
)

data class CompatHistoryRecord(
    val dacKey: String,
    val recentSuccessCount: Int = 0,
    val perRateFailuresMs: Map<Int, List<Long>> = emptyMap(),
    val lastValidatedRateHz: Int = 0,
    val lastErrorSummary: String = "",
    val verifiedUac2RatesHz: List<Int> = emptyList()
)

/**
 * Build 66 device-agnostic, registry-driven DeviceCompatibilityManager.
 *
 * - Queries [CompatibilityProfileRegistry] generically; contains zero hardcoded device names,
 *   host model checks, or scattered VID/PID conditionals.
 * - Tracks failure history independently per sample rate over a rolling 24-hour window.
 * - Keeps Android API availability separate from confirmed runtime capability support.
 */
class DeviceCompatibilityManager(
    context: Context? = null,
    private val profileEntries: List<UsbCompatibilityProfileEntry> = CompatibilityProfileRegistry.defaultEntries,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {

    private val prefs = context?.applicationContext?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val inMemoryHistory = LinkedHashMap<String, CompatHistoryRecord>()

    @Volatile
    private var runtimePreferredMixerConfirmed: Boolean = false

    val hostProfile: HostDeviceProfile by lazy { probeHostDevice() }

    fun markRuntimePreferredMixerConfirmed(confirmed: Boolean) {
        runtimePreferredMixerConfirmed = confirmed
    }

    /**
     * Synchronous reboot-loop circuit breaker (Build 265):
     * Uses commit() before raw usbdevfs configure/rate-switch calls on MediaTek hosts so that if
     * the kernel panics and reboots mid-switch, the next launch detects the flag and safely
     * downgrades USB DAC routing to Android Hi-Res instead of looping.
     */
    fun markUsbConfigureInFlight(inFlight: Boolean) {
        runCatching {
            prefs?.edit()?.putBoolean(KEY_USB_CONFIGURE_INFLIGHT, inFlight)?.commit()
        }
    }

    fun consumeInterruptedUsbConfigureFlag(): Boolean {
        val p = prefs ?: return false
        val wasInFlight = runCatching { p.getBoolean(KEY_USB_CONFIGURE_INFLIGHT, false) }.getOrDefault(false)
        if (wasInFlight) {
            runCatching { p.edit().putBoolean(KEY_USB_CONFIGURE_INFLIGHT, false).commit() }
        }
        return wasInFlight
    }

    fun currentHostProfile(): HostDeviceProfile =
        hostProfile.copy(runtimeUsbPreferredMixerConfirmed = runtimePreferredMixerConfirmed)

    private fun probeHostDevice(): HostDeviceProfile {
        val api = Build.VERSION.SDK_INT
        val mfr = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "arm64-v8a" }
        val hw = Build.HARDWARE.orEmpty().lowercase()
        val board = Build.BOARD.orEmpty().lowercase()
        val socModel = if (api >= Build.VERSION_CODES.S) {
            runCatching { Build.SOC_MODEL.orEmpty() }.getOrDefault("")
        } else {
            ""
        }
        val socMfr = if (api >= Build.VERSION_CODES.S) {
            runCatching { Build.SOC_MANUFACTURER.orEmpty() }.getOrDefault("")
        } else {
            ""
        }
        val combined = "$socMfr $socModel $hw $board".lowercase()
        val socFamily = classifySocFamily(combined)
        return HostDeviceProfile(
            apiLevel = api,
            manufacturer = mfr,
            model = model,
            primaryAbi = abi,
            socModel = socModel.ifBlank { Build.HARDWARE.orEmpty() },
            socFamily = socFamily,
            supportsUsbPreferredMixerApi = api >= 34,
            supportsAAudioApi = api >= 27,
            runtimeUsbPreferredMixerConfirmed = runtimePreferredMixerConfirmed
        )
    }

    /**
     * Resolves a [UsbQuirkProfile] by querying the declarative registry and overlaying
     * rolling 24-hour runtime failure telemetry.
     */
    fun resolveUsbQuirks(
        dac: DiscoveredUsbDac?,
        host: HostDeviceProfile = currentHostProfile()
    ): UsbQuirkProfile {
        val dacKey = dac?.let { formatDacKey(it.vendorId, it.productId) } ?: "none"
        val history = pruneRollingWindow(getHistory(dacKey))
        val matched = CompatibilityProfileRegistry.resolveBestMatch(host, dac, profileEntries)
        val base = matched.toQuirkProfile()

        val totalRecentFailures = history.perRateFailuresMs.values.sumOf { it.size }
        return if (totalRecentFailures >= 3) {
            base.copy(
                minReconfigDelayMs = maxOf(base.minReconfigDelayMs, 60),
                coldStartSettleMs = maxOf(base.coldStartSettleMs, 1_800),
                requireSafeFallback = true,
                note = "${base.note} (elevated fallback caution: $totalRecentFailures failures in 24h)"
            )
        } else {
            base
        }
    }

    fun recordVerifiedUac2Rates(vendorId: Int, productId: Int, ratesHz: List<Int>) {
        val cleaned = ratesHz.filter { it >= 8_000 }.distinct().sorted()
        if (cleaned.isEmpty()) return
        val key = formatDacKey(vendorId, productId)
        val cur = pruneRollingWindow(getHistory(key))
        if (cur.verifiedUac2RatesHz == cleaned) return
        saveHistory(cur.copy(verifiedUac2RatesHz = cleaned))
    }

    fun getVerifiedUac2Rates(vendorId: Int, productId: Int): List<Int> {
        val key = formatDacKey(vendorId, productId)
        return getHistory(key).verifiedUac2RatesHz
    }

    fun isSampleRateRecentlyFailed(vendorId: Int, productId: Int, sampleRateHz: Int): Boolean {
        if (sampleRateHz <= 0) return false
        val rec = pruneRollingWindow(getHistory(formatDacKey(vendorId, productId)))
        val rateFailures = rec.perRateFailuresMs[sampleRateHz].orEmpty()
        return rateFailures.size >= 2
    }

    fun recordUsbSuccess(vendorId: Int, productId: Int, sampleRateHz: Int) {
        val key = formatDacKey(vendorId, productId)
        val cur = pruneRollingWindow(getHistory(key))
        val updatedMap = cur.perRateFailuresMs.toMutableMap()
        if (sampleRateHz > 0) {
            val existing = updatedMap[sampleRateHz].orEmpty()
            if (existing.size > 1) {
                updatedMap[sampleRateHz] = existing.drop(1)
            } else {
                updatedMap.remove(sampleRateHz)
            }
        }
        saveHistory(
            cur.copy(
                recentSuccessCount = (cur.recentSuccessCount + 1).coerceAtMost(100),
                perRateFailuresMs = updatedMap,
                lastValidatedRateHz = sampleRateHz,
                lastErrorSummary = ""
            )
        )
    }

    fun recordUsbFailure(vendorId: Int, productId: Int, errorSummary: String, sampleRateHz: Int = 0) {
        val key = formatDacKey(vendorId, productId)
        val cur = pruneRollingWindow(getHistory(key))
        val rateKey = sampleRateHz.coerceAtLeast(0)
        val updatedMap = cur.perRateFailuresMs.toMutableMap()
        val rateList = (updatedMap[rateKey].orEmpty() + nowMs()).takeLast(MAX_FAILURES_PER_RATE)
        updatedMap[rateKey] = rateList
        saveHistory(
            cur.copy(
                recentSuccessCount = 0,
                perRateFailuresMs = updatedMap,
                lastErrorSummary = errorSummary.take(120)
            )
        )
    }

    fun getHistory(dacKey: String): CompatHistoryRecord {
        if (prefs == null) {
            return inMemoryHistory[dacKey] ?: CompatHistoryRecord(dacKey)
        }
        val raw = prefs.getString("dac_$dacKey", null) ?: return CompatHistoryRecord(dacKey)
        return runCatching {
            val j = JSONObject(raw)
            val perRateObj = j.optJSONObject("perRateFailTs")
            val perRateMap = LinkedHashMap<Int, List<Long>>()
            if (perRateObj != null) {
                val keys = perRateObj.keys()
                while (keys.hasNext()) {
                    val kStr = keys.next()
                    val rate = kStr.toIntOrNull() ?: continue
                    val arr = perRateObj.optJSONArray(kStr) ?: continue
                    val list = buildList {
                        for (i in 0 until arr.length()) {
                            val ts = arr.optLong(i, 0L)
                            if (ts > 0L) add(ts)
                        }
                    }
                    if (list.isNotEmpty()) {
                        perRateMap[rate] = list.takeLast(MAX_FAILURES_PER_RATE)
                    }
                }
            }
            val uac2Arr = j.optJSONArray("uac2Rates")
            val verifiedRates = buildList {
                if (uac2Arr != null) {
                    for (i in 0 until uac2Arr.length()) {
                        val r = uac2Arr.optInt(i, 0)
                        if (r >= 8_000) add(r)
                    }
                }
            }.distinct().sorted()
            CompatHistoryRecord(
                dacKey = dacKey,
                recentSuccessCount = j.optInt("ok", 0),
                perRateFailuresMs = perRateMap,
                lastValidatedRateHz = j.optInt("rate", 0),
                lastErrorSummary = j.optString("err", ""),
                verifiedUac2RatesHz = verifiedRates
            )
        }.getOrDefault(CompatHistoryRecord(dacKey))
    }

    private fun pruneRollingWindow(rec: CompatHistoryRecord): CompatHistoryRecord {
        val cutoff = nowMs() - ROLLING_FAILURE_WINDOW_MS
        val pruned = LinkedHashMap<Int, List<Long>>()
        for ((rate, list) in rec.perRateFailuresMs) {
            val active = list.filter { it >= cutoff }.takeLast(MAX_FAILURES_PER_RATE)
            if (active.isNotEmpty()) {
                pruned[rate] = active
            }
        }
        return rec.copy(perRateFailuresMs = pruned)
    }

    private fun saveHistory(rec: CompatHistoryRecord) {
        if (prefs == null) {
            inMemoryHistory[rec.dacKey] = rec
            return
        }
        val perRateObj = JSONObject()
        for ((rate, list) in rec.perRateFailuresMs) {
            if (list.isNotEmpty()) {
                perRateObj.put(rate.toString(), JSONArray(list))
            }
        }
        val json = JSONObject().apply {
            put("schema", SCHEMA_VERSION)
            put("ok", rec.recentSuccessCount)
            put("perRateFailTs", perRateObj)
            put("rate", rec.lastValidatedRateHz)
            put("err", rec.lastErrorSummary)
            if (rec.verifiedUac2RatesHz.isNotEmpty()) {
                put("uac2Rates", JSONArray(rec.verifiedUac2RatesHz))
            }
        }
        prefs.edit().putString("dac_${rec.dacKey}", json.toString()).apply()
    }

    companion object {
        const val SCHEMA_VERSION = 4
        private const val PREFS_NAME = "vinchord_compat_db_v4"
        private const val KEY_USB_CONFIGURE_INFLIGHT = "mtk_usb_configure_inflight"

        fun isMediaTekHost(): Boolean {
            val api = Build.VERSION.SDK_INT
            val hw = Build.HARDWARE.orEmpty().lowercase()
            val board = Build.BOARD.orEmpty().lowercase()
            val socModel = if (api >= Build.VERSION_CODES.S) runCatching { Build.SOC_MODEL.orEmpty() }.getOrDefault("") else ""
            val socMfr = if (api >= Build.VERSION_CODES.S) runCatching { Build.SOC_MANUFACTURER.orEmpty() }.getOrDefault("") else ""
            return classifySocFamily("$socMfr $socModel $hw $board".lowercase()) == SocFamily.MEDIATEK
        }
        private const val ROLLING_FAILURE_WINDOW_MS = 24L * 60L * 60L * 1000L
        private const val MAX_FAILURES_PER_RATE = 8

        fun formatDacKey(vendorId: Int, productId: Int): String =
            "%04x:%04x".format(vendorId and 0xFFFF, productId and 0xFFFF)

        fun classifySocFamily(identifierLower: String): SocFamily = when {
            identifierLower.contains("mt6") ||
                identifierLower.contains("mt8") ||
                identifierLower.contains("mediatek") ||
                identifierLower.contains("dimensity") ||
                identifierLower.contains("helio") -> SocFamily.MEDIATEK
            identifierLower.contains("qcom") ||
                identifierLower.contains("qualcomm") ||
                identifierLower.contains("snapdragon") ||
                identifierLower.contains("sm8") ||
                identifierLower.contains("sm7") ||
                identifierLower.contains("sm6") -> SocFamily.QUALCOMM
            identifierLower.contains("exynos") ||
                identifierLower.contains("s5e") -> SocFamily.EXYNOS
            identifierLower.contains("tensor") ||
                identifierLower.contains("gs101") ||
                identifierLower.contains("gs201") ||
                identifierLower.contains("zuma") -> SocFamily.TENSOR
            identifierLower.contains("kirin") ||
                identifierLower.contains("hisilicon") -> SocFamily.KIRIN
            else -> SocFamily.UNKNOWN
        }
    }
}
