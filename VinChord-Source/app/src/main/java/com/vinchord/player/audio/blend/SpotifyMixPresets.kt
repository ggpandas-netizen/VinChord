package com.vinchord.player.audio.blend

import com.vinchord.player.data.local.TrackEntity
import kotlin.math.abs

/**
 * Clean-room Spotify-blueprint Auto-Mix transition presets parameterized by piecewise-cubic
 * Bezier automation curves (volume + 64-bit LR4 3-band EQ, zero echo/reverb/roll gimmicks).
 */
enum class MixPresetId(val displayLabel: String) {
    SIMPLE_FADE("SimpleFade"),
    RISE_BASS_SWAP("Bass Swap"),
    LOW_PASS_GLIDE("Filter Glide"),
    HIGH_PASS_EXIT("Early Bass Entry"),
    SMOOTH_OVERLAP("Harmonic Smooth"),
    QUICK_CUT_SWAP("Quick Swap")
}

/**
 * A single cubic Bezier segment over normalized time [t0, t1], mapping t -> value in [0f, 1.25f].
 * Control values (y0, c1, c2, y1) define the smooth Hermite/Bezier trajectory across the segment.
 */
data class BezierSegment(
    val t0: Float,
    val t1: Float,
    val y0: Float,
    val c1: Float,
    val c2: Float,
    val y1: Float
) {
    fun evaluate(t: Float): Float {
        val span = (t1 - t0).coerceAtLeast(1e-5f)
        val u = ((t - t0) / span).coerceIn(0f, 1f)
        val inv = 1f - u
        return (inv * inv * inv * y0) +
            (3f * inv * inv * u * c1) +
            (3f * inv * u * u * c2) +
            (u * u * u * y1)
    }
}

/**
 * Piecewise-cubic Bezier curve evaluated over normalized transition progress t in [0, 1].
 * Allocation-free during real-time audio-processor evaluation.
 */
class PiecewiseBezierCurve(private val segments: List<BezierSegment>) {
    fun evaluate(tRaw: Float): Float {
        if (segments.isEmpty()) return 1f
        val t = tRaw.coerceIn(0f, 1f)
        if (t <= segments.first().t0) return segments.first().y0
        for (i in segments.indices) {
            val seg = segments[i]
            if (t <= seg.t1 || i == segments.lastIndex) {
                return seg.evaluate(t)
            }
        }
        return segments.last().y1
    }

    companion object {
        fun constant(value: Float): PiecewiseBezierCurve =
            PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, value, value, value, value)))
    }
}

data class DeckBezierAutomation(
    val volume: PiecewiseBezierCurve,
    val low: PiecewiseBezierCurve,
    val mid: PiecewiseBezierCurve,
    val high: PiecewiseBezierCurve,
    val filter: PiecewiseBezierCurve = PiecewiseBezierCurve.constant(0.5f)
)

data class DeckPresetEvaluation(
    val volume: Float,
    val bands: DjBandGains,
    val filterPos: Float
)

data class SpotifyMixPreset(
    val id: MixPresetId,
    val outgoing: DeckBezierAutomation,
    val incoming: DeckBezierAutomation
) {
    fun evaluateDeck(t: Float, isIncoming: Boolean, bassSwapEnabled: Boolean): Pair<Float, DjBandGains> {
        val eval = evaluateDeckFull(t, isIncoming, bassSwapEnabled)
        return eval.volume to eval.bands
    }

    fun evaluateDeckFull(t: Float, isIncoming: Boolean, bassSwapEnabled: Boolean): DeckPresetEvaluation {
        val deck = if (isIncoming) incoming else outgoing
        val vol = deck.volume.evaluate(t).coerceIn(0f, 1f)
        val bands = if (bassSwapEnabled) {
            DjBandGains(
                low = deck.low.evaluate(t).coerceIn(0f, 1.25f),
                mid = deck.mid.evaluate(t).coerceIn(0f, 1.25f),
                high = deck.high.evaluate(t).coerceIn(0f, 1.25f)
            )
        } else {
            DjBandGains(1f, 1f, 1f)
        }
        val filterPos = if (bassSwapEnabled) deck.filter.evaluate(t).coerceIn(0f, 1f) else 0.5f
        return DeckPresetEvaluation(vol, bands, filterPos)
    }
}

object SpotifyMixPresets {

    // Spotify Auto-Mix tempo budget: ~±10% (exact 1.112 ratio ceiling)
    const val SPOTIFY_MAX_TEMPO_RATIO = 1.112

    private val NON_MIXABLE_GENRE_TOKENS = listOf(
        "podcast", "audiobook", "spoken", "speech", "comedy", "talk", "news", "lecture", "asmr"
    )

    // 1. SimpleFade: Spotify's 100% fallback for non-beatmatched pairs (vol6 S-curve + eq4 midpoint bass swap)
    private val simpleFade = SpotifyMixPreset(
        id = MixPresetId.SIMPLE_FADE,
        outgoing = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.92f, 0.15f, 0f))),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.42f, 1f, 1f, 0.96f, 0.92f),
                    BezierSegment(0.42f, 0.58f, 0.92f, 0.60f, 0.25f, 0.08f),
                    BezierSegment(0.58f, 1f, 0.08f, 0.04f, 0.02f, 0f)
                )
            ),
            mid = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.96f, 0.82f, 0.72f))),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.96f, 0.85f, 0.75f)))
        ),
        incoming = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0f, 0.15f, 0.92f, 1f))),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.42f, 0.06f, 0.08f, 0.10f, 0.12f),
                    BezierSegment(0.42f, 0.58f, 0.12f, 0.40f, 0.82f, 0.95f),
                    BezierSegment(0.58f, 1f, 0.95f, 0.98f, 1f, 1f)
                )
            ),
            mid = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.78f, 0.86f, 0.96f, 1f))),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.80f, 0.88f, 0.96f, 1f)))
        )
    )

    // 2. RiseBassSwap: Club-style 8-bar blend — full outgoing hold, crisp downbeat bass swap at t=0.50
    private val riseBassSwap = SpotifyMixPreset(
        id = MixPresetId.RISE_BASS_SWAP,
        outgoing = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.50f, 1f, 1f, 0.96f, 0.88f),
                    BezierSegment(0.50f, 1f, 0.88f, 0.62f, 0.18f, 0f)
                )
            ),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.44f, 1f, 1f, 0.98f, 0.95f),
                    BezierSegment(0.44f, 0.56f, 0.95f, 0.55f, 0.18f, 0.04f),
                    BezierSegment(0.56f, 1f, 0.04f, 0.02f, 0f, 0f)
                )
            ),
            mid = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.55f, 1f, 0.98f, 0.92f, 0.86f),
                    BezierSegment(0.55f, 1f, 0.86f, 0.72f, 0.55f, 0.45f)
                )
            ),
            high = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.60f, 1f, 0.98f, 0.94f, 0.88f),
                    BezierSegment(0.60f, 1f, 0.88f, 0.76f, 0.62f, 0.55f)
                )
            )
        ),
        incoming = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.50f, 0f, 0.25f, 0.72f, 0.88f),
                    BezierSegment(0.50f, 1f, 0.88f, 0.96f, 1f, 1f)
                )
            ),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.44f, 0.04f, 0.05f, 0.06f, 0.08f),
                    BezierSegment(0.44f, 0.56f, 0.08f, 0.45f, 0.88f, 0.98f),
                    BezierSegment(0.56f, 1f, 0.98f, 1f, 1f, 1f)
                )
            ),
            mid = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.45f, 0.70f, 0.76f, 0.84f, 0.90f),
                    BezierSegment(0.45f, 1f, 0.90f, 0.96f, 1f, 1f)
                )
            ),
            high = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.40f, 0.72f, 0.80f, 0.88f, 0.94f),
                    BezierSegment(0.40f, 1f, 0.94f, 0.98f, 1f, 1f)
                )
            )
        )
    )

    // 3. LowPassGlide: Outgoing gently tucks highs & upper-mids early to make room for incoming vocals/lead
    private val lowPassGlide = SpotifyMixPreset(
        id = MixPresetId.LOW_PASS_GLIDE,
        outgoing = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.95f, 0.22f, 0f))),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.45f, 1f, 1f, 0.96f, 0.92f),
                    BezierSegment(0.45f, 0.62f, 0.92f, 0.52f, 0.18f, 0.04f),
                    BezierSegment(0.62f, 1f, 0.04f, 0.02f, 0f, 0f)
                )
            ),
            mid = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.30f, 1f, 0.96f, 0.86f, 0.76f),
                    BezierSegment(0.30f, 1f, 0.76f, 0.56f, 0.38f, 0.28f)
                )
            ),
            high = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.25f, 1f, 0.90f, 0.72f, 0.58f),
                    BezierSegment(0.25f, 1f, 0.58f, 0.36f, 0.20f, 0.12f)
                )
            ),
            filter = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.30f, 0.50f, 0.48f, 0.44f, 0.40f),
                    BezierSegment(0.30f, 1f, 0.40f, 0.32f, 0.24f, 0.18f)
                )
            )
        ),
        incoming = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0f, 0.22f, 0.94f, 1f))),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.45f, 0.05f, 0.06f, 0.08f, 0.10f),
                    BezierSegment(0.45f, 0.62f, 0.10f, 0.48f, 0.88f, 0.98f),
                    BezierSegment(0.62f, 1f, 0.98f, 1f, 1f, 1f)
                )
            ),
            mid = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.84f, 0.92f, 0.98f, 1f))),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.88f, 0.94f, 0.99f, 1f))),
            filter = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.55f, 0.24f, 0.32f, 0.42f, 0.49f),
                    BezierSegment(0.55f, 1f, 0.50f, 0.50f, 0.50f, 0.50f)
                )
            )
        )
    )

    // 4. HighPassExit: Outgoing clears sub-bass early so incoming kick/groove takes over on bar 1
    private val highPassExit = SpotifyMixPreset(
        id = MixPresetId.HIGH_PASS_EXIT,
        outgoing = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.92f, 0.26f, 0f))),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.35f, 1f, 0.70f, 0.25f, 0.05f),
                    BezierSegment(0.35f, 1f, 0.05f, 0.02f, 0f, 0f)
                )
            ),
            mid = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.95f, 0.78f, 0.62f))),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.98f, 0.88f, 0.78f))),
            filter = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.20f, 0.50f, 0.52f, 0.55f, 0.58f),
                    BezierSegment(0.20f, 1f, 0.58f, 0.66f, 0.74f, 0.80f)
                )
            )
        ),
        incoming = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0f, 0.30f, 0.94f, 1f))),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.35f, 0.12f, 0.45f, 0.85f, 0.96f),
                    BezierSegment(0.35f, 1f, 0.96f, 0.99f, 1f, 1f)
                )
            ),
            mid = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.76f, 0.86f, 0.96f, 1f))),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.76f, 0.86f, 0.96f, 1f))),
            filter = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.45f, 0.68f, 0.60f, 0.54f, 0.50f),
                    BezierSegment(0.45f, 1f, 0.50f, 0.50f, 0.50f, 0.50f)
                )
            )
        )
    )

    // 5. SmoothOverlap: Melodic/acoustic blend with subtle mid-pocket dip to prevent vocal crowding
    private val smoothOverlap = SpotifyMixPreset(
        id = MixPresetId.SMOOTH_OVERLAP,
        outgoing = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.88f, 0.18f, 0f))),
            low = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.85f, 0.35f, 0.15f))),
            mid = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.50f, 1f, 0.94f, 0.86f, 0.82f),
                    BezierSegment(0.50f, 1f, 0.82f, 0.74f, 0.64f, 0.58f)
                )
            ),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.94f, 0.84f, 0.76f)))
        ),
        incoming = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0f, 0.18f, 0.88f, 1f))),
            low = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.18f, 0.40f, 0.86f, 1f))),
            mid = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.50f, 0.74f, 0.78f, 0.84f, 0.88f),
                    BezierSegment(0.50f, 1f, 0.88f, 0.94f, 0.99f, 1f)
                )
            ),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.80f, 0.88f, 0.96f, 1f)))
        )
    )

    // 6. QuickCutSwap: Tight 2-4 bar energetic pop/hip-hop handoff
    private val quickCutSwap = SpotifyMixPreset(
        id = MixPresetId.QUICK_CUT_SWAP,
        outgoing = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.35f, 1f, 1f, 0.94f, 0.86f),
                    BezierSegment(0.35f, 1f, 0.86f, 0.45f, 0.10f, 0f)
                )
            ),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.45f, 1f, 1f, 0.95f, 0.90f),
                    BezierSegment(0.45f, 0.55f, 0.90f, 0.40f, 0.10f, 0f),
                    BezierSegment(0.55f, 1f, 0f, 0f, 0f, 0f)
                )
            ),
            mid = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.92f, 0.70f, 0.55f))),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 1f, 0.94f, 0.74f, 0.60f)))
        ),
        incoming = DeckBezierAutomation(
            volume = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.45f, 0f, 0.35f, 0.82f, 0.94f),
                    BezierSegment(0.45f, 1f, 0.94f, 0.98f, 1f, 1f)
                )
            ),
            low = PiecewiseBezierCurve(
                listOf(
                    BezierSegment(0f, 0.45f, 0.02f, 0.04f, 0.05f, 0.06f),
                    BezierSegment(0.45f, 0.55f, 0.06f, 0.55f, 0.92f, 1f),
                    BezierSegment(0.55f, 1f, 1f, 1f, 1f, 1f)
                )
            ),
            mid = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.80f, 0.90f, 0.98f, 1f))),
            high = PiecewiseBezierCurve(listOf(BezierSegment(0f, 1f, 0.82f, 0.92f, 0.98f, 1f)))
        )
    )

    private val presetMap: Map<MixPresetId, SpotifyMixPreset> = mapOf(
        MixPresetId.SIMPLE_FADE to simpleFade,
        MixPresetId.RISE_BASS_SWAP to riseBassSwap,
        MixPresetId.LOW_PASS_GLIDE to lowPassGlide,
        MixPresetId.HIGH_PASS_EXIT to highPassExit,
        MixPresetId.SMOOTH_OVERLAP to smoothOverlap,
        MixPresetId.QUICK_CUT_SWAP to quickCutSwap
    )

    fun get(id: MixPresetId): SpotifyMixPreset = presetMap[id] ?: simpleFade

    /**
     * Spotify-style MIXABILITY guard: skips mixing podcasts, spoken word, audiobooks, or very short tracks.
     */
    fun isMixable(track: TrackEntity): Boolean {
        if (track.durationMs in 1L..34_999L) return false
        val genre = track.genre.lowercase()
        val album = track.album.lowercase()
        return NON_MIXABLE_GENRE_TOKENS.none { token -> genre.contains(token) || album.contains(token) }
    }

    /**
     * Deterministic Spotify-blueprint Auto-Mix preset selector.
     * Non-beatmatched transitions always use SIMPLE_FADE (vol6 S-curve + eq4 midpoint bass swap).
     */
    fun selectAutoMixPreset(
        isBeatMatched: Boolean,
        mode: DjMixMode,
        outgoingRmsDb: Double = -14.0,
        incomingRmsDb: Double = -14.0,
        outgoingCentroidHz: Double = 1800.0,
        incomingCentroidHz: Double = 1800.0,
        bars: Int = 8
    ): MixPresetId {
        if (!isBeatMatched) return MixPresetId.SIMPLE_FADE

        return when (mode) {
            DjMixMode.CLUB_BASS_SWAP -> MixPresetId.RISE_BASS_SWAP
            DjMixMode.FILTER_SWEEP_DROP -> MixPresetId.LOW_PASS_GLIDE
            DjMixMode.ECHO_OUT_DROP -> MixPresetId.HIGH_PASS_EXIT
            DjMixMode.HARMONIC_SMOOTH -> MixPresetId.SMOOTH_OVERLAP
            DjMixMode.VOCAL_SAFE_HANDOFF -> MixPresetId.LOW_PASS_GLIDE
            DjMixMode.AUTO_SMART -> {
                val energyJumpDb = incomingRmsDb - outgoingRmsDb
                val brightnessDeltaHz = incomingCentroidHz - outgoingCentroidHz
                when {
                    bars <= 4 -> MixPresetId.QUICK_CUT_SWAP
                    energyJumpDb > 2.5 -> MixPresetId.HIGH_PASS_EXIT
                    brightnessDeltaHz > 450.0 -> MixPresetId.LOW_PASS_GLIDE
                    abs(energyJumpDb) < 1.5 && outgoingCentroidHz < 1400.0 && incomingCentroidHz < 1400.0 ->
                        MixPresetId.SMOOTH_OVERLAP
                    else -> MixPresetId.RISE_BASS_SWAP
                }
            }
        }
    }
}
