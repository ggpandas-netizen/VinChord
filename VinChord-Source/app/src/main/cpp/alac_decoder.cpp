#include <jni.h>
#include <algorithm>
#include <cstdint>
#include <cstring>
#include <memory>
#include <vector>
#include <android/log.h>

#define ALAC_LOG_TAG "VinChordAlac"
#define ALAC_LOGW(...) __android_log_print(ANDROID_LOG_WARN, ALAC_LOG_TAG, __VA_ARGS__)

namespace vinchord {

namespace {

constexpr uint8_t kIdSce = 0; // Single Channel Element
constexpr uint8_t kIdCpe = 1; // Channel Pair Element
constexpr uint8_t kIdDse = 4; // Data Stream Element
constexpr uint8_t kIdFil = 6; // Fill Element
constexpr uint8_t kIdEnd = 7; // End of Frame

constexpr uint32_t kMaxFrameSamples = 16384;

inline uint32_t readBe32(const uint8_t* p) {
    return (static_cast<uint32_t>(p[0]) << 24) |
           (static_cast<uint32_t>(p[1]) << 16) |
           (static_cast<uint32_t>(p[2]) << 8) |
           static_cast<uint32_t>(p[3]);
}

inline uint16_t readBe16(const uint8_t* p) {
    return static_cast<uint16_t>((static_cast<uint16_t>(p[0]) << 8) | static_cast<uint16_t>(p[1]));
}

inline int32_t signExtend(int32_t val, int bits) {
    if (bits <= 0 || bits >= 32) return val;
    const int shift = 32 - bits;
    return (val << shift) >> shift;
}

inline int32_t signOfInt(int32_t i) {
    int32_t neg = -i;
    return ((i >> 31) | static_cast<int32_t>(static_cast<uint32_t>(neg) >> 31));
}

inline uint32_t leadZeroCount32(uint32_t x) {
    if (x == 0) return 32;
    return static_cast<uint32_t>(__builtin_clz(x));
}

class BitReader {
public:
    BitReader(const uint8_t* data, size_t sizeBytes)
        : data_(data), totalBits_(sizeBytes * 8) {}

    size_t remainingBits() const {
        return (bitPos_ < totalBits_) ? (totalBits_ - bitPos_) : 0;
    }

    uint32_t peekBits(int count) const {
        if (count <= 0 || count > 32) return 0;
        uint32_t out = 0;
        size_t pos = bitPos_;
        for (int i = 0; i < count; ++i) {
            out <<= 1;
            if (pos < totalBits_) {
                const uint8_t byte = data_[pos >> 3];
                const int shift = 7 - static_cast<int>(pos & 7);
                out |= static_cast<uint32_t>((byte >> shift) & 1U);
                ++pos;
            }
        }
        return out;
    }

    uint32_t readBits(int count) {
        if (count <= 0) return 0;
        if (count > 32) {
            skipBits(static_cast<size_t>(count - 32));
            count = 32;
        }
        uint32_t out = 0;
        for (int i = 0; i < count; ++i) {
            out <<= 1;
            if (bitPos_ < totalBits_) {
                const uint8_t byte = data_[bitPos_ >> 3];
                const int shift = 7 - static_cast<int>(bitPos_ & 7);
                out |= static_cast<uint32_t>((byte >> shift) & 1U);
                ++bitPos_;
            }
        }
        return out;
    }

    uint32_t readBit() {
        if (bitPos_ >= totalBits_) return 0;
        const uint8_t byte = data_[bitPos_ >> 3];
        const int shift = 7 - static_cast<int>(bitPos_ & 7);
        ++bitPos_;
        return static_cast<uint32_t>((byte >> shift) & 1U);
    }

    void skipBits(size_t count) {
        bitPos_ = std::min(totalBits_, bitPos_ + count);
    }

private:
    const uint8_t* data_;
    size_t totalBits_;
    size_t bitPos_ = 0;
};

} // namespace

struct AlacConfig {
    uint32_t frameLength = 4096;
    uint8_t compatibleVersion = 0;
    uint8_t bitDepth = 16;
    uint8_t pb = 40;
    uint8_t mb = 10;
    uint8_t kb = 14;
    uint8_t numChannels = 2;
    uint16_t maxRun = 255;
    uint32_t maxFrameBytes = 0;
    uint32_t avgBitRate = 0;
    uint32_t sampleRate = 44100;
};

// Clean-room Apple Lossless (ALAC) bitstream decoder supporting 16-bit and 24-bit
// mono/stereo verbatim and compressed frames.
class AlacDecoder {
public:
    bool init(const uint8_t* cookie, size_t cookieLen) {
        if (!cookie || cookieLen < 24) return false;

        // Handle either raw 24-byte ALACSpecificConfig or full 'alac' atom wrapper (36 bytes)
        size_t offset = 0;
        if (cookieLen >= 36 &&
            cookie[4] == 'a' && cookie[5] == 'l' && cookie[6] == 'a' && cookie[7] == 'c') {
            offset = 12;
        } else if (cookieLen >= 28 &&
                   cookie[0] == 0 && cookie[1] == 0 && cookie[2] == 0 && cookie[3] == 0) {
            // 4-byte version/flags prefix before ALACSpecificConfig
            offset = 4;
        }
        if (offset + 24 > cookieLen) return false;

        const uint8_t* p = cookie + offset;
        cfg_.frameLength = readBe32(p + 0);
        cfg_.compatibleVersion = p[4];
        cfg_.bitDepth = p[5];
        cfg_.pb = p[6];
        cfg_.mb = p[7];
        cfg_.kb = p[8];
        cfg_.numChannels = p[9];
        cfg_.maxRun = readBe16(p + 10);
        cfg_.maxFrameBytes = readBe32(p + 12);
        cfg_.avgBitRate = readBe32(p + 16);
        cfg_.sampleRate = readBe32(p + 20);

        if (cfg_.frameLength == 0 || cfg_.frameLength > kMaxFrameSamples) {
            return false;
        }
        if (cfg_.bitDepth != 16 && cfg_.bitDepth != 24 && cfg_.bitDepth != 32) {
            return false;
        }
        if (cfg_.numChannels == 0 || cfg_.numChannels > 2) {
            return false;
        }
        if (cfg_.sampleRate == 0) {
            cfg_.sampleRate = 44100;
        }

        predBuf_[0].assign(cfg_.frameLength, 0);
        predBuf_[1].assign(cfg_.frameLength, 0);
        outBuf_[0].assign(cfg_.frameLength, 0);
        outBuf_[1].assign(cfg_.frameLength, 0);
        shiftBuf_[0].assign(cfg_.frameLength, 0);
        shiftBuf_[1].assign(cfg_.frameLength, 0);
        initialized_ = true;
        return true;
    }

    int sampleRate() const { return static_cast<int>(cfg_.sampleRate); }
    int channelCount() const { return static_cast<int>(cfg_.numChannels); }
    int bitDepth() const { return static_cast<int>(cfg_.bitDepth); }
    int frameLength() const { return static_cast<int>(cfg_.frameLength); }

    // Decodes one ALAC access unit into little-endian packed PCM (16-bit = 2B, 24-bit = 3B, 32-bit = 4B).
    // Returns bytes written, or < 0 on error.
    int decodeFrame(const uint8_t* inData, size_t inSize, uint8_t* outData, size_t outCapacity) {
        if (!initialized_ || !inData || inSize == 0 || !outData) return -1;

        BitReader br(inData, inSize);
        uint32_t totalFrames = 0;
        bool decodedAudio = false;

        while (br.remainingBits() >= 3) {
            const uint8_t tag = static_cast<uint8_t>(br.readBits(3));
            if (tag == kIdEnd) {
                break;
            }
            if (tag == kIdSce || tag == kIdCpe) {
                const int elemCh = (tag == kIdCpe) ? 2 : 1;
                if (elemCh > cfg_.numChannels) {
                    ALAC_LOGW("Element channel count %d exceeds config %d", elemCh, cfg_.numChannels);
                    return -2;
                }
                // element_instance_tag (4 bits) + 12 unused header bits
                br.skipBits(16);
                const uint32_t hasSize = br.readBit();
                const uint32_t bytesShifted = br.readBits(2);
                const uint32_t escapeFlag = br.readBit();

                uint32_t numSamples = cfg_.frameLength;
                if (hasSize) {
                    numSamples = br.readBits(32);
                }
                if (numSamples == 0 || numSamples > cfg_.frameLength) {
                    ALAC_LOGW("Invalid ALAC frame sample count: %u (max %u)", numSamples, cfg_.frameLength);
                    return -3;
                }

                const int shiftBits = static_cast<int>(bytesShifted * 8);
                if (escapeFlag == 0) {
                    // Compressed ALAC frame
                    const uint8_t mixBits = static_cast<uint8_t>(br.readBits(8));
                    const uint8_t mixRes = static_cast<uint8_t>(br.readBits(8));

                    uint8_t mode[2]{0, 0};
                    uint8_t denShift[2]{0, 0};
                    uint8_t pbFactor[2]{0, 0};
                    uint8_t numCoefs[2]{0, 0};
                    int16_t coefs[2][32]{};

                    for (int ch = 0; ch < elemCh; ++ch) {
                        mode[ch] = static_cast<uint8_t>(br.readBits(4));
                        denShift[ch] = static_cast<uint8_t>(br.readBits(4));
                        pbFactor[ch] = static_cast<uint8_t>(br.readBits(3));
                        numCoefs[ch] = static_cast<uint8_t>(br.readBits(5));
                        for (int i = 0; i < numCoefs[ch]; ++i) {
                            coefs[ch][i] = static_cast<int16_t>(br.readBits(16));
                        }
                    }

                    // Optional lower-bit shifted samples (used in 24-bit ALAC)
                    if (shiftBits > 0) {
                        for (uint32_t i = 0; i < numSamples; ++i) {
                            for (int ch = 0; ch < elemCh; ++ch) {
                                shiftBuf_[ch][i] = static_cast<uint16_t>(br.readBits(shiftBits));
                            }
                        }
                    }

                    const int chanBits = static_cast<int>(cfg_.bitDepth) - shiftBits + (elemCh == 2 ? 1 : 0);
                    for (int ch = 0; ch < elemCh; ++ch) {
                        const uint32_t pb = (static_cast<uint32_t>(cfg_.pb) * static_cast<uint32_t>(pbFactor[ch])) >> 2;
                        dynDecomp(br, predBuf_[ch].data(), numSamples, chanBits, pb, cfg_.mb, cfg_.kb);

                        if (mode[ch] == 0) {
                            unpcBlock(predBuf_[ch].data(), outBuf_[ch].data(), numSamples,
                                      coefs[ch], numCoefs[ch], chanBits, denShift[ch]);
                        } else {
                            // Mode 15: two-pass prediction (first order 31 delta, then custom FIR)
                            unpcBlock(predBuf_[ch].data(), predBuf_[ch].data(), numSamples,
                                      nullptr, 31, chanBits, 0);
                            unpcBlock(predBuf_[ch].data(), outBuf_[ch].data(), numSamples,
                                      coefs[ch], numCoefs[ch], chanBits, denShift[ch]);
                        }
                    }

                    // Stereo inverse mid/side decorrelation
                    if (elemCh == 2) {
                        unmixStereo(outBuf_[0].data(), outBuf_[1].data(), numSamples, mixBits, mixRes);
                    }

                    // Reattach shifted lower bits for 24-bit / 32-bit
                    if (shiftBits > 0) {
                        for (int ch = 0; ch < elemCh; ++ch) {
                            for (uint32_t i = 0; i < numSamples; ++i) {
                                outBuf_[ch][i] = (outBuf_[ch][i] << shiftBits) | static_cast<int32_t>(shiftBuf_[ch][i]);
                            }
                        }
                    }
                } else {
                    // Uncompressed / verbatim ALAC frame
                    const int bits = static_cast<int>(cfg_.bitDepth);
                    for (uint32_t i = 0; i < numSamples; ++i) {
                        for (int ch = 0; ch < elemCh; ++ch) {
                            const uint32_t raw = br.readBits(bits);
                            outBuf_[ch][i] = signExtend(static_cast<int32_t>(raw), bits);
                        }
                    }
                }

                totalFrames = numSamples;
                decodedAudio = true;

                // Pack output interleaved little-endian PCM
                const size_t bytesPerSample = cfg_.bitDepth / 8;
                const size_t neededBytes = static_cast<size_t>(totalFrames) * static_cast<size_t>(elemCh) * bytesPerSample;
                if (neededBytes > outCapacity) {
                    return -4;
                }
                uint8_t* dst = outData;
                if (cfg_.bitDepth == 16) {
                    for (uint32_t i = 0; i < totalFrames; ++i) {
                        for (int ch = 0; ch < elemCh; ++ch) {
                            const int32_t s = std::clamp(outBuf_[ch][i], -32768, 32767);
                            dst[0] = static_cast<uint8_t>(s & 0xFF);
                            dst[1] = static_cast<uint8_t>((s >> 8) & 0xFF);
                            dst += 2;
                        }
                    }
                } else if (cfg_.bitDepth == 24) {
                    for (uint32_t i = 0; i < totalFrames; ++i) {
                        for (int ch = 0; ch < elemCh; ++ch) {
                            const int32_t s = std::clamp(outBuf_[ch][i], -8388608, 8388607);
                            dst[0] = static_cast<uint8_t>(s & 0xFF);
                            dst[1] = static_cast<uint8_t>((s >> 8) & 0xFF);
                            dst[2] = static_cast<uint8_t>((s >> 16) & 0xFF);
                            dst += 3;
                        }
                    }
                } else {
                    for (uint32_t i = 0; i < totalFrames; ++i) {
                        for (int ch = 0; ch < elemCh; ++ch) {
                            const uint32_t u = static_cast<uint32_t>(outBuf_[ch][i]);
                            dst[0] = static_cast<uint8_t>(u & 0xFF);
                            dst[1] = static_cast<uint8_t>((u >> 8) & 0xFF);
                            dst[2] = static_cast<uint8_t>((u >> 16) & 0xFF);
                            dst[3] = static_cast<uint8_t>((u >> 24) & 0xFF);
                            dst += 4;
                        }
                    }
                }
                return static_cast<int>(neededBytes);
            } else if (tag == kIdDse) {
                br.skipBits(4); // element_instance_tag
                const uint32_t byteAlign = br.readBit();
                uint32_t count = br.readBits(8);
                if (count == 255) {
                    count += br.readBits(8);
                }
                if (byteAlign) {
                    const size_t rem = br.remainingBits() & 7;
                    if (rem != 0) br.skipBits(rem);
                }
                br.skipBits(static_cast<size_t>(count) * 8);
            } else if (tag == kIdFil) {
                uint32_t count = br.readBits(4);
                if (count == 15) {
                    count += br.readBits(8) - 1;
                }
                br.skipBits(static_cast<size_t>(count) * 8);
            } else {
                ALAC_LOGW("Unsupported ALAC element tag %u", tag);
                return -5;
            }
        }
        return decodedAudio ? 0 : -6;
    }

private:
    static uint32_t decodeRiceValue(BitReader& br, int k, int maxBits) {
        uint32_t unary = 0;
        while (unary < 9 && br.readBit() == 1) {
            ++unary;
        }
        if (unary >= 9) {
            return br.readBits(maxBits);
        }
        if (k <= 1) {
            return unary;
        }
        const uint32_t extra = br.peekBits(k);
        if (extra > 1) {
            br.skipBits(static_cast<size_t>(k));
            return (unary << k) - unary + extra - 1;
        } else {
            br.skipBits(static_cast<size_t>(k - 1));
            return (unary << k) - unary;
        }
    }

    void dynDecomp(
        BitReader& br,
        int32_t* out,
        uint32_t numSamples,
        int maxSize,
        uint32_t pb,
        uint32_t mb0,
        uint32_t kb
    ) {
        uint32_t mb = mb0;
        uint32_t zmode = 0;
        uint32_t c = 0;

        while (c < numSamples) {
            const uint32_t m = mb >> 9;
            int k = static_cast<int>(31 - leadZeroCount32(m + 3));
            if (k < 0) k = 0;
            if (static_cast<uint32_t>(k) > kb) k = static_cast<int>(kb);

            uint32_t n = decodeRiceValue(br, k, maxSize);
            n += zmode;
            zmode = 0;

            // Zigzag decode signed residual
            const int32_t val = static_cast<int32_t>((n >> 1) ^ -static_cast<int32_t>(n & 1U));
            out[c++] = val;

            // Adaptive history update (Apple ALAC ag_dec.c bit-exact formula, 64-bit overflow safe)
            if (n > 0xFFFFU) {
                mb = 0xFFFFU;
            } else {
                const uint64_t decay = (static_cast<uint64_t>(pb) * static_cast<uint64_t>(mb)) >> 9;
                const uint64_t grown = static_cast<uint64_t>(mb) - decay + (static_cast<uint64_t>(pb) * static_cast<uint64_t>(n));
                mb = static_cast<uint32_t>(std::min<uint64_t>(grown, 0xFFFFFFFFULL));
            }

            // Zero-run escape mode when m becomes very small
            if (mb < 128 && c < numSamples) {
                int zk = static_cast<int>(leadZeroCount32(mb)) - 24 + static_cast<int>((mb + 16) >> 6);
                if (zk < 0) zk = 0;
                if (static_cast<uint32_t>(zk) > kb) zk = static_cast<int>(kb);

                uint32_t runLen = decodeRiceValue(br, zk, 16);
                if (runLen > 0) {
                    const uint32_t clamped = std::min(runLen, numSamples - c);
                    std::memset(out + c, 0, clamped * sizeof(int32_t));
                    c += clamped;
                }
                if (runLen < 0xFFFFU) {
                    zmode = 1;
                }
                mb = 0;
            }
        }
    }

    static void unpcBlock(
        const int32_t* pc1,
        int32_t* out,
        uint32_t num,
        int16_t* coefs,
        int numActive,
        int chanBits,
        int denShift
    ) {
        if (num == 0) return;

        if (numActive == 31) {
            out[0] = pc1[0];
            for (uint32_t i = 1; i < num; ++i) {
                out[i] = signExtend(pc1[i] + out[i - 1], chanBits);
            }
            return;
        }
        if (numActive == 0) {
            if (pc1 != out) {
                std::memcpy(out, pc1, num * sizeof(int32_t));
            }
            return;
        }

        // First sample is stored directly; next numActive samples use 1st-order delta
        out[0] = pc1[0];
        const uint32_t warmLim = std::min(num, static_cast<uint32_t>(numActive + 1));
        for (uint32_t i = 1; i < warmLim; ++i) {
            out[i] = signExtend(pc1[i] + out[i - 1], chanBits);
        }

        const int64_t denHalf = (denShift > 0) ? (1LL << (denShift - 1)) : 0LL;
        for (uint32_t i = warmLim; i < num; ++i) {
            const int32_t top = out[i - numActive - 1];
            int64_t sum = denHalf;
            for (int j = 0; j < numActive; ++j) {
                sum += static_cast<int64_t>(coefs[j]) * static_cast<int64_t>(out[i - 1 - j] - top);
            }
            int32_t err = pc1[i];
            const int32_t pred = static_cast<int32_t>(sum >> denShift) + top;
            out[i] = signExtend(pred + err, chanBits);

            if (err > 0) {
                for (int j = numActive - 1; j >= 0 && err > 0; --j) {
                    const int32_t dd = top - out[i - 1 - j];
                    const int32_t sgn = signOfInt(dd);
                    coefs[j] = static_cast<int16_t>(coefs[j] - sgn);
                    err -= ((dd * sgn) >> denShift) * (numActive - j);
                }
            } else if (err < 0) {
                for (int j = numActive - 1; j >= 0 && err < 0; --j) {
                    const int32_t dd = top - out[i - 1 - j];
                    const int32_t sgn = -signOfInt(dd);
                    coefs[j] = static_cast<int16_t>(coefs[j] - sgn);
                    // Bit-exact Apple dp_dec.c: dd * sgn is <= 0, so arithmetic >> denShift rounds toward -inf!
                    err -= ((dd * sgn) >> denShift) * (numActive - j);
                }
            }
        }
    }

    static void unmixStereo(int32_t* u, int32_t* v, uint32_t numSamples, uint8_t mixBits, uint8_t mixRes) {
        if (mixRes == 0) return;
        for (uint32_t i = 0; i < numSamples; ++i) {
            const int32_t l = u[i];
            const int32_t r = v[i];
            const int32_t right = l - ((r * static_cast<int32_t>(mixRes)) >> mixBits);
            const int32_t left = right + r;
            u[i] = left;
            v[i] = right;
        }
    }

    AlacConfig cfg_{};
    bool initialized_ = false;
    std::vector<int32_t> predBuf_[2];
    std::vector<int32_t> outBuf_[2];
    std::vector<uint16_t> shiftBuf_[2];
};

} // namespace vinchord

extern "C" JNIEXPORT jlong JNICALL
Java_com_vinchord_player_audio_decoder_NativeAlacDecoder_nativeCreate(
    JNIEnv* env,
    jobject /* this */,
    jbyteArray magicCookie
) {
    if (!magicCookie) return 0;
    const jsize len = env->GetArrayLength(magicCookie);
    if (len < 24) return 0;
    jbyte* bytes = env->GetByteArrayElements(magicCookie, nullptr);
    if (!bytes) return 0;

    auto* dec = new vinchord::AlacDecoder();
    const bool ok = dec->init(reinterpret_cast<const uint8_t*>(bytes), static_cast<size_t>(len));
    env->ReleaseByteArrayElements(magicCookie, bytes, JNI_ABORT);
    if (!ok) {
        delete dec;
        return 0;
    }
    return static_cast<jlong>(reinterpret_cast<uintptr_t>(dec));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_decoder_NativeAlacDecoder_nativeDecode(
    JNIEnv* env,
    jobject /* this */,
    jlong handle,
    jobject inDirectBuffer,
    jint inOffset,
    jint inLength,
    jobject outDirectBuffer,
    jint outCapacity
) {
    auto* dec = reinterpret_cast<vinchord::AlacDecoder*>(static_cast<uintptr_t>(handle));
    if (!dec || !inDirectBuffer || !outDirectBuffer || inOffset < 0 || inLength <= 0 || outCapacity <= 0) {
        return -1;
    }
    auto* inPtr = static_cast<const uint8_t*>(env->GetDirectBufferAddress(inDirectBuffer));
    const jlong inCap = env->GetDirectBufferCapacity(inDirectBuffer);
    auto* outPtr = static_cast<uint8_t*>(env->GetDirectBufferAddress(outDirectBuffer));
    const jlong outCap = env->GetDirectBufferCapacity(outDirectBuffer);
    if (!inPtr || !outPtr || static_cast<jlong>(inOffset) + static_cast<jlong>(inLength) > inCap) {
        return -1;
    }
    const size_t safeOutCap = static_cast<size_t>(std::min<jlong>(outCapacity, outCap));
    return dec->decodeFrame(inPtr + inOffset, static_cast<size_t>(inLength), outPtr, safeOutCap);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_decoder_NativeAlacDecoder_nativeGetSampleRate(JNIEnv*, jobject, jlong handle) {
    auto* dec = reinterpret_cast<vinchord::AlacDecoder*>(static_cast<uintptr_t>(handle));
    return dec ? dec->sampleRate() : 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_decoder_NativeAlacDecoder_nativeGetChannelCount(JNIEnv*, jobject, jlong handle) {
    auto* dec = reinterpret_cast<vinchord::AlacDecoder*>(static_cast<uintptr_t>(handle));
    return dec ? dec->channelCount() : 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_decoder_NativeAlacDecoder_nativeGetBitDepth(JNIEnv*, jobject, jlong handle) {
    auto* dec = reinterpret_cast<vinchord::AlacDecoder*>(static_cast<uintptr_t>(handle));
    return dec ? dec->bitDepth() : 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_vinchord_player_audio_decoder_NativeAlacDecoder_nativeGetFrameLength(JNIEnv*, jobject, jlong handle) {
    auto* dec = reinterpret_cast<vinchord::AlacDecoder*>(static_cast<uintptr_t>(handle));
    return dec ? dec->frameLength() : 0;
}

extern "C" JNIEXPORT void JNICALL
Java_com_vinchord_player_audio_decoder_NativeAlacDecoder_nativeDestroy(JNIEnv*, jobject, jlong handle) {
    auto* dec = reinterpret_cast<vinchord::AlacDecoder*>(static_cast<uintptr_t>(handle));
    delete dec;
}
