package com.vinchord.player.audio.compatibility

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.system.Os
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

enum class UsbExclusiveCompatibilityTier(val label: String) {
    VERIFIED_ALLOW("Verified Allow-List"),
    EXPERIMENTAL_CAUTION("Experimental (Untested Host)"),
    HIGH_RISK_MEDIATEK("High Risk (MediaTek USB Host)"),
    REBOOT_BLOCKED("Auto-Disabled After Device Reboot")
}

data class UsbExclusiveRebootBlock(
    val dacKey: String,
    val dacName: String,
    val socModel: String,
    val kernelVersion: String,
    val blockedAtMs: Long,
    val reason: String
)

data class UsbCompatibilityRule(
    val socFamily: SocFamily?,
    val dacKey: String?,
    val tier: UsbExclusiveCompatibilityTier,
    val note: String
)

/**
 * Phase 1 (P0) safety fence for Experimental USB Exclusive mode:
 *  - Writes an fsync'd session-open marker before raw USB DAC open/configure with current
 *    Settings.Global.BOOT_COUNT and /proc/sys/kernel/random/boot_id.
 *  - Clears the marker on clean close.
 *  - On next startup, if the marker still exists AND boot_count/boot_id changed (proving an
 *    actual device/kernel reboot rather than a normal app crash), permanently auto-disables
 *    USB Exclusive for that (dacKey + socModel + kernelVersion) tuple and records why.
 *  - Evaluates bundled SoC + kernel + DAC VID:PID compatibility rules.
 *  - Formats a copyable GitHub-issue compatibility report.
 */
class UsbExclusiveSafetyGuard(
    private val storageDir: File,
    private val readBootCount: () -> Int,
    private val readBootId: () -> String,
    private val readKernelVersion: () -> String,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
    private val bundledRules: List<UsbCompatibilityRule> = DEFAULT_BUNDLED_RULES
) {
    constructor(context: Context) : this(
        storageDir = File(context.applicationContext.filesDir, "usb_safety"),
        readBootCount = {
            runCatching {
                Settings.Global.getInt(context.applicationContext.contentResolver, Settings.Global.BOOT_COUNT, -1)
            }.getOrDefault(-1)
        },
        readBootId = { readSystemBootId() },
        readKernelVersion = { readSystemKernelVersion() }
    )

    private val markerFile: File get() = File(storageDir, "usb_exclusive_session.marker")
    private val blocksFile: File get() = File(storageDir, "usb_exclusive_reboot_blocks.json")

    @Volatile
    var lastTriggeredBlock: UsbExclusiveRebootBlock? = null
        private set

    fun currentKernelVersion(): String = readKernelVersion()

    /**
     * Write and fsync a session-open marker BEFORE opening or configuring raw USB Exclusive.
     */
    fun markSessionOpen(dacKey: String, dacName: String, socModel: String) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val payload = JSONObject().apply {
                put("dacKey", dacKey.lowercase())
                put("dacName", dacName)
                put("socModel", socModel)
                put("kernelVersion", readKernelVersion())
                put("bootCount", readBootCount())
                put("bootId", readBootId())
                put("openedAtMs", nowMs())
            }.toString()
            writeFsync(markerFile, payload)
        }
    }

    /**
     * Clear the session marker on clean USB close / release / service destroy.
     */
    fun markSessionClosed() {
        runCatching {
            if (markerFile.exists()) {
                markerFile.delete()
            }
        }
    }

    /**
     * Inspects any leftover session marker on startup.
     * Only triggers a reboot block when boot_count or boot_id actually changed (real OS reboot).
     * Returns the newly recorded block if a reboot was detected, or null otherwise.
     */
    fun checkRebootBreakerOnStartup(): UsbExclusiveRebootBlock? {
        if (!markerFile.exists()) return null
        val raw = runCatching { markerFile.readText() }.getOrNull()
        markerFile.delete()
        if (raw.isNullOrBlank()) return null

        val obj = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        val savedBootCount = obj.optInt("bootCount", -1)
        val savedBootId = obj.optString("bootId").trim()
        val currentBootCount = readBootCount()
        val currentBootId = readBootId().trim()

        val bootCountChanged = savedBootCount >= 0 && currentBootCount >= 0 && currentBootCount != savedBootCount
        val bootIdChanged = savedBootId.isNotEmpty() && currentBootId.isNotEmpty() && currentBootId != savedBootId

        if (!bootCountChanged && !bootIdChanged) {
            // App crashed or was killed without a phone reboot; do not falsely block the DAC.
            return null
        }

        val dacKey = obj.optString("dacKey").trim().lowercase().ifEmpty { "unknown" }
        val dacName = obj.optString("dacName").trim().ifEmpty { "USB DAC ($dacKey)" }
        val socModel = obj.optString("socModel").trim().ifEmpty { "unknown" }
        val kernelVersion = obj.optString("kernelVersion").trim().ifEmpty { readKernelVersion() }

        val block = UsbExclusiveRebootBlock(
            dacKey = dacKey,
            dacName = dacName,
            socModel = socModel,
            kernelVersion = kernelVersion,
            blockedAtMs = nowMs(),
            reason = "Phone restarted while USB Exclusive was active on $dacName ($dacKey) with kernel $kernelVersion. Auto-disabled to prevent a reboot loop."
        )
        addBlock(block)
        lastTriggeredBlock = block
        return block
    }

    fun getRebootBlocks(): List<UsbExclusiveRebootBlock> {
        if (!blocksFile.exists()) return emptyList()
        val raw = runCatching { blocksFile.readText() }.getOrNull() ?: return emptyList()
        val arr = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<UsbExclusiveRebootBlock>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out += UsbExclusiveRebootBlock(
                dacKey = o.optString("dacKey"),
                dacName = o.optString("dacName"),
                socModel = o.optString("socModel"),
                kernelVersion = o.optString("kernelVersion"),
                blockedAtMs = o.optLong("blockedAtMs", 0L),
                reason = o.optString("reason")
            )
        }
        return out
    }

    fun findActiveBlock(dacKey: String?, socModel: String, kernelVersion: String = readKernelVersion()): UsbExclusiveRebootBlock? {
        val normalizedDac = dacKey?.trim()?.lowercase().orEmpty()
        return getRebootBlocks().firstOrNull { b ->
            b.socModel.equals(socModel, ignoreCase = true) &&
                b.kernelVersion == kernelVersion &&
                (normalizedDac.isEmpty() || b.dacKey == normalizedDac || b.dacKey == "unknown")
        }
    }

    fun clearAllRebootBlocks() {
        lastTriggeredBlock = null
        runCatching {
            if (blocksFile.exists()) blocksFile.delete()
        }
    }

    fun evaluateCompatibility(
        hostProfile: HostDeviceProfile,
        dacKey: String?,
        kernelVersion: String = readKernelVersion()
    ): Pair<UsbExclusiveCompatibilityTier, String> {
        val activeBlock = findActiveBlock(dacKey, hostProfile.socModel, kernelVersion)
        if (activeBlock != null) {
            return UsbExclusiveCompatibilityTier.REBOOT_BLOCKED to activeBlock.reason
        }

        val normalizedDac = dacKey?.trim()?.lowercase()
        val exactMatch = bundledRules.firstOrNull { rule ->
            (rule.socFamily == null || rule.socFamily == hostProfile.socFamily) &&
                (rule.dacKey == null || (normalizedDac != null && rule.dacKey.equals(normalizedDac, ignoreCase = true)))
        }
        if (exactMatch != null) {
            return exactMatch.tier to exactMatch.note
        }

        return if (hostProfile.socFamily == SocFamily.MEDIATEK) {
            UsbExclusiveCompatibilityTier.HIGH_RISK_MEDIATEK to
                "MediaTek USB host controllers can panic/restart during raw USB Exclusive rate switches. Extra confirmation required."
        } else {
            UsbExclusiveCompatibilityTier.EXPERIMENTAL_CAUTION to
                "Experimental direct USB path. Not yet verified on this exact phone + DAC combination."
        }
    }

    fun buildCompatibilityReport(
        appVersionName: String,
        appVersionCode: Int,
        hostProfile: HostDeviceProfile,
        dacName: String?,
        dacVidPid: String?,
        activeDriverLabel: String,
        bitPerfectStatusLabel: String,
        sampleRateSummary: String,
        firmwareFingerprint: String = Build.DISPLAY.orEmpty().ifBlank { Build.FINGERPRINT.orEmpty() }
    ): String {
        val kernel = readKernelVersion()
        val (tier, note) = evaluateCompatibility(hostProfile, dacVidPid, kernel)
        val blocks = getRebootBlocks()
        val breakerLine = if (blocks.isEmpty()) {
            "Clean (no reboot trips recorded)"
        } else {
            "Tripped (${blocks.size} blocked pair(s): ${blocks.joinToString { "${it.dacKey}@${it.kernelVersion}" }})"
        }
        return buildString {
            appendLine("### VinChord USB / Audio Compatibility Report")
            appendLine("- **App Version**: `$appVersionName` (Build `$appVersionCode`)")
            appendLine("- **Device**: `${hostProfile.manufacturer} ${hostProfile.model}` (Android API `${hostProfile.apiLevel}`, ABI `${hostProfile.primaryAbi}`)")
            appendLine("- **SoC**: `${hostProfile.socModel}` (`${hostProfile.socFamily.label}`)")
            appendLine("- **Kernel**: `$kernel`")
            appendLine("- **Firmware**: `$firmwareFingerprint`")
            appendLine("- **USB DAC**: `${dacName?.ifBlank { "None connected" } ?: "None connected"}` (`${dacVidPid ?: "n/a"}`)")
            appendLine("- **Active Driver**: `$activeDriverLabel`")
            appendLine("- **Output / Bit-Perfect Status**: `$bitPerfectStatusLabel` ($sampleRateSummary)")
            appendLine("- **Safety Tier**: `${tier.label}` — $note")
            appendLine("- **Reboot Breaker**: $breakerLine")
            appendLine("- **Result / Notes**: _<describe whether playback succeeded, glitched, or restarted>_")
        }.trimEnd()
    }

    private fun addBlock(block: UsbExclusiveRebootBlock) {
        runCatching {
            if (!storageDir.exists()) storageDir.mkdirs()
            val existing = getRebootBlocks().filterNot {
                it.dacKey == block.dacKey && it.socModel == block.socModel && it.kernelVersion == block.kernelVersion
            }
            val arr = JSONArray()
            (existing + block).forEach { b ->
                arr.put(
                    JSONObject().apply {
                        put("dacKey", b.dacKey)
                        put("dacName", b.dacName)
                        put("socModel", b.socModel)
                        put("kernelVersion", b.kernelVersion)
                        put("blockedAtMs", b.blockedAtMs)
                        put("reason", b.reason)
                    }
                )
            }
            writeFsync(blocksFile, arr.toString())
        }
    }

    private fun writeFsync(file: File, content: String) {
        FileOutputStream(file, false).use { fos ->
            fos.write(content.toByteArray(Charsets.UTF_8))
            fos.flush()
            fos.fd.sync()
        }
    }

    companion object {
        val DEFAULT_BUNDLED_RULES: List<UsbCompatibilityRule> = listOf(
            UsbCompatibilityRule(
                socFamily = SocFamily.MEDIATEK,
                dacKey = "3302:0d07",
                tier = UsbExclusiveCompatibilityTier.HIGH_RISK_MEDIATEK,
                note = "Known MediaTek + CX31993 USB dongle pair: use Android Hi-Res by default, or Fixed-Rate 96 kHz with Disable USB Audio Routing if testing Experimental Exclusive."
            ),
            UsbCompatibilityRule(
                socFamily = SocFamily.MEDIATEK,
                dacKey = null,
                tier = UsbExclusiveCompatibilityTier.HIGH_RISK_MEDIATEK,
                note = "MediaTek USB host controllers can panic/restart during raw USB Exclusive rate switches. Android Hi-Res is recommended."
            )
        )

        private fun readSystemBootId(): String = runCatching {
            File("/proc/sys/kernel/random/boot_id").takeIf { it.canRead() }?.readText()?.trim().orEmpty()
        }.getOrDefault("")

        private fun readSystemKernelVersion(): String = runCatching {
            Os.uname().release.orEmpty().ifBlank { System.getProperty("os.version").orEmpty() }
        }.getOrElse {
            System.getProperty("os.version").orEmpty().ifBlank { "unknown" }
        }
    }
}
