#include <jni.h>
#include <oboe/Oboe.h>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <memory>
#include <mutex>
#include <string>
#include <utility>
#include <vector>
#include <android/log.h>

#define LOG_TAG "VinChordNativeAudio"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace vinchord {

// Lock-free Single-Producer Single-Consumer ring buffer for Float32 interleaved PCM
class PcmRingBuffer {
public:
    explicit PcmRingBuffer(size_t capacitySamples)
        : buffer_(capacitySamples, 0.0f), capacity_(capacitySamples) {}

    size_t write(const float* src, size_t count) {
        const size_t w = writeIndex_.load(std::memory_order_relaxed);
        const size_t r = readIndex_.load(std::memory_order_acquire);
        const size_t freeSpace = capacity_ - (w - r);
        const size_t toWrite = count < freeSpace ? count : freeSpace;
        if (toWrite == 0) return 0;
        const size_t start = w % capacity_;
        const size_t firstPart = (capacity_ - start) < toWrite ? (capacity_ - start) : toWrite;
        std::memcpy(buffer_.data() + start, src, firstPart * sizeof(float));
        if (toWrite > firstPart) {
            std::memcpy(buffer_.data(), src + firstPart, (toWrite - firstPart) * sizeof(float));
        }
        writeIndex_.store(w + toWrite, std::memory_order_release);
        return toWrite;
    }

    size_t read(float* dst, size_t count, bool* wasFlushed = nullptr) {
        const uint64_t req = flushReqEpoch_.load(std::memory_order_acquire);
        if (req != flushAckEpoch_.load(std::memory_order_relaxed)) {
            readIndex_.store(writeIndex_.load(std::memory_order_acquire), std::memory_order_release);
            flushAckEpoch_.store(req, std::memory_order_release);
            if (wasFlushed) *wasFlushed = true;
            return 0;
        }
        if (wasFlushed) *wasFlushed = false;
        const size_t r = readIndex_.load(std::memory_order_relaxed);
        const size_t w = writeIndex_.load(std::memory_order_acquire);
        const size_t avail = w - r;
        const size_t toRead = count < avail ? count : avail;
        if (toRead == 0) return 0;
        const size_t start = r % capacity_;
        const size_t firstPart = (capacity_ - start) < toRead ? (capacity_ - start) : toRead;
        std::memcpy(dst, buffer_.data() + start, firstPart * sizeof(float));
        if (toRead > firstPart) {
            std::memcpy(dst + firstPart, buffer_.data(), (toRead - firstPart) * sizeof(float));
        }
        readIndex_.store(r + toRead, std::memory_order_release);
        return toRead;
    }

    void clear() {
        flushReqEpoch_.fetch_add(1, std::memory_order_acq_rel);
    }

private:
    std::vector<float> buffer_;
    size_t capacity_;
    std::atomic<size_t> writeIndex_{0};
    std::atomic<size_t> readIndex_{0};
    std::atomic<uint64_t> flushReqEpoch_{0};
    std::atomic<uint64_t> flushAckEpoch_{0};
};

class OboeOutputCallback : public oboe::AudioStreamDataCallback {
public:
    OboeOutputCallback(
        std::shared_ptr<PcmRingBuffer> ring,
        std::atomic<int32_t>* underruns,
        int32_t channels
    ) : ring_(std::move(ring)), underruns_(underruns), channels_(channels) {}

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* /* stream */,
        void* audioData,
        int32_t numFrames
    ) override {
        float* out = static_cast<float*>(audioData);
        const size_t needed = static_cast<size_t>(numFrames) * static_cast<size_t>(channels_);
        bool flushed = false;
        const size_t readSamples = ring_ ? ring_->read(out, needed, &flushed) : 0;
        const size_t ch = static_cast<size_t>(channels_ > 0 ? channels_ : 2);
        if (needsFadeIn_ && readSamples > 0) {
            const size_t availFrames = readSamples / ch;
            const size_t fadeFrames = availFrames < 16 ? availFrames : 16;
            for (size_t f = 0; f < fadeFrames; ++f) {
                const float gain = static_cast<float>(f + 1) / static_cast<float>(fadeFrames);
                for (size_t c = 0; c < ch; ++c) {
                    out[f * ch + c] *= gain;
                }
            }
            needsFadeIn_ = false;
        }
        if (readSamples < needed) {
            // Smooth 16-frame micro-fade on the tail prevents sharp digital click on underrun
            const size_t availFrames = readSamples / ch;
            const size_t fadeFrames = availFrames < 16 ? availFrames : 16;
            if (fadeFrames > 1) {
                const size_t startFrame = availFrames - fadeFrames;
                for (size_t f = 0; f < fadeFrames; ++f) {
                    const float gain = 1.0f - (static_cast<float>(f + 1) / static_cast<float>(fadeFrames));
                    for (size_t c = 0; c < ch; ++c) {
                        out[(startFrame + f) * ch + c] *= gain;
                    }
                }
            }
            std::memset(out + readSamples, 0, (needed - readSamples) * sizeof(float));
            needsFadeIn_ = true;
            if (!flushed) {
                underruns_->fetch_add(1, std::memory_order_relaxed);
            }
        }
        return oboe::DataCallbackResult::Continue;
    }

private:
    std::shared_ptr<PcmRingBuffer> ring_;
    std::atomic<int32_t>* underruns_;
    int32_t channels_;
    bool needsFadeIn_ = true;
};

class OboeErrorCallback : public oboe::AudioStreamErrorCallback {
public:
    explicit OboeErrorCallback(std::shared_ptr<PcmRingBuffer> ring)
        : ring_(std::move(ring)) {}

    void onErrorBeforeClose(oboe::AudioStream* /* stream */, oboe::Result error) override {
        if (ring_) ring_->clear();
        LOGI("Oboe stream error before close: %s", oboe::convertToText(error));
    }

    void onErrorAfterClose(oboe::AudioStream* /* stream */, oboe::Result error) override {
        LOGI("Oboe stream closed after error/reroute: %s", oboe::convertToText(error));
    }

private:
    std::shared_ptr<PcmRingBuffer> ring_;
};

static std::mutex gStreamMutex;
static std::shared_ptr<oboe::AudioStream> gStream;
static std::shared_ptr<PcmRingBuffer> gRingBuffer;
static std::unique_ptr<OboeOutputCallback> gCallback;
static std::unique_ptr<OboeErrorCallback> gErrorCallback;
static std::atomic<int32_t> gUnderruns{0};

struct NativeCapabilities {
    std::string audioApi = "Unknown";
    int32_t sampleRate = 0;
    int32_t framesPerBurst = 0;
    int32_t channelCount = 0;
};

static NativeCapabilities probeOboeCapabilities(int32_t preferredApi) {
    NativeCapabilities caps;
    oboe::AudioStreamBuilder builder;
    if (preferredApi == 1) {
        builder.setAudioApi(oboe::AudioApi::AAudio);
    } else if (preferredApi == 2) {
        builder.setAudioApi(oboe::AudioApi::OpenSLES);
    }
    builder.setDirection(oboe::Direction::Output)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setPerformanceMode(oboe::PerformanceMode::PowerSaving)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setSpatializationBehavior(oboe::SpatializationBehavior::Never)
        ->setFormat(oboe::AudioFormat::Float);

    std::shared_ptr<oboe::AudioStream> stream;
    oboe::Result res = builder.openStream(stream);
    if (res == oboe::Result::OK && stream) {
        caps.audioApi = (stream->getAudioApi() == oboe::AudioApi::AAudio) ? "AAudio" : "OpenSL ES";
        caps.sampleRate = stream->getSampleRate();
        caps.framesPerBurst = stream->getFramesPerBurst();
        caps.channelCount = stream->getChannelCount();
        stream->close();
        LOGI("Oboe probe(req=%d): api=%s rate=%d burst=%d ch=%d",
             preferredApi, caps.audioApi.c_str(), caps.sampleRate, caps.framesPerBurst, caps.channelCount);
    } else {
        LOGI("Oboe probe(req=%d) failed: %s", preferredApi, oboe::convertToText(res));
    }
    return caps;
}

} // namespace vinchord

extern "C" JNIEXPORT jstring JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeProbeSummary(
    JNIEnv* env,
    jobject /* this */,
    jint preferredApi
) {
    auto caps = vinchord::probeOboeCapabilities(preferredApi);
    std::string out = caps.audioApi + "|" +
        std::to_string(caps.sampleRate) + "|" +
        std::to_string(caps.framesPerBurst) + "|" +
        std::to_string(caps.channelCount);
    return env->NewStringUTF(out.c_str());
}

extern "C" JNIEXPORT jstring JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeEngineVersion(
    JNIEnv* env,
    jobject /* this */
) {
    return env->NewStringUTF("VinChord C++ Audio Core 1.0 (Oboe 1.11.2 AAudio/OpenSL + USB UAC URB)");
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeOpenStream(
    JNIEnv* /* env */,
    jobject /* this */,
    jint sampleRateHz,
    jint channelCount,
    jint preferredApi,
    jint bufferMs
) {
    std::lock_guard<std::mutex> lock(vinchord::gStreamMutex);
    if (vinchord::gStream) {
        vinchord::gStream->stop();
        vinchord::gStream->close();
        vinchord::gStream.reset();
    }
    vinchord::gCallback.reset();
    vinchord::gErrorCallback.reset();
    vinchord::gRingBuffer.reset();

    const int32_t ch = channelCount > 0 ? channelCount : 2;
    const int32_t sr = sampleRateHz > 0 ? sampleRateHz : 48000;
    const int32_t clampedMs = bufferMs < 20 ? 20 : (bufferMs > 250 ? 250 : bufferMs);
    const size_t ringSamples = (static_cast<size_t>(sr) * static_cast<size_t>(ch) * static_cast<size_t>(clampedMs * 4)) / 1000;

    auto ring = std::make_shared<vinchord::PcmRingBuffer>(ringSamples > 4096 ? ringSamples : 4096);
    vinchord::gUnderruns.store(0, std::memory_order_relaxed);
    auto callback = std::make_unique<vinchord::OboeOutputCallback>(
        ring,
        &vinchord::gUnderruns,
        ch
    );
    auto errorCallback = std::make_unique<vinchord::OboeErrorCallback>(ring);

    oboe::AudioStreamBuilder builder;
    if (preferredApi == 1) {
        builder.setAudioApi(oboe::AudioApi::AAudio);
    } else if (preferredApi == 2) {
        builder.setAudioApi(oboe::AudioApi::OpenSLES);
    }
    builder.setDirection(oboe::Direction::Output)
        ->setUsage(oboe::Usage::Media)
        ->setContentType(oboe::ContentType::Music)
        ->setPerformanceMode(clampedMs <= 30 ? oboe::PerformanceMode::LowLatency : oboe::PerformanceMode::PowerSaving)
        ->setSharingMode(oboe::SharingMode::Shared)
        ->setSpatializationBehavior(oboe::SpatializationBehavior::Never)
        ->setFormat(oboe::AudioFormat::Float)
        ->setSampleRate(sr)
        ->setChannelCount(ch)
        ->setDataCallback(callback.get())
        ->setErrorCallback(errorCallback.get());

    oboe::Result res = builder.openStream(vinchord::gStream);
    if (res == oboe::Result::OK && vinchord::gStream) {
        const int32_t desiredFrames = (sr * clampedMs) / 1000;
        const int32_t capacity = vinchord::gStream->getBufferCapacityInFrames();
        if (capacity > 0 && desiredFrames > 0) {
            const int32_t target = desiredFrames < capacity ? desiredFrames : capacity;
            vinchord::gStream->setBufferSizeInFrames(target);
        }
        vinchord::gRingBuffer = std::move(ring);
        vinchord::gCallback = std::move(callback);
        vinchord::gErrorCallback = std::move(errorCallback);
        return JNI_TRUE;
    }
    vinchord::gStream.reset();
    return JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeStartStream(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(vinchord::gStreamMutex);
    if (!vinchord::gStream) return JNI_FALSE;
    return vinchord::gStream->requestStart() == oboe::Result::OK ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeWriteFloatPcm(
    JNIEnv* env,
    jobject /* this */,
    jobject directBuffer,
    jint frameCount,
    jint channelCount
) {
    if (!directBuffer || frameCount <= 0 || channelCount <= 0) return -1;
    std::shared_ptr<vinchord::PcmRingBuffer> ring;
    {
        std::lock_guard<std::mutex> lock(vinchord::gStreamMutex);
        ring = vinchord::gRingBuffer;
    }
    if (!ring) return -1;
    void* addr = env->GetDirectBufferAddress(directBuffer);
    if (!addr) return -1;
    const float* src = static_cast<const float*>(addr);
    const size_t totalSamples = static_cast<size_t>(frameCount) * static_cast<size_t>(channelCount);
    const size_t written = ring->write(src, totalSamples);
    return static_cast<jint>(written / static_cast<size_t>(channelCount));
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativePauseStream(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(vinchord::gStreamMutex);
    if (vinchord::gStream) vinchord::gStream->requestPause();
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeFlushStream(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(vinchord::gStreamMutex);
    if (vinchord::gStream) vinchord::gStream->requestFlush();
    if (vinchord::gRingBuffer) vinchord::gRingBuffer->clear();
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeStopStream(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(vinchord::gStreamMutex);
    if (vinchord::gStream) vinchord::gStream->requestStop();
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeCloseStream(JNIEnv*, jobject) {
    std::lock_guard<std::mutex> lock(vinchord::gStreamMutex);
    if (vinchord::gStream) {
        vinchord::gStream->stop();
        vinchord::gStream->close();
        vinchord::gStream.reset();
    }
    vinchord::gCallback.reset();
    vinchord::gErrorCallback.reset();
    vinchord::gRingBuffer.reset();
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_playback_NativeAudioEngine_nativeGetUnderrunCount(JNIEnv*, jobject) {
    return vinchord::gUnderruns.load(std::memory_order_relaxed);
}
