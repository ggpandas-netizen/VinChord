#pragma once

#include <algorithm>
#include <array>
#include <cmath>
#include <cstddef>
#include <cstdint>

namespace vinchord {

// ============================================================================
// Module A: Device-Agnostic UAC 1.0 / UAC 2.0 Hardware Volume Control Helpers
// ============================================================================
// Pure, self-contained C++17 logic for:
// 1. Multi-subrange UAC 2.0 RANGE & UAC 1.0 MIN/MAX/RES signed Q8.8 dB parsing.
// 2. Per-channel pre-session hardware volume capture & safe restoration policy
//    (restores exact original CUR when readable; NEVER unconditionally jumps to
//    hwMax when original CUR could not be read).
// 3. Documented, bounded, resolution-quantized perceptual volume mapping.

static constexpr int16_t kUacSilenceSentinelQ8 = static_cast<int16_t>(0x8000); // -inf dB per UAC spec
static constexpr int kUacMaxTrackedChannels = 3; // ch=0 (Master), ch=1 (Left), ch=2 (Right)
static constexpr int kUac2MaxSubRanges = 16;
static constexpr size_t kUac2RangeBufBytes = 2 + static_cast<size_t>(kUac2MaxSubRanges) * 6; // 98 bytes
static constexpr int32_t kMaxUsableAttenuationQ8 = 54 * 256; // 54 dB usable taper span below hwMax

struct UacVolumeSubRange {
    int16_t minQ8 = 0;
    int16_t maxQ8 = 0;
    uint16_t resQ8 = 1;
};

struct UacVolumeRange {
    bool valid = false;
    int16_t minQ8 = static_cast<int16_t>(-60 * 256);
    int16_t maxQ8 = 0;
    uint16_t resQ8 = 1;
    int subRangeCount = 0;
    std::array<UacVolumeSubRange, kUac2MaxSubRanges> subRanges{};
};

/**
 * Parses a UAC 2.0 Layout 2 Parameter Block (RANGE request response):
 *   bytes 0..1: uint16_t wNumSubRanges (LE)
 *   followed by wNumSubRanges * 6 bytes of (int16_t wMIN, int16_t wMAX, uint16_t wRES).
 *
 * Handles:
 * - Multiple sub-ranges (computes true overall min/max across all valid sub-ranges).
 * - Signed 16-bit Q8.8 dB values (negative attenuation and positive gain).
 * - UAC silence sentinel 0x8000 (-32768) without letting it distort finite dB span when
 *   finite sub-ranges are also present.
 * - Truncated or malformed buffers (strictly bounds-checked before every read).
 */
inline UacVolumeRange parseUac2VolumeRangeResponse(const uint8_t* buf, size_t len) {
    UacVolumeRange out{};
    if (!buf || len < 8) return out;

    const uint16_t declaredSubRanges = static_cast<uint16_t>(
        static_cast<uint16_t>(buf[0]) | (static_cast<uint16_t>(buf[1]) << 8)
    );
    if (declaredSubRanges == 0) return out;

    const size_t maxByLen = (len - 2) / 6;
    const size_t count = std::min<size_t>({
        static_cast<size_t>(declaredSubRanges),
        maxByLen,
        static_cast<size_t>(kUac2MaxSubRanges)
    });
    if (count == 0) return out;

    bool haveAnyValid = false;
    bool haveFiniteMin = false;
    int16_t overallMin = 0;
    int16_t finiteMin = 0;
    int16_t overallMax = 0;
    uint16_t chosenRes = 1;

    for (size_t i = 0; i < count; ++i) {
        const size_t off = 2 + i * 6;
        const int16_t sMin = static_cast<int16_t>(
            static_cast<uint16_t>(buf[off]) | (static_cast<uint16_t>(buf[off + 1]) << 8)
        );
        const int16_t sMax = static_cast<int16_t>(
            static_cast<uint16_t>(buf[off + 2]) | (static_cast<uint16_t>(buf[off + 3]) << 8)
        );
        const uint16_t sResRaw = static_cast<uint16_t>(
            static_cast<uint16_t>(buf[off + 4]) | (static_cast<uint16_t>(buf[off + 5]) << 8)
        );
        if (sMax < sMin) {
            continue; // Skip malformed sub-range where max < min
        }
        const uint16_t sRes = (sResRaw == 0) ? 1 : sResRaw;
        out.subRanges[static_cast<size_t>(out.subRangeCount)] = UacVolumeSubRange{sMin, sMax, sRes};
        out.subRangeCount++;

        if (!haveAnyValid) {
            haveAnyValid = true;
            overallMin = sMin;
            overallMax = sMax;
            chosenRes = sRes;
        } else {
            if (sMin < overallMin) overallMin = sMin;
            if (sMax >= overallMax) {
                overallMax = sMax;
                chosenRes = sRes;
            }
        }
        if (sMin != kUacSilenceSentinelQ8) {
            if (!haveFiniteMin || sMin < finiteMin) {
                finiteMin = sMin;
                haveFiniteMin = true;
            }
        } else if (sMax != kUacSilenceSentinelQ8 && !haveFiniteMin) {
            // Sub-range starts at silence sentinel 0x8000; if another sub-range has finite min,
            // it will override finiteMin above.
        }
    }

    if (!haveAnyValid || overallMax <= overallMin) {
        return out;
    }

    out.valid = true;
    out.minQ8 = haveFiniteMin ? finiteMin : overallMin;
    out.maxQ8 = overallMax;
    out.resQ8 = chosenRes;
    return out;
}

/**
 * Constructs a validated UacVolumeRange from UAC 1.0 GET_MIN / GET_MAX / optional GET_RES values.
 */
inline UacVolumeRange buildUac1VolumeRange(int16_t minQ8, int16_t maxQ8, uint16_t resQ8 = 1) {
    UacVolumeRange out{};
    if (maxQ8 <= minQ8) return out;
    out.valid = true;
    out.minQ8 = minQ8;
    out.maxQ8 = maxQ8;
    out.resQ8 = (resQ8 == 0) ? 1 : resQ8;
    out.subRangeCount = 1;
    out.subRanges[0] = UacVolumeSubRange{minQ8, maxQ8, out.resQ8};
    return out;
}

/**
 * Quantizes a desired Q8.8 dB target to the nearest legal step within the matching UAC sub-range
 * (or overall [minQ8, maxQ8] grid) without ever exceeding range.maxQ8 or falling below range.minQ8.
 */
inline int16_t quantizeToUacVolumeRange(int32_t rawTargetQ8, const UacVolumeRange& range) {
    if (!range.valid) {
        return static_cast<int16_t>(std::clamp<int32_t>(rawTargetQ8, -32768, 32767));
    }
    const int32_t clamped = std::clamp<int32_t>(rawTargetQ8, range.minQ8, range.maxQ8);

    // Prefer the sub-range containing clamped; if clamped falls in a gap between sub-ranges,
    // snap conservatively downward to the nearest lower valid sub-range max (never raising gain).
    int bestIdx = -1;
    for (int i = 0; i < range.subRangeCount; ++i) {
        const auto& sr = range.subRanges[static_cast<size_t>(i)];
        if (clamped >= sr.minQ8 && clamped <= sr.maxQ8) {
            bestIdx = i;
            break;
        }
    }
    if (bestIdx >= 0) {
        const auto& sr = range.subRanges[static_cast<size_t>(bestIdx)];
        if (sr.minQ8 == kUacSilenceSentinelQ8 && sr.maxQ8 == kUacSilenceSentinelQ8) {
            return kUacSilenceSentinelQ8;
        }
        const int32_t step = static_cast<int32_t>(sr.resQ8 > 0 ? sr.resQ8 : 1);
        const int32_t offset = clamped - static_cast<int32_t>(sr.minQ8);
        const int32_t snapped = static_cast<int32_t>(sr.minQ8) + ((offset + step / 2) / step) * step;
        return static_cast<int16_t>(std::clamp<int32_t>(snapped, sr.minQ8, sr.maxQ8));
    }

    // Gap between sub-ranges: pick highest sub-range max <= clamped (never jump upward)
    int16_t conservative = range.minQ8;
    bool foundLower = false;
    for (int i = 0; i < range.subRangeCount; ++i) {
        const auto& sr = range.subRanges[static_cast<size_t>(i)];
        if (sr.maxQ8 <= clamped && (!foundLower || sr.maxQ8 > conservative)) {
            conservative = sr.maxQ8;
            foundLower = true;
        }
    }
    return foundLower ? conservative : static_cast<int16_t>(clamped);
}

/**
 * Device-agnostic perceptual hardware volume mapping (0..100% -> signed Q8.8 dB).
 *
 * Mapping contract & boundaries:
 * - pct == 0: returns range.minQ8 (or 0x8000 silence sentinel if no range). Caller also asserts FU_MUTE.
 * - pct == 100: returns exact range.maxQ8 (never exceeds hardware maximum).
 * - 1 <= pct <= 99:
 *   1. Usable attenuation span = min(range.maxQ8 - range.minQ8, 54 dB).
 *      - Narrow DACs (e.g. -24..0 dB) use their full 24 dB span.
 *      - Wide DACs (e.g. -127..0 dB) map 1..99% over [max - 54 dB .. max] so the lower half
 *        of the slider remains audible instead of burying 25% at -95 dB.
 *   2. Applies convex square-root taper `t = sqrt(pct / 100.0)` over the usable dB span:
 *      - 1% -> ~-48.6 dB below max; 25% -> -27.0 dB; 50% -> -15.8 dB; 75% -> -7.2 dB; 100% -> 0 dB.
 *      - Strictly monotonic, quantized to wRES, clamped to [range.minQ8, range.maxQ8].
 *   Note: This is a device-agnostic perceptual taper, NOT a claim of exact parity with any
 *   specific OEM's Android software volume table.
 */
inline int16_t computePerceptualHardwareVolumeQ8(int volumePercent, const UacVolumeRange& range) {
    const int pct = std::clamp(volumePercent, 0, 100);
    if (!range.valid) {
        if (pct == 0) return kUacSilenceSentinelQ8;
        if (pct >= 100) return 0;
        const double t = std::sqrt(static_cast<double>(pct) / 100.0);
        const int32_t fallbackQ8 = static_cast<int32_t>(std::llround((t - 1.0) * static_cast<double>(kMaxUsableAttenuationQ8)));
        return static_cast<int16_t>(std::clamp<int32_t>(fallbackQ8, -kMaxUsableAttenuationQ8, 0));
    }

    if (pct == 0) return range.minQ8;
    if (pct >= 100) return range.maxQ8;

    const int32_t fullSpanQ8 = static_cast<int32_t>(range.maxQ8) - static_cast<int32_t>(range.minQ8);
    const int32_t usableSpanQ8 = std::min<int32_t>(fullSpanQ8, kMaxUsableAttenuationQ8);
    const int32_t effectiveMinQ8 = static_cast<int32_t>(range.maxQ8) - usableSpanQ8;
    const double t = std::sqrt(static_cast<double>(pct) / 100.0);
    const int32_t rawTargetQ8 = effectiveMinQ8 + static_cast<int32_t>(std::llround(t * static_cast<double>(usableSpanQ8)));
    return quantizeToUacVolumeRange(rawTargetQ8, range);
}

/**
 * Per-channel pre-session hardware volume snapshot and safe restoration planner.
 *
 * Safety invariant:
 * - Captures original hardware CUR ONCE per USB session BEFORE VinChord modifies any channel.
 * - On release (whether stopped while paused or playing):
 *   - If original CUR was captured for channel `ch`: restores exact `origVolQ8[ch]`.
 *   - If original CUR could NOT be read for channel `ch`: NEVER unconditionally raises gain
 *     to `hwMax`. Returns `shouldWrite = false` (leaves register untouched / non-increasing).
 */
struct HardwareVolumeRestoreDecision {
    bool shouldWrite = false;
    int16_t targetQ8 = 0;
    bool restoredOriginal = false;
};

struct HardwareVolumeSessionState {
    int cachedFd = -1;
    int cachedUnitId = -1;
    int cachedIface = -1;
    bool anyRangeValid = false;
    bool originalCapturedForSession = false;

    std::array<UacVolumeRange, kUacMaxTrackedChannels> ranges{};
    std::array<bool, kUacMaxTrackedChannels> origVolValid{false, false, false};
    std::array<int16_t, kUacMaxTrackedChannels> origVolQ8{0, 0, 0};
    std::array<bool, kUacMaxTrackedChannels> modifiedByVinChord{false, false, false};
    std::array<int16_t, kUacMaxTrackedChannels> lastWrittenQ8{0, 0, 0};

    void reset() {
        cachedFd = -1;
        cachedUnitId = -1;
        cachedIface = -1;
        anyRangeValid = false;
        originalCapturedForSession = false;
        for (int ch = 0; ch < kUacMaxTrackedChannels; ++ch) {
            ranges[ch] = UacVolumeRange{};
            origVolValid[ch] = false;
            origVolQ8[ch] = 0;
            modifiedByVinChord[ch] = false;
            lastWrittenQ8[ch] = 0;
        }
    }

    bool matchesSession(int fd, int unitId, int iface) const {
        return fd >= 0 && cachedFd == fd && cachedUnitId == unitId && cachedIface == iface;
    }

    void recordOriginalChannelVolume(int ch, bool ok, int16_t curQ8) {
        if (ch < 0 || ch >= kUacMaxTrackedChannels) return;
        origVolValid[ch] = ok;
        origVolQ8[ch] = ok ? curQ8 : 0;
    }

    /**
     * Strict safety gate: VinChord may modify channel `ch`'s hardware volume ONLY if its
     * original pre-session CUR value was successfully captured for the current USB session.
     * Prevents leaving a channel attenuated on exit when restoration would be impossible.
     */
    bool canModifyChannel(int ch) const {
        if (ch < 0 || ch >= kUacMaxTrackedChannels) return false;
        return originalCapturedForSession && origVolValid[ch];
    }

    void recordVinChordWrite(int ch, int16_t writtenQ8) {
        if (ch < 0 || ch >= kUacMaxTrackedChannels) return;
        modifiedByVinChord[ch] = true;
        lastWrittenQ8[ch] = writtenQ8;
    }

    HardwareVolumeRestoreDecision planChannelRestore(int ch) const {
        HardwareVolumeRestoreDecision dec{};
        if (ch < 0 || ch >= kUacMaxTrackedChannels) return dec;
        if (!modifiedByVinChord[ch]) {
            return dec; // VinChord never modified this channel; leave untouched
        }
        if (origVolValid[ch]) {
            dec.shouldWrite = true;
            dec.targetQ8 = origVolQ8[ch];
            dec.restoredOriginal = true;
            return dec;
        }
        // SAFE FALLBACK: Original DAC volume could not be read before session start.
        // Because canModifyChannel(ch) blocks writes when origVolValid[ch] is false, this branch
        // is defensive only and never jumps unconditionally to hwMax.
        dec.shouldWrite = false;
        dec.targetQ8 = lastWrittenQ8[ch];
        dec.restoredOriginal = false;
        return dec;
    }
};

enum class HardwareVolumeControlMode : uint8_t {
    NONE = 0,          // No safe/consistent hardware volume control available -> use software volume
    MASTER_ONLY = 1,   // Single Master volume control on ch=0
    STEREO_PAIR = 2,   // Independent Left (ch=1) + Right (ch=2) controls treated as an atomic pair
    SINGLE_CHANNEL = 3 // Genuinely mono stream (channels == 1) with single ch=1 control
};

struct HardwareVolumeApplyResult {
    bool hardwareVolumeActive = false;
    HardwareVolumeControlMode mode = HardwareVolumeControlMode::NONE;
    int channelsWritten = 0;
    bool rolledBackPartialWrite = false;
};

/**
 * Resolves the hardware volume control topology from discovered UAC channel ranges and stream
 * channel count, distinguishing single master/mono controls from independent stereo L/R pairs.
 */
inline HardwareVolumeControlMode resolveHardwareVolumeControlMode(
    const HardwareVolumeSessionState& st,
    int streamChannels
) {
    const bool r0 = st.ranges[0].valid;
    const bool r1 = st.ranges[1].valid;
    const bool r2 = st.ranges[2].valid;

    // Prefer single Master control when present without independent L/R, or when Master is readable
    if (r0 && !r1 && !r2) {
        return HardwareVolumeControlMode::MASTER_ONLY;
    }
    if (r0 && st.canModifyChannel(0)) {
        return HardwareVolumeControlMode::MASTER_ONLY;
    }
    // Independent Left + Right controls: MUST be handled as an atomic stereo pair
    if (r1 && r2) {
        return HardwareVolumeControlMode::STEREO_PAIR;
    }
    // Genuinely mono stream with single channel control
    if (streamChannels == 1 && r1 && !r2) {
        return HardwareVolumeControlMode::SINGLE_CHANNEL;
    }
    return HardwareVolumeControlMode::NONE;
}

/**
 * Applies a hardware volume percentage consistently across the resolved UAC control topology:
 * - MASTER_ONLY: requires ch=0 original CUR captured and ch=0 write to succeed.
 * - SINGLE_CHANNEL (mono): requires ch=1 original CUR captured and ch=1 write to succeed.
 * - STEREO_PAIR: requires BOTH ch=1 (Left) AND ch=2 (Right) original CUR captured BEFORE writing
 *   either channel. If ch=1 write succeeds and ch=2 write fails, rolls ch=1 back to its prior value
 *   (or original CUR if first write) and returns hardwareVolumeActive = false so software volume
 *   remains responsible for attenuation (never leaving asymmetric L/R gain or unity SW gain).
 */
template <typename WriteChannelFn>
inline HardwareVolumeApplyResult applyHardwareVolumeStep(
    HardwareVolumeSessionState& st,
    int volumePercent,
    int streamChannels,
    WriteChannelFn&& writeChannel
) {
    HardwareVolumeApplyResult res{};
    const HardwareVolumeControlMode mode = resolveHardwareVolumeControlMode(st, streamChannels);
    res.mode = mode;

    if (mode == HardwareVolumeControlMode::MASTER_ONLY) {
        if (!st.canModifyChannel(0)) return res;
        const int16_t target = computePerceptualHardwareVolumeQ8(volumePercent, st.ranges[0]);
        if (writeChannel(0, target)) {
            st.recordVinChordWrite(0, target);
            res.hardwareVolumeActive = true;
            res.channelsWritten = 1;
        }
        return res;
    }

    if (mode == HardwareVolumeControlMode::SINGLE_CHANNEL) {
        if (!st.canModifyChannel(1)) return res;
        const int16_t target = computePerceptualHardwareVolumeQ8(volumePercent, st.ranges[1]);
        if (writeChannel(1, target)) {
            st.recordVinChordWrite(1, target);
            res.hardwareVolumeActive = true;
            res.channelsWritten = 1;
        }
        return res;
    }

    if (mode == HardwareVolumeControlMode::STEREO_PAIR) {
        // Atomic stereo-pair pre-write gate: BOTH Left and Right original CUR MUST be captured
        if (!st.canModifyChannel(1) || !st.canModifyChannel(2)) {
            return res;
        }
        const int16_t targetL = computePerceptualHardwareVolumeQ8(volumePercent, st.ranges[1]);
        const int16_t targetR = computePerceptualHardwareVolumeQ8(volumePercent, st.ranges[2]);

        const bool prevModL = st.modifiedByVinChord[1];
        const int16_t prevValL = prevModL ? st.lastWrittenQ8[1] : st.origVolQ8[1];

        if (!writeChannel(1, targetL)) {
            return res; // Neither channel modified
        }
        if (!writeChannel(2, targetR)) {
            // Roll back Left so L/R cannot diverge into channel imbalance
            const bool rbOk = writeChannel(1, prevValL);
            res.rolledBackPartialWrite = rbOk;
            if (rbOk && !prevModL) {
                st.modifiedByVinChord[1] = false;
                st.lastWrittenQ8[1] = 0;
            } else if (!rbOk) {
                // Rollback failed; keep Left marked modified so stopLocked() still restores origVolQ8[1]
                st.recordVinChordWrite(1, targetL);
            }
            return res;
        }

        st.recordVinChordWrite(1, targetL);
        st.recordVinChordWrite(2, targetR);
        res.hardwareVolumeActive = true;
        res.channelsWritten = 2;
        return res;
    }

    return res;
}

struct HardwareVolumeRestoreSummary {
    int attemptedCount = 0;
    int restoredCount = 0;
    int failedOrShortTransferCount = 0;
    int unmodifiedUnreadableCount = 0;
};

inline const char* formatRestoreDiagnostic(const HardwareVolumeRestoreSummary& s) {
    if (s.attemptedCount > 0 && s.restoredCount == s.attemptedCount && s.failedOrShortTransferCount == 0) {
        return "vol_restored_orig_unmuted_rebound";
    }
    if (s.restoredCount > 0 && s.failedOrShortTransferCount > 0) {
        return "vol_restore_partial_transfer_err_unmuted_rebound";
    }
    if (s.attemptedCount > 0 && s.failedOrShortTransferCount > 0) {
        return "vol_restore_transfer_failed_unmuted_rebound";
    }
    if (s.unmodifiedUnreadableCount > 0) {
        return "vol_untouched_orig_unreadable_unmuted_rebound";
    }
    return "unmuted_and_rebound";
}

} // namespace vinchord
