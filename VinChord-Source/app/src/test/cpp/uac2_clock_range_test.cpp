#include <cassert>
#include <cstdint>
#include <iostream>
#include <vector>

#include "uac2_clock_range.h"

static void appendLe16(std::vector<uint8_t>& out, uint16_t v) {
    out.push_back(static_cast<uint8_t>(v & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
}

static void appendLe32(std::vector<uint8_t>& out, uint32_t v) {
    out.push_back(static_cast<uint8_t>(v & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 16) & 0xFF));
    out.push_back(static_cast<uint8_t>((v >> 24) & 0xFF));
}

static void testDiscreteTriplets() {
    std::vector<uint8_t> buf;
    const std::vector<uint32_t> expected = {44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000};
    appendLe16(buf, static_cast<uint16_t>(expected.size()));
    // Insert out of order + with a duplicate to verify sorting & deduplication
    for (auto it = expected.rbegin(); it != expected.rend(); ++it) {
        appendLe32(buf, *it);
        appendLe32(buf, *it);
        appendLe32(buf, 0);
    }
    const auto parsed = vinchord::parseUac2ClockRangeResponse(buf.data(), buf.size());
    assert(parsed.size() == expected.size());
    for (size_t i = 0; i < expected.size(); ++i) {
        assert(parsed[i] == static_cast<int>(expected[i]));
    }
}

static void testContinuousRangeWithRes1() {
    std::vector<uint8_t> buf;
    appendLe16(buf, 1);
    appendLe32(buf, 44100);
    appendLe32(buf, 192000);
    appendLe32(buf, 1);
    const auto parsed = vinchord::parseUac2ClockRangeResponse(buf.data(), buf.size());
    const std::vector<int> expected = {44100, 48000, 88200, 96000, 176400, 192000};
    assert(parsed == expected);
}

static void testTruncatedAndMalformedBuffers() {
    assert(vinchord::parseUac2ClockRangeResponse(nullptr, 0).empty());
    uint8_t shortBuf[4] = {1, 0, 0, 0};
    assert(vinchord::parseUac2ClockRangeResponse(shortBuf, sizeof(shortBuf)).empty());

    // Header claims 5 subranges, buffer only holds 1 valid subrange (48 kHz)
    std::vector<uint8_t> partial;
    appendLe16(partial, 5);
    appendLe32(partial, 48000);
    appendLe32(partial, 48000);
    appendLe32(partial, 0);
    const auto parsed = vinchord::parseUac2ClockRangeResponse(partial.data(), partial.size());
    assert(parsed.size() == 1 && parsed[0] == 48000);
}

int main() {
    testDiscreteTriplets();
    testContinuousRangeWithRes1();
    testTruncatedAndMalformedBuffers();
    std::cout << "ALL 3 Build 226 UAC2 Clock Range C++17 Unit Tests PASSED!\n";
    return 0;
}
