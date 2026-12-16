#pragma once

#include <algorithm>
#include <array>
#include <cstddef>
#include <cstdint>
#include <vector>

namespace vinchord {

// Standard audiophile & consumer sample rates (8 kHz -> 768 kHz) used when intersecting
// continuous/stepped UAC2 clock sub-ranges (dMIN < dMAX, dRES > 0).
inline constexpr std::array<int, 16> kStandardAudioSampleRatesHz = {
    8000, 11025, 16000, 22050, 24000, 32000,
    44100, 48000, 88200, 96000, 176400, 192000,
    352800, 384000, 705600, 768000
};

inline uint16_t readLe16(const uint8_t* p) {
    return static_cast<uint16_t>(p[0]) | (static_cast<uint16_t>(p[1]) << 8);
}

inline uint32_t readLe32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) |
           (static_cast<uint32_t>(p[1]) << 8) |
           (static_cast<uint32_t>(p[2]) << 16) |
           (static_cast<uint32_t>(p[3]) << 24);
}

/**
 * Parses a USB Audio Class 2.0 Layout 3 RANGE parameter block returned by
 * GET_RANGE (bRequest = 0x02) on CS_SAM_FREQ_CONTROL (wValue = 0x0100).
 *
 * Layout:
 *   [0..1]   wNumSubRanges (uint16 LE)
 *   For each subrange i in 0..wNumSubRanges-1 (12 bytes each):
 *     [+0..3]  dMIN (uint32 LE, Hz)
 *     [+4..7]  dMAX (uint32 LE, Hz)
 *     [+8..11] dRES (uint32 LE, Hz)
 *
 * Returns a sorted, deduplicated list of valid supported sample rates in Hz
 * (clamped to 8,000..768,000 Hz). Never allocates unboundedly on dRES == 1.
 */
inline std::vector<int> parseUac2ClockRangeResponse(const uint8_t* buf, size_t len) {
    std::vector<int> rates;
    if (!buf || len < 14) {
        return rates;
    }

    const uint16_t numSubRanges = readLe16(buf);
    if (numSubRanges == 0) {
        return rates;
    }

    const size_t maxFit = (len - 2) / 12;
    const size_t count = std::min<size_t>(numSubRanges, maxFit);
    constexpr uint32_t kMinValidRateHz = 8000;
    constexpr uint32_t kMaxValidRateHz = 768000;

    auto addIfValid = [&](uint32_t hz) {
        if (hz >= kMinValidRateHz && hz <= kMaxValidRateHz) {
            rates.push_back(static_cast<int>(hz));
        }
    };

    for (size_t i = 0; i < count; ++i) {
        const uint8_t* entry = buf + 2 + i * 12;
        const uint32_t dMin = readLe32(entry);
        const uint32_t dMax = readLe32(entry + 4);
        const uint32_t dRes = readLe32(entry + 8);

        if (dMin == 0 || dMax < dMin) {
            continue;
        }
        if (dMin == dMax || dRes == 0) {
            addIfValid(dMin);
            if (dMax != dMin) addIfValid(dMax);
        } else {
            // Intersect continuous/stepped range with standard audio rates so dRES=1 never explodes
            addIfValid(dMin);
            addIfValid(dMax);
            for (int stdRate : kStandardAudioSampleRatesHz) {
                const uint32_t r = static_cast<uint32_t>(stdRate);
                if (r >= dMin && r <= dMax && ((r - dMin) % dRes == 0)) {
                    addIfValid(r);
                }
            }
        }
    }

    std::sort(rates.begin(), rates.end());
    rates.erase(std::unique(rates.begin(), rates.end()), rates.end());
    return rates;
}

} // namespace vinchord
