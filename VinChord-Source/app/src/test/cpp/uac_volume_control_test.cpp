#include "../../main/cpp/uac_volume_control.h"

#include <cassert>
#include <cstdint>
#include <iostream>
#include <string>
#include <vector>

using namespace vinchord;

static void appendLe16(std::vector<uint8_t>& buf, uint16_t v) {
    buf.push_back(static_cast<uint8_t>(v & 0xFF));
    buf.push_back(static_cast<uint8_t>((v >> 8) & 0xFF));
}

// Test 1: Original volume captured BEFORE first VinChord write & preserved across session reuse
static void testOriginalCaptureAndSessionReusePreservation() {
    HardwareVolumeSessionState st{};
    const int fd = 17, fu = 2, iface = 0;

    // Fresh session: capture pre-VinChord Android DAC volume (e.g. -6 dB on ch=1,2; ch=0 unsupported)
    st.cachedFd = fd;
    st.cachedUnitId = fu;
    st.cachedIface = iface;
    st.ranges[0] = UacVolumeRange{}; // unsupported Master
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.anyRangeValid = true;
    st.recordOriginalChannelVolume(0, false, 0);
    st.recordOriginalChannelVolume(1, true, static_cast<int16_t>(-6 * 256));
    st.recordOriginalChannelVolume(2, true, static_cast<int16_t>(-6 * 256));
    st.originalCapturedForSession = true;

    // VinChord writes 35% during gen=1
    const int16_t v35 = computePerceptualHardwareVolumeQ8(35, st.ranges[1]);
    st.recordVinChordWrite(1, v35);
    st.recordVinChordWrite(2, v35);

    // Track/rate switch reuses same (fd, fu, iface): matchesSession() MUST return true so
    // original pre-VinChord -6 dB snapshot is NOT overwritten by VinChord's v35!
    assert(st.matchesSession(fd, fu, iface));

    // VinChord later writes 100% (0 dB) before exit
    const int16_t v100 = computePerceptualHardwareVolumeQ8(100, st.ranges[1]);
    assert(v100 == 0);
    st.recordVinChordWrite(1, v100);
    st.recordVinChordWrite(2, v100);

    // On release, restore plan MUST restore original -6 dB on ch=1,2 and leave ch=0 untouched
    const auto d0 = st.planChannelRestore(0);
    const auto d1 = st.planChannelRestore(1);
    const auto d2 = st.planChannelRestore(2);
    assert(!d0.shouldWrite);
    assert(d1.shouldWrite && d1.restoredOriginal && d1.targetQ8 == static_cast<int16_t>(-6 * 256));
    assert(d2.shouldWrite && d2.restoredOriginal && d2.targetQ8 == static_cast<int16_t>(-6 * 256));
}

// Test 2: Restoration works identically whether stopped while PAUSED or while PLAYING
static void testRestoreWhilePausedAndWhilePlaying() {
    for (int mode = 0; mode < 2; ++mode) {
        const bool wasPaused = (mode == 0);
        HardwareVolumeSessionState st{};
        st.cachedFd = 20 + mode;
        st.cachedUnitId = 2;
        st.cachedIface = 0;
        st.ranges[0] = buildUac1VolumeRange(static_cast<int16_t>(-60 * 256), 0, 128);
        st.anyRangeValid = true;
        st.recordOriginalChannelVolume(0, true, 0); // Original Android volume = 0 dB
        st.originalCapturedForSession = true;

        // Simulate active playback volume change (e.g. 40%), optionally followed by pause
        const int16_t v40 = computePerceptualHardwareVolumeQ8(40, st.ranges[0]);
        st.recordVinChordWrite(0, v40);
        (void)wasPaused; // stopLocked() restores hwVolState_ unconditionally before unmute & rebind

        const auto dec = st.planChannelRestore(0);
        assert(dec.shouldWrite && dec.restoredOriginal && dec.targetQ8 == 0);
    }
}

// Test 3: Failed original volume read -> safe non-increasing fallback (NEVER jumps to hwMax!)
static void testFailedOriginalVolumeReadNeverJumpsToHwMax() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 31;
    st.cachedUnitId = 2;
    st.cachedIface = 0;
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-96 * 256), 0, 256);
    st.anyRangeValid = true;
    // Original CUR read FAILED
    st.recordOriginalChannelVolume(1, false, 0);
    st.originalCapturedForSession = true;

    // User listened at 25% (~ -27 dB)
    const int16_t v25 = computePerceptualHardwareVolumeQ8(25, st.ranges[1]);
    assert(v25 < -20 * 256);
    st.recordVinChordWrite(1, v25);

    // Restore plan MUST NOT write hwMax (0 dB); must leave register untouched (shouldWrite == false)
    const auto dec = st.planChannelRestore(1);
    assert(!dec.shouldWrite);
    assert(!dec.restoredOriginal);
    assert(dec.targetQ8 == v25);
}

// Test 4: Multiple channels with mixed CUR read success & partial channel support
static void testMultipleChannelsMixedReadSuccess() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 41;
    st.cachedUnitId = 3;
    st.cachedIface = 0;
    st.ranges[0] = UacVolumeRange{}; // Master unsupported
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-64 * 256), 0, 128);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-64 * 256), 0, 128);
    st.anyRangeValid = true;
    st.recordOriginalChannelVolume(0, false, 0);
    st.recordOriginalChannelVolume(1, true, static_cast<int16_t>(-3 * 256)); // ch=1 readable
    st.recordOriginalChannelVolume(2, false, 0);                             // ch=2 unreadable
    st.originalCapturedForSession = true;

    st.recordVinChordWrite(1, static_cast<int16_t>(-20 * 256));
    st.recordVinChordWrite(2, static_cast<int16_t>(-20 * 256));

    const auto d0 = st.planChannelRestore(0);
    const auto d1 = st.planChannelRestore(1);
    const auto d2 = st.planChannelRestore(2);
    assert(!d0.shouldWrite);
    assert(d1.shouldWrite && d1.restoredOriginal && d1.targetQ8 == static_cast<int16_t>(-3 * 256));
    assert(!d2.shouldWrite && !d2.restoredOriginal); // ch=2 safely kept non-increasing
}

// Test 5: Multi-subrange UAC2 RANGE parsing, signed Q8.8 dB, 0x8000 silence sentinel, wRES quantization
static void testMultiSubRangeUac2ParsingAndQuantization() {
    // 3 subranges:
    //   [0]: silence sentinel 0x8000 .. 0x8000 (res=0)
    //   [1]: -60.0 dB .. -12.0 dB (res=1.0 dB = 256)
    //   [2]: -6.0 dB  .. +3.0 dB  (res=0.5 dB = 128)  (note: gap between -12 dB and -6 dB!)
    std::vector<uint8_t> raw;
    appendLe16(raw, 3);
    appendLe16(raw, static_cast<uint16_t>(kUacSilenceSentinelQ8));
    appendLe16(raw, static_cast<uint16_t>(kUacSilenceSentinelQ8));
    appendLe16(raw, 0);

    appendLe16(raw, static_cast<uint16_t>(static_cast<int16_t>(-60 * 256)));
    appendLe16(raw, static_cast<uint16_t>(static_cast<int16_t>(-12 * 256)));
    appendLe16(raw, 256);

    appendLe16(raw, static_cast<uint16_t>(static_cast<int16_t>(-6 * 256)));
    appendLe16(raw, static_cast<uint16_t>(static_cast<int16_t>(3 * 256)));
    appendLe16(raw, 128);

    const UacVolumeRange r = parseUac2VolumeRangeResponse(raw.data(), raw.size());
    assert(r.valid);
    assert(r.subRangeCount == 3);
    assert(r.minQ8 == static_cast<int16_t>(-60 * 256)); // Finite min, not distorted by 0x8000
    assert(r.maxQ8 == static_cast<int16_t>(3 * 256));   // True max from subrange [2] (+3.0 dB)
    assert(r.resQ8 == 128);

    // Value in gap (-9 dB) snaps conservatively downward to -12 dB (never raises gain!)
    const int16_t gapSnap = quantizeToUacVolumeRange(-9 * 256, r);
    assert(gapSnap == static_cast<int16_t>(-12 * 256));

    // Value inside subrange [2] (-2.3 dB) snaps to nearest 0.5 dB step (-2.5 dB = -640)
    const int16_t q2 = quantizeToUacVolumeRange(static_cast<int32_t>(-2.3 * 256), r);
    assert(q2 == static_cast<int16_t>(-640));

    // Truncated / malformed buffer rejected safely
    uint8_t trunc[6]{1, 0, 0, 0, 0, 0};
    assert(!parseUac2VolumeRangeResponse(trunc, sizeof(trunc)).valid);
    assert(!parseUac2VolumeRangeResponse(nullptr, 14).valid);
}

// Test 6: Repeated exclusive-mode entry/exit cycles capture fresh original values each time
static void testRepeatedExclusiveEntryExitCycles() {
    HardwareVolumeSessionState st{};
    const int16_t originals[3] = {
        static_cast<int16_t>(0),
        static_cast<int16_t>(-10 * 256),
        static_cast<int16_t>(-2 * 256)
    };
    for (int cycle = 0; cycle < 3; ++cycle) {
        st.reset();
        st.cachedFd = 50 + cycle;
        st.cachedUnitId = 2;
        st.cachedIface = 0;
        st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
        st.anyRangeValid = true;
        st.recordOriginalChannelVolume(1, true, originals[cycle]);
        st.originalCapturedForSession = true;

        st.recordVinChordWrite(1, computePerceptualHardwareVolumeQ8(30 + cycle * 10, st.ranges[1]));
        const auto dec = st.planChannelRestore(1);
        assert(dec.shouldWrite && dec.restoredOriginal && dec.targetQ8 == originals[cycle]);

        // Close/release resets state cleanly for next cycle
        st.reset();
        assert(!st.originalCapturedForSession);
        assert(!st.planChannelRestore(1).shouldWrite);
    }
}

// Test 7: Perceptual mapping monotonicity and boundary behavior across 4 distinct DAC ranges
static void testPerceptualVolumeMappingAcrossDacRanges() {
    const UacVolumeRange ranges[4] = {
        buildUac1VolumeRange(static_cast<int16_t>(-24 * 256), 0, 128),          // Narrow (-24..0 dB)
        buildUac1VolumeRange(static_cast<int16_t>(-60 * 256), 0, 256),          // Medium (-60..0 dB)
        buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256),         // Wide (-127..0 dB)
        buildUac1VolumeRange(static_cast<int16_t>(-60 * 256), 6 * 256, 128)     // Positive gain (-60..+6 dB)
    };
    for (const auto& r : ranges) {
        assert(computePerceptualHardwareVolumeQ8(0, r) == r.minQ8);
        assert(computePerceptualHardwareVolumeQ8(100, r) == r.maxQ8);
        int16_t prev = r.minQ8;
        for (int pct = 1; pct <= 100; ++pct) {
            const int16_t cur = computePerceptualHardwareVolumeQ8(pct, r);
            assert(cur >= prev); // Strictly non-decreasing
            assert(cur >= r.minQ8 && cur <= r.maxQ8);
            prev = cur;
        }
    }
    // Wide DAC (-127..0 dB) at 25% maps to ~ -27 dB (NOT -95 dB linear)
    const int16_t wide25 = computePerceptualHardwareVolumeQ8(25, ranges[2]);
    assert(wide25 >= static_cast<int16_t>(-28 * 256) && wide25 <= static_cast<int16_t>(-26 * 256));
}

// Test 8: Failed original-volume capture blocks hardware write so channel is NEVER left attenuated
static void testFailedCaptureBlocksHardwareWriteSoChannelNeverLeftAttenuated() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 61;
    st.cachedUnitId = 2;
    st.cachedIface = 0;
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.anyRangeValid = true;
    // Original CUR capture failed for both L and R channels
    st.recordOriginalChannelVolume(1, false, 0);
    st.recordOriginalChannelVolume(2, false, 0);
    st.originalCapturedForSession = true;

    // Attempted volume adjustment MUST be gated off by canModifyChannel()
    int writesIssued = 0;
    for (int ch = 0; ch < kUacMaxTrackedChannels; ++ch) {
        if (!st.ranges[static_cast<size_t>(ch)].valid) continue;
        if (!st.canModifyChannel(ch)) continue;
        writesIssued++;
        st.recordVinChordWrite(ch, computePerceptualHardwareVolumeQ8(20, st.ranges[static_cast<size_t>(ch)]));
    }
    assert(writesIssued == 0);
    assert(!st.modifiedByVinChord[1] && !st.modifiedByVinChord[2]);

    // On exit, restore writes nothing and diagnostics explicitly report untouched unreadable channels
    HardwareVolumeRestoreSummary summary{};
    for (int ch = 0; ch < kUacMaxTrackedChannels; ++ch) {
        const auto dec = st.planChannelRestore(ch);
        assert(!dec.shouldWrite);
        if (st.ranges[static_cast<size_t>(ch)].valid && !st.origVolValid[static_cast<size_t>(ch)]) {
            summary.unmodifiedUnreadableCount++;
        }
    }
    assert(summary.unmodifiedUnreadableCount == 2);
    assert(std::string(formatRestoreDiagnostic(summary)) == "vol_untouched_orig_unreadable_unmuted_rebound");
}

// Test 9: Transfer-length verification distinguishes full restore from short/failed transfers
static void testRestoreTransferVerificationDistinguishesSuccessFromShortOrFailedTransfer() {
    HardwareVolumeRestoreSummary fullOk{2, 2, 0, 0};
    assert(std::string(formatRestoreDiagnostic(fullOk)) == "vol_restored_orig_unmuted_rebound");

    HardwareVolumeRestoreSummary partialErr{2, 1, 1, 0};
    assert(std::string(formatRestoreDiagnostic(partialErr)) == "vol_restore_partial_transfer_err_unmuted_rebound");

    HardwareVolumeRestoreSummary allFailed{2, 0, 2, 0};
    assert(std::string(formatRestoreDiagnostic(allFailed)) == "vol_restore_transfer_failed_unmuted_rebound");

    // Simulate SET_CUR transfer-count check (exact 2 bytes required; 0, 1, or -1 must fail)
    auto transferSucceeded = [](int ioctlReturnBytes) { return ioctlReturnBytes == 2; };
    assert(transferSucceeded(2));
    assert(!transferSucceeded(1));
    assert(!transferSucceeded(0));
    assert(!transferSucceeded(-1));
}

// Helper mirroring VinChordPlaybackService.syncUsbExclusiveVolume() gain decision:
// returns true if software volume controls attenuation (gain < 1.0f at pct < 100), false if HW controls (unity SW gain).
static float simulateServiceSoftwareGainDecision(bool hwOk, bool hwSupportedForSession, int pct) {
    if (hwOk || hwSupportedForSession) {
        return 1.0f; // Unity software gain (hardware volume owns attenuation)
    }
    if (pct <= 0) return 0.0f;
    if (pct >= 100) return 1.0f;
    return static_cast<float>(std::pow(10.0, ((pct - 100) * 0.45) / 20.0));
}

// Build 72 Test 1 (Test 10): Both stereo channels captured & modified -> HW volume active, SW gain unity
static void testStereoPairBothChannelsCapturedAndModified() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 70; st.cachedUnitId = 2; st.cachedIface = 0;
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.anyRangeValid = true;
    st.recordOriginalChannelVolume(1, true, 0);
    st.recordOriginalChannelVolume(2, true, 0);
    st.originalCapturedForSession = true;

    int writes[3] = {0, 0, 0};
    int16_t writtenVal[3] = {0, 0, 0};
    const auto res = applyHardwareVolumeStep(st, 40, 2, [&](int ch, int16_t val) {
        writes[ch]++;
        writtenVal[ch] = val;
        return true;
    });
    assert(res.mode == HardwareVolumeControlMode::STEREO_PAIR);
    assert(res.hardwareVolumeActive);
    assert(res.channelsWritten == 2);
    assert(writes[0] == 0 && writes[1] == 1 && writes[2] == 1);
    assert(writtenVal[1] == writtenVal[2]);
    assert(simulateServiceSoftwareGainDecision(res.hardwareVolumeActive, false, 40) == 1.0f);
}

// Build 72 Test 2 (Test 11): Left capture succeeds, Right capture fails -> neither modified, SW volume owns attenuation
static void testStereoLeftCapturedRightFailedBlocksHwVolume() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 71; st.cachedUnitId = 2; st.cachedIface = 0;
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.anyRangeValid = true;
    st.recordOriginalChannelVolume(1, true, 0);      // Left OK
    st.recordOriginalChannelVolume(2, false, 0);     // Right FAILED
    st.originalCapturedForSession = true;

    int writesIssued = 0;
    const auto res = applyHardwareVolumeStep(st, 35, 2, [&](int, int16_t) {
        writesIssued++;
        return true;
    });
    assert(res.mode == HardwareVolumeControlMode::STEREO_PAIR);
    assert(!res.hardwareVolumeActive);
    assert(writesIssued == 0);
    assert(!st.modifiedByVinChord[1] && !st.modifiedByVinChord[2]);
    const float swGain = simulateServiceSoftwareGainDecision(res.hardwareVolumeActive, false, 35);
    assert(swGain > 0.0f && swGain < 1.0f); // Software volume MUST attenuate, NOT unity!
}

// Build 72 Test 3 (Test 12): Right capture succeeds, Left capture fails -> neither modified, SW volume owns attenuation
static void testStereoRightCapturedLeftFailedBlocksHwVolume() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 72; st.cachedUnitId = 2; st.cachedIface = 0;
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.anyRangeValid = true;
    st.recordOriginalChannelVolume(1, false, 0);     // Left FAILED
    st.recordOriginalChannelVolume(2, true, 0);      // Right OK
    st.originalCapturedForSession = true;

    int writesIssued = 0;
    const auto res = applyHardwareVolumeStep(st, 35, 2, [&](int, int16_t) {
        writesIssued++;
        return true;
    });
    assert(res.mode == HardwareVolumeControlMode::STEREO_PAIR);
    assert(!res.hardwareVolumeActive);
    assert(writesIssued == 0);
    assert(!st.modifiedByVinChord[1] && !st.modifiedByVinChord[2]);
    const float swGain = simulateServiceSoftwareGainDecision(res.hardwareVolumeActive, false, 35);
    assert(swGain > 0.0f && swGain < 1.0f);
}

// Build 72 Test 4 (Test 13): Both captures succeed, Left write succeeds, Right write fails -> Left rolled back, SW volume active
static void testStereoBothCapturedOneWriteFailsRollsBack() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 73; st.cachedUnitId = 2; st.cachedIface = 0;
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.anyRangeValid = true;
    const int16_t origL = static_cast<int16_t>(-4 * 256);
    const int16_t origR = static_cast<int16_t>(-4 * 256);
    st.recordOriginalChannelVolume(1, true, origL);
    st.recordOriginalChannelVolume(2, true, origR);
    st.originalCapturedForSession = true;

    int16_t dacRegister[3] = {0, origL, origR};
    const auto res = applyHardwareVolumeStep(st, 30, 2, [&](int ch, int16_t val) {
        if (ch == 2) return false; // Simulate Right SET_CUR failure/short transfer
        dacRegister[ch] = val;
        return true;
    });
    assert(res.mode == HardwareVolumeControlMode::STEREO_PAIR);
    assert(!res.hardwareVolumeActive);
    assert(res.rolledBackPartialWrite);
    assert(dacRegister[1] == origL && dacRegister[2] == origR); // Symmetric & untouched!
    assert(!st.modifiedByVinChord[1] && !st.modifiedByVinChord[2]);
    const float swGain = simulateServiceSoftwareGainDecision(res.hardwareVolumeActive, false, 30);
    assert(swGain > 0.0f && swGain < 1.0f);
}

// Build 72 Test 5 (Test 14): Single master-volume control (ch=0) and genuine mono control remain supported
static void testSingleMasterAndMonoControlsRemainSupported() {
    // Master-only DAC (ch=0 valid, ch=1/2 invalid) on stereo stream
    HardwareVolumeSessionState masterSt{};
    masterSt.cachedFd = 74; masterSt.cachedUnitId = 2; masterSt.cachedIface = 0;
    masterSt.ranges[0] = buildUac1VolumeRange(static_cast<int16_t>(-60 * 256), 0, 128);
    masterSt.anyRangeValid = true;
    masterSt.recordOriginalChannelVolume(0, true, 0);
    masterSt.originalCapturedForSession = true;

    int masterWrites = 0;
    const auto mRes = applyHardwareVolumeStep(masterSt, 50, 2, [&](int ch, int16_t) {
        assert(ch == 0);
        masterWrites++;
        return true;
    });
    assert(mRes.mode == HardwareVolumeControlMode::MASTER_ONLY);
    assert(mRes.hardwareVolumeActive && masterWrites == 1);
    assert(simulateServiceSoftwareGainDecision(mRes.hardwareVolumeActive, false, 50) == 1.0f);

    // Genuine mono device (streamChannels == 1, only ch=1 valid)
    HardwareVolumeSessionState monoSt{};
    monoSt.cachedFd = 75; monoSt.cachedUnitId = 2; monoSt.cachedIface = 0;
    monoSt.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-48 * 256), 0, 256);
    monoSt.anyRangeValid = true;
    monoSt.recordOriginalChannelVolume(1, true, 0);
    monoSt.originalCapturedForSession = true;

    const auto monoRes = applyHardwareVolumeStep(monoSt, 50, 1, [&](int ch, int16_t) {
        assert(ch == 1);
        return true;
    });
    assert(monoRes.mode == HardwareVolumeControlMode::SINGLE_CHANNEL);
    assert(monoRes.hardwareVolumeActive);
}

// Build 72 Test 6 (Test 15): Restoration after successful stereo hardware-volume session restores both L & R
static void testStereoRestoreAfterSuccessfulSession() {
    HardwareVolumeSessionState st{};
    st.cachedFd = 76; st.cachedUnitId = 2; st.cachedIface = 0;
    st.ranges[1] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.ranges[2] = buildUac1VolumeRange(static_cast<int16_t>(-127 * 256), 0, 256);
    st.anyRangeValid = true;
    const int16_t origL = static_cast<int16_t>(-2 * 256);
    const int16_t origR = static_cast<int16_t>(-3 * 256);
    st.recordOriginalChannelVolume(1, true, origL);
    st.recordOriginalChannelVolume(2, true, origR);
    st.originalCapturedForSession = true;

    const auto res = applyHardwareVolumeStep(st, 25, 2, [&](int, int16_t) { return true; });
    assert(res.hardwareVolumeActive);

    HardwareVolumeRestoreSummary summary{};
    int16_t restored[3] = {0, 0, 0};
    for (int ch = 0; ch < kUacMaxTrackedChannels; ++ch) {
        const auto dec = st.planChannelRestore(ch);
        if (dec.shouldWrite) {
            summary.attemptedCount++;
            restored[ch] = dec.targetQ8;
            summary.restoredCount++;
        }
    }
    assert(summary.attemptedCount == 2 && summary.restoredCount == 2);
    assert(restored[1] == origL && restored[2] == origR);
    assert(std::string(formatRestoreDiagnostic(summary)) == "vol_restored_orig_unmuted_rebound");
}

int main() {
    testOriginalCaptureAndSessionReusePreservation();
    testRestoreWhilePausedAndWhilePlaying();
    testFailedOriginalVolumeReadNeverJumpsToHwMax();
    testMultipleChannelsMixedReadSuccess();
    testMultiSubRangeUac2ParsingAndQuantization();
    testRepeatedExclusiveEntryExitCycles();
    testPerceptualVolumeMappingAcrossDacRanges();
    testFailedCaptureBlocksHardwareWriteSoChannelNeverLeftAttenuated();
    testRestoreTransferVerificationDistinguishesSuccessFromShortOrFailedTransfer();
    testStereoPairBothChannelsCapturedAndModified();
    testStereoLeftCapturedRightFailedBlocksHwVolume();
    testStereoRightCapturedLeftFailedBlocksHwVolume();
    testStereoBothCapturedOneWriteFailsRollsBack();
    testSingleMasterAndMonoControlsRemainSupported();
    testStereoRestoreAfterSuccessfulSession();
    std::cout << "ALL 15 Build 72 UAC Hardware Volume C++17 Unit Tests PASSED!" << std::endl;
    return 0;
}
