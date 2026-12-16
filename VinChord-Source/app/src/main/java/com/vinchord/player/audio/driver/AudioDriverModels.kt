package com.vinchord.player.audio.driver

import android.content.Context
import com.vinchord.player.audio.pcm.DitherMode
import com.vinchord.player.audio.pcm.SrcQuality
import com.vinchord.player.playback.AudioRouteKind

enum class AudioOutputDriver(
    val id: String,
    val label: String,
    val subtitle: String,
    val supports64BitPipeline: Boolean,
    val supportsFollowTrackRate: Boolean,
    val supportsBitPerfect: Boolean,
    val requiresUsbRoute: Boolean,
    val isHighRiskNative: Boolean
) {
    USB_EXCLUSIVE(
        id = "usb_exclusive",
        label = "USB Exclusive (Experimental)",
        subtitle = "Experimental direct USB Host (UAC1/UAC2) bit-perfect attempt where supported",
        supports64BitPipeline = true,
        supportsFollowTrackRate = true,
        supportsBitPerfect = true,
        requiresUsbRoute = true,
        isHighRiskNative = true
    ),
    AAUDIO(
        id = "aaudio",
        label = "AAudio",
        subtitle = "Native C++ Oboe / AAudio low-latency path",
        supports64BitPipeline = true,
        supportsFollowTrackRate = true,
        supportsBitPerfect = false,
        requiresUsbRoute = false,
        isHighRiskNative = true
    ),
    HI_RES(
        id = "hi_res",
        label = "Hi-Res",
        subtitle = "Android 14+ preferred mixer & 24/32-bit PCM output",
        supports64BitPipeline = true,
        supportsFollowTrackRate = true,
        supportsBitPerfect = true,
        requiresUsbRoute = false,
        isHighRiskNative = false
    ),
    AUDIO_TRACK(
        id = "audio_track",
        label = "AudioTrack",
        subtitle = "Standard Android Media3 output (universal fallback)",
        supports64BitPipeline = true,
        supportsFollowTrackRate = false,
        supportsBitPerfect = false,
        requiresUsbRoute = false,
        isHighRiskNative = false
    ),
    OPENSL_ES(
        id = "opensl_es",
        label = "OpenSL ES",
        subtitle = "Legacy native Oboe fallback for older or quirky HALs",
        supports64BitPipeline = true,
        supportsFollowTrackRate = false,
        supportsBitPerfect = false,
        requiresUsbRoute = false,
        isHighRiskNative = false
    );

    companion object {
        val FALLBACK_LADDER: List<AudioOutputDriver> = listOf(
            USB_EXCLUSIVE,
            AAUDIO,
            HI_RES,
            AUDIO_TRACK,
            OPENSL_ES
        )

        fun fromId(id: String?): AudioOutputDriver? =
            entries.firstOrNull { it.id == id }

        fun nextSafeFallback(failed: AudioOutputDriver, isUsbRoute: Boolean): AudioOutputDriver {
            val idx = FALLBACK_LADDER.indexOf(failed)
            val remaining = if (idx >= 0 && idx + 1 < FALLBACK_LADDER.size) {
                FALLBACK_LADDER.subList(idx + 1, FALLBACK_LADDER.size)
            } else {
                listOf(AUDIO_TRACK)
            }
            return remaining.firstOrNull { !it.requiresUsbRoute || isUsbRoute } ?: AUDIO_TRACK
        }

        fun defaultForRoute(route: AudioRouteKind): AudioOutputDriver = when (route) {
            AudioRouteKind.USB_DAC -> HI_RES
            AudioRouteKind.WIRED_HEADSET, AudioRouteKind.LINE_OUT -> HI_RES
            AudioRouteKind.BLUETOOTH, AudioRouteKind.BUILTIN_SPEAKER,
            AudioRouteKind.OTHER, AudioRouteKind.UNKNOWN -> AUDIO_TRACK
        }
    }
}

enum class DriverSampleRateMode(val label: String) {
    FOLLOW_TRACK("Follow Track"),
    AUTO("Auto"),
    FIXED("Fixed")
}

enum class DriverSampleFormat(val label: String, val bits: Int) {
    AUTO("Auto", 0),
    PCM_16("16-bit", 16),
    PCM_24("24-bit", 24),
    PCM_32("32-bit", 32),
    FLOAT_32("Float32", 32)
}

enum class TriStateOption(val label: String) {
    AUTO("Auto"),
    ENABLE("Enable"),
    DISABLE("Disable")
}

enum class DriverVolumeType(val label: String) {
    AUTO_HARDWARE("Auto / Hardware"),
    SOFTWARE("Software")
}

enum class DsdOutputMode(val label: String) {
    AUTO_DOP_OR_PCM("Auto (DoP / 64-bit PCM)"),
    DOP_PREFERRED("DoP v1.1 Preferred"),
    PCM_64BIT("64-bit DSD-to-PCM")
}

data class AudioDriverProfile(
    val driver: AudioOutputDriver,
    val sampleRateMode: DriverSampleRateMode = DriverSampleRateMode.FOLLOW_TRACK,
    val fixedSampleRateHz: Int = 48_000,
    val allowedSampleRatesHz: Set<Int> = DEFAULT_ALLOWED_RATES,
    val baseRateSyncScaling: Boolean = true,
    val sampleFormat: DriverSampleFormat = DriverSampleFormat.AUTO,
    val pipeline64Bit: TriStateOption = TriStateOption.AUTO,
    val bitPerfectMode: TriStateOption = TriStateOption.AUTO,
    val bufferMs: Int = 50,
    val noEqTone: Boolean = false,
    val noHeadroomReduction: Boolean = false,
    // USB Exclusive specific options
    val volumeType: DriverVolumeType = DriverVolumeType.AUTO_HARDWARE,
    val syncHardwareVolume: Boolean = true,
    val restoreHardwareVolumeOnRelease: Boolean = false,
    val reconfigDelayMs: Int = 0,
    val releaseUsbWhilePaused: Boolean = false,
    val usbStartupWarmup: Boolean = false,
    val usbFormatChangeWarmup: Boolean = false,
    val usbSampleRateQuirk: Boolean = false,
    // IEM & USB precision volume + hearing-safety startup cap
    val fineVolumeEnabled: Boolean = false,
    val fineVolumePercent: Int = 35,
    val safeStartupCapEnabled: Boolean = true,
    val safeStartupCapPercent: Int = 40,
    // Native DSD / DoP playback options
    val dsdOutputMode: DsdOutputMode = DsdOutputMode.AUTO_DOP_OR_PCM,
    val dsdSacdGain6Db: Boolean = true,
    // Studio DSP dither & polyphase resampler filter quality
    val ditherMode: DitherMode = DitherMode.TPDF,
    val resamplerQuality: SrcQuality = SrcQuality.HIGH
) {
    fun supportedFormats(): List<DriverSampleFormat> = when (driver) {
        AudioOutputDriver.OPENSL_ES -> listOf(
            DriverSampleFormat.AUTO,
            DriverSampleFormat.PCM_16,
            DriverSampleFormat.FLOAT_32
        )
        else -> DriverSampleFormat.entries
    }

    companion object {
        val STANDARD_RATES: List<Int> = listOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000)
        val DEFAULT_ALLOWED_RATES: Set<Int> = setOf(44_100, 48_000, 88_200, 96_000, 176_400, 192_000)
        val BUFFER_PRESETS_MS: List<Int> = listOf(20, 50, 100, 200)

        fun defaultFor(driver: AudioOutputDriver): AudioDriverProfile = when (driver) {
            AudioOutputDriver.USB_EXCLUSIVE -> AudioDriverProfile(
                driver = driver,
                sampleRateMode = DriverSampleRateMode.FOLLOW_TRACK,
                sampleFormat = DriverSampleFormat.AUTO,
                pipeline64Bit = TriStateOption.AUTO,
                bitPerfectMode = TriStateOption.AUTO,
                bufferMs = 50
            )
            AudioOutputDriver.AAUDIO -> AudioDriverProfile(
                driver = driver,
                sampleRateMode = DriverSampleRateMode.FOLLOW_TRACK,
                sampleFormat = DriverSampleFormat.AUTO,
                bufferMs = 50
            )
            AudioOutputDriver.HI_RES -> AudioDriverProfile(
                driver = driver,
                sampleRateMode = DriverSampleRateMode.FOLLOW_TRACK,
                sampleFormat = DriverSampleFormat.AUTO,
                bufferMs = 50
            )
            AudioOutputDriver.AUDIO_TRACK -> AudioDriverProfile(
                driver = driver,
                sampleRateMode = DriverSampleRateMode.AUTO,
                sampleFormat = DriverSampleFormat.AUTO,
                bufferMs = 50
            )
            AudioOutputDriver.OPENSL_ES -> AudioDriverProfile(
                driver = driver,
                sampleRateMode = DriverSampleRateMode.AUTO,
                sampleFormat = DriverSampleFormat.AUTO,
                bufferMs = 50
            )
        }
    }
}

/**
 * Pure-Kotlin serializer for AudioDriverProfile so DataStore persistence and JVM unit tests
 * work identically with zero external JSON dependencies.
 */
object AudioDriverProfileCodec {

    fun encode(p: AudioDriverProfile): String = listOf(
        "d=${p.driver.id}",
        "srm=${p.sampleRateMode.name}",
        "fsr=${p.fixedSampleRateHz}",
        "asr=${p.allowedSampleRatesHz.sorted().joinToString("|")}",
        "brs=${p.baseRateSyncScaling}",
        "sf=${p.sampleFormat.name}",
        "p64=${p.pipeline64Bit.name}",
        "bp=${p.bitPerfectMode.name}",
        "buf=${p.bufferMs}",
        "neq=${p.noEqTone}",
        "nhr=${p.noHeadroomReduction}",
        "vt=${p.volumeType.name}",
        "shv=${p.syncHardwareVolume}",
        "rhv=${p.restoreHardwareVolumeOnRelease}",
        "rcd=${p.reconfigDelayMs}",
        "rup=${p.releaseUsbWhilePaused}",
        "usw=${p.usbStartupWarmup}",
        "ufw=${p.usbFormatChangeWarmup}",
        "usq=${p.usbSampleRateQuirk}",
        "fv=${p.fineVolumeEnabled}",
        "fvp=${p.fineVolumePercent.coerceIn(0, 100)}",
        "ssc=${p.safeStartupCapEnabled}",
        "sscp=${p.safeStartupCapPercent.coerceIn(15, 80)}",
        "dsdm=${p.dsdOutputMode.name}",
        "dsdg=${p.dsdSacdGain6Db}",
        "dith=${p.ditherMode.name}",
        "srcq=${p.resamplerQuality.name}"
    ).joinToString(";")

    fun decode(raw: String?, fallbackDriver: AudioOutputDriver): AudioDriverProfile {
        val base = AudioDriverProfile.defaultFor(fallbackDriver)
        if (raw.isNullOrBlank()) return base
        val map = raw.split(";").mapNotNull { token ->
            val idx = token.indexOf('=')
            if (idx > 0) token.substring(0, idx) to token.substring(idx + 1) else null
        }.toMap()

        val driver = AudioOutputDriver.fromId(map["d"]) ?: fallbackDriver
        val allowed = map["asr"]?.split("|")?.mapNotNull { it.toIntOrNull() }?.toSet()
            ?.ifEmpty { base.allowedSampleRatesHz } ?: base.allowedSampleRatesHz

        return base.copy(
            driver = driver,
            sampleRateMode = map["srm"]?.let { runCatching { DriverSampleRateMode.valueOf(it) }.getOrNull() } ?: base.sampleRateMode,
            fixedSampleRateHz = map["fsr"]?.toIntOrNull()?.coerceIn(44_100, 384_000) ?: base.fixedSampleRateHz,
            allowedSampleRatesHz = allowed,
            baseRateSyncScaling = map["brs"]?.toBooleanStrictOrNull() ?: base.baseRateSyncScaling,
            sampleFormat = map["sf"]?.let { runCatching { DriverSampleFormat.valueOf(it) }.getOrNull() } ?: base.sampleFormat,
            pipeline64Bit = map["p64"]?.let { runCatching { TriStateOption.valueOf(it) }.getOrNull() } ?: base.pipeline64Bit,
            bitPerfectMode = map["bp"]?.let { runCatching { TriStateOption.valueOf(it) }.getOrNull() } ?: base.bitPerfectMode,
            bufferMs = map["buf"]?.toIntOrNull()?.coerceIn(20, 200) ?: base.bufferMs,
            noEqTone = map["neq"]?.toBooleanStrictOrNull() ?: base.noEqTone,
            noHeadroomReduction = map["nhr"]?.toBooleanStrictOrNull() ?: base.noHeadroomReduction,
            volumeType = map["vt"]?.let { runCatching { DriverVolumeType.valueOf(it) }.getOrNull() } ?: base.volumeType,
            syncHardwareVolume = map["shv"]?.toBooleanStrictOrNull() ?: base.syncHardwareVolume,
            restoreHardwareVolumeOnRelease = map["rhv"]?.toBooleanStrictOrNull() ?: base.restoreHardwareVolumeOnRelease,
            reconfigDelayMs = map["rcd"]?.toIntOrNull()?.coerceIn(0, 500) ?: base.reconfigDelayMs,
            releaseUsbWhilePaused = map["rup"]?.toBooleanStrictOrNull() ?: base.releaseUsbWhilePaused,
            usbStartupWarmup = map["usw"]?.toBooleanStrictOrNull() ?: base.usbStartupWarmup,
            usbFormatChangeWarmup = map["ufw"]?.toBooleanStrictOrNull() ?: base.usbFormatChangeWarmup,
            usbSampleRateQuirk = map["usq"]?.toBooleanStrictOrNull() ?: base.usbSampleRateQuirk,
            fineVolumeEnabled = map["fv"]?.toBooleanStrictOrNull() ?: base.fineVolumeEnabled,
            fineVolumePercent = map["fvp"]?.toIntOrNull()?.coerceIn(0, 100) ?: base.fineVolumePercent,
            safeStartupCapEnabled = map["ssc"]?.toBooleanStrictOrNull() ?: base.safeStartupCapEnabled,
            safeStartupCapPercent = map["sscp"]?.toIntOrNull()?.coerceIn(15, 80) ?: base.safeStartupCapPercent,
            dsdOutputMode = map["dsdm"]?.let { runCatching { DsdOutputMode.valueOf(it) }.getOrNull() } ?: base.dsdOutputMode,
            dsdSacdGain6Db = map["dsdg"]?.toBooleanStrictOrNull() ?: base.dsdSacdGain6Db,
            ditherMode = map["dith"]?.let { runCatching { DitherMode.valueOf(it) }.getOrNull() } ?: base.ditherMode,
            resamplerQuality = map["srcq"]?.let { runCatching { SrcQuality.valueOf(it) }.getOrNull() } ?: base.resamplerQuality
        )
    }
}

data class DriverFallbackEvent(
    val failedDriver: AudioOutputDriver,
    val fallbackDriver: AudioOutputDriver,
    val reason: String,
    val isUsbRoute: Boolean = false
)

/**
 * Synchronous crash/restart watchdog for high-risk native audio drivers.
 */
class AudioDriverWatchdog(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun markStartAttempt(driver: AudioOutputDriver, isUsbRoute: Boolean) {
        if (!driver.isHighRiskNative) return
        prefs.edit()
            .putString(KEY_PENDING_DRIVER, driver.id)
            .putBoolean(KEY_PENDING_USB, isUsbRoute)
            .commit()
    }

    fun markStable() {
        if (prefs.contains(KEY_PENDING_DRIVER)) {
            prefs.edit()
                .remove(KEY_PENDING_DRIVER)
                .remove(KEY_PENDING_USB)
                .commit()
        }
    }

    fun consumeCrashFallbackIfAny(): DriverFallbackEvent? {
        val pendingId = prefs.getString(KEY_PENDING_DRIVER, null) ?: return null
        val wasUsb = prefs.getBoolean(KEY_PENDING_USB, false)
        prefs.edit()
            .remove(KEY_PENDING_DRIVER)
            .remove(KEY_PENDING_USB)
            .commit()

        val failed = AudioOutputDriver.fromId(pendingId) ?: return null
        val safe = AudioOutputDriver.nextSafeFallback(failed, isUsbRoute = wasUsb)
        return DriverFallbackEvent(
            failedDriver = failed,
            fallbackDriver = safe,
            reason = "${failed.label} did not finish starting before the last crash or restart — switched safely to ${safe.label}.",
            isUsbRoute = wasUsb
        )
    }

    companion object {
        private const val PREFS_NAME = "vinchord_driver_watchdog"
        private const val KEY_PENDING_DRIVER = "pending_driver_id"
        private const val KEY_PENDING_USB = "pending_driver_usb"
    }
}


data class UsbVolumeDecision(
    val effectivePercent: Int,
    val capApplied: Boolean,
    val isFineMode: Boolean,
    val estimatedAttenuationDb: Float
) {
    fun formatDbLabel(): String = when {
        effectivePercent <= 0 -> "Muted"
        effectivePercent >= 100 -> "0.0 dB (Unity)"
        else -> String.format("%.1f dB", estimatedAttenuationDb)
    }
}

/**
 * Pure deterministic volume resolver for USB Exclusive DAC playback.
 * Enforces safe startup volume cap on new USB sessions and 100-step fine volume mode for sensitive IEMs.
 */
object UsbVolumePolicy {
    fun resolveTargetVolumePercent(
        systemPercent: Int,
        profile: AudioDriverProfile,
        isSessionStart: Boolean
    ): UsbVolumeDecision {
        val rawPct = if (profile.fineVolumeEnabled) {
            profile.fineVolumePercent.coerceIn(0, 100)
        } else {
            systemPercent.coerceIn(0, 100)
        }
        val capCeiling = profile.safeStartupCapPercent.coerceIn(15, 80)
        val shouldCap = isSessionStart && profile.safeStartupCapEnabled && rawPct > capCeiling
        val effective = if (shouldCap) capCeiling else rawPct
        val estDb = if (effective <= 0) -60f else if (effective >= 100) 0f else (effective - 100) * 0.45f
        return UsbVolumeDecision(
            effectivePercent = effective,
            capApplied = shouldCap,
            isFineMode = profile.fineVolumeEnabled,
            estimatedAttenuationDb = estDb
        )
    }
}
