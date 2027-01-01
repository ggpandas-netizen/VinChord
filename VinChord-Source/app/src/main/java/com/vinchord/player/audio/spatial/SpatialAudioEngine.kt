package com.vinchord.player.audio.spatial

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.MediaCodecList
import android.media.Spatializer
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable

/**
 * Verified multichannel / spatial audio format classification.
 * Uses strictly neutral, trademark-safe labels (zero external brand logos or marks).
 */
enum class SpatialFormatKind(
    val badgeLabel: String,
    val detailLabel: String,
    val isObjectSpatial: Boolean
) {
    NONE(badgeLabel = "", detailLabel = "Stereo / Standard PCM", isObjectSpatial = false),
    EAC3_JOC(badgeLabel = "SPATIAL · JOC", detailLabel = "E-AC-3 JOC (Object Spatial)", isObjectSpatial = true),
    AC4(badgeLabel = "SPATIAL · AC-4", detailLabel = "AC-4 (Immersive Spatial)", isObjectSpatial = true),
    EAC3(badgeLabel = "E-AC-3", detailLabel = "E-AC-3 Multichannel Surround", isObjectSpatial = false),
    AC3(badgeLabel = "AC-3", detailLabel = "AC-3 Surround", isObjectSpatial = false),
    TRUEHD(badgeLabel = "TRUEHD", detailLabel = "TrueHD Lossless Surround", isObjectSpatial = false);

    val isSpatialOrSurround: Boolean get() = this != NONE
}

@Immutable
data class SpatialCapabilitySnapshot(
    val deviceSupported: Boolean = false,
    val spatializerAvailable: Boolean = false,
    val spatializerEnabledInSystem: Boolean = false,
    val headTrackerAvailable: Boolean = false,
    val canSpatializeCurrentRoute: Boolean = false,
    val supportedCodecs: Set<SpatialFormatKind> = emptySet(),
    val summaryLabel: String = "Checking device spatial capabilities…",
    val codecSummary: String = "None detected"
) {
    val canBypassForSpatial: Boolean
        get() = deviceSupported && (spatializerAvailable || supportedCodecs.isNotEmpty())
}

/**
 * Hardware & OS capability probe for Android Spatializer (API 32+) and OEM multichannel/spatial decoders
 * (E-AC-3 JOC, AC-4, E-AC-3, AC-3, TrueHD). Zero hidden APIs, minSdk 29 safe.
 */
object SpatialCapabilityProbe {

    @Volatile
    private var cachedCodecs: Set<SpatialFormatKind>? = null

    @Volatile
    private var cachedSnapshot: SpatialCapabilitySnapshot? = null

    @Volatile
    private var cachedSnapshotAtMs: Long = 0L

    private const val SNAPSHOT_CACHE_TTL_MS = 4_000L

    fun invalidateCache() {
        cachedSnapshot = null
        cachedSnapshotAtMs = 0L
    }

    fun probe(context: Context, forceRefresh: Boolean = false): SpatialCapabilitySnapshot {
        val nowMs = android.os.SystemClock.elapsedRealtime()
        val existing = cachedSnapshot
        if (!forceRefresh && existing != null && (nowMs - cachedSnapshotAtMs) < SNAPSHOT_CACHE_TTL_MS) {
            return existing
        }
        val codecs = probeHardwareCodecs()
        var spatializerAvailable = false
        var spatializerEnabled = false
        var headTrackerAvailable = false
        var canSpatializeRoute = false
        var immersiveSupported = false

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S_V2) {
            val am = context.applicationContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            if (am != null) {
                val info = probeSpatializerApi32(am)
                immersiveSupported = info.immersiveSupported
                spatializerAvailable = info.available
                spatializerEnabled = info.enabled
                headTrackerAvailable = info.headTrackerAvailable
                canSpatializeRoute = info.canSpatializeRoute
            }
        }

        val hasObjectDecoder = codecs.contains(SpatialFormatKind.EAC3_JOC) || codecs.contains(SpatialFormatKind.AC4)
        val deviceSupported = immersiveSupported || hasObjectDecoder

        val codecSummary = if (codecs.isEmpty()) {
            "No spatial hardware decoders reported"
        } else {
            listOf(
                SpatialFormatKind.EAC3_JOC,
                SpatialFormatKind.AC4,
                SpatialFormatKind.TRUEHD,
                SpatialFormatKind.EAC3,
                SpatialFormatKind.AC3
            ).filter { codecs.contains(it) }.joinToString(" · ") { it.badgeLabel }
        }

        val summaryLabel = when {
            !deviceSupported -> "Not supported on this device"
            spatializerAvailable && spatializerEnabled && canSpatializeRoute ->
                "Supported · Spatializer active on current output"
            spatializerAvailable && spatializerEnabled ->
                "Supported · Spatializer ready (connect compatible headphones)"
            spatializerAvailable ->
                "Supported · Hardware ready (enable Spatial Audio in Android Sound settings for head-tracked binaural)"
            hasObjectDecoder ->
                "Supported · Hardware spatial codec decoder detected"
            else -> "Not supported on this device"
        }

        return SpatialCapabilitySnapshot(
            deviceSupported = deviceSupported,
            spatializerAvailable = spatializerAvailable,
            spatializerEnabledInSystem = spatializerEnabled,
            headTrackerAvailable = headTrackerAvailable,
            canSpatializeCurrentRoute = canSpatializeRoute,
            supportedCodecs = codecs,
            summaryLabel = summaryLabel,
            codecSummary = codecSummary
        ).also {
            cachedSnapshot = it
            cachedSnapshotAtMs = nowMs
        }
    }

    private data class SpatializerInfo(
        val immersiveSupported: Boolean,
        val available: Boolean,
        val enabled: Boolean,
        val headTrackerAvailable: Boolean,
        val canSpatializeRoute: Boolean
    )

    @RequiresApi(Build.VERSION_CODES.S_V2)
    private fun probeSpatializerApi32(audioManager: AudioManager): SpatializerInfo {
        return runCatching {
            val sp = audioManager.spatializer
            val level = sp.immersiveAudioLevel
            val immersive = level != Spatializer.SPATIALIZER_IMMERSIVE_LEVEL_NONE
            val available = sp.isAvailable
            val enabled = sp.isEnabled
            val headTracker = sp.isHeadTrackerAvailable
            val canSpatialize = if (immersive && available) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val fmt = AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(48_000)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_5POINT1)
                    .build()
                sp.canBeSpatialized(attrs, fmt)
            } else {
                false
            }
            SpatializerInfo(
                immersiveSupported = immersive,
                available = available,
                enabled = enabled,
                headTrackerAvailable = headTracker,
                canSpatializeRoute = canSpatialize
            )
        }.getOrElse {
            SpatializerInfo(false, false, false, false, false)
        }
    }

    private fun probeHardwareCodecs(): Set<SpatialFormatKind> {
        cachedCodecs?.let { return it }
        val found = linkedSetOf<SpatialFormatKind>()
        runCatching {
            val list = MediaCodecList(MediaCodecList.ALL_CODECS)
            for (info in list.codecInfos) {
                if (info.isEncoder) continue
                for (type in info.supportedTypes) {
                    when (type.lowercase()) {
                        "audio/eac3-joc" -> found.add(SpatialFormatKind.EAC3_JOC)
                        "audio/ac4" -> found.add(SpatialFormatKind.AC4)
                        "audio/eac3" -> found.add(SpatialFormatKind.EAC3)
                        "audio/ac3" -> found.add(SpatialFormatKind.AC3)
                        "audio/true-hd", "audio/truehd" -> found.add(SpatialFormatKind.TRUEHD)
                    }
                }
            }
        }
        cachedCodecs = found
        return found
    }
}

/**
 * Two-stage verified spatial track detector:
 * Stage 1: Fast track metadata / container / codec hint check.
 * Stage 2: Authoritative Media3 Format MIME + RFC 6381 codecs string probe.
 */
object SpatialAudioDetector {

    fun detectFromMedia3Format(
        sampleMimeType: String?,
        codecs: String?,
        channelCount: Int = 0
    ): SpatialFormatKind {
        val mime = sampleMimeType?.trim()?.lowercase().orEmpty()
        val codecStr = codecs?.trim()?.lowercase().orEmpty()

        return when {
            mime == "audio/eac3-joc" || codecStr.contains("ec+3") || codecStr.contains("joc") ->
                SpatialFormatKind.EAC3_JOC
            mime == "audio/ac4" || codecStr.startsWith("ac-4") || codecStr.contains("ac-4") || codecStr.contains("ac4") ->
                SpatialFormatKind.AC4
            mime == "audio/true-hd" || mime == "audio/truehd" || codecStr.contains("mlpa") || codecStr.contains("truehd") ->
                SpatialFormatKind.TRUEHD
            mime == "audio/eac3" || codecStr.startsWith("ec-3") || codecStr.contains("ec-3") ->
                SpatialFormatKind.EAC3
            mime == "audio/ac3" || codecStr.startsWith("ac-3") || codecStr.contains("ac-3") ->
                SpatialFormatKind.AC3
            else -> SpatialFormatKind.NONE
        }
    }

    fun detectFromTrackMetadata(
        codec: String?,
        container: String?,
        channelCount: Int = 0,
        mimeHint: String? = null
    ): SpatialFormatKind {
        val fromMime = detectFromMedia3Format(mimeHint, codec, channelCount)
        if (fromMime != SpatialFormatKind.NONE) return fromMime

        val c = codec?.trim()?.lowercase().orEmpty()
        val cont = container?.trim()?.lowercase().orEmpty()
        return when {
            c.contains("eac3-joc") || c.contains("e-ac-3 joc") || c.contains("ec+3") || c.contains("joc") ->
                SpatialFormatKind.EAC3_JOC
            c.contains("ac-4") || c.contains("ac4") ->
                SpatialFormatKind.AC4
            c.contains("truehd") || c.contains("true-hd") || c.contains("mlpa") ->
                SpatialFormatKind.TRUEHD
            c.contains("eac3") || c.contains("e-ac-3") || c.contains("ec-3") ->
                SpatialFormatKind.EAC3
            c == "ac3" || c == "ac-3" || c.contains("ac-3") ->
                SpatialFormatKind.AC3
            cont == "ec3" -> SpatialFormatKind.EAC3
            cont == "ac3" -> SpatialFormatKind.AC3
            cont == "ac4" -> SpatialFormatKind.AC4
            else -> SpatialFormatKind.NONE
        }
    }
}
