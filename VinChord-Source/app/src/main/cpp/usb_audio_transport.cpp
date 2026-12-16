#include <jni.h>
#include <linux/usbdevice_fs.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <sys/resource.h>
#include <unistd.h>
#include "uac_volume_control.h"
#include "usb_init_handshake.h"
#include "usb_teardown_diagnostics.h"
#include "uac2_clock_range.h"
#include <algorithm>
#include <array>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include <android/log.h>

#define USB_LOG_TAG "VinChordUsbEngine"
#define USB_LOGI(...) __android_log_print(ANDROID_LOG_INFO, USB_LOG_TAG, __VA_ARGS__)
#define USB_LOGW(...) __android_log_print(ANDROID_LOG_WARN, USB_LOG_TAG, __VA_ARGS__)

#ifndef USBDEVFS_GET_SPEED
#define USBDEVFS_GET_SPEED _IO('U', 31)
#endif

namespace vinchord {

// Lock-free Single-Producer Single-Consumer (SPSC) byte ring buffer for real-time USB PCM streaming.
// Producer (ExoPlayer PlaybackThread) owns writePos_; consumer (isoWorkerLoop) owns readPos_.
// Seek/flush requests use an atomic epoch consumed lock-free on the consumer thread — zero mutexes in RT path.
class UsbPcmRing {
public:
    UsbPcmRing(size_t capacityBytes, size_t frameBytes)
        : frameBytes_(frameBytes > 0 ? frameBytes : 4),
          cap_(((capacityBytes / frameBytes_) > 0 ? (capacityBytes / frameBytes_) : 1024) * frameBytes_),
          buf_(cap_, 0) {}

    size_t capacity() const { return cap_; }

    size_t readableBytes() const {
        const uint64_t w = writePos_.load(std::memory_order_acquire);
        uint64_t r = readPos_.load(std::memory_order_acquire);
        if (flushReqEpoch_.load(std::memory_order_acquire) != flushAckEpoch_.load(std::memory_order_acquire)) {
            const uint64_t target = flushTargetWritePos_.load(std::memory_order_acquire);
            if (target > r) r = std::min(target, w);
        }
        return (w >= r) ? static_cast<size_t>(std::min<uint64_t>(w - r, cap_)) : 0;
    }

    size_t writableBytes() const {
        const uint64_t w = writePos_.load(std::memory_order_acquire);
        const uint64_t r = readPos_.load(std::memory_order_acquire);
        const uint64_t used = (w >= r) ? std::min<uint64_t>(w - r, cap_) : 0;
        return cap_ - static_cast<size_t>(used);
    }

    size_t write(const uint8_t* src, size_t len) {
        if (!src || len == 0) return 0;
        const uint64_t w = writePos_.load(std::memory_order_relaxed);
        const uint64_t r = readPos_.load(std::memory_order_acquire);
        const uint64_t used = (w >= r) ? std::min<uint64_t>(w - r, cap_) : 0;
        const size_t avail = cap_ - static_cast<size_t>(used);
        const size_t n = (std::min(len, avail) / frameBytes_) * frameBytes_;
        if (n == 0) return 0;
        const size_t wOff = static_cast<size_t>(w % cap_);
        const size_t first = std::min(n, cap_ - wOff);
        std::memcpy(buf_.data() + wOff, src, first);
        if (n > first) {
            std::memcpy(buf_.data(), src + first, n - first);
        }
        writePos_.store(w + n, std::memory_order_release);
        return n;
    }

    // Consumer-thread-only lock-free flush acknowledgement.
    // Must also be invoked while paused so flush() during pause/BUFFERING immediately
    // reclaims ring capacity without any SPSC data race.
    void ackPendingFlush() {
        const uint64_t req = flushReqEpoch_.load(std::memory_order_acquire);
        if (req != flushAckEpoch_.load(std::memory_order_relaxed)) {
            const uint64_t r = readPos_.load(std::memory_order_relaxed);
            const uint64_t latestW = writePos_.load(std::memory_order_acquire);
            const uint64_t target = flushTargetWritePos_.load(std::memory_order_acquire);
            const uint64_t newR = std::max(r, std::min(target, latestW));
            readPos_.store(newR, std::memory_order_release);
            flushAckEpoch_.store(req, std::memory_order_release);
        }
    }

    size_t read(uint8_t* dst, size_t len) {
        if (!dst || len == 0) return 0;
        // Consume any pending flush request lock-free on the consumer thread without dropping post-flush writes
        ackPendingFlush();
        uint64_t r = readPos_.load(std::memory_order_relaxed);
        const uint64_t w = writePos_.load(std::memory_order_acquire);
        const size_t avail = (w >= r) ? static_cast<size_t>(std::min<uint64_t>(w - r, cap_)) : 0;
        const size_t n = (std::min(len, avail) / frameBytes_) * frameBytes_;
        if (n == 0) return 0;
        const size_t rOff = static_cast<size_t>(r % cap_);
        const size_t first = std::min(n, cap_ - rOff);
        std::memcpy(dst, buf_.data() + rOff, first);
        if (n > first) {
            std::memcpy(dst + first, buf_.data(), n - first);
        }
        readPos_.store(r + n, std::memory_order_release);
        return n;
    }

    void clear() {
        const uint64_t snap = writePos_.load(std::memory_order_acquire);
        flushTargetWritePos_.store(snap, std::memory_order_release);
        flushReqEpoch_.fetch_add(1, std::memory_order_acq_rel);
    }

private:
    size_t frameBytes_;
    size_t cap_;
    std::vector<uint8_t> buf_;
    std::atomic<uint64_t> readPos_{0};
    std::atomic<uint64_t> writePos_{0};
    std::atomic<uint64_t> flushTargetWritePos_{0};
    std::atomic<uint64_t> flushReqEpoch_{0};
    std::atomic<uint64_t> flushAckEpoch_{0};
};


// Explicit USB URB lifecycle states to guarantee memory safety across kernel/xHCI delays.
// Backing memory is NEVER freed while an URB is in SUBMITTED or CANCEL_REQUESTED state.
enum class UrbState : uint8_t {
    ALLOCATED = 0,
    SUBMITTED = 1,
    CANCEL_REQUESTED = 2,
    REAPED = 3,
    QUARANTINED = 4
};

struct UrbSlot {
    int slotId = -1;
    bool isFeedback = false;
    UrbState state = UrbState::ALLOCATED;
    int submittedFrames = 0;
    std::vector<uint8_t> dataBuf;
    std::vector<uint8_t> urbMeta;

    struct usbdevfs_urb* urbPtr() {
        return reinterpret_cast<struct usbdevfs_urb*>(urbMeta.data());
    }
};

// Terminal safety quarantine: if a wedged host controller fails to return a cancelled URB
// within bounded shutdown time (and fd is not ENODEV/EBADF), we retain ownership here
// rather than freeing memory that the kernel DMA/xHCI ring might still reference.
// Centralized JNI transport status codes (mapped 1:1 to Kotlin UsbOutputStatus enum).
static constexpr int kStatusReady = 0;
static constexpr int kStatusGenericError = -1;
static constexpr int kStatusDeviceRemovedConfirmed = -10;   // ENODEV / -ENODEV / POLLHUP
static constexpr int kStatusFileDescriptorInvalid = -11;    // EBADF / POLLNVAL (NOT proven physical unplug)
static constexpr int kStatusUsbEndpointShutdown = -12;      // ESHUTDOWN / ENOENT
static constexpr int kStatusUsbTransportFailed = -13;       // EPROTO / EILSEQ / ETIME / EPIPE / POLLERR
static constexpr int kStatusStaleGeneration = -14;          // Superseded stream generation
static constexpr int kStatusQuarantineExhausted = -15;      // Process-wide URB quarantine capacity full

// Process-wide URB quarantine reservation pool.
// Each session has at most kOutUrbCount (6) OUT URBs + 1 optional feedback IN URB = 7 URBs.
// kMaxQuarantineCapacity = 14 guarantees up to 2 worst-case sessions without unbounded memory growth.
// Invariant enforced under gQuarantineMutex:
//   gQuarantinedCount + gActiveReservations <= kMaxQuarantineCapacity  at every instant.
// Quarantined URB memory is retained until process exit (never reclaimed by a timer).
static constexpr int kOutUrbCountConst = 6;
static constexpr int64_t kMaxUrbPerSession = kOutUrbCountConst + 1;
static constexpr int64_t kMaxQuarantineCapacity = kMaxUrbPerSession * 2;

static std::mutex gQuarantineMutex;
static std::vector<std::shared_ptr<UrbSlot>> gQuarantinedUrbs;
static std::atomic<int64_t> gQuarantinedCount{0};
static std::atomic<int64_t> gActiveReservations{0};
static std::atomic<int64_t> gPeakQuarantinedCount{0};
static std::atomic<int64_t> gSessionsRefusedCapacity{0};

static bool tryReserveQuarantineCapacity(int64_t slotsNeeded) {
    std::lock_guard<std::mutex> qg(gQuarantineMutex);
    const int64_t curQ = gQuarantinedCount.load(std::memory_order_relaxed);
    const int64_t curR = gActiveReservations.load(std::memory_order_relaxed);
    if (curQ + curR + slotsNeeded > kMaxQuarantineCapacity) {
        gSessionsRefusedCapacity.fetch_add(1, std::memory_order_relaxed);
        return false;
    }
    gActiveReservations.store(curR + slotsNeeded, std::memory_order_release);
    return true;
}

static void releaseUnusedQuarantineReservation(int64_t unusedSlots) {
    if (unusedSlots <= 0) return;
    std::lock_guard<std::mutex> qg(gQuarantineMutex);
    const int64_t curR = gActiveReservations.load(std::memory_order_relaxed);
    gActiveReservations.store(std::max<int64_t>(0, curR - unusedSlots), std::memory_order_release);
}

static void convertReservationToQuarantine(const std::shared_ptr<UrbSlot>& slotObj) {
    std::lock_guard<std::mutex> qg(gQuarantineMutex);
    gQuarantinedUrbs.push_back(slotObj);
    const int64_t newQ = gQuarantinedCount.fetch_add(1, std::memory_order_acq_rel) + 1;
    const int64_t curR = gActiveReservations.load(std::memory_order_relaxed);
    gActiveReservations.store(std::max<int64_t>(0, curR - 1), std::memory_order_release);
    const int64_t prevPeak = gPeakQuarantinedCount.load(std::memory_order_relaxed);
    if (newQ > prevPeak) {
        gPeakQuarantinedCount.store(newQ, std::memory_order_relaxed);
    }
}

// ============================================================================
// USB 2.0 / UAC 1.0 / UAC 2.0 Standards Constants (Protocol-Defined)
// ============================================================================
static constexpr uint8_t kUsbReqTypeClassIfaceOut = 0x21;       // Host-to-device | Class | Interface
static constexpr uint8_t kUsbReqTypeClassIfaceIn = 0xA1;        // Device-to-host | Class | Interface
static constexpr uint8_t kUsbReqTypeClassEpOut = 0x22;          // Host-to-device | Class | Endpoint
static constexpr uint8_t kUsbReqTypeClassEpIn = 0xA2;           // Device-to-host | Class | Endpoint
static constexpr uint8_t kUacReqCur = 0x01;                     // UAC1 SET_CUR / UAC2 CUR
static constexpr uint8_t kUacReqRange = 0x02;                   // UAC2 RANGE
static constexpr uint8_t kUac1ReqGetCur = 0x81;                 // UAC1 GET_CUR
static constexpr uint8_t kUac1ReqGetMin = 0x82;                 // UAC1 GET_MIN
static constexpr uint8_t kUac1ReqGetMax = 0x83;                 // UAC1 GET_MAX
static constexpr uint8_t kUac1ReqGetRes = 0x84;                 // UAC1 GET_RES
static constexpr uint16_t kUacFuMuteControl = 0x0100;           // Feature Unit Mute Control selector
static constexpr uint16_t kUacFuVolumeControl = 0x0200;         // Feature Unit Volume Control selector
static constexpr uint16_t kUacCsSamFreqControl = 0x0100;        // Clock Source / Endpoint Sampling Freq Control
static constexpr uint16_t kUacCxClockSelectorControl = 0x0100;  // UAC2 Clock Selector Control
static constexpr int kUsbEpDirInMask = 0x80;                    // USB endpoint IN direction bit
static constexpr int kUsbSpeedFull = 2;                         // USB_SPEED_FULL (12 Mbps)
static constexpr int kUsbSpeedHigh = 3;                         // USB_SPEED_HIGH (480 Mbps)

// ============================================================================
// Centralized Device-Agnostic Operational & Safety Timing Constants
// ============================================================================
static constexpr useconds_t kPreStopMuteSettleUs = 12'000;      // 12 ms: hardware Feature Unit mute settle before stream stop
static constexpr useconds_t kIdleAltSettleUs = 20'000;          // 20 ms: USB host controller settle after switching to idle alt 0
static constexpr useconds_t kActiveAltSettleUs = 15'000;        // 15 ms: streaming alt-setting settle before clock readback
static constexpr useconds_t kDacPllLockDelayUs = 45'000;        // 45 ms: DAC PLL clock synthesizer lock window after rate/alt change
static constexpr useconds_t kIsoTeardownSettleUs = 35'000;      // 35 ms: host controller xHCI ISO TRB teardown settle before alt 0
// Extended xHCI settle windows used ONLY when strictAltBarrier is requested (e.g. MediaTek xhci-mtk)
static constexpr useconds_t kMtkPostClaimSettleUs = 200'000;    // 200 ms: post-claim settle for snd-usb-audio detach
static constexpr useconds_t kMtkIdleAltSettleUs = 100'000;      // 100 ms: DMA ring drain after parking at alt 0
static constexpr useconds_t kMtkPostClockSettleUs = 50'000;     // 50 ms: DAC PLL settle after pre-alt SET_CUR
static constexpr useconds_t kMtkActiveAltSettleUs = 100'000;    // 100 ms: xhci-mtk new DMA ring setup after target alt
static constexpr useconds_t kMtkDacPllLockDelayUs = 50'000;     // 50 ms: DAC PLL lock window on strict barrier
static constexpr useconds_t kClockReadbackRetryDelayUs = 15'000;// 15 ms: delay between UAC2 clock GET_CUR readback retries
static constexpr int kClockReadbackMaxAttempts = 3;             // Max UAC2 clock GET_CUR verification attempts
static constexpr useconds_t kVolCurRetryDelayUs = 10'000;       // 10 ms: settle delay before retrying failed volume CUR read
static constexpr int kVolCurMaxAttempts = 2;                    // Max attempts to capture original pre-session volume CUR
static constexpr int kUacVolumeTransferBytes = 2;               // UAC 16-bit Q8.8 volume control payload length
static constexpr int kMaxReconfigDelayMs = 500;                 // Upper safety clamp on profile-supplied reconfig delay (ms)
static constexpr int kSeekFadeDurationMs = 15;                  // 15 ms: click-free micro-fade on seek/unmute
static constexpr size_t kRingTargetDurationMs = 600;            // 600 ms: target SPSC ring buffer duration
static constexpr size_t kRingMinCapacityBytes = 131'072;        // 128 KiB: minimum SPSC ring buffer size
static constexpr int kWarmupMinMs = 75;                         // 75 ms: minimum silence prime for adaptive PLL lock
static constexpr int kWarmupMaxMs = 180;                        // 180 ms: maximum silence prime cap
static constexpr int kDefaultFallbackMaxPacketBytes = 512;      // Fallback max packet size if descriptor reports 0
static constexpr int kInitialHardwareVolumePct = 85;            // Default audible hardware volume percent on open
static constexpr unsigned int kCtrlTimeoutClockSelectMs = 300;  // UAC2 clock selector control timeout (ms)
static constexpr unsigned int kCtrlTimeoutVolumeRangeMs = 250;  // Feature Unit volume RANGE/MIN/MAX timeout (ms)
static constexpr unsigned int kCtrlTimeoutVolumeSetMs = 100;    // Feature Unit volume/mute SET_CUR timeout (ms)
static constexpr unsigned int kCtrlTimeoutMuteSetMs = 150;      // Feature Unit explicit mute gate SET_CUR timeout (ms)
static constexpr unsigned int kCtrlTimeoutRateSetMs = 500;      // Sample-rate SET_CUR control timeout (ms)
static constexpr unsigned int kCtrlTimeoutRateGetMs = 300;      // Sample-rate GET_CUR readback timeout (ms)
static constexpr unsigned int kCtrlTimeoutClockRangeMs = 300;   // UAC2 CS_SAM_FREQ_CONTROL GET_RANGE timeout (ms)
static constexpr uint16_t kUacCsClockValidControl = 0x0200;     // UAC2 CS_CLOCK_VALID_CONTROL (0x02 << 8)
static constexpr int kWorkerPollTimeoutMs = 20;                 // Main ISO worker poll() wake interval (ms)
static constexpr int kInitUrbHandshakeTimeoutMs = 120;          // Bounded initial URB submit handshake deadline (ms)
static constexpr int kWorkerTargetNice = -19;                   // ANDROID_PRIORITY_URGENT_AUDIO target nice value
static constexpr int kHighSpeedPacketsPerUrb = 64;              // 8.0 ms/URB at 8000 pps (48 ms 6-URB pipeline; halves nice -19 wakeups for thermal efficiency)
static constexpr int kFullSpeedPacketsPerUrb = 8;               // 8.0 ms/URB at 1000 pps (48 ms 6-URB pipeline)
static constexpr int kShutdownReapBudgetMs = 500;               // Bounded URB reap deadline on shutdown to prevent ANR (ms)
static constexpr int kShutdownPollIntervalMs = 15;              // Shutdown reap poll() wake interval (ms)
static constexpr int kFeedbackStableThreshold = 4;              // Consecutive valid feedback packets before locking rate
static constexpr int64_t kMuteGateMinUrbs = 4;                  // Minimum reaped URBs before releasing hardware mute gate
static constexpr int64_t kMuteGateLeadTimeMs = 60;              // Target silence lead time (ms) before hardware unmute

// Move-only RAII ownership token for process-wide URB quarantine capacity reservations.
// Ownership transfer invariant:
// - Acquired in configure() via tryAcquire() BEFORE std::thread construction.
// - Transferred EXACTLY ONCE into isoWorkerLoop(QuarantineReservationToken) via std::move.
// - If std::thread construction throws, either the unmoved token in configure() or the
//   decay-copied token destroyed during std::thread unwinding releases all reserved slots
//   EXACTLY ONCE, preserving: gQuarantinedCount + gActiveReservations <= kMaxQuarantineCapacity.
// - Inside isoWorkerLoop(), each quarantined URB calls markConvertedToQuarantine() (since
//   convertReservationToQuarantine() already moved that 1 slot from gActiveReservations to
//   gQuarantinedCount), and ~QuarantineReservationToken() releases remaining unused slots once.
class QuarantineReservationToken {
public:
    QuarantineReservationToken() = default;
    ~QuarantineReservationToken() { releaseAll(); }

    QuarantineReservationToken(const QuarantineReservationToken&) = delete;
    QuarantineReservationToken& operator=(const QuarantineReservationToken&) = delete;

    QuarantineReservationToken(QuarantineReservationToken&& other) noexcept
        : remaining_(other.remaining_) {
        other.remaining_ = 0;
    }

    QuarantineReservationToken& operator=(QuarantineReservationToken&& other) noexcept {
        if (this != &other) {
            releaseAll();
            remaining_ = other.remaining_;
            other.remaining_ = 0;
        }
        return *this;
    }

    static QuarantineReservationToken tryAcquire(int64_t slotsNeeded) {
        if (slotsNeeded <= 0) return QuarantineReservationToken{};
        if (!tryReserveQuarantineCapacity(slotsNeeded)) {
            return QuarantineReservationToken{};
        }
        return QuarantineReservationToken(slotsNeeded);
    }

    bool valid() const { return remaining_ > 0; }
    int64_t remaining() const { return remaining_; }

    void markConvertedToQuarantine() {
        if (remaining_ > 0) {
            remaining_--;
        }
    }

    void releaseAll() {
        if (remaining_ > 0) {
            releaseUnusedQuarantineReservation(remaining_);
            remaining_ = 0;
        }
    }

private:
    explicit QuarantineReservationToken(int64_t slots) : remaining_(slots) {}
    int64_t remaining_ = 0;
};

// Strict terminal error classifiers:
// - Physical removal: ONLY ENODEV / -ENODEV / POLLHUP.
// - Invalid FD: EBADF / POLLNVAL (never falsely claimed as physical unplug; skips unsafe ioctls on bad fd).
// - Endpoint shutdown: ESHUTDOWN / ENOENT (does not prove physical unplug).
// - Transport/protocol failure: EPIPE / EPROTO / EILSEQ / ETIME / POLLERR.
static int classifyErrnoToStatus(int err) {
    if (err == ENODEV) return kStatusDeviceRemovedConfirmed;
    if (err == EBADF) return kStatusFileDescriptorInvalid;
    if (err == ESHUTDOWN || err == ENOENT) return kStatusUsbEndpointShutdown;
    if (err == EPIPE || err == EPROTO || err == EILSEQ || err == ETIME) return kStatusUsbTransportFailed;
    return kStatusReady;
}

static int classifyUrbStatus(int status) {
    if (status == -ENODEV) return kStatusDeviceRemovedConfirmed;
    if (status == -ESHUTDOWN) return kStatusUsbEndpointShutdown;
    if (status == -EPROTO || status == -EILSEQ || status == -ETIME || status == -EPIPE) return kStatusUsbTransportFailed;
    return kStatusReady;
}

struct TransportConfigSnapshot {
    int uacVersion = 1;
    int interfaceNumber = -1;
    int alternateSetting = 0;
    int outEndpointAddress = 0;
    int maxPacketSize = 512;
    int interval = 1;
    int feedbackEndpointAddress = 0;
    int clockSourceId = 0;
    int featureUnitId = 0;
    std::string shutdownReason = "none";
    std::string cleanupNote = "none";
};

// Clean-room Linux usbdevfs isochronous USB Audio Class (UAC 1.0 / UAC 2.0) engine.
// Features: dup(fd) ownership, USBDEVFS_GET_SPEED bus speed probing, UAC2 clock selector +
// GET_CUR readback verification, hardware RANGE volume + per-channel unmute, poll()-driven
// 6-URB pipelining, and optional UAC2 explicit feedback IN endpoint rate tracking.
class UsbAudioTransport {
public:
    /**
     * Queries exact supported sample rates directly from a UAC 2.0 Clock Source entity
     * using GET_RANGE (bRequest = 0x02) on CS_SAM_FREQ_CONTROL (wValue = 0x0100).
     * Never depends on Android AudioManager route reporting.
     */
    static std::vector<int> queryUac2SupportedRates(int rawFd, int clockSourceId, int controlInterfaceNumber) {
        if (rawFd < 0 || clockSourceId <= 0 || controlInterfaceNumber < 0) {
            return {};
        }
        uint8_t buf[514]{};
        struct usbdevfs_ctrltransfer ctrl{};
        ctrl.bRequestType = kUsbReqTypeClassIfaceIn;
        ctrl.bRequest = kUacReqRange;
        ctrl.wValue = kUacCsSamFreqControl;
        ctrl.wIndex = static_cast<uint16_t>(((clockSourceId & 0xFF) << 8) | (controlInterfaceNumber & 0xFF));
        ctrl.wLength = static_cast<uint16_t>(sizeof(buf));
        ctrl.timeout = kCtrlTimeoutClockRangeMs;
        ctrl.data = buf;
        const int rc = ioctl(rawFd, USBDEVFS_CONTROL, &ctrl);
        if (rc < 14) {
            return {};
        }
        return parseUac2ClockRangeResponse(buf, static_cast<size_t>(rc));
    }

    bool configure(
        int rawFd,
        int controlInterfaceNumber,
        int interfaceNumber,
        int alternateSetting,
        int outEndpointAddress,
        int maxPacketSize,
        int interval,
        int feedbackEndpointAddress,
        int feedbackMaxPacketSize,
        int feedbackInterval,
        int sampleRateHz,
        int channels,
        int subslotBytes,
        int uacVersion,
        int clockSourceId,
        int clockSelectorId,
        int clockSelectorPin,
        int featureUnitId,
        int reconfigDelayMs,
        bool sampleRateQuirk,
        int warmupMs,
        int64_t generationId = 0,
        bool strictAltBarrier = false
    ) {
        if (rawFd < 0 || channels <= 0 || subslotBytes <= 0 || sampleRateHz <= 0 || outEndpointAddress <= 0) {
            return false;
        }

        std::lock_guard<std::mutex> lifecycleGuard(lifecycleMutex_);

        // Reuse the claimed USB session & dupFd_ ONLY if same rawFd and prior session had no terminal error.
        const bool reuseSession = (dupFd_ >= 0 && lastRawFd_ == rawFd &&
                                   terminalStatus_.load(std::memory_order_acquire) == kStatusReady);

        // Zero-teardown in-place sample-rate switch: when the same DAC, interface, alternate setting,
        // endpoints, channel layout, and subslot width remain active, keep isoWorkerLoop and the
        // claimed alt-setting alive to avoid USBDEVFS_SETINTERFACE / xHCI bandwidth scheduler churn.
        // Avoid in-place step-down from Hi-Res (>48 kHz) to a lower rate while high-bandwidth
        // ISO URBs are active: several UAC2 DACs (e.g. CX31993/Audiocular D07 on MediaTek xHCI)
        // wedge their clock/endpoint if stepped down from 96/192 kHz without returning to alt 0 first.
        const bool isHiResStepDown = (sampleRateHz_ > 48000 && sampleRateHz < sampleRateHz_);
        const bool canAttemptInPlaceSwitch = reuseSession &&
            !strictAltBarrier &&
            !sampleRateQuirk &&
            !isHiResStepDown &&
            running_.load(std::memory_order_acquire) &&
            active_.load(std::memory_order_acquire) &&
            isoThread_.joinable() &&
            currentAltSetting_ == alternateSetting &&
            interfaceNumber_ == interfaceNumber &&
            outEndpointAddress_ == outEndpointAddress &&
            feedbackEndpointAddress_ == feedbackEndpointAddress &&
            channels_ == channels &&
            subslotBytes_ == subslotBytes &&
            uacVersion_ == uacVersion;

        bool inPlaceRateFailed = false;
        if (canAttemptInPlaceSwitch) {
            std::lock_guard<std::mutex> lock(mutex_);
            if (dupFd_ >= 0 && active_.load(std::memory_order_acquire) &&
                terminalStatus_.load(std::memory_order_acquire) == kStatusReady) {
                inPlaceSwitchHold_.store(true, std::memory_order_release);
                if (featureUnitId > 0) {
                    setFeatureUnitMuteLocked(featureUnitId, controlInterfaceNumber >= 0 ? controlInterfaceNumber : 0, true);
                }
                usleep(kPreStopMuteSettleUs);

                const int ctrlIface = controlInterfaceNumber >= 0 ? controlInterfaceNumber : 0;
                if (uacVersion == 2 && clockSelectorId > 0 && clockSelectorPin > 0) {
                    selectUac2ClockPin(clockSelectorId, ctrlIface, clockSelectorPin);
                }

                const bool rateSwitchedOk = setRateWithReadback(
                    uacVersion, clockSourceId, ctrlIface, outEndpointAddress, sampleRateHz
                );
                if (rateSwitchedOk && active_.load(std::memory_order_acquire) &&
                    terminalStatus_.load(std::memory_order_acquire) == kStatusReady) {
                    const useconds_t settleUs = std::max<useconds_t>(
                        kDacPllLockDelayUs,
                        static_cast<useconds_t>(std::min(std::max(reconfigDelayMs, 0), kMaxReconfigDelayMs)) * 1000U
                    );
                    usleep(settleUs);

                    sampleRateHz_ = sampleRateHz;
                    activeSampleRateHz_.store(sampleRateHz, std::memory_order_release);
                    clockSourceId_ = clockSourceId;
                    clockSelectorId_ = clockSelectorId;
                    clockSelectorPin_ = clockSelectorPin;
                    featureUnitId_ = featureUnitId;
                    controlInterfaceNumber_ = ctrlIface;

                    seekFadeTotalFrames_ = std::max((sampleRateHz_ * kSeekFadeDurationMs) / 1000, 1);
                    seekFadeRemainingFrames_.store(seekFadeTotalFrames_, std::memory_order_release);

                    // Allocate fresh ~600 ms ring buffer sized for the new sample rate + 75 ms silent warmup
                    const size_t bytesPerSec = static_cast<size_t>(sampleRateHz_) * static_cast<size_t>(frameBytes_);
                    const size_t ringCap = std::max<size_t>((bytesPerSec * kRingTargetDurationMs) / 1000, kRingMinCapacityBytes);
                    auto newRing = std::make_shared<UsbPcmRing>(ringCap, static_cast<size_t>(frameBytes_));
                    const size_t effectiveWarmup = static_cast<size_t>(std::clamp(std::max(warmupMs, kWarmupMinMs), kWarmupMinMs, kWarmupMaxMs));
                    const size_t warmupBytes = ((bytesPerSec * effectiveWarmup) / 1000 / static_cast<size_t>(frameBytes_)) * static_cast<size_t>(frameBytes_);
                    if (warmupBytes > 0) {
                        std::vector<uint8_t> silence(warmupBytes, 0);
                        newRing->write(silence.data(), silence.size());
                    }
                    {
                        std::lock_guard<std::mutex> rg(ringMutex_);
                        ring_ = newRing;
                    }

                    writtenBytes_.store(0, std::memory_order_relaxed);
                    consumedFrames_.store(0, std::memory_order_release);
                    underrunCount_.store(0, std::memory_order_relaxed);
                    feedbackFramesPerPktQ16_.store(0, std::memory_order_relaxed);
                    activeGenerationId_.store(generationId, std::memory_order_release);
                    paused_.store(true, std::memory_order_release);
                    muteGateBaselineReaped_.store(reapedUrbs_.load(std::memory_order_relaxed), std::memory_order_release);
                    unmuteReady_.store(false, std::memory_order_release);
                    pendingUnmute_.store(featureUnitId_ > 0, std::memory_order_release);
                    publishConfigSnapshotLocked("running", "active_inplace_switch");
                    rateEpoch_.fetch_add(1, std::memory_order_acq_rel);
                    inPlaceSwitchHold_.store(false, std::memory_order_release);

                    USB_LOGI("USB Engine v2 in-place rate switch: rate=%d readback=%d alt=%d gen=%lld (zero SET_INTERFACE)",
                             sampleRateHz_, rateReadbackHz_.load(), alternateSetting_, static_cast<long long>(generationId));
                    return true;
                }
                // DAC rejected in-place clock change (needs alt=0); fall through to full alt-setting reset
                inPlaceRateFailed = true;
                inPlaceSwitchHold_.store(false, std::memory_order_release);
                USB_LOGW("In-place rate switch to %d Hz rejected by DAC — falling back to full alt reset", sampleRateHz);
            } else {
                inPlaceSwitchHold_.store(false, std::memory_order_release);
            }
        }

        if (reuseSession) {
            {
                std::lock_guard<std::mutex> mg(mutex_);
                if (dupFd_ >= 0 && featureUnitId_ > 0) {
                    setFeatureUnitMuteLocked(featureUnitId_, controlInterfaceNumber_, true);
                }
            }
            usleep(kPreStopMuteSettleUs);
            stopStreamingOnlyLocked(true);
        } else {
            stopLocked();
        }

        std::lock_guard<std::mutex> lock(mutex_);
        if (dupFd_ < 0) {
            dupFd_ = dup(rawFd);
            if (dupFd_ < 0) {
                lastErrno_.store(errno, std::memory_order_relaxed);
                USB_LOGW("dup(fd) failed errno=%d", errno);
                return false;
            }
            lastRawFd_ = rawFd;
        }

        controlInterfaceNumber_ = controlInterfaceNumber >= 0 ? controlInterfaceNumber : 0;
        interfaceNumber_ = interfaceNumber;
        alternateSetting_ = alternateSetting;
        outEndpointAddress_ = outEndpointAddress;
        const int basePkt = maxPacketSize & 0x07FF;
        const int mult = ((maxPacketSize >> 11) & 0x03) + 1;
        maxPacketSize_ = (basePkt > 0) ? (basePkt * mult) : kDefaultFallbackMaxPacketBytes;
        interval_ = interval > 0 ? interval : 1;

        feedbackEndpointAddress_ = feedbackEndpointAddress;
        const int fbBase = feedbackMaxPacketSize & 0x07FF;
        feedbackMaxPacketSize_ = fbBase > 0 ? fbBase : 4;
        feedbackInterval_ = feedbackInterval > 0 ? feedbackInterval : 1;

        sampleRateHz_ = sampleRateHz;
        activeSampleRateHz_.store(sampleRateHz, std::memory_order_release);
        inPlaceSwitchHold_.store(false, std::memory_order_release);
        muteGateBaselineReaped_.store(0, std::memory_order_release);
        channels_ = channels;
        subslotBytes_ = subslotBytes;
        frameBytes_ = channels_ * subslotBytes_;
        uacVersion_ = uacVersion;
        clockSourceId_ = clockSourceId;
        clockSelectorId_ = clockSelectorId;
        clockSelectorPin_ = clockSelectorPin;
        featureUnitId_ = featureUnitId;

        submittedUrbs_.store(0, std::memory_order_relaxed);
        completedUrbs_.store(0, std::memory_order_relaxed);
        cancelledUrbs_.store(0, std::memory_order_relaxed);
        outstandingUrbs_.store(0, std::memory_order_relaxed);
        reapedUrbs_.store(0, std::memory_order_relaxed);
        // Capture prior error state BEFORE resetting counters so wedged-endpoint recovery actually runs
        const int prevErrBeforeReset = lastErrno_.load(std::memory_order_relaxed);
        const int prevTermStatus = terminalStatus_.load(std::memory_order_acquire);
        const bool priorEndpointWedged = inPlaceRateFailed ||
            prevErrBeforeReset == ETIMEDOUT || prevErrBeforeReset == ENOENT || prevErrBeforeReset == EPIPE ||
            prevTermStatus == kStatusUsbEndpointShutdown || prevTermStatus == kStatusUsbTransportFailed;

        terminalStatus_.store(kStatusReady, std::memory_order_release);
        publishConfigSnapshotLocked("running", "active");
        writtenBytes_.store(0, std::memory_order_relaxed);
        consumedFrames_.store(0, std::memory_order_relaxed);
        underrunCount_.store(0, std::memory_order_relaxed);
        maxUrbFillUs_.store(0, std::memory_order_relaxed);
        lastUrbStatus_.store(0, std::memory_order_relaxed);
        lastErrno_.store(0, std::memory_order_relaxed);
        rateReadbackHz_.store(0, std::memory_order_relaxed);
        feedbackFramesPerPktQ16_.store(0, std::memory_order_relaxed);
        fuUnmuted_.store(false, std::memory_order_relaxed);
        workerNiceBefore_.store(0, std::memory_order_relaxed);
        workerNiceActual_.store(0, std::memory_order_relaxed);
        workerNiceErrno_.store(0, std::memory_order_relaxed);
        workerPriorityVerified_.store(false, std::memory_order_relaxed);
        unmuteReady_.store(false, std::memory_order_release);
        activeGenerationId_.store(generationId, std::memory_order_release);
        // Start paused by default so turning Bit-Perfect ON while paused NEVER leaks audio
        paused_.store(true, std::memory_order_release);
        softwareGain_.store(1.0f, std::memory_order_release);
        active_.store(false, std::memory_order_release);

        // Probe actual USB bus speed (2 = Full-Speed, 3 = High-Speed, 5 = SuperSpeed)
        int speed = ioctl(dupFd_, USBDEVFS_GET_SPEED, nullptr);
        if (speed <= 0) {
            speed = (uacVersion_ == 2) ? kUsbSpeedHigh : kUsbSpeedFull;
        }
        busSpeed_.store(speed, std::memory_order_relaxed);

        // On strict xHCI barrier hosts (e.g. MediaTek xhci-mtk), allow snd-usb-audio detach to settle on fresh claims
        if (strictAltBarrier && !reuseSession) {
            usleep(kMtkPostClaimSettleUs);
        }

        // Ensure streaming interface is cleanly in idle alt 0 (without emitting a duplicate SET_INTERFACE)
        if (currentAltSetting_ != 0) {
            setAltSetting(interfaceNumber_, 0);
            usleep(strictAltBarrier ? kMtkIdleAltSettleUs : kIdleAltSettleUs);
        }
        if (reconfigDelayMs > 0) {
            usleep(static_cast<useconds_t>(std::min(reconfigDelayMs, kMaxReconfigDelayMs)) * 1000U);
        }

        // Select UAC2 Clock Selector pin if present
        if (uacVersion_ == 2 && clockSelectorId_ > 0 && clockSelectorPin_ > 0) {
            selectUac2ClockPin(clockSelectorId_, controlInterfaceNumber_, clockSelectorPin_);
        }

        // Pre-alt rate negotiation (preferred by many UAC2 controllers while parked at alt 0)
        if (!sampleRateQuirk) {
            setRateWithReadback(uacVersion_, clockSourceId_, controlInterfaceNumber_, outEndpointAddress_, sampleRateHz_);
            if (strictAltBarrier) {
                usleep(kMtkPostClockSettleUs);
            }
        }

        // If prior session died abruptly or left endpoint wedged (ETIMEDOUT/ENOENT/EPIPE/in-place fail),
        // clear halt (and reset USB device if previous endpoint hit ENOENT/ESHUTDOWN) before activating alt.
        if (priorEndpointWedged) {
            USB_LOGW("Prior USB session wedged (prevErr=%d prevTerm=%d inPlaceFail=%d) — clearing halt before alt=%d",
                     prevErrBeforeReset, prevTermStatus, inPlaceRateFailed ? 1 : 0, alternateSetting_);
            unsigned int ep = static_cast<unsigned int>(outEndpointAddress_);
            ioctl(dupFd_, USBDEVFS_CLEAR_HALT, &ep);
            if (!strictAltBarrier && (prevTermStatus == kStatusUsbEndpointShutdown || prevErrBeforeReset == ENOENT)) {
                ioctl(dupFd_, USBDEVFS_RESET, nullptr);
                usleep(80'000U);
                currentAltSetting_ = -1;
            }
        }

        // Activate streaming alternate setting (with one guarded USBDEVFS_RESET recovery if DAC was wedged)
        if (currentAltSetting_ != alternateSetting_) {
            if (!setAltSetting(interfaceNumber_, alternateSetting_)) {
                const int firstErr = errno;
                if (!strictAltBarrier && (firstErr == ETIMEDOUT || firstErr == ENOENT || firstErr == EPIPE)) {
                    USB_LOGW("USBDEVFS_SETINTERFACE iface=%d alt=%d errno=%d — attempting wedged-DAC CLEAR_HALT + RESET", interfaceNumber_, alternateSetting_, firstErr);
                    unsigned int ep = static_cast<unsigned int>(outEndpointAddress_);
                    ioctl(dupFd_, USBDEVFS_CLEAR_HALT, &ep);
                    ioctl(dupFd_, USBDEVFS_RESET, nullptr);
                    usleep(80'000U);
                    if (!setAltSetting(interfaceNumber_, alternateSetting_)) {
                        lastErrno_.store(errno, std::memory_order_relaxed);
                        USB_LOGW("USBDEVFS_SETINTERFACE retry failed iface=%d alt=%d errno=%d", interfaceNumber_, alternateSetting_, errno);
                        closeDupFdLocked();
                        return false;
                    }
                } else {
                    lastErrno_.store(firstErr, std::memory_order_relaxed);
                    USB_LOGW("USBDEVFS_SETINTERFACE failed iface=%d alt=%d errno=%d", interfaceNumber_, alternateSetting_, firstErr);
                    closeDupFdLocked();
                    return false;
                }
            }
            usleep(strictAltBarrier ? kMtkActiveAltSettleUs : kActiveAltSettleUs);
        }

        // Post-alt rate negotiation + readback verification
        if (!setRateWithReadback(uacVersion_, clockSourceId_, controlInterfaceNumber_, outEndpointAddress_, sampleRateHz_)) {
            const int rateErr = errno;
            if (uacVersion_ == 2 && clockSourceId_ > 0 && !strictAltBarrier) {
                USB_LOGW("UAC2 post-alt rate %d Hz failed (rb=%d errno=%d) — attempting CLEAR_HALT + USBDEVFS_RESET recovery",
                         sampleRateHz_, rateReadbackHz_.load(std::memory_order_relaxed), rateErr);
                unsigned int ep = static_cast<unsigned int>(outEndpointAddress_);
                ioctl(dupFd_, USBDEVFS_CLEAR_HALT, &ep);
                ioctl(dupFd_, USBDEVFS_RESET, nullptr);
                usleep(90'000U);
                currentAltSetting_ = -1;
                if (!setAltSetting(interfaceNumber_, alternateSetting_)) {
                    lastErrno_.store(errno, std::memory_order_relaxed);
                    terminalStatus_.store(classifyErrnoToStatus(errno), std::memory_order_release);
                    recordShutdownDiagnostics("post_reset_set_alt_failed", "uac2_rate_recovery_failed");
                    closeDupFdLocked();
                    return false;
                }
                usleep(strictAltBarrier ? kMtkActiveAltSettleUs : kActiveAltSettleUs);
                if (!setRateWithReadback(uacVersion_, clockSourceId_, controlInterfaceNumber_, outEndpointAddress_, sampleRateHz_)) {
                    lastErrno_.store(errno != 0 ? errno : EIO, std::memory_order_relaxed);
                    terminalStatus_.store(kStatusUsbTransportFailed, std::memory_order_release);
                    recordShutdownDiagnostics("uac2_rate_readback_failed", "uac2_rate_recovery_failed");
                    setAltSetting(interfaceNumber_, 0);
                    closeDupFdLocked();
                    return false;
                }
            } else if (strictAltBarrier && uacVersion_ == 2 && clockSourceId_ > 0) {
                USB_LOGW("UAC2 post-alt rate %d Hz failed on strict barrier host (rb=%d errno=%d) — skipping USBDEVFS_RESET for safe fallback",
                         sampleRateHz_, rateReadbackHz_.load(std::memory_order_relaxed), rateErr);
                lastErrno_.store(rateErr != 0 ? rateErr : EIO, std::memory_order_relaxed);
                terminalStatus_.store(kStatusUsbTransportFailed, std::memory_order_release);
                recordShutdownDiagnostics("uac2_rate_strict_barrier_fallback", "skipped_usbdevfs_reset");
                setAltSetting(interfaceNumber_, 0);
                closeDupFdLocked();
                return false;
            } else {
                USB_LOGW("Sample rate control failed for %d Hz (errno=%d), continuing best-effort", sampleRateHz_, rateErr);
            }
        }

        // Set initial hardware volume while keeping mute gate engaged until 3 silent URBs flush the DAC filter
        seekFadeTotalFrames_ = std::max((sampleRateHz_ * kSeekFadeDurationMs) / 1000, 1);
        seekFadeRemainingFrames_.store(0, std::memory_order_release);
        if (featureUnitId_ > 0) {
            const bool volOk = unmuteAndSetAudibleVolume(featureUnitId_, controlInterfaceNumber_, uacVersion_, kInitialHardwareVolumePct);
            fuUnmuted_.store(volOk, std::memory_order_relaxed);
            setFeatureUnitMuteLocked(featureUnitId_, controlInterfaceNumber_, true);
            pendingUnmute_.store(true, std::memory_order_release);
        } else {
            pendingUnmute_.store(false, std::memory_order_release);
        }

        // Allow DAC PLL clock synthesizer to lock cleanly after alt/rate switch (prevents clock-slip static)
        usleep(strictAltBarrier ? kMtkDacPllLockDelayUs : kDacPllLockDelayUs);

        // Allocate ~600 ms frame-aligned ring buffer (minimum 128 KB)
        const size_t bytesPerSec = static_cast<size_t>(sampleRateHz_) * static_cast<size_t>(frameBytes_);
        const size_t ringCap = std::max<size_t>((bytesPerSec * kRingTargetDurationMs) / 1000, kRingMinCapacityBytes);
        auto newRing = std::make_shared<UsbPcmRing>(ringCap, static_cast<size_t>(frameBytes_));
        {
            std::lock_guard<std::mutex> rg(ringMutex_);
            ring_ = newRing;
        }

        // Prime 75 ms of frame-aligned silence so the DAC adaptive PLL locks cleanly before audio starts
        const size_t effectiveWarmup = static_cast<size_t>(std::clamp(std::max(warmupMs, kWarmupMinMs), kWarmupMinMs, kWarmupMaxMs));
        const size_t warmupBytes = ((bytesPerSec * effectiveWarmup) / 1000 / static_cast<size_t>(frameBytes_)) * static_cast<size_t>(frameBytes_);
        if (warmupBytes > 0) {
            std::vector<uint8_t> silence(warmupBytes, 0);
            newRing->write(silence.data(), silence.size());
        }

        const bool willUseFeedback = (feedbackEndpointAddress_ > 0) &&
            ((feedbackEndpointAddress_ & kUsbEpDirInMask) != 0);
        const int64_t sessionReservation = kOutUrbCountConst + (willUseFeedback ? 1 : 0);
        QuarantineReservationToken reservationToken = QuarantineReservationToken::tryAcquire(sessionReservation);
        if (!reservationToken.valid()) {
            terminalStatus_.store(kStatusQuarantineExhausted, std::memory_order_release);
            recordShutdownDiagnostics("quarantine_capacity_exhausted", "blocked_before_urb_submit");
            USB_LOGW("Direct USB start refused: cannot reserve %lld URB quarantine slots (quar=%lld res=%lld cap=%lld)",
                     static_cast<long long>(sessionReservation),
                     static_cast<long long>(gQuarantinedCount.load(std::memory_order_relaxed)),
                     static_cast<long long>(gActiveReservations.load(std::memory_order_relaxed)),
                     static_cast<long long>(kMaxQuarantineCapacity));
            if (dupFd_ >= 0 && interfaceNumber_ >= 0 && currentAltSetting_ != 0) {
                setAltSetting(interfaceNumber_, 0);
            }
            closeDupFdLocked();
            {
                std::lock_guard<std::mutex> rg(ringMutex_);
                ring_.reset();
            }
            return false;
        }
        sessionReservedSlots_ = sessionReservation;
        initHandshake_.reset();
        running_.store(true, std::memory_order_release);
        active_.store(true, std::memory_order_release);
        try {
            // Ownership transfers EXACTLY ONCE into isoWorkerLoop(QuarantineReservationToken).
            isoThread_ = std::thread(&UsbAudioTransport::isoWorkerLoop, this, std::move(reservationToken));
        } catch (const std::exception& e) {
            // Release any unmoved slots (no-op if std::thread already unwound the moved decay-copy).
            reservationToken.releaseAll();
            sessionReservedSlots_ = 0;
            running_.store(false, std::memory_order_release);
            active_.store(false, std::memory_order_release);
            terminalStatus_.store(kStatusUsbTransportFailed, std::memory_order_release);
            recordShutdownDiagnostics("worker_thread_create_failed", e.what());
            USB_LOGW("Failed to launch USB iso worker thread: %s", e.what());
            if (dupFd_ >= 0) {
                if (featureUnitId_ > 0) {
                    setFeatureUnitMuteLocked(featureUnitId_, controlInterfaceNumber_, false);
                }
                if (interfaceNumber_ >= 0 && currentAltSetting_ != 0) {
                    setAltSetting(interfaceNumber_, 0);
                }
                closeDupFdLocked();
            }
            {
                std::lock_guard<std::mutex> rg(ringMutex_);
                ring_.reset();
            }
            return false;
        } catch (...) {
            reservationToken.releaseAll();
            sessionReservedSlots_ = 0;
            running_.store(false, std::memory_order_release);
            active_.store(false, std::memory_order_release);
            terminalStatus_.store(kStatusUsbTransportFailed, std::memory_order_release);
            recordShutdownDiagnostics("worker_thread_create_failed", "unknown_exception");
            USB_LOGW("Failed to launch USB iso worker thread: unknown exception");
            if (dupFd_ >= 0) {
                if (featureUnitId_ > 0) {
                    setFeatureUnitMuteLocked(featureUnitId_, controlInterfaceNumber_, false);
                }
                if (interfaceNumber_ >= 0 && currentAltSetting_ != 0) {
                    setAltSetting(interfaceNumber_, 0);
                }
                closeDupFdLocked();
            }
            {
                std::lock_guard<std::mutex> rg(ringMutex_);
                ring_.reset();
            }
            return false;
        }

        // Strict 120 ms initial URB handshake: ONLY InitialHandshakeOutcome::SUCCEEDED
        // (state == 1, active == true, terminalStatus == kStatusReady) may return true.
        // A pending state (0) after 120 ms, early worker exit, submission failure (-1), or
        // terminal USB error all fail configure() cleanly with full resource cleanup.
        const InitialHandshakeOutcome hsOutcome = initHandshake_.waitForOutcome(
            std::chrono::milliseconds(kInitUrbHandshakeTimeoutMs),
            active_,
            terminalStatus_,
            kStatusReady
        );
        if (hsOutcome != InitialHandshakeOutcome::SUCCEEDED) {
            const char* hsReason = formatHandshakeOutcome(hsOutcome);
            // Preserve original errno and terminalStatus for genuine submission/terminal errors;
            // only set kStatusUsbTransportFailed if no prior terminal status was recorded.
            if (terminalStatus_.load(std::memory_order_acquire) == kStatusReady) {
                terminalStatus_.store(kStatusUsbTransportFailed, std::memory_order_release);
            }
            running_.store(false, std::memory_order_release);
            active_.store(false, std::memory_order_release);
            if (isoThread_.joinable()) {
                isoThread_.join(); // Releases QuarantineReservationToken exactly once on worker exit
            }
            sessionReservedSlots_ = 0;

            const int termSt = terminalStatus_.load(std::memory_order_acquire);
            const bool fdSafeForIoctl = (termSt != kStatusDeviceRemovedConfirmed && termSt != kStatusFileDescriptorInvalid);
            const bool ctrlPipeHealthy = fdSafeForIoctl &&
                termSt != kStatusUsbEndpointShutdown &&
                fuUnmuted_.load(std::memory_order_relaxed);
            std::string cleanupNote = "handshake_failed_closed";
            if (dupFd_ >= 0) {
                if (ctrlPipeHealthy) {
                    if (featureUnitId_ > 0) {
                        cleanupNote = restoreHardwareVolumeBeforeRebindLocked();
                        setFeatureUnitMuteLocked(featureUnitId_, controlInterfaceNumber_, false);
                    }
                    if (interfaceNumber_ >= 0 && currentAltSetting_ != 0) {
                        setAltSetting(interfaceNumber_, 0);
                    }
                } else if (fdSafeForIoctl) {
                    if (interfaceNumber_ >= 0 && currentAltSetting_ != 0) {
                        setAltSetting(interfaceNumber_, 0);
                    }
                    cleanupNote = "skipped_vol_restore_endpoint_shutdown";
                } else {
                    cleanupNote = (termSt == kStatusDeviceRemovedConfirmed) ? "skipped_ioctl_enodev" : "skipped_ioctl_ebadf";
                }
                closeDupFdLocked();
            }
            lastRawFd_ = -1;
            {
                std::lock_guard<std::mutex> rg(ringMutex_);
                ring_.reset();
            }
            recordShutdownDiagnostics(hsReason, cleanupNote);
            USB_LOGW("USB Engine init handshake failed (%s, err=%d, termSt=%d) — cleaned up and returning false",
                     hsReason, lastErrno_.load(std::memory_order_relaxed), termSt);
            return false;
        }

        USB_LOGI("USB Engine v2 started: uac=%d speed=%d iface=%d alt=%d ep=0x%02x fb=0x%02x pkt=%d bInt=%d rate=%d readback=%d fu=%d",
                 uacVersion_, speed, interfaceNumber_, alternateSetting_, outEndpointAddress_,
                 feedbackEndpointAddress_, maxPacketSize_, interval_, sampleRateHz_,
                 rateReadbackHz_.load(), featureUnitId_);
        return true;
    }

    std::shared_ptr<UsbPcmRing> getRingSnapshot() const {
        std::lock_guard<std::mutex> rg(ringMutex_);
        return ring_;
    }

    int writePcmBytes(const uint8_t* data, size_t len, int64_t generationId = 0) {
        const int term = terminalStatus_.load(std::memory_order_acquire);
        if (term != kStatusReady) return term;
        if (!active_.load(std::memory_order_acquire) || !data || len == 0) return kStatusGenericError;
        if (generationId > 0 && generationId != activeGenerationId_.load(std::memory_order_acquire)) {
            return kStatusStaleGeneration;
        }
        auto r = getRingSnapshot();
        if (!r) return -1;
        const size_t n = r->write(data, len);
        writtenBytes_.fetch_add(static_cast<int64_t>(n), std::memory_order_relaxed);
        return static_cast<int>(n);
    }

    bool completePendingUnmute() {
        if (!unmuteReady_.load(std::memory_order_acquire) && !pendingUnmute_.load(std::memory_order_acquire)) {
            return true;
        }
        std::lock_guard<std::mutex> lock(mutex_);
        if (dupFd_ < 0 || featureUnitId_ <= 0) {
            unmuteReady_.store(false, std::memory_order_release);
            pendingUnmute_.store(false, std::memory_order_release);
            return true;
        }
        const int64_t reapedSinceMute = reapedUrbs_.load(std::memory_order_relaxed) - muteGateBaselineReaped_.load(std::memory_order_acquire);
        if (unmuteReady_.exchange(false, std::memory_order_acq_rel) ||
            (reapedSinceMute >= kMuteGateMinUrbs && pendingUnmute_.exchange(false, std::memory_order_acq_rel))) {
            pendingUnmute_.store(false, std::memory_order_release);
            setFeatureUnitMuteLocked(featureUnitId_, controlInterfaceNumber_, false);
            return true;
        }
        return false;
    }

    void setPaused(bool paused) {
        paused_.store(paused, std::memory_order_release);
    }

    void flush() {
        auto r = getRingSnapshot();
        if (r) {
            r->clear();
        }
        consumedFrames_.store(0, std::memory_order_release);
        seekFadeRemainingFrames_.store(seekFadeTotalFrames_, std::memory_order_release);
    }

    int64_t getConsumedFrames() const {
        return consumedFrames_.load(std::memory_order_acquire);
    }

    int64_t getQueuedBytes() const {
        auto r = getRingSnapshot();
        return r ? static_cast<int64_t>(r->readableBytes()) : 0;
    }

    int64_t getFreeBytes() const {
        auto r = getRingSnapshot();
        return r ? static_cast<int64_t>(r->writableBytes()) : 0;
    }

    bool setHardwareVolume(int featureUnitId, int uacVersion, int volumePercent) {
        std::lock_guard<std::mutex> lock(mutex_);
        if (dupFd_ < 0 || featureUnitId <= 0) return false;
        if (unmuteReady_.exchange(false, std::memory_order_acq_rel)) {
            setFeatureUnitMuteLocked(featureUnitId, controlInterfaceNumber_, false);
        }
        return unmuteAndSetAudibleVolume(featureUnitId, controlInterfaceNumber_, uacVersion, volumePercent);
    }

    void setSoftwareGain(float linearGain) {
        const float clamped = linearGain < 0.0f ? 0.0f : (linearGain > 1.0f ? 1.0f : linearGain);
        softwareGain_.store(clamped, std::memory_order_release);
    }

    void stopStreamingOnly(bool resetToIdleAlt = true) {
        std::lock_guard<std::mutex> lifecycleGuard(lifecycleMutex_);
        stopStreamingOnlyLocked(resetToIdleAlt);
    }

    void stop() {
        std::lock_guard<std::mutex> lifecycleGuard(lifecycleMutex_);
        stopLocked();
    }

    int getTerminalStatus() const {
        return terminalStatus_.load(std::memory_order_acquire);
    }

    bool isDisconnected() const {
        return terminalStatus_.load(std::memory_order_acquire) == kStatusDeviceRemovedConfirmed;
    }

    bool hasTransportError() const {
        const int st = terminalStatus_.load(std::memory_order_acquire);
        return st != kStatusReady && st != kStatusDeviceRemovedConfirmed;
    }

    int64_t getQuarantinedUrbCount() const {
        return gQuarantinedCount.load(std::memory_order_acquire);
    }

    void stopStreamingOnlyLocked(bool resetToIdleAlt = true) {
        running_.store(false, std::memory_order_release);
        if (isoThread_.joinable()) {
            isoThread_.join();
        }
        // Let host controller (especially MediaTek xhci_mtk_hcd_v2) finish ISO TRB teardown cleanly
        usleep(kIsoTeardownSettleUs);
        std::lock_guard<std::mutex> lock(mutex_);
        const int termSt = terminalStatus_.load(std::memory_order_acquire);
        const bool fdSafeForIoctl = (termSt != kStatusDeviceRemovedConfirmed && termSt != kStatusFileDescriptorInvalid);
        if (resetToIdleAlt && dupFd_ >= 0 && fdSafeForIoctl &&
            interfaceNumber_ >= 0 && currentAltSetting_ != 0) {
            setAltSetting(interfaceNumber_, 0);
            usleep(kIdleAltSettleUs);
        }
        active_.store(false, std::memory_order_release);
        paused_.store(false, std::memory_order_release);
        {
            std::lock_guard<std::mutex> rg(ringMutex_);
            ring_.reset();
        }
    }

    void stopLocked() {
        running_.store(false, std::memory_order_release);
        if (isoThread_.joinable()) {
            isoThread_.join();
        }
        std::lock_guard<std::mutex> lock(mutex_);
        if (dupFd_ >= 0) {
            const int termSt = terminalStatus_.load(std::memory_order_acquire);
            UsbTeardownDiagnostics td{};
            td.terminalStatus = termSt;
            td.lastErrno = lastErrno_.load(std::memory_order_relaxed);
            if (termSt == kStatusDeviceRemovedConfirmed) {
                td.volumeRestoreNote = "skipped_rebind_enodev";
                publishTeardownDiagnostics(td);
                recordShutdownDiagnostics("device_removed_confirmed", "skipped_rebind_enodev");
            } else if (termSt == kStatusFileDescriptorInvalid) {
                td.volumeRestoreNote = "skipped_rebind_ebadf";
                publishTeardownDiagnostics(td);
                recordShutdownDiagnostics("fd_invalid", "skipped_rebind_ebadf");
            } else {
                if (featureUnitId_ > 0) {
                    td.volumeRestoreNote = restoreHardwareVolumeBeforeRebindLocked();
                    td.unmuteAttempted = true;
                    td.unmuteOk = setFeatureUnitMuteLocked(featureUnitId_, controlInterfaceNumber_, false);
                }
                if (interfaceNumber_ >= 0) {
                    td.altResetAttempted = true;
                    errno = 0;
                    td.altResetOk = setAltSetting(interfaceNumber_, 0);
                    td.altResetErrno = td.altResetOk ? 0 : errno;
                    releaseAndRebindKernelDriver(
                        interfaceNumber_,
                        td.streamReleaseAttempted, td.streamReleaseOk, td.streamReleaseErrno,
                        td.streamConnectAttempted, td.streamConnectOk, td.streamConnectErrno
                    );
                }
                if (controlInterfaceNumber_ >= 0 && controlInterfaceNumber_ != interfaceNumber_) {
                    releaseAndRebindKernelDriver(
                        controlInterfaceNumber_,
                        td.ctrlReleaseAttempted, td.ctrlReleaseOk, td.ctrlReleaseErrno,
                        td.ctrlConnectAttempted, td.ctrlConnectOk, td.ctrlConnectErrno
                    );
                }
                publishTeardownDiagnostics(td);
                const std::string cleanupNote = td.formatCleanupNote(kStatusDeviceRemovedConfirmed, kStatusFileDescriptorInvalid);
                recordShutdownDiagnostics(termSt == kStatusReady ? "stopped" : "transport_failure_stopped", cleanupNote);
            }
            closeDupFdLocked();
        }
        lastRawFd_ = -1;
        active_.store(false, std::memory_order_release);
        paused_.store(false, std::memory_order_release);
        {
            std::lock_guard<std::mutex> rg(ringMutex_);
            ring_.reset();
        }
    }

    bool isActive() const {
        return active_.load(std::memory_order_acquire);
    }

    UsbTeardownDiagnostics getLastTeardownDiagnostics() const {
        std::lock_guard<std::mutex> sg(statsMutex_);
        return lastTeardownDiag_;
    }

    int64_t getSubmittedUrbs() const {
        return submittedUrbs_.load(std::memory_order_relaxed);
    }

    std::string getDebugStats() const {
        // Copy mutable config/diagnostic fields under lightweight statsMutex_ (never held across syscalls),
        // then format after releasing the lock so concurrent configure()/stop() never causes a data race.
        TransportConfigSnapshot snap;
        {
            std::lock_guard<std::mutex> sg(statsMutex_);
            snap = configSnapshot_;
        }
        return "active=" + std::string(active_.load(std::memory_order_acquire) ? "true" : "false") +
            " uac=" + std::to_string(snap.uacVersion) +
            " spd=" + std::to_string(busSpeed_.load(std::memory_order_relaxed)) +
            " if=" + std::to_string(snap.interfaceNumber) +
            " alt=" + std::to_string(snap.alternateSetting) +
            " ep=" + std::to_string(snap.outEndpointAddress) +
            " fb=" + std::to_string(snap.feedbackEndpointAddress) +
            " pkt=" + std::to_string(snap.maxPacketSize) +
            " bInt=" + std::to_string(snap.interval) +
            " pps=" + std::to_string(packetsPerSec_.load(std::memory_order_relaxed)) +
            " clk=" + std::to_string(snap.clockSourceId) +
            " rb=" + std::to_string(rateReadbackHz_.load(std::memory_order_relaxed)) +
            " fu=" + std::to_string(snap.featureUnitId) +
            "(" + (fuUnmuted_.load(std::memory_order_relaxed) ? "ok" : "na") + ")" +
            " qB=" + std::to_string(getQueuedBytes()) +
            " cFr=" + std::to_string(consumedFrames_.load(std::memory_order_relaxed)) +
            " bytes=" + std::to_string(writtenBytes_.load(std::memory_order_relaxed)) +
            " sub=" + std::to_string(submittedUrbs_.load(std::memory_order_relaxed)) +
            " comp=" + std::to_string(completedUrbs_.load(std::memory_order_relaxed)) +
            " canc=" + std::to_string(cancelledUrbs_.load(std::memory_order_relaxed)) +
            " outst=" + std::to_string(outstandingUrbs_.load(std::memory_order_relaxed)) +
            " reap=" + std::to_string(reapedUrbs_.load(std::memory_order_relaxed)) +
            " quar=" + std::to_string(gQuarantinedCount.load(std::memory_order_relaxed)) +
            " qRes=" + std::to_string(gActiveReservations.load(std::memory_order_relaxed)) +
            " qAvail=" + std::to_string(std::max<int64_t>(0, kMaxQuarantineCapacity - gQuarantinedCount.load(std::memory_order_relaxed) - gActiveReservations.load(std::memory_order_relaxed))) +
            " qPeak=" + std::to_string(gPeakQuarantinedCount.load(std::memory_order_relaxed)) +
            " qRef=" + std::to_string(gSessionsRefusedCapacity.load(std::memory_order_relaxed)) +
            " termSt=" + std::to_string(terminalStatus_.load(std::memory_order_relaxed)) +
            " shut=" + snap.shutdownReason +
            " cln=" + snap.cleanupNote +
            " st=" + std::to_string(lastUrbStatus_.load(std::memory_order_relaxed)) +
            " xrun=" + std::to_string(underrunCount_.load(std::memory_order_relaxed)) +
            " maxUs=" + std::to_string(maxUrbFillUs_.load(std::memory_order_relaxed)) +
            " prio=req:" + std::to_string(kWorkerTargetNice) +
            "/act:" + std::to_string(workerNiceActual_.load(std::memory_order_relaxed)) +
            "/" + (workerPriorityVerified_.load(std::memory_order_relaxed) ? "ok" : ("unverified(err=" + std::to_string(workerNiceErrno_.load(std::memory_order_relaxed)) + ")")) +
            " err=" + std::to_string(lastErrno_.load(std::memory_order_relaxed));
    }

private:
    void closeDupFdLocked() {
        if (dupFd_ >= 0) {
            close(dupFd_);
            dupFd_ = -1;
        }
        currentAltSetting_ = -1;
        hwVolState_.reset();
        lastHwMuteState_ = -1;
    }

    bool setAltSetting(int iface, int alt) {
        struct usbdevfs_setinterface setIf{};
        setIf.interface = static_cast<unsigned int>(iface);
        setIf.altsetting = static_cast<unsigned int>(alt);
        if (ioctl(dupFd_, USBDEVFS_SETINTERFACE, &setIf) >= 0) {
            currentAltSetting_ = alt;
            return true;
        }
        return false;
    }

    void releaseAndRebindKernelDriver(
        int iface,
        bool& releaseAttempted,
        bool& releaseOk,
        int& releaseErr,
        bool& connectAttempted,
        bool& connectOk,
        int& connectErr
    ) {
        unsigned int ifNum = static_cast<unsigned int>(iface);
        releaseAttempted = true;
        errno = 0;
        const int relRc = ioctl(dupFd_, USBDEVFS_RELEASEINTERFACE, &ifNum);
        releaseOk = (relRc >= 0);
        releaseErr = releaseOk ? 0 : errno;

        struct usbdevfs_ioctl cmd{};
        cmd.ifno = iface;
        cmd.ioctl_code = USBDEVFS_CONNECT;
        cmd.data = nullptr;
        connectAttempted = true;
        errno = 0;
        const int connRc = ioctl(dupFd_, USBDEVFS_IOCTL, &cmd);
        connectOk = (connRc >= 0);
        connectErr = connectOk ? 0 : errno;
    }

    void selectUac2ClockPin(int selectorId, int acIface, int pin) {
        uint8_t val = static_cast<uint8_t>(pin & 0xFF);
        struct usbdevfs_ctrltransfer ctrl{};
        ctrl.bRequestType = kUsbReqTypeClassIfaceOut;
        ctrl.bRequest = kUacReqCur;
        ctrl.wValue = kUacCxClockSelectorControl;
        ctrl.wIndex = static_cast<uint16_t>(((selectorId & 0xFF) << 8) | (acIface & 0xFF));
        ctrl.wLength = 1;
        ctrl.timeout = kCtrlTimeoutClockSelectMs;
        ctrl.data = &val;
        ioctl(dupFd_, USBDEVFS_CONTROL, &ctrl);
    }

    UacVolumeRange queryUac2VolumeRange(int unitId, int acIface, int ch) {
        uint8_t buf[kUac2RangeBufBytes]{};
        struct usbdevfs_ctrltransfer ctrl{};
        ctrl.bRequestType = kUsbReqTypeClassIfaceIn;
        ctrl.bRequest = kUacReqRange;
        ctrl.wValue = static_cast<uint16_t>(kUacFuVolumeControl | (ch & 0xFF));
        ctrl.wIndex = static_cast<uint16_t>(((unitId & 0xFF) << 8) | (acIface & 0xFF));
        ctrl.wLength = static_cast<uint16_t>(sizeof(buf));
        ctrl.timeout = kCtrlTimeoutVolumeRangeMs;
        ctrl.data = buf;
        const int rc = ioctl(dupFd_, USBDEVFS_CONTROL, &ctrl);
        if (rc >= 8) {
            return parseUac2VolumeRangeResponse(buf, static_cast<size_t>(rc));
        }
        return UacVolumeRange{};
    }

    UacVolumeRange queryUac1VolumeRange(int unitId, int acIface, int ch) {
        uint8_t minBuf[2]{};
        uint8_t maxBuf[2]{};
        uint8_t resBuf[2]{};
        struct usbdevfs_ctrltransfer ctrl{};
        ctrl.bRequestType = kUsbReqTypeClassIfaceIn;
        ctrl.bRequest = kUac1ReqGetMin;
        ctrl.wValue = static_cast<uint16_t>(kUacFuVolumeControl | (ch & 0xFF));
        ctrl.wIndex = static_cast<uint16_t>(((unitId & 0xFF) << 8) | (acIface & 0xFF));
        ctrl.wLength = 2;
        ctrl.timeout = kCtrlTimeoutVolumeRangeMs;
        ctrl.data = minBuf;
        if (ioctl(dupFd_, USBDEVFS_CONTROL, &ctrl) < 2) return UacVolumeRange{};
        ctrl.bRequest = kUac1ReqGetMax;
        ctrl.data = maxBuf;
        if (ioctl(dupFd_, USBDEVFS_CONTROL, &ctrl) < 2) return UacVolumeRange{};
        uint16_t resQ8 = 1;
        ctrl.bRequest = kUac1ReqGetRes;
        ctrl.data = resBuf;
        if (ioctl(dupFd_, USBDEVFS_CONTROL, &ctrl) >= 2) {
            resQ8 = static_cast<uint16_t>(resBuf[0] | (resBuf[1] << 8));
        }
        const int16_t minQ8 = static_cast<int16_t>(minBuf[0] | (minBuf[1] << 8));
        const int16_t maxQ8 = static_cast<int16_t>(maxBuf[0] | (maxBuf[1] << 8));
        return buildUac1VolumeRange(minQ8, maxQ8, resQ8);
    }

    bool queryHardwareVolumeCur(int unitId, int acIface, int uacVer, int ch, int16_t& outCurQ8) {
        for (int attempt = 0; attempt < kVolCurMaxAttempts; ++attempt) {
            uint8_t curBuf[kUacVolumeTransferBytes]{};
            struct usbdevfs_ctrltransfer ctrl{};
            ctrl.bRequestType = kUsbReqTypeClassIfaceIn;
            ctrl.bRequest = (uacVer == 2) ? kUacReqCur : kUac1ReqGetCur;
            ctrl.wValue = static_cast<uint16_t>(kUacFuVolumeControl | (ch & 0xFF));
            ctrl.wIndex = static_cast<uint16_t>(((unitId & 0xFF) << 8) | (acIface & 0xFF));
            ctrl.wLength = kUacVolumeTransferBytes;
            ctrl.timeout = kCtrlTimeoutVolumeRangeMs;
            ctrl.data = curBuf;
            // Verify exact 2-byte transfer count (reject short reads)
            if (ioctl(dupFd_, USBDEVFS_CONTROL, &ctrl) == kUacVolumeTransferBytes) {
                outCurQ8 = static_cast<int16_t>(curBuf[0] | (curBuf[1] << 8));
                return true;
            }
            if (attempt + 1 < kVolCurMaxAttempts) {
                usleep(kVolCurRetryDelayUs);
            }
        }
        return false;
    }

    bool writeHardwareVolumeChannelLocked(int unitId, int acIface, int ch, int16_t targetQ8) {
        uint8_t volData[kUacVolumeTransferBytes] = {
            static_cast<uint8_t>(targetQ8 & 0xFF),
            static_cast<uint8_t>((targetQ8 >> 8) & 0xFF)
        };
        struct usbdevfs_ctrltransfer volCtrl{};
        volCtrl.bRequestType = kUsbReqTypeClassIfaceOut;
        volCtrl.bRequest = kUacReqCur;
        volCtrl.wValue = static_cast<uint16_t>(kUacFuVolumeControl | (ch & 0xFF));
        volCtrl.wIndex = static_cast<uint16_t>(((unitId & 0xFF) << 8) | (acIface & 0xFF));
        volCtrl.wLength = kUacVolumeTransferBytes;
        volCtrl.timeout = kCtrlTimeoutVolumeSetMs;
        volCtrl.data = volData;
        // Verify exact 2-byte SET_CUR transfer count, not merely ioctl() >= 0
        return ioctl(dupFd_, USBDEVFS_CONTROL, &volCtrl) == kUacVolumeTransferBytes;
    }

    /**
     * Captures UAC volume ranges AND original pre-session hardware volume (CUR/GET_CUR) for every
     * supported channel ONCE per USB session BEFORE VinChord modifies any hardware volume register.
     * Session reuse on track/rate changes preserves the original pre-VinChord Android snapshot.
     */
    void captureHardwareVolumeSessionLocked(int unitId, int acIface, int uacVer) {
        if (hwVolState_.matchesSession(dupFd_, unitId, acIface)) {
            return;
        }
        hwVolState_.reset();
        hwVolState_.cachedFd = dupFd_;
        hwVolState_.cachedUnitId = unitId;
        hwVolState_.cachedIface = acIface;
        lastHwMuteState_ = -1;

        for (int ch = 0; ch < kUacMaxTrackedChannels; ++ch) {
            UacVolumeRange range = (uacVer == 2)
                ? queryUac2VolumeRange(unitId, acIface, ch)
                : queryUac1VolumeRange(unitId, acIface, ch);
            hwVolState_.ranges[static_cast<size_t>(ch)] = range;
            if (range.valid) {
                hwVolState_.anyRangeValid = true;
            }
            int16_t origCur = 0;
            const bool readOk = queryHardwareVolumeCur(unitId, acIface, uacVer, ch, origCur);
            hwVolState_.recordOriginalChannelVolume(ch, readOk, origCur);
        }
        hwVolState_.originalCapturedForSession = true;
    }

    /**
     * Safely restores hardware Feature Unit volume before kernel-driver rebind.
     * - Restores exact pre-session CUR for every modified channel where CUR was readable.
     * - If original CUR was unreadable, NEVER jumps unconditionally to hwMax (leaves untouched).
     */
    std::string restoreHardwareVolumeBeforeRebindLocked() {
        if (dupFd_ < 0 || featureUnitId_ <= 0 || !hwVolState_.originalCapturedForSession) {
            return "unmuted_and_rebound";
        }
        HardwareVolumeRestoreSummary summary{};
        for (int ch = 0; ch < kUacMaxTrackedChannels; ++ch) {
            const HardwareVolumeRestoreDecision dec = hwVolState_.planChannelRestore(ch);
            if (dec.shouldWrite) {
                summary.attemptedCount++;
                if (writeHardwareVolumeChannelLocked(featureUnitId_, controlInterfaceNumber_, ch, dec.targetQ8)) {
                    summary.restoredCount++;
                } else {
                    summary.failedOrShortTransferCount++;
                }
            } else if (hwVolState_.ranges[static_cast<size_t>(ch)].valid &&
                       !hwVolState_.origVolValid[static_cast<size_t>(ch)]) {
                summary.unmodifiedUnreadableCount++;
            }
        }
        return std::string(formatRestoreDiagnostic(summary));
    }

    bool unmuteAndSetAudibleVolume(int unitId, int acIface, int uacVer, int volumePercent) {
        const int pct = std::clamp(volumePercent, 0, 100);
        const bool wantMute = (pct == 0);
        uint8_t unmuteVal = wantMute ? 0x01 : 0x00;

        // Capture ranges & original pre-session CUR ONCE before any VinChord volume write
        captureHardwareVolumeSessionLocked(unitId, acIface, uacVer);

        const bool muteGatePending = pendingUnmute_.load(std::memory_order_acquire);
        const bool needMuteWrite = (!muteGatePending || wantMute) && (lastHwMuteState_ != (wantMute ? 1 : 0));
        bool anyVolOk = false;

        // 1. Update FU_MUTE across Master (ch=0) + L/R (ch=1,2) whenever mute state changes
        if (needMuteWrite) {
            for (int mch = 0; mch < kUacMaxTrackedChannels; ++mch) {
                struct usbdevfs_ctrltransfer muteCtrl{};
                muteCtrl.bRequestType = kUsbReqTypeClassIfaceOut;
                muteCtrl.bRequest = kUacReqCur;
                muteCtrl.wValue = static_cast<uint16_t>(kUacFuMuteControl | (mch & 0xFF));
                muteCtrl.wIndex = static_cast<uint16_t>(((unitId & 0xFF) << 8) | (acIface & 0xFF));
                muteCtrl.wLength = 1;
                muteCtrl.timeout = kCtrlTimeoutVolumeSetMs;
                muteCtrl.data = &unmuteVal;
                ioctl(dupFd_, USBDEVFS_CONTROL, &muteCtrl);
            }
        }

        // Retry original CUR capture safely before the first write for any supported channel
        // whose initial capture failed, so stereo-pair activation has a fair chance to succeed.
        for (int ch = 0; ch < kUacMaxTrackedChannels; ++ch) {
            if (hwVolState_.ranges[static_cast<size_t>(ch)].valid &&
                !hwVolState_.origVolValid[static_cast<size_t>(ch)] &&
                !hwVolState_.modifiedByVinChord[static_cast<size_t>(ch)]) {
                int16_t retryCur = 0;
                if (queryHardwareVolumeCur(unitId, acIface, uacVer, ch, retryCur)) {
                    hwVolState_.recordOriginalChannelVolume(ch, true, retryCur);
                }
            }
        }

        // Atomic topology-aware activation (MASTER_ONLY / SINGLE_CHANNEL / STEREO_PAIR):
        // For independent L/R DACs, BOTH channels must have captured original CUR and BOTH writes
        // must succeed with exact 2-byte transfer count; otherwise roll back and return false so
        // VinChordPlaybackService uses Software Volume instead of unity gain + channel imbalance.
        const int effectiveChannels = (channels_ > 0) ? channels_ : 2;
        const HardwareVolumeApplyResult applyRes = applyHardwareVolumeStep(
            hwVolState_,
            pct,
            effectiveChannels,
            [&](int ch, int16_t targetQ8) -> bool {
                return writeHardwareVolumeChannelLocked(unitId, acIface, ch, targetQ8);
            }
        );
        anyVolOk = applyRes.hardwareVolumeActive;
        if (needMuteWrite) {
            lastHwMuteState_ = wantMute ? 1 : 0;
        }
        return anyVolOk;
    }

    // Checks UAC2 CS_CLOCK_VALID_CONTROL (0x0200). Returns true if DAC reports clock valid
    // OR if the DAC omits/stalls validity control (non-fatal best-effort guard).
    bool queryUac2ClockValid(int clockSourceId, int acIface) {
        uint8_t validByte = 1;
        struct usbdevfs_ctrltransfer ctrl{};
        ctrl.bRequestType = kUsbReqTypeClassIfaceIn;
        ctrl.bRequest = kUacReqCur;
        ctrl.wValue = kUacCsClockValidControl;
        ctrl.wIndex = static_cast<uint16_t>(((clockSourceId & 0xFF) << 8) | (acIface & 0xFF));
        ctrl.wLength = 1;
        ctrl.timeout = kCtrlTimeoutRateGetMs;
        ctrl.data = &validByte;
        const int rc = ioctl(dupFd_, USBDEVFS_CONTROL, &ctrl);
        if (rc < 1) return true; // DAC does not expose CS_CLOCK_VALID_CONTROL
        return validByte != 0;
    }

    bool setRateWithReadback(int uacVersion, int clockSourceId, int acIface, int endpointAddr, int rateHz) {
        if (uacVersion == 2 && clockSourceId > 0) {
            uint8_t data[4] = {
                static_cast<uint8_t>(rateHz & 0xFF),
                static_cast<uint8_t>((rateHz >> 8) & 0xFF),
                static_cast<uint8_t>((rateHz >> 16) & 0xFF),
                static_cast<uint8_t>((rateHz >> 24) & 0xFF)
            };
            struct usbdevfs_ctrltransfer setCtrl{};
            setCtrl.bRequestType = kUsbReqTypeClassIfaceOut;
            setCtrl.bRequest = kUacReqCur;
            setCtrl.wValue = kUacCsSamFreqControl;
            setCtrl.wIndex = static_cast<uint16_t>(((clockSourceId & 0xFF) << 8) | (acIface & 0xFF));
            setCtrl.wLength = 4;
            setCtrl.timeout = kCtrlTimeoutRateSetMs;
            setCtrl.data = data;
            if (ioctl(dupFd_, USBDEVFS_CONTROL, &setCtrl) < 0) {
                return false;
            }
            // Readback verification with brief settle retry
            for (int attempt = 0; attempt < kClockReadbackMaxAttempts; ++attempt) {
                uint8_t rb[4]{};
                struct usbdevfs_ctrltransfer getCtrl{};
                getCtrl.bRequestType = kUsbReqTypeClassIfaceIn;
                getCtrl.bRequest = kUacReqCur;
                getCtrl.wValue = kUacCsSamFreqControl;
                getCtrl.wIndex = setCtrl.wIndex;
                getCtrl.wLength = 4;
                getCtrl.timeout = kCtrlTimeoutRateGetMs;
                getCtrl.data = rb;
                if (ioctl(dupFd_, USBDEVFS_CONTROL, &getCtrl) >= 4) {
                    const int reported = static_cast<int>(
                        static_cast<uint32_t>(rb[0]) |
                        (static_cast<uint32_t>(rb[1]) << 8) |
                        (static_cast<uint32_t>(rb[2]) << 16) |
                        (static_cast<uint32_t>(rb[3]) << 24)
                    );
                    rateReadbackHz_.store(reported, std::memory_order_relaxed);
                    if (reported == rateHz) {
                        if (queryUac2ClockValid(clockSourceId, acIface)) {
                            return true;
                        }
                    }
                }
                usleep(kClockReadbackRetryDelayUs);
            }
            // Never claim success after failed or mismatched UAC2 clock readback
            return false;
        } else {
            uint8_t data[3] = {
                static_cast<uint8_t>(rateHz & 0xFF),
                static_cast<uint8_t>((rateHz >> 8) & 0xFF),
                static_cast<uint8_t>((rateHz >> 16) & 0xFF)
            };
            struct usbdevfs_ctrltransfer setCtrl{};
            setCtrl.bRequestType = kUsbReqTypeClassEpOut;
            setCtrl.bRequest = kUacReqCur;
            setCtrl.wValue = kUacCsSamFreqControl;
            setCtrl.wIndex = static_cast<uint16_t>(endpointAddr & 0xFF);
            setCtrl.wLength = 3;
            setCtrl.timeout = kCtrlTimeoutRateSetMs;
            setCtrl.data = data;
            if (ioctl(dupFd_, USBDEVFS_CONTROL, &setCtrl) < 0) {
                return false;
            }
            // Perform genuine UAC1 GET_CUR readback; leave 0 if DAC does not support GET_CUR
            uint8_t rb[3]{};
            struct usbdevfs_ctrltransfer getCtrl{};
            getCtrl.bRequestType = kUsbReqTypeClassEpIn;
            getCtrl.bRequest = kUac1ReqGetCur;
            getCtrl.wValue = kUacCsSamFreqControl;
            getCtrl.wIndex = setCtrl.wIndex;
            getCtrl.wLength = 3;
            getCtrl.timeout = kCtrlTimeoutRateGetMs;
            getCtrl.data = rb;
            if (ioctl(dupFd_, USBDEVFS_CONTROL, &getCtrl) >= 3) {
                const int reported = static_cast<int>(
                    static_cast<uint32_t>(rb[0]) |
                    (static_cast<uint32_t>(rb[1]) << 8) |
                    (static_cast<uint32_t>(rb[2]) << 16)
                );
                rateReadbackHz_.store(reported, std::memory_order_relaxed);
                return (reported == rateHz);
            }
            rateReadbackHz_.store(0, std::memory_order_relaxed);
            return true;
        }
    }

    void isoWorkerLoop(QuarantineReservationToken reservationToken) {
        constexpr int kOutUrbCount = kOutUrbCountConst;
        constexpr int kFbUrbSlot = kOutUrbCount;
        // reservationToken owns this session's reserved quarantine slots for the entire worker lifetime.
        // Its destructor releases all unused slots EXACTLY ONCE on every exit path.
        struct WorkerInitExitGuard {
            UsbInitHandshake& hs;
            ~WorkerInitExitGuard() { hs.notifyWorkerExitedIfPending(); }
        } workerInitExitGuard{initHandshake_};

        // Module B: Request urgent-audio thread priority and READ BACK actual nice value to verify
        // whether Android/kernel actually granted it (never assume setpriority() succeeded silently).
        errno = 0;
        const int beforeNice = getpriority(PRIO_PROCESS, 0);
        workerNiceBefore_.store(beforeNice, std::memory_order_relaxed);
        errno = 0;
        const int setRc = setpriority(PRIO_PROCESS, 0, kWorkerTargetNice);
        const int setErr = (setRc == 0) ? 0 : errno;
        errno = 0;
        const int actualNice = getpriority(PRIO_PROCESS, 0);
        const int getErr = errno;
        workerNiceActual_.store(actualNice, std::memory_order_relaxed);
        workerNiceErrno_.store(setErr != 0 ? setErr : getErr, std::memory_order_relaxed);
        const bool prioApplied = (getErr == 0) &&
            (actualNice == kWorkerTargetNice || (setRc == 0 && actualNice < beforeNice));
        workerPriorityVerified_.store(prioApplied, std::memory_order_relaxed);

        auto setTerminalStatus = [&](int status, const std::string& reason) {
            if (status == kStatusReady) return;
            int expected = kStatusReady;
            if (terminalStatus_.compare_exchange_strong(expected, status, std::memory_order_acq_rel) ||
                (status == kStatusDeviceRemovedConfirmed && expected != kStatusDeviceRemovedConfirmed)) {
                terminalStatus_.store(status, std::memory_order_release);
                recordShutdownDiagnostics(reason, "pending");
            }
        };

        const bool isHighSpeed = busSpeed_.load(std::memory_order_relaxed) >= 3;
        const int shift = std::clamp(interval_ - 1, 0, 4);
        int packetsPerSec = isHighSpeed ? (8000 >> shift) : (1000 >> std::min(shift, 3));
        if (packetsPerSec <= 0) packetsPerSec = 1000;
        packetsPerSec_.store(packetsPerSec, std::memory_order_relaxed);

        // 8.0 ms per URB (48 ms 6-URB pipeline)
        const int packetsPerUrb = (packetsPerSec >= 4000) ? kHighSpeedPacketsPerUrb : kFullSpeedPacketsPerUrb;
        uint64_t localRateEpoch = rateEpoch_.load(std::memory_order_acquire);
        int localSampleRateHz = activeSampleRateHz_.load(std::memory_order_acquire);
        if (localSampleRateHz <= 0) localSampleRateHz = sampleRateHz_;
        uint64_t nominalQ16 = (static_cast<uint64_t>(localSampleRateHz) << 16) / static_cast<uint64_t>(packetsPerSec);
        // Real USB DAC crystals are accurate within +-0.5%; tighter bounds reject bogus feedback packets
        uint64_t minValidQ16 = (nominalQ16 * 995) / 1000;
        uint64_t maxValidQ16 = (nominalQ16 * 1005) / 1000;
        int stableFbCount = 0;
        uint64_t activeQ16 = nominalQ16;

        // Allocate URB backing buffers to full endpoint wMaxPacketSize * packetsPerUrb so
        // in-place sample-rate upshifts (e.g. 44.1 kHz -> 384 kHz) never overflow or reallocate.
        if (maxPacketSize_ <= 0 || frameBytes_ <= 0) {
            active_.store(false, std::memory_order_release);
            return;
        }
        const size_t maxUrbBufBytes = static_cast<size_t>(maxPacketSize_) * static_cast<size_t>(packetsPerUrb);
        const size_t outUrbStructSize = sizeof(struct usbdevfs_urb) +
            sizeof(struct usbdevfs_iso_packet_desc) * static_cast<size_t>(packetsPerUrb);

        // Refreshable ring snapshot (updated atomically on in-place rate switches)
        std::shared_ptr<UsbPcmRing> workerRing = getRingSnapshot();
        // Heap-owned URB slots with explicit lifecycle state tracking.
        // Backing memory is NEVER freed while state is SUBMITTED or CANCEL_REQUESTED.
        std::array<std::shared_ptr<UrbSlot>, kOutUrbCount> outSlots;
        for (int s = 0; s < kOutUrbCount; ++s) {
            auto slotObj = std::make_shared<UrbSlot>();
            slotObj->slotId = s;
            slotObj->isFeedback = false;
            slotObj->state = UrbState::ALLOCATED;
            slotObj->dataBuf.assign(maxUrbBufBytes, 0);
            slotObj->urbMeta.assign(outUrbStructSize, 0);
            outSlots[s] = std::move(slotObj);
        }
        uint64_t phaseAccQ16 = 0;
        bool streamHadAudio = false;
        int consecutiveEmptyUrbs = 0;

        const bool useFeedback = (feedbackEndpointAddress_ > 0) && ((feedbackEndpointAddress_ & 0x80) != 0);
        const size_t fbUrbStructSize = sizeof(struct usbdevfs_urb) + sizeof(struct usbdevfs_iso_packet_desc);
        auto fbSlot = std::make_shared<UrbSlot>();
        fbSlot->slotId = kFbUrbSlot;
        fbSlot->isFeedback = true;
        fbSlot->state = UrbState::ALLOCATED;
        fbSlot->dataBuf.assign(std::max(feedbackMaxPacketSize_, 4), 0);
        fbSlot->urbMeta.assign(fbUrbStructSize, 0);

        auto submitFeedback = [&]() {
            if (!useFeedback || !running_.load(std::memory_order_acquire)) return;
            if (fbSlot->state == UrbState::SUBMITTED || fbSlot->state == UrbState::CANCEL_REQUESTED) return;
            auto* urb = fbSlot->urbPtr();
            std::memset(urb, 0, fbUrbStructSize);
            urb->type = USBDEVFS_URB_TYPE_ISO;
            urb->endpoint = static_cast<unsigned char>(feedbackEndpointAddress_ & 0xFF);
            urb->flags = USBDEVFS_URB_ISO_ASAP;
            urb->buffer = fbSlot->dataBuf.data();
            urb->buffer_length = static_cast<int>(fbSlot->dataBuf.size());
            urb->number_of_packets = 1;
            urb->iso_frame_desc[0].length = static_cast<unsigned int>(fbSlot->dataBuf.size());
            urb->usercontext = reinterpret_cast<void*>(static_cast<uintptr_t>(kFbUrbSlot));
            if (ioctl(dupFd_, USBDEVFS_SUBMITURB, urb) == 0) {
                fbSlot->state = UrbState::SUBMITTED;
                submittedUrbs_.fetch_add(1, std::memory_order_relaxed);
                outstandingUrbs_.fetch_add(1, std::memory_order_relaxed);
            } else {
                const int err = errno;
                const int st = classifyErrnoToStatus(err);
                if (st != kStatusReady) {
                    lastErrno_.store(err, std::memory_order_relaxed);
                    setTerminalStatus(st, "fb_submit_err_" + std::to_string(err));
                    active_.store(false, std::memory_order_release);
                }
            }
        };

        auto fillAndSubmitOut = [&](int slotIdx) -> bool {
            if (!running_.load(std::memory_order_acquire)) return false;
            auto& slotObj = outSlots[slotIdx];
            if (slotObj->state == UrbState::SUBMITTED || slotObj->state == UrbState::CANCEL_REQUESTED) {
                return false;
            }
            // Pick up any in-place sample-rate transition cleanly without thread teardown
            const uint64_t curEpoch = rateEpoch_.load(std::memory_order_acquire);
            if (curEpoch != localRateEpoch) {
                localRateEpoch = curEpoch;
                const int nextRate = activeSampleRateHz_.load(std::memory_order_acquire);
                if (nextRate > 0) {
                    localSampleRateHz = nextRate;
                    nominalQ16 = (static_cast<uint64_t>(localSampleRateHz) << 16) / static_cast<uint64_t>(packetsPerSec);
                    minValidQ16 = (nominalQ16 * 995) / 1000;
                    maxValidQ16 = (nominalQ16 * 1005) / 1000;
                }
                activeQ16 = nominalQ16;
                phaseAccQ16 = 0;
                stableFbCount = 0;
                streamHadAudio = false;
                consecutiveEmptyUrbs = 0;
                workerRing = getRingSnapshot();
            }
            const uint64_t fbQ16 = feedbackFramesPerPktQ16_.load(std::memory_order_relaxed);
            if (fbQ16 >= minValidQ16 && fbQ16 <= maxValidQ16) {
                activeQ16 = fbQ16;
            } else {
                activeQ16 = nominalQ16;
            }

            auto* urb = slotObj->urbPtr();
            uint8_t* buf = slotObj->dataBuf.data();
            std::memset(urb, 0, outUrbStructSize);
            urb->type = USBDEVFS_URB_TYPE_ISO;
            urb->endpoint = static_cast<unsigned char>(outEndpointAddress_ & 0xFF);
            urb->flags = USBDEVFS_URB_ISO_ASAP;
            urb->buffer = buf;
            urb->number_of_packets = packetsPerUrb;
            urb->usercontext = reinterpret_cast<void*>(static_cast<uintptr_t>(slotIdx));

            int totalBytes = 0;
            for (int i = 0; i < packetsPerUrb; ++i) {
                phaseAccQ16 += activeQ16;
                int frames = static_cast<int>(phaseAccQ16 >> 16);
                phaseAccQ16 &= 0xFFFFULL;
                int pktLen = frames * frameBytes_;
                if (pktLen > maxPacketSize_) {
                    frames = maxPacketSize_ / frameBytes_;
                    pktLen = frames * frameBytes_;
                }
                urb->iso_frame_desc[i].length = static_cast<unsigned int>(pktLen);
                totalBytes += pktLen;
            }
            urb->buffer_length = totalBytes;

            const auto fillStart = std::chrono::steady_clock::now();
            if (inPlaceSwitchHold_.load(std::memory_order_acquire) || paused_.load(std::memory_order_acquire) || !workerRing) {
                if (workerRing) {
                    workerRing->ackPendingFlush();
                }
                std::memset(buf, 0, static_cast<size_t>(totalBytes));
                slotObj->submittedFrames = 0;
            } else {
                const size_t got = workerRing->read(buf, static_cast<size_t>(totalBytes));
                if (got > 0 && writtenBytes_.load(std::memory_order_relaxed) > 0) {
                    streamHadAudio = true;
                    consecutiveEmptyUrbs = 0;
                }
                if (got < static_cast<size_t>(totalBytes)) {
                    std::memset(buf + got, 0, static_cast<size_t>(totalBytes) - got);
                    if (got == 0) {
                        consecutiveEmptyUrbs++;
                    }
                    // Count mid-stream underruns only; stop incrementing once pipeline is fully idle/EOS
                    if (streamHadAudio && consecutiveEmptyUrbs < kOutUrbCount) {
                        underrunCount_.fetch_add(1, std::memory_order_relaxed);
                    }
                }
                const float gain = softwareGain_.load(std::memory_order_acquire);
                if (got > 0) {
                    const int fadeRem = seekFadeRemainingFrames_.load(std::memory_order_acquire);
                    if (fadeRem > 0) {
                        const int framesInBuf = static_cast<int>(got / static_cast<size_t>(frameBytes_));
                        const int nextRem = applySeekFadeInPlace(buf, framesInBuf, channels_, subslotBytes_, fadeRem, seekFadeTotalFrames_, gain);
                        seekFadeRemainingFrames_.store(nextRem, std::memory_order_release);
                    } else if (gain < 0.9999f) {
                        applySoftwareGainInPlace(buf, got, subslotBytes_, gain);
                    }
                }
                slotObj->submittedFrames = static_cast<int>(got / static_cast<size_t>(frameBytes_));
            }

            if (ioctl(dupFd_, USBDEVFS_SUBMITURB, urb) < 0) {
                const int err = errno;
                lastErrno_.store(err, std::memory_order_relaxed);
                const int st = classifyErrnoToStatus(err);
                if (st != kStatusReady) {
                    setTerminalStatus(st, "out_submit_err_" + std::to_string(err));
                }
                USB_LOGW("SUBMITURB failed ep=0x%02x len=%d pkts=%d errno=%d",
                         outEndpointAddress_, totalBytes, packetsPerUrb, err);
                return false;
            }
            const auto fillUs = std::chrono::duration_cast<std::chrono::microseconds>(
                std::chrono::steady_clock::now() - fillStart
            ).count();
            int64_t prevMax = maxUrbFillUs_.load(std::memory_order_relaxed);
            if (fillUs > prevMax) {
                maxUrbFillUs_.compare_exchange_weak(prevMax, static_cast<int64_t>(fillUs), std::memory_order_relaxed);
            }
            slotObj->state = UrbState::SUBMITTED;
            submittedUrbs_.fetch_add(1, std::memory_order_relaxed);
            outstandingUrbs_.fetch_add(1, std::memory_order_relaxed);
            return true;
        };

        int submittedInitial = 0;
        for (int s = 0; s < kOutUrbCount; ++s) {
            if (fillAndSubmitOut(s)) {
                submittedInitial++;
            }
        }
        if (submittedInitial == 0) {
            USB_LOGW("All initial URB submits failed (errno=%d) — deactivating USB transport",
                     lastErrno_.load(std::memory_order_relaxed));
            active_.store(false, std::memory_order_release);
            initHandshake_.notifyFailed();
            return;
        }
        initHandshake_.notifySucceeded();
        submitFeedback();

        struct pollfd pfd{};
        pfd.fd = dupFd_;
        pfd.events = POLLOUT;

        while (running_.load(std::memory_order_acquire) && active_.load(std::memory_order_acquire)) {
            int prc = poll(&pfd, 1, kWorkerPollTimeoutMs);
            if (prc < 0) {
                if (errno == EINTR) continue;
                const int err = errno;
                lastErrno_.store(err, std::memory_order_relaxed);
                const int st = classifyErrnoToStatus(err);
                setTerminalStatus(st != kStatusReady ? st : kStatusUsbTransportFailed, "poll_err_" + std::to_string(err));
                active_.store(false, std::memory_order_release);
                break;
            }
            if (prc == 0) continue;
            if (pfd.revents & POLLHUP) {
                setTerminalStatus(kStatusDeviceRemovedConfirmed, "poll_hup");
                active_.store(false, std::memory_order_release);
                break;
            }
            if (pfd.revents & POLLNVAL) {
                setTerminalStatus(kStatusFileDescriptorInvalid, "poll_nval");
                active_.store(false, std::memory_order_release);
                break;
            }
            if (pfd.revents & POLLERR) {
                setTerminalStatus(kStatusUsbTransportFailed, "poll_err_event");
                active_.store(false, std::memory_order_release);
                break;
            }

            // Drain all ready completed URBs immediately
            while (running_.load(std::memory_order_acquire)) {
                struct usbdevfs_urb* reaped = nullptr;
                if (ioctl(dupFd_, USBDEVFS_REAPURBNDELAY, &reaped) < 0) {
                    const int err = errno;
                    if (err == EAGAIN || err == EINTR) break;
                    lastErrno_.store(err, std::memory_order_relaxed);
                    const int st = classifyErrnoToStatus(err);
                    if (st != kStatusReady) {
                        setTerminalStatus(st, "reap_err_" + std::to_string(err));
                        active_.store(false, std::memory_order_release);
                    }
                    break;
                }
                if (!reaped) break;

                const int slotIdx = static_cast<int>(reinterpret_cast<uintptr_t>(reaped->usercontext));
                if (slotIdx == kFbUrbSlot) {
                    if (fbSlot->state != UrbState::SUBMITTED && fbSlot->state != UrbState::CANCEL_REQUESTED) {
                        continue; // Guard against duplicate completion
                    }
                    fbSlot->state = UrbState::REAPED;
                    reapedUrbs_.fetch_add(1, std::memory_order_relaxed);
                    outstandingUrbs_.fetch_sub(1, std::memory_order_relaxed);
                    if (reaped->status == 0) {
                        completedUrbs_.fetch_add(1, std::memory_order_relaxed);
                    }
                    const unsigned int actual = reaped->iso_frame_desc[0].actual_length;
                    if (reaped->status == 0 && reaped->iso_frame_desc[0].status == 0) {
                        uint64_t decodedQ16 = 0;
                        if (isHighSpeed && actual >= 4) {
                            const uint32_t raw1616 =
                                static_cast<uint32_t>(fbSlot->dataBuf[0]) |
                                (static_cast<uint32_t>(fbSlot->dataBuf[1]) << 8) |
                                (static_cast<uint32_t>(fbSlot->dataBuf[2]) << 16) |
                                (static_cast<uint32_t>(fbSlot->dataBuf[3]) << 24);
                            decodedQ16 = static_cast<uint64_t>(raw1616) << shift;
                        } else if (!isHighSpeed && actual >= 3) {
                            const uint32_t raw1014 =
                                static_cast<uint32_t>(fbSlot->dataBuf[0]) |
                                (static_cast<uint32_t>(fbSlot->dataBuf[1]) << 8) |
                                (static_cast<uint32_t>(fbSlot->dataBuf[2]) << 16);
                            decodedQ16 = (static_cast<uint64_t>(raw1014) << 2) << std::min(shift, 3);
                        }
                        if (decodedQ16 >= minValidQ16 && decodedQ16 <= maxValidQ16) {
                            stableFbCount++;
                            if (stableFbCount >= kFeedbackStableThreshold) {
                                feedbackFramesPerPktQ16_.store(decodedQ16, std::memory_order_relaxed);
                            }
                        } else {
                            stableFbCount = 0;
                        }
                    } else {
                        const int ust = classifyUrbStatus(reaped->status);
                        if (ust != kStatusReady) {
                            setTerminalStatus(ust, "urb_status_" + std::to_string(reaped->status));
                            active_.store(false, std::memory_order_release);
                            break;
                        }
                    }
                    if (running_.load(std::memory_order_acquire) && active_.load(std::memory_order_acquire)) {
                        submitFeedback();
                    }
                } else if (slotIdx >= 0 && slotIdx < kOutUrbCount) {
                    auto& slotObj = outSlots[slotIdx];
                    if (slotObj->state != UrbState::SUBMITTED && slotObj->state != UrbState::CANCEL_REQUESTED) {
                        continue; // Guard against duplicate completion
                    }
                    slotObj->state = UrbState::REAPED;
                    const int64_t reapedCount = reapedUrbs_.fetch_add(1, std::memory_order_relaxed) + 1;
                    outstandingUrbs_.fetch_sub(1, std::memory_order_relaxed);
                    lastUrbStatus_.store(reaped->status, std::memory_order_relaxed);
                    if (reaped->status == 0) {
                        completedUrbs_.fetch_add(1, std::memory_order_relaxed);
                    } else {
                        const int ust = classifyUrbStatus(reaped->status);
                        if (ust != kStatusReady) {
                            setTerminalStatus(ust, "urb_status_" + std::to_string(reaped->status));
                            active_.store(false, std::memory_order_release);
                            break;
                        }
                    }

                    const int64_t muteGateUrbs = std::max<int64_t>(kMuteGateMinUrbs, (kMuteGateLeadTimeMs * packetsPerSec) / (static_cast<int64_t>(packetsPerUrb) * 1000LL));
                    const int64_t reapedSinceMute = reapedCount - muteGateBaselineReaped_.load(std::memory_order_acquire);
                    if (reapedSinceMute >= muteGateUrbs && pendingUnmute_.exchange(false, std::memory_order_acq_rel)) {
                        seekFadeRemainingFrames_.store(seekFadeTotalFrames_, std::memory_order_release);
                        unmuteReady_.store(true, std::memory_order_release);
                    }
                    if (slotObj->submittedFrames > 0) {
                        consumedFrames_.fetch_add(slotObj->submittedFrames, std::memory_order_release);
                        slotObj->submittedFrames = 0;
                    }
                    if (running_.load(std::memory_order_acquire) && active_.load(std::memory_order_acquire)) {
                        if (!fillAndSubmitOut(slotIdx)) {
                            const int err = lastErrno_.load(std::memory_order_relaxed);
                            if (classifyErrnoToStatus(err) != kStatusReady || err == EINVAL) {
                                active_.store(false, std::memory_order_release);
                                break;
                            }
                        }
                    }
                }
            }
        }

        // === DETERMINISTIC MEMORY-SAFE URB SHUTDOWN SEQUENCE ===
        // 1. Prevent new submissions (running_ == false or active_ == false).
        // 2. Request cancellation ONCE for every SUBMITTED URB (out + feedback).
        auto cancelSlotIfSubmitted = [&](std::shared_ptr<UrbSlot>& slotObj) {
            if (slotObj->state != UrbState::SUBMITTED) return;
            slotObj->state = UrbState::CANCEL_REQUESTED;
            if (ioctl(dupFd_, USBDEVFS_DISCARDURB, slotObj->urbPtr()) == 0) {
                cancelledUrbs_.fetch_add(1, std::memory_order_relaxed);
            } else {
                const int err = errno;
                const int st = classifyErrnoToStatus(err);
                if (st != kStatusReady) {
                    setTerminalStatus(st, "discard_err_" + std::to_string(err));
                }
                // EINVAL means URB already completed and awaits reaping — keep CANCEL_REQUESTED so we reap it!
            }
        };

        for (int s = 0; s < kOutUrbCount; ++s) {
            cancelSlotIfSubmitted(outSlots[s]);
        }
        cancelSlotIfSubmitted(fbSlot);

        auto countOutstandingSlots = [&]() -> int {
            int rem = 0;
            for (int s = 0; s < kOutUrbCount; ++s) {
                if (outSlots[s]->state == UrbState::SUBMITTED || outSlots[s]->state == UrbState::CANCEL_REQUESTED) {
                    rem++;
                }
            }
            if (fbSlot->state == UrbState::SUBMITTED || fbSlot->state == UrbState::CANCEL_REQUESTED) {
                rem++;
            }
            return rem;
        };

        // 3. Drain & reap all outstanding URBs up to bounded shutdown budget (500 ms max to avoid ANR deadlock).
        //    Only individual REAPURBNDELAY completion transitions a slot to UrbState::REAPED.
        const auto shutdownDeadline = std::chrono::steady_clock::now() + std::chrono::milliseconds(kShutdownReapBudgetMs);
        bool reapEndpointUnavailable = false;
        while (countOutstandingSlots() > 0 && std::chrono::steady_clock::now() < shutdownDeadline) {
            struct pollfd dpfd{};
            dpfd.fd = dupFd_;
            dpfd.events = POLLOUT;
            int prc = poll(&dpfd, 1, kShutdownPollIntervalMs);
            if (prc < 0 && errno == EINTR) continue;

            while (countOutstandingSlots() > 0) {
                struct usbdevfs_urb* reaped = nullptr;
                if (ioctl(dupFd_, USBDEVFS_REAPURBNDELAY, &reaped) < 0) {
                    const int err = errno;
                    if (err == EAGAIN || err == EINTR) break;
                    const int st = classifyErrnoToStatus(err);
                    if (st != kStatusReady) {
                        setTerminalStatus(st, "shutdown_reap_err_" + std::to_string(err));
                        reapEndpointUnavailable = true;
                    }
                    break;
                }
                if (!reaped) break;
                const int slotIdx = static_cast<int>(reinterpret_cast<uintptr_t>(reaped->usercontext));
                if (slotIdx == kFbUrbSlot) {
                    if (fbSlot->state == UrbState::SUBMITTED || fbSlot->state == UrbState::CANCEL_REQUESTED) {
                        fbSlot->state = UrbState::REAPED;
                        reapedUrbs_.fetch_add(1, std::memory_order_relaxed);
                        outstandingUrbs_.fetch_sub(1, std::memory_order_relaxed);
                    }
                } else if (slotIdx >= 0 && slotIdx < kOutUrbCount) {
                    auto& slotObj = outSlots[slotIdx];
                    if (slotObj->state == UrbState::SUBMITTED || slotObj->state == UrbState::CANCEL_REQUESTED) {
                        slotObj->state = UrbState::REAPED;
                        reapedUrbs_.fetch_add(1, std::memory_order_relaxed);
                        outstandingUrbs_.fetch_sub(1, std::memory_order_relaxed);
                    }
                }
            }
            if (reapEndpointUnavailable) break;
        }

        // 4. Terminal memory-safety quarantine: ANY URB whose own reap was NOT individually observed
        //    is retained in gQuarantinedUrbs until process exit. We NEVER free un-reaped URB memory
        //    merely because an errno (including ENODEV/EBADF/ESHUTDOWN/ENOENT) terminated reaping.
        auto quarantineIfUnreaped = [&](std::shared_ptr<UrbSlot>& slotObj) {
            if (slotObj->state == UrbState::SUBMITTED || slotObj->state == UrbState::CANCEL_REQUESTED) {
                slotObj->state = UrbState::QUARANTINED;
                convertReservationToQuarantine(slotObj);
                reservationToken.markConvertedToQuarantine();
                USB_LOGW("Memory-safety quarantine: retained un-reaped URB slot=%d (isFb=%d) until process exit",
                         slotObj->slotId, slotObj->isFeedback ? 1 : 0);
            }
        };
        for (int s = 0; s < kOutUrbCount; ++s) {
            quarantineIfUnreaped(outSlots[s]);
        }
        quarantineIfUnreaped(fbSlot);
    }

    std::mutex mutex_;
    int dupFd_ = -1;
    int lastRawFd_ = -1;
    int controlInterfaceNumber_ = 0;
    int interfaceNumber_ = -1;
    int alternateSetting_ = 0;
    int currentAltSetting_ = -1;
    int outEndpointAddress_ = 0;
    int maxPacketSize_ = 512;
    int interval_ = 1;
    int feedbackEndpointAddress_ = 0;
    int feedbackMaxPacketSize_ = 4;
    int feedbackInterval_ = 1;
    int sampleRateHz_ = 0;
    int channels_ = 0;
    int subslotBytes_ = 0;
    int frameBytes_ = 4;
    int uacVersion_ = 1;
    int clockSourceId_ = 0;
    int clockSelectorId_ = 0;
    int clockSelectorPin_ = 0;
    int featureUnitId_ = 0;
    mutable std::mutex ringMutex_;
    std::shared_ptr<UsbPcmRing> ring_;
    std::thread isoThread_;
    std::atomic<bool> running_{false};
    std::atomic<bool> active_{false};
    bool setFeatureUnitMuteLocked(int unitId, int acIface, bool muted) {
        if (dupFd_ < 0 || unitId <= 0) return false;
        lastHwMuteState_ = muted ? 1 : 0;
        uint8_t val = muted ? 0x01 : 0x00;
        bool anyOk = false;
        for (int ch = 0; ch <= 2; ++ch) {
            struct usbdevfs_ctrltransfer muteCtrl{};
            muteCtrl.bRequestType = kUsbReqTypeClassIfaceOut;
            muteCtrl.bRequest = kUacReqCur;
            muteCtrl.wValue = static_cast<uint16_t>(kUacFuMuteControl | (ch & 0xFF));
            muteCtrl.wIndex = static_cast<uint16_t>(((unitId & 0xFF) << 8) | (acIface & 0xFF));
            muteCtrl.wLength = 1;
            muteCtrl.timeout = kCtrlTimeoutMuteSetMs;
            muteCtrl.data = &val;
            if (ioctl(dupFd_, USBDEVFS_CONTROL, &muteCtrl) >= 0) {
                anyOk = true;
            }
        }
        return anyOk;
    }

    static int applySeekFadeInPlace(
        uint8_t* buf,
        int frames,
        int channels,
        int subslotBytes,
        int remFrames,
        int totalFrames,
        float baseGain
    ) {
        if (frames <= 0 || remFrames <= 0 || totalFrames <= 0) return 0;
        int curRem = remFrames;
        for (int f = 0; f < frames; ++f) {
            float g = baseGain;
            if (curRem > 0) {
                const float progress = static_cast<float>(totalFrames - curRem) / static_cast<float>(totalFrames);
                g = baseGain * progress;
                curRem--;
            }
            if (g < 0.9999f) {
                const size_t frameOff = static_cast<size_t>(f) * static_cast<size_t>(channels) * static_cast<size_t>(subslotBytes);
                applySoftwareGainInPlace(buf + frameOff, static_cast<size_t>(channels * subslotBytes), subslotBytes, g);
            }
        }
        return curRem;
    }

    static void applySoftwareGainInPlace(uint8_t* buf, size_t bytes, int subslotBytes, float gain) {
        if (gain <= 0.00001f) {
            std::memset(buf, 0, bytes);
            return;
        }
        if (subslotBytes == 2) {
            const size_t count = bytes / 2;
            for (size_t i = 0; i < count; ++i) {
                const int16_t s = static_cast<int16_t>(buf[i * 2] | (buf[i * 2 + 1] << 8));
                const int32_t scaled = std::clamp(static_cast<int32_t>(s * gain), -32768, 32767);
                buf[i * 2] = static_cast<uint8_t>(scaled & 0xFF);
                buf[i * 2 + 1] = static_cast<uint8_t>((scaled >> 8) & 0xFF);
            }
        } else if (subslotBytes == 3) {
            const size_t count = bytes / 3;
            for (size_t i = 0; i < count; ++i) {
                int32_t s = static_cast<int32_t>(buf[i * 3]) |
                            (static_cast<int32_t>(buf[i * 3 + 1]) << 8) |
                            (static_cast<int32_t>(buf[i * 3 + 2]) << 16);
                if (s & 0x800000) s |= ~0xFFFFFF;
                const int32_t scaled = std::clamp(static_cast<int32_t>(static_cast<double>(s) * gain), -8388608, 8388607);
                buf[i * 3] = static_cast<uint8_t>(scaled & 0xFF);
                buf[i * 3 + 1] = static_cast<uint8_t>((scaled >> 8) & 0xFF);
                buf[i * 3 + 2] = static_cast<uint8_t>((scaled >> 16) & 0xFF);
            }
        } else if (subslotBytes == 4) {
            const size_t count = bytes / 4;
            for (size_t i = 0; i < count; ++i) {
                const int32_t s = static_cast<int32_t>(
                    static_cast<uint32_t>(buf[i * 4]) |
                    (static_cast<uint32_t>(buf[i * 4 + 1]) << 8) |
                    (static_cast<uint32_t>(buf[i * 4 + 2]) << 16) |
                    (static_cast<uint32_t>(buf[i * 4 + 3]) << 24)
                );
                const int64_t scaled = std::clamp(
                    static_cast<int64_t>(static_cast<double>(s) * gain),
                    static_cast<int64_t>(-2147483648LL),
                    static_cast<int64_t>(2147483647LL)
                );
                const uint32_t u = static_cast<uint32_t>(static_cast<int32_t>(scaled));
                buf[i * 4] = static_cast<uint8_t>(u & 0xFF);
                buf[i * 4 + 1] = static_cast<uint8_t>((u >> 8) & 0xFF);
                buf[i * 4 + 2] = static_cast<uint8_t>((u >> 16) & 0xFF);
                buf[i * 4 + 3] = static_cast<uint8_t>((u >> 24) & 0xFF);
            }
        }
    }

    HardwareVolumeSessionState hwVolState_{};
    std::atomic<int> workerNiceBefore_{0};
    std::atomic<int> workerNiceActual_{0};
    std::atomic<int> workerNiceErrno_{0};
    std::atomic<bool> workerPriorityVerified_{false};
    UsbInitHandshake initHandshake_{};
    int lastHwMuteState_ = -1;
    std::atomic<bool> paused_{false};
    std::atomic<float> softwareGain_{1.0f};
    std::atomic<bool> pendingUnmute_{false};
    std::atomic<bool> unmuteReady_{false};
    std::atomic<int64_t> muteGateBaselineReaped_{0};
    std::atomic<bool> inPlaceSwitchHold_{false};
    std::atomic<uint64_t> rateEpoch_{0};
    std::atomic<int> activeSampleRateHz_{0};
    std::atomic<int64_t> activeGenerationId_{0};
    std::atomic<int> seekFadeRemainingFrames_{0};
    int seekFadeTotalFrames_ = 480;
    std::atomic<int> busSpeed_{0};
    std::atomic<int> packetsPerSec_{0};
    std::atomic<int> rateReadbackHz_{0};
    std::atomic<bool> fuUnmuted_{false};
    std::atomic<uint64_t> feedbackFramesPerPktQ16_{0};
    void publishConfigSnapshotLocked(const std::string& shutReason, const std::string& cleanupNote) {
        std::lock_guard<std::mutex> sg(statsMutex_);
        configSnapshot_.uacVersion = uacVersion_;
        configSnapshot_.interfaceNumber = interfaceNumber_;
        configSnapshot_.alternateSetting = alternateSetting_;
        configSnapshot_.outEndpointAddress = outEndpointAddress_;
        configSnapshot_.maxPacketSize = maxPacketSize_;
        configSnapshot_.interval = interval_;
        configSnapshot_.feedbackEndpointAddress = feedbackEndpointAddress_;
        configSnapshot_.clockSourceId = clockSourceId_;
        configSnapshot_.featureUnitId = featureUnitId_;
        configSnapshot_.shutdownReason = shutReason;
        configSnapshot_.cleanupNote = cleanupNote;
    }

    void recordShutdownDiagnostics(const std::string& shutReason, const std::string& cleanupNote) {
        std::lock_guard<std::mutex> sg(statsMutex_);
        configSnapshot_.shutdownReason = shutReason;
        configSnapshot_.cleanupNote = cleanupNote;
    }

    // Lock ordering (strict): lifecycleMutex_ -> mutex_ -> ringMutex_ / statsMutex_ (never reversed).
    // Thread ownership:
    // - lifecycleMutex_: configure(), stop(), stopStreamingOnly()
    // - mutex_: dupFd_ control transfers, alt settings, Feature Unit volume/mute
    // - statsMutex_: TransportConfigSnapshot copies only (never held across syscalls)
    std::mutex lifecycleMutex_;
    mutable std::mutex statsMutex_;
    void publishTeardownDiagnostics(const UsbTeardownDiagnostics& td) {
        std::lock_guard<std::mutex> sg(statsMutex_);
        lastTeardownDiag_ = td;
    }

    TransportConfigSnapshot configSnapshot_;
    UsbTeardownDiagnostics lastTeardownDiag_{};
    std::atomic<int> terminalStatus_{kStatusReady};
    int64_t sessionReservedSlots_ = 0;
    std::atomic<int64_t> submittedUrbs_{0};
    std::atomic<int64_t> completedUrbs_{0};
    std::atomic<int64_t> cancelledUrbs_{0};
    std::atomic<int64_t> outstandingUrbs_{0};
    std::atomic<int64_t> reapedUrbs_{0};
    std::atomic<int64_t> writtenBytes_{0};
    std::atomic<int64_t> consumedFrames_{0};
    std::atomic<int> lastUrbStatus_{0};
    std::atomic<int64_t> underrunCount_{0};
    std::atomic<int64_t> maxUrbFillUs_{0};
    std::atomic<int> lastErrno_{0};
};

static UsbAudioTransport gUsbTransport;

} // namespace vinchord

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeConfigure(
    JNIEnv* /* env */,
    jobject /* this */,
    jint fd,
    jint controlInterfaceNumber,
    jint interfaceNumber,
    jint alternateSetting,
    jint outEndpointAddress,
    jint maxPacketSize,
    jint interval,
    jint feedbackEndpointAddress,
    jint feedbackMaxPacketSize,
    jint feedbackInterval,
    jint sampleRateHz,
    jint channels,
    jint subslotBytes,
    jint uacVersion,
    jint clockSourceId,
    jint clockSelectorId,
    jint clockSelectorPin,
    jint featureUnitId,
    jint reconfigDelayMs,
    jboolean sampleRateQuirk,
    jint warmupMs,
    jlong generationId,
    jboolean strictAltBarrier
) {
    return vinchord::gUsbTransport.configure(
        fd, controlInterfaceNumber, interfaceNumber, alternateSetting,
        outEndpointAddress, maxPacketSize, interval,
        feedbackEndpointAddress, feedbackMaxPacketSize, feedbackInterval,
        sampleRateHz, channels, subslotBytes, uacVersion,
        clockSourceId, clockSelectorId, clockSelectorPin, featureUnitId,
        reconfigDelayMs, sampleRateQuirk == JNI_TRUE, warmupMs, generationId,
        strictAltBarrier == JNI_TRUE
    ) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeWritePcm(
    JNIEnv* env,
    jobject /* this */,
    jobject directBuffer,
    jint byteCount,
    jlong generationId
) {
    if (!directBuffer || byteCount <= 0) return -1;
    void* addr = env->GetDirectBufferAddress(directBuffer);
    const jlong cap = env->GetDirectBufferCapacity(directBuffer);
    if (!addr || cap <= 0) return -1;
    const size_t safeBytes = static_cast<size_t>(std::min<jlong>(byteCount, cap));
    return vinchord::gUsbTransport.writePcmBytes(
        static_cast<const uint8_t*>(addr),
        safeBytes,
        generationId
    );
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeWritePcmOffset(
    JNIEnv* env,
    jobject /* this */,
    jobject directBuffer,
    jint byteOffset,
    jint byteCount,
    jlong generationId
) {
    if (!directBuffer || byteOffset < 0 || byteCount <= 0) return -1;
    void* addr = env->GetDirectBufferAddress(directBuffer);
    const jlong cap = env->GetDirectBufferCapacity(directBuffer);
    if (!addr || cap <= 0 || static_cast<jlong>(byteOffset) >= cap) return -1;
    const jlong avail = cap - static_cast<jlong>(byteOffset);
    const size_t safeBytes = static_cast<size_t>(std::min<jlong>(byteCount, avail));
    return vinchord::gUsbTransport.writePcmBytes(
        static_cast<const uint8_t*>(addr) + static_cast<size_t>(byteOffset),
        safeBytes,
        generationId
    );
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeHasTransportError(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.hasTransportError() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetQuarantinedUrbCount(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.getQuarantinedUrbCount();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetTerminalStatus(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.getTerminalStatus();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeCompletePendingUnmute(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.completePendingUnmute() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeSetPaused(
    JNIEnv* /* env */,
    jobject /* this */,
    jboolean paused
) {
    vinchord::gUsbTransport.setPaused(paused == JNI_TRUE);
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeFlush(JNIEnv*, jobject) {
    vinchord::gUsbTransport.flush();
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetConsumedFrames(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.getConsumedFrames();
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetQueuedBytes(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.getQueuedBytes();
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetFreeBytes(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.getFreeBytes();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeSetHardwareVolume(
    JNIEnv* /* env */,
    jobject /* this */,
    jint featureUnitId,
    jint uacVersion,
    jint volumePercent
) {
    return vinchord::gUsbTransport.setHardwareVolume(
        featureUnitId, uacVersion, volumePercent
    ) ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeStop(JNIEnv*, jobject) {
    vinchord::gUsbTransport.stop();
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeIsActive(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.isActive() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetSubmittedUrbs(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.getSubmittedUrbs();
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetDebugStats(JNIEnv* env, jobject) {
    std::string s = vinchord::gUsbTransport.getDebugStats();
    return env->NewStringUTF(s.c_str());
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeIsDisconnected(JNIEnv*, jobject) {
    return vinchord::gUsbTransport.isDisconnected() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeSetSoftwareGain(
    JNIEnv* /* env */,
    jobject /* this */,
    jfloat linearGain
) {
    vinchord::gUsbTransport.setSoftwareGain(linearGain);
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeQueryUac2SupportedRates(
    JNIEnv* env,
    jobject /* this */,
    jint fd,
    jint clockSourceId,
    jint controlInterfaceNumber
) {
    const std::vector<int> rates = vinchord::UsbAudioTransport::queryUac2SupportedRates(
        fd, clockSourceId, controlInterfaceNumber
    );
    jintArray out = env->NewIntArray(static_cast<jsize>(rates.size()));
    if (out != nullptr && !rates.empty()) {
        std::vector<jint> jvals(rates.begin(), rates.end());
        env->SetIntArrayRegion(out, 0, static_cast<jsize>(jvals.size()), jvals.data());
    }
    return out;
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_vinchord_player_audio_usb_NativeUsbAudioTransport_nativeGetLastTeardownDiagnostics(
    JNIEnv* env,
    jobject /* this */
) {
    const vinchord::UsbTeardownDiagnostics td = vinchord::gUsbTransport.getLastTeardownDiagnostics();
    jint vals[12] = {
        td.isKernelRebindAcceptable() ? 1 : 0,
        td.altResetOk ? 1 : 0,
        td.altResetErrno,
        td.streamReleaseOk ? 1 : 0,
        td.streamReleaseErrno,
        td.streamConnectOk ? 1 : 0,
        td.streamConnectErrno,
        td.ctrlReleaseAttempted ? (td.ctrlReleaseOk ? 1 : 0) : 1,
        td.ctrlReleaseErrno,
        td.ctrlConnectAttempted ? (td.ctrlConnectOk ? 1 : 0) : 1,
        td.ctrlConnectErrno,
        td.terminalStatus
    };
    jintArray out = env->NewIntArray(12);
    if (out != nullptr) {
        env->SetIntArrayRegion(out, 0, 12, vals);
    }
    return out;
}
