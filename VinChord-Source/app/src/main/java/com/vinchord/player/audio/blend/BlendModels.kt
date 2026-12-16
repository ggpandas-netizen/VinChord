package com.vinchord.player.audio.blend

import com.vinchord.player.audio.driver.AudioOutputDriver
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class TransitionStyle(val label: String, val subtitle: String) {
    CROSSFADE("Equal-Power Crossfade", "Clean zero-break overlap between tracks"),
    DJ_SEAMLESS_BLEND(
        "BeatWeave AutoMix",
        "Neural beat & bar-aligned mixing with 64-bit LR4 bass swap"
    )
}

enum class AutoMixPlannerEngine(val label: String, val subtitle: String) {
    SPOTIFY_MIX("Spotify Mix Engine", "8–16 bar downbeat-locked blends with Cytomic HP/LP filter sweeps"),
    BEATWEAVE_CLASSIC("BeatWeave Classic", "Compact 4–8 bar neural beat blends using BeatWeave's built-in planner")
}

enum class DjMixMode(val label: String, val subtitle: String) {
    AUTO_SMART("Auto Smart", "Bar-aligned neural blend when compatible, clean crossfade otherwise"),
    CLUB_BASS_SWAP("8-Bar Bass Swap", "Extended 8-bar BeatWeave blend with LR4 bass swap"),
    ECHO_OUT_DROP("Quick 4-Bar", "Tight 4-bar BeatWeave bar-locked blend"),
    FILTER_SWEEP_DROP("Quick 4-Bar", "Tight 4-bar BeatWeave bar-locked blend"),
    HARMONIC_SMOOTH("Smooth Crossfade", "Pure equal-power crossfade without tempo warp"),
    VOCAL_SAFE_HANDOFF("Auto Smart", "Bar-aligned neural blend when compatible, clean crossfade otherwise")
}

enum class FadeCurve(val label: String) {
    EQUAL_POWER("Equal power"),
    SUBTLE_HOLD("Subtle hold"),
    GENTLE_EASE("Gentle ease"),
    SMOOTH_S_CURVE("Smooth S-curve");

    /** Returns (outgoingGain, incomingGain) in [0f, 1f] for normalized progress t in [0f, 1f]. */
    fun evaluate(tRaw: Float): Pair<Float, Float> {
        val t = tRaw.coerceIn(0f, 1f)
        return when (this) {
            EQUAL_POWER -> {
                val theta = t * PI / 2.0
                Pair(cos(theta).toFloat(), sin(theta).toFloat())
            }
            SUBTLE_HOLD -> {
                val outG = sqrt((1.0 - t.toDouble().pow(1.85)).coerceIn(0.0, 1.0)).toFloat()
                val inG = sqrt((1.0 - (1.0 - t.toDouble()).pow(1.85)).coerceIn(0.0, 1.0)).toFloat()
                Pair(outG, inG)
            }
            GENTLE_EASE -> {
                val outG = (1f - t * t).coerceIn(0f, 1f)
                val inG = (1f - (1f - t) * (1f - t)).coerceIn(0f, 1f)
                Pair(outG, inG)
            }
            SMOOTH_S_CURVE -> {
                val inG = (0.5 * (1.0 - cos(PI * t))).toFloat().coerceIn(0f, 1f)
                val outG = (0.5 * (1.0 + cos(PI * t))).toFloat().coerceIn(0f, 1f)
                Pair(outG, inG)
            }
        }
    }
}

enum class CollectionTransitionOverride(val label: String) {
    FOLLOW_GLOBAL("Follow Global"),
    FORCE_BLEND("Force Crossfade / Blend"),
    ALWAYS_GAPLESS("Always Gapless")
}

data class BlendSettings(
    val enabled: Boolean = false,
    val style: TransitionStyle = TransitionStyle.DJ_SEAMLESS_BLEND,
    val fadeCurve: FadeCurve = FadeCurve.EQUAL_POWER,
    val durationMs: Int = 6_000,
    val crossfadeOnManualSkip: Boolean = true,
    val crossfadeOnAutoAdvance: Boolean = true,
    val sessionControlLongPressShuffle: Boolean = true,
    val keepSequentialAlbumGapless: Boolean = true,
    val bassSwapEnabled: Boolean = true,
    val loudnessMatchEnabled: Boolean = true,
    val leadingSilenceSkipEnabled: Boolean = false,
    val leadingSilenceThresholdDb: Int = -48,
    val sleepTimerFadeEnabled: Boolean = true,
    val sleepTimerFadeSec: Int = 30,
    val phraseVocalIntelligence: Boolean = true,
    val tempoMatchEnabled: Boolean = true,
    val djMixMode: DjMixMode = DjMixMode.AUTO_SMART,
    val plannerEngine: AutoMixPlannerEngine = AutoMixPlannerEngine.SPOTIFY_MIX
) {
    fun durationLabel(): String = when (durationMs) {
        750 -> "750 ms"
        1_000 -> "1 second"
        else -> "${durationMs / 1000} seconds"
    }

    companion object {
        val DURATION_OPTIONS_MS = listOf(
            1_000, 2_000, 3_000, 4_000, 5_000,
            6_000, 8_000, 10_000, 12_000
        )
        val SLEEP_FADE_OPTIONS_SEC = listOf(0, 15, 30, 60)
    }
}

enum class PlannedTransitionKind {
    BYPASS_BIT_PERFECT,
    GAPLESS_ALBUM,
    BEATWEAVE_BAR_BLEND,
    EQUAL_POWER_CROSSFADE
}

data class AutoMixPlan(
    val kind: PlannedTransitionKind,
    val outgoingCueMs: Long = 0L,
    val incomingCueMs: Long = 0L,
    val fadeDurationMs: Int = 0,
    val tempoRatio: Float = 1.0f,
    val loudnessGainLinear: Float = 1.0f,
    val useBassSwap: Boolean = false,
    val preset: MixPresetId = MixPresetId.SIMPLE_FADE,
    val badgeLabel: String = "",
    val reason: String = ""
)

data class AutoMixTrackSummary(
    val trackId: Long,
    val bpm: Double = 0.0,
    val keyLabel: String = "",
    val loudnessDb: Double = -14.0,
    val beatCount: Int = 0,
    val barCount: Int = 0
)

data class BlendVisualState(
    val isBlending: Boolean = false,
    val isDjAutoMix: Boolean = false,
    val progress: Float = 0f,
    val label: String = ""
)

data class PlaylistMixProgress(
    val completed: Int = 0,
    val total: Int = 0,
    val currentTitle: String = "",
    val lastBpm: Int = 0,
    val lastKey: String = ""
)

data class PlaylistPartyMixResult(
    val orderedTracks: List<com.vinchord.player.data.local.TrackEntity>,
    val beatMatchedTransitions: Int,
    val totalTransitions: Int
)

/**
 * Strict architectural isolation gate: ensures AutoMix and Crossfade NEVER touch
 * Bit-Perfect or USB Exclusive playback paths.
 */
object BlendEligibility {
    fun isDriverSupported(driver: AudioOutputDriver): Boolean = when (driver) {
        AudioOutputDriver.USB_EXCLUSIVE -> false
        AudioOutputDriver.AAUDIO,
        AudioOutputDriver.HI_RES,
        AudioOutputDriver.AUDIO_TRACK,
        AudioOutputDriver.OPENSL_ES -> true
    }

    fun isBlendAllowed(
        driver: AudioOutputDriver,
        isBitPerfectActive: Boolean,
        isUsbExclusiveActive: Boolean
    ): Boolean {
        if (isBitPerfectActive || isUsbExclusiveActive) return false
        return isDriverSupported(driver)
    }
}

object BlendSettingsCodec {
    fun encode(s: BlendSettings): String = listOf(
        if (s.enabled) "1" else "0",
        s.style.name,
        s.fadeCurve.name,
        s.durationMs.toString(),
        if (s.crossfadeOnManualSkip) "1" else "0",
        if (s.crossfadeOnAutoAdvance) "1" else "0",
        if (s.sessionControlLongPressShuffle) "1" else "0",
        if (s.keepSequentialAlbumGapless) "1" else "0",
        if (s.bassSwapEnabled) "1" else "0",
        if (s.loudnessMatchEnabled) "1" else "0",
        if (s.leadingSilenceSkipEnabled) "1" else "0",
        s.leadingSilenceThresholdDb.toString(),
        if (s.sleepTimerFadeEnabled) "1" else "0",
        s.sleepTimerFadeSec.toString(),
        if (s.phraseVocalIntelligence) "1" else "0",
        if (s.tempoMatchEnabled) "1" else "0",
        s.djMixMode.name,
        s.plannerEngine.name
    ).joinToString("|")

    fun decode(raw: String?): BlendSettings {
        if (raw.isNullOrBlank()) return BlendSettings()
        val p = raw.split("|")
        if (p.size < 14) return BlendSettings()
        return runCatching {
            BlendSettings(
                enabled = p[0] == "1",
                style = runCatching { TransitionStyle.valueOf(p[1]) }.getOrDefault(TransitionStyle.DJ_SEAMLESS_BLEND),
                fadeCurve = runCatching { FadeCurve.valueOf(p[2]) }.getOrDefault(FadeCurve.EQUAL_POWER),
                durationMs = p[3].toInt().coerceIn(750, 12_000),
                crossfadeOnManualSkip = p[4] == "1",
                crossfadeOnAutoAdvance = p[5] == "1",
                sessionControlLongPressShuffle = p[6] == "1",
                keepSequentialAlbumGapless = p[7] == "1",
                bassSwapEnabled = p[8] == "1",
                loudnessMatchEnabled = p[9] == "1",
                leadingSilenceSkipEnabled = p[10] == "1",
                leadingSilenceThresholdDb = p[11].toInt().coerceIn(-60, -30),
                sleepTimerFadeEnabled = p[12] == "1",
                sleepTimerFadeSec = p[13].toInt().coerceIn(0, 120),
                phraseVocalIntelligence = if (p.size > 14) p[14] == "1" else true,
                tempoMatchEnabled = if (p.size > 15) p[15] == "1" else true,
                djMixMode = if (p.size > 16) runCatching { DjMixMode.valueOf(p[16]) }.getOrDefault(DjMixMode.AUTO_SMART) else DjMixMode.AUTO_SMART,
                plannerEngine = if (p.size > 17) runCatching { AutoMixPlannerEngine.valueOf(p[17]) }.getOrDefault(AutoMixPlannerEngine.SPOTIFY_MIX) else AutoMixPlannerEngine.SPOTIFY_MIX
            )
        }.getOrDefault(BlendSettings())
    }
}
