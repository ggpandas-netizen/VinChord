package com.vinchord.player.playback

import java.nio.ByteBuffer

data class NativeEngineProbe(
    val loaded: Boolean = false,
    val engineVersion: String = "Unavailable",
    val backendApi: String = "Unknown",
    val nativeSampleRateHz: Int = 0,
    val framesPerBurst: Int = 0,
    val channelCount: Int = 0
)

object NativeAudioEngine {

    const val API_UNSPECIFIED = 0
    const val API_AAUDIO = 1
    const val API_OPENSL_ES = 2

    private val libraryLoaded: Boolean = runCatching {
        System.loadLibrary("vinchord_audio")
        true
    }.getOrDefault(false)

    private external fun nativeProbeSummary(preferredApi: Int): String
    private external fun nativeEngineVersion(): String
    private external fun nativeOpenStream(sampleRateHz: Int, channelCount: Int, preferredApi: Int, bufferMs: Int): Boolean
    private external fun nativeStartStream(): Boolean
    private external fun nativeWriteFloatPcm(directBuffer: ByteBuffer, frameCount: Int, channelCount: Int): Int
    private external fun nativePauseStream()
    private external fun nativeFlushStream()
    private external fun nativeStopStream()
    private external fun nativeCloseStream()
    private external fun nativeGetUnderrunCount(): Int

    fun probe(preferredApi: Int = API_UNSPECIFIED): NativeEngineProbe {
        if (!libraryLoaded) return NativeEngineProbe(loaded = false)
        return runCatching {
            val parts = nativeProbeSummary(preferredApi).split("|")
            NativeEngineProbe(
                loaded = true,
                engineVersion = nativeEngineVersion(),
                backendApi = parts.getOrNull(0).orEmpty().ifBlank { "Unknown" },
                nativeSampleRateHz = parts.getOrNull(1)?.toIntOrNull() ?: 0,
                framesPerBurst = parts.getOrNull(2)?.toIntOrNull() ?: 0,
                channelCount = parts.getOrNull(3)?.toIntOrNull() ?: 0
            )
        }.getOrDefault(NativeEngineProbe(loaded = false))
    }

    fun openStream(
        sampleRateHz: Int,
        channelCount: Int,
        preferredApi: Int = API_UNSPECIFIED,
        bufferMs: Int = 50
    ): Boolean {
        if (!libraryLoaded) return false
        return runCatching { nativeOpenStream(sampleRateHz, channelCount, preferredApi, bufferMs) }.getOrDefault(false)
    }

    fun startStream(): Boolean {
        if (!libraryLoaded) return false
        return runCatching { nativeStartStream() }.getOrDefault(false)
    }

    fun writeFloatPcm(directBuffer: ByteBuffer, frameCount: Int, channelCount: Int): Int {
        if (!libraryLoaded || !directBuffer.isDirect) return -1
        return runCatching { nativeWriteFloatPcm(directBuffer, frameCount, channelCount) }.getOrDefault(-1)
    }

    fun pauseStream() {
        if (libraryLoaded) runCatching { nativePauseStream() }
    }

    fun flushStream() {
        if (libraryLoaded) runCatching { nativeFlushStream() }
    }

    fun stopStream() {
        if (libraryLoaded) runCatching { nativeStopStream() }
    }

    fun closeStream() {
        if (libraryLoaded) runCatching { nativeCloseStream() }
    }

    fun getUnderrunCount(): Int {
        if (!libraryLoaded) return 0
        return runCatching { nativeGetUnderrunCount() }.getOrDefault(0)
    }
}
