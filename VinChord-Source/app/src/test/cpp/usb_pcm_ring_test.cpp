#include <algorithm>
#include <atomic>
#include <cassert>
#include <cstdint>
#include <cstring>
#include <iostream>
#include <thread>
#include <vector>

// Mirror of UsbPcmRing from usb_audio_transport.cpp for deterministic host verification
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

static void testFlushWhilePausedReclaimsFullCapacity() {
    UsbPcmRing ring(4096, 8); // 32-bit stereo (8 bytes/frame)
    std::vector<uint8_t> fill(ring.capacity(), 0xAA);
    assert(ring.write(fill.data(), fill.size()) == ring.capacity());
    assert(ring.writableBytes() == 0);

    // Simulate seek/skip while paused: producer calls clear(), consumer is paused so only calls ackPendingFlush()
    ring.clear();
    ring.ackPendingFlush();

    assert(ring.writableBytes() == ring.capacity());
    assert(ring.readableBytes() == 0);

    // Post-seek write must immediately succeed
    std::vector<uint8_t> postSeek(1024, 0x55);
    assert(ring.write(postSeek.data(), postSeek.size()) == 1024);
    std::vector<uint8_t> out(1024, 0);
    assert(ring.read(out.data(), out.size()) == 1024);
    for (uint8_t b : out) assert(b == 0x55);
}

static void testPostFlushWritesPreservedAcrossSeek() {
    UsbPcmRing ring(4096, 6); // 24-bit packed stereo (6 bytes/frame)
    std::vector<uint8_t> oldData(1200, 0x11);
    assert(ring.write(oldData.data(), oldData.size()) == 1200);

    ring.clear();
    // Producer writes new post-seek audio BEFORE consumer acks the flush
    std::vector<uint8_t> newData(600, 0x22);
    assert(ring.write(newData.data(), newData.size()) == 600);

    std::vector<uint8_t> out(1200, 0);
    const size_t got = ring.read(out.data(), out.size());
    assert(got == 600);
    for (size_t i = 0; i < got; ++i) assert(out[i] == 0x22);
}

static void testConcurrentPauseFlushResumeStress() {
    UsbPcmRing ring(16384, 8);
    std::atomic<bool> stop{false};
    std::atomic<bool> paused{true};

    std::thread consumer([&]() {
        std::vector<uint8_t> sink(1024);
        while (!stop.load(std::memory_order_acquire)) {
            if (paused.load(std::memory_order_acquire)) {
                ring.ackPendingFlush();
            } else {
                ring.read(sink.data(), sink.size());
            }
        }
    });

    std::vector<uint8_t> block(2048, 0x77);
    for (int iter = 0; iter < 500; ++iter) {
        paused.store((iter % 2) == 0, std::memory_order_release);
        ring.clear();
        // Spin briefly until consumer acks flush — must never deadlock even when paused
        size_t written = 0;
        int spins = 0;
        while (written == 0 && spins < 1000000) {
            written = ring.write(block.data(), block.size());
            spins++;
        }
        assert(written == block.size());
    }

    stop.store(true, std::memory_order_release);
    consumer.join();
}

int main() {
    testFlushWhilePausedReclaimsFullCapacity();
    testPostFlushWritesPreservedAcrossSeek();
    testConcurrentPauseFlushResumeStress();
    std::cout << "ALL 3 Build 225 UsbPcmRing Flush-While-Paused C++17 Unit Tests PASSED!\n";
    return 0;
}
