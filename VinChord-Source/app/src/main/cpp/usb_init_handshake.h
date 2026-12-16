#pragma once

#include <atomic>
#include <chrono>
#include <condition_variable>
#include <cstdint>
#include <mutex>

namespace vinchord {

// Explicit initial isochronous URB submission handshake states.
static constexpr int kInitSubmitPending = 0;
static constexpr int kInitSubmitSucceeded = 1;
static constexpr int kInitSubmitFailed = -1;
static constexpr int kInitWorkerExitedEarly = -2;

enum class InitialHandshakeOutcome : uint8_t {
    SUCCEEDED = 0,
    FAILED = 1,
    TIMED_OUT = 2,
    WORKER_EXITED_EARLY = 3,
    TERMINAL_ERROR = 4
};

inline const char* formatHandshakeOutcome(InitialHandshakeOutcome outcome) {
    switch (outcome) {
        case InitialHandshakeOutcome::SUCCEEDED: return "init_urb_succeeded";
        case InitialHandshakeOutcome::FAILED: return "init_urb_submit_failed";
        case InitialHandshakeOutcome::TIMED_OUT: return "init_urb_handshake_timeout";
        case InitialHandshakeOutcome::WORKER_EXITED_EARLY: return "init_worker_exited_early";
        case InitialHandshakeOutcome::TERMINAL_ERROR: return "init_terminal_usb_error";
    }
    return "init_unknown";
}

/**
 * Condition-variable-backed handshake verifying that the native USB isochronous worker
 * actually submitted its initial URBs before configure() may return true.
 *
 * Strict success contract:
 *   SUCCEEDED is returned ONLY when:
 *   - state_ == kInitSubmitSucceeded (1)
 *   - activeFlag == true
 *   - terminalStatus == statusReady (0)
 *
 * A pending state (0) after the deadline expires is ALWAYS treated as TIMED_OUT (failure),
 * never as success.
 */
class UsbInitHandshake {
public:
    void reset() {
        std::lock_guard<std::mutex> lk(mu_);
        state_ = kInitSubmitPending;
    }

    void notifySucceeded() {
        {
            std::lock_guard<std::mutex> lk(mu_);
            if (state_ == kInitSubmitPending) {
                state_ = kInitSubmitSucceeded;
            }
        }
        cv_.notify_all();
    }

    void notifyFailed() {
        {
            std::lock_guard<std::mutex> lk(mu_);
            if (state_ == kInitSubmitPending) {
                state_ = kInitSubmitFailed;
            }
        }
        cv_.notify_all();
    }

    /**
     * Called by a worker-exit RAII guard so if isoWorkerLoop() returns early before reporting
     * success or failure, configure() wakes up immediately with WORKER_EXITED_EARLY.
     */
    void notifyWorkerExitedIfPending() {
        bool changed = false;
        {
            std::lock_guard<std::mutex> lk(mu_);
            if (state_ == kInitSubmitPending) {
                state_ = kInitWorkerExitedEarly;
                changed = true;
            }
        }
        if (changed) {
            cv_.notify_all();
        }
    }

    int currentState() const {
        std::lock_guard<std::mutex> lk(mu_);
        return state_;
    }

    InitialHandshakeOutcome waitForOutcome(
        std::chrono::milliseconds timeout,
        const std::atomic<bool>& activeFlag,
        const std::atomic<int>& terminalStatus,
        int statusReady
    ) {
        std::unique_lock<std::mutex> lk(mu_);
        const auto deadline = std::chrono::steady_clock::now() + timeout;
        cv_.wait_until(lk, deadline, [&]() { return state_ != kInitSubmitPending; });

        if (state_ == kInitSubmitFailed) {
            return InitialHandshakeOutcome::FAILED;
        }
        if (state_ == kInitWorkerExitedEarly) {
            return InitialHandshakeOutcome::WORKER_EXITED_EARLY;
        }
        if (state_ == kInitSubmitPending) {
            return InitialHandshakeOutcome::TIMED_OUT;
        }
        // state_ == kInitSubmitSucceeded: verify transport is still active & free of terminal errors
        if (terminalStatus.load(std::memory_order_acquire) != statusReady ||
            !activeFlag.load(std::memory_order_acquire)) {
            return InitialHandshakeOutcome::TERMINAL_ERROR;
        }
        return InitialHandshakeOutcome::SUCCEEDED;
    }

private:
    mutable std::mutex mu_;
    std::condition_variable cv_;
    int state_ = kInitSubmitPending;
};

} // namespace vinchord
