#include "../../main/cpp/usb_init_handshake.h"

#include <atomic>
#include <cassert>
#include <chrono>
#include <iostream>
#include <mutex>
#include <string>
#include <thread>

using namespace vinchord;

namespace {

// Minimal reservation-token harness mirroring usb_audio_transport.cpp's global invariant
constexpr int64_t kCap = 14;
std::mutex gMut;
std::atomic<int64_t> gRes{0};
std::atomic<int> gReleaseCalls{0};

bool tryReserve(int64_t n) {
    std::lock_guard<std::mutex> lg(gMut);
    if (gRes + n > kCap) return false;
    gRes += n;
    return true;
}

void releaseRes(int64_t n) {
    if (n <= 0) return;
    std::lock_guard<std::mutex> lg(gMut);
    gRes -= n;
    gReleaseCalls.fetch_add(1, std::memory_order_relaxed);
}

class TestToken {
public:
    TestToken() = default;
    ~TestToken() { releaseAll(); }
    TestToken(const TestToken&) = delete;
    TestToken& operator=(const TestToken&) = delete;
    TestToken(TestToken&& o) noexcept : rem_(o.rem_) { o.rem_ = 0; }
    static TestToken acquire(int64_t n) { return tryReserve(n) ? TestToken(n) : TestToken{}; }
    bool valid() const { return rem_ > 0; }
    void releaseAll() { if (rem_ > 0) { releaseRes(rem_); rem_ = 0; } }
private:
    explicit TestToken(int64_t n) : rem_(n) {}
    int64_t rem_ = 0;
};

struct FakeConfigureHarness {
    UsbInitHandshake handshake;
    std::atomic<bool> running{false};
    std::atomic<bool> active{false};
    std::atomic<int> terminalStatus{0};
    std::atomic<int> lastErrno{0};
    std::string lastDiag = "none";
    std::thread worker;

    template <typename WorkerFn>
    bool runConfigure(std::chrono::milliseconds timeout, WorkerFn&& fn) {
        gReleaseCalls.store(0);
        TestToken tok = TestToken::acquire(6);
        assert(tok.valid());
        handshake.reset();
        terminalStatus.store(0);
        lastErrno.store(0);
        running.store(true);
        active.store(true);

        worker = std::thread([this, t = std::move(tok), f = std::forward<WorkerFn>(fn)]() mutable {
            struct ExitGuard {
                UsbInitHandshake& hs;
                ~ExitGuard() { hs.notifyWorkerExitedIfPending(); }
            } exitGuard{handshake};
            f(running, active, terminalStatus, lastErrno, handshake);
            // t (~TestToken) releases reservation exactly once on worker exit
        });

        const InitialHandshakeOutcome outcome = handshake.waitForOutcome(timeout, active, terminalStatus, 0);
        if (outcome != InitialHandshakeOutcome::SUCCEEDED) {
            lastDiag = formatHandshakeOutcome(outcome);
            if (terminalStatus.load() == 0) {
                terminalStatus.store(-13); // USB_TRANSPORT_FAILED only if no prior error recorded
            }
            running.store(false);
            active.store(false);
            if (worker.joinable()) {
                worker.join();
            }
            return false;
        }
        lastDiag = formatHandshakeOutcome(outcome);
        return true;
    }

    void stop() {
        running.store(false);
        if (worker.joinable()) {
            worker.join();
        }
        active.store(false);
    }
};

} // namespace

// Scenario 1: Initial submission succeeds within deadline -> configure succeeds
static void test1_initialSubmitSucceedsWithinDeadline() {
    FakeConfigureHarness h;
    bool ok = h.runConfigure(std::chrono::milliseconds(120), [](
        std::atomic<bool>& running, std::atomic<bool>&, std::atomic<int>&, std::atomic<int>&, UsbInitHandshake& hs
    ) {
        std::this_thread::sleep_for(std::chrono::milliseconds(5));
        hs.notifySucceeded();
        while (running.load()) std::this_thread::sleep_for(std::chrono::milliseconds(2));
    });
    assert(ok);
    assert(h.lastDiag == "init_urb_succeeded");
    assert(h.active.load());
    assert(h.worker.joinable());
    assert(gRes.load() == 6);
    h.stop();
    assert(!h.worker.joinable());
    assert(gRes.load() == 0 && gReleaseCalls.load() == 1);
}

// Scenario 2: Initial submission reports failure -> configure fails, preserves errno & terminalStatus, cleans up
static void test2_initialSubmitReportsFailurePreservesErrnoAndCleansUp() {
    FakeConfigureHarness h;
    bool ok = h.runConfigure(std::chrono::milliseconds(120), [](
        std::atomic<bool>&, std::atomic<bool>& active, std::atomic<int>& termSt, std::atomic<int>& err, UsbInitHandshake& hs
    ) {
        err.store(2); // ENOENT
        termSt.store(-12); // USB_ENDPOINT_SHUTDOWN
        active.store(false);
        hs.notifyFailed();
    });
    assert(!ok);
    assert(h.lastDiag == "init_urb_submit_failed");
    assert(h.lastErrno.load() == 2);
    assert(h.terminalStatus.load() == -12); // Preserved, not overwritten!
    assert(!h.worker.joinable());
    assert(!h.active.load());
    assert(gRes.load() == 0 && gReleaseCalls.load() == 1);
}

// Scenario 3 & 6 & 7: State remains pending past 120 ms -> configure FAILS (never returns true!), joins worker, releases token once
static void test3_pendingPastDeadlineTimesOutAndCleansUp() {
    FakeConfigureHarness h;
    const auto t0 = std::chrono::steady_clock::now();
    bool ok = h.runConfigure(std::chrono::milliseconds(120), [](
        std::atomic<bool>& running, std::atomic<bool>&, std::atomic<int>&, std::atomic<int>&, UsbInitHandshake&
    ) {
        // Simulates a wedged/stalled initial submit loop that never calls notifySucceeded()
        while (running.load()) {
            std::this_thread::sleep_for(std::chrono::milliseconds(5));
        }
    });
    const auto elapsedMs = std::chrono::duration_cast<std::chrono::milliseconds>(
        std::chrono::steady_clock::now() - t0
    ).count();
    assert(!ok);
    assert(elapsedMs >= 115);
    assert(h.lastDiag == "init_urb_handshake_timeout");
    assert(!h.worker.joinable());
    assert(!h.active.load());
    assert(gRes.load() == 0 && gReleaseCalls.load() == 1);
}

// Scenario 4: Worker exits before reporting success -> configure fails immediately with WORKER_EXITED_EARLY
static void test4_workerExitsEarlyBeforeReportingSuccess() {
    FakeConfigureHarness h;
    bool ok = h.runConfigure(std::chrono::milliseconds(120), [](
        std::atomic<bool>&, std::atomic<bool>& active, std::atomic<int>&, std::atomic<int>&, UsbInitHandshake&
    ) {
        // Early return (e.g. maxPktBytes <= 0) without calling notifySucceeded/notifyFailed
        active.store(false);
    });
    assert(!ok);
    assert(h.lastDiag == "init_worker_exited_early");
    assert(!h.worker.joinable());
    assert(!h.active.load());
    assert(gRes.load() == 0 && gReleaseCalls.load() == 1);
}

// Scenario 5: Terminal USB error occurs during handshake -> configure fails even if notifySucceeded raced
static void test5_terminalUsbErrorDuringHandshakeFails() {
    FakeConfigureHarness h;
    bool ok = h.runConfigure(std::chrono::milliseconds(120), [](
        std::atomic<bool>& running, std::atomic<bool>& active, std::atomic<int>& termSt, std::atomic<int>&, UsbInitHandshake& hs
    ) {
        termSt.store(-10); // DEVICE_REMOVED_CONFIRMED
        active.store(false);
        hs.notifySucceeded();
        while (running.load()) std::this_thread::sleep_for(std::chrono::milliseconds(2));
    });
    assert(!ok);
    assert(h.lastDiag == "init_terminal_usb_error");
    assert(h.terminalStatus.load() == -10);
    assert(!h.worker.joinable());
    assert(!h.active.load());
    assert(gRes.load() == 0 && gReleaseCalls.load() == 1);
}

// Scenario 8: Subsequent fresh configuration after a timed-out/failed attempt initializes cleanly
static void test8_subsequentFreshConfigureSucceedsAfterFailure() {
    FakeConfigureHarness h;
    // First attempt times out
    bool ok1 = h.runConfigure(std::chrono::milliseconds(40), [](
        std::atomic<bool>& running, std::atomic<bool>&, std::atomic<int>&, std::atomic<int>&, UsbInitHandshake&
    ) {
        while (running.load()) std::this_thread::sleep_for(std::chrono::milliseconds(5));
    });
    assert(!ok1);
    assert(gRes.load() == 0);

    // Second fresh attempt succeeds cleanly
    bool ok2 = h.runConfigure(std::chrono::milliseconds(120), [](
        std::atomic<bool>& running, std::atomic<bool>&, std::atomic<int>&, std::atomic<int>&, UsbInitHandshake& hs
    ) {
        hs.notifySucceeded();
        while (running.load()) std::this_thread::sleep_for(std::chrono::milliseconds(2));
    });
    assert(ok2);
    assert(h.lastDiag == "init_urb_succeeded");
    assert(h.active.load());
    assert(gRes.load() == 6);
    h.stop();
    assert(gRes.load() == 0);
}

int main() {
    test1_initialSubmitSucceedsWithinDeadline();
    test2_initialSubmitReportsFailurePreservesErrnoAndCleansUp();
    test3_pendingPastDeadlineTimesOutAndCleansUp();
    test4_workerExitsEarlyBeforeReportingSuccess();
    test5_terminalUsbErrorDuringHandshakeFails();
    test8_subsequentFreshConfigureSucceedsAfterFailure();
    std::cout << "ALL 6 Build 74 UsbInitHandshake C++17 Unit Tests (Scenarios 1-8) PASSED!" << std::endl;
    return 0;
}
