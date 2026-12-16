package com.vinchord.player.audio.decoder

import java.nio.ByteBuffer

/**
 * JNI bridge to VinChord's clean-room C++17 Apple Lossless (ALAC) decoder.
 * Decodes 16-bit, 24-bit, and 32-bit mono/stereo ALAC access units directly into
 * little-endian packed PCM ByteBuffers for both standard and Bit-Perfect USB playback.
 */
object NativeAlacDecoder {

    @Volatile
    private var loaded: Boolean = false

    init {
        loaded = runCatching {
            System.loadLibrary("vinchord_audio")
            true
        }.getOrDefault(false)
    }

    fun isLoaded(): Boolean = loaded

    fun create(magicCookie: ByteArray): Long {
        if (!loaded || magicCookie.size < 24) return 0L
        return runCatching { nativeCreate(magicCookie) }.getOrDefault(0L)
    }

    fun decode(
        handle: Long,
        inBuffer: ByteBuffer,
        inOffset: Int,
        inLength: Int,
        outBuffer: ByteBuffer,
        outCapacity: Int
    ): Int {
        if (!loaded || handle == 0L || !inBuffer.isDirect || !outBuffer.isDirect) return -1
        return runCatching {
            nativeDecode(handle, inBuffer, inOffset, inLength, outBuffer, outCapacity)
        }.getOrDefault(-1)
    }

    fun getSampleRate(handle: Long): Int =
        if (loaded && handle != 0L) runCatching { nativeGetSampleRate(handle) }.getOrDefault(0) else 0

    fun getChannelCount(handle: Long): Int =
        if (loaded && handle != 0L) runCatching { nativeGetChannelCount(handle) }.getOrDefault(0) else 0

    fun getBitDepth(handle: Long): Int =
        if (loaded && handle != 0L) runCatching { nativeGetBitDepth(handle) }.getOrDefault(0) else 0

    fun getFrameLength(handle: Long): Int =
        if (loaded && handle != 0L) runCatching { nativeGetFrameLength(handle) }.getOrDefault(4096) else 4096

    fun destroy(handle: Long) {
        if (loaded && handle != 0L) {
            runCatching { nativeDestroy(handle) }
        }
    }

    private external fun nativeCreate(magicCookie: ByteArray): Long

    private external fun nativeDecode(
        handle: Long,
        inDirectBuffer: ByteBuffer,
        inOffset: Int,
        inLength: Int,
        outDirectBuffer: ByteBuffer,
        outCapacity: Int
    ): Int

    private external fun nativeGetSampleRate(handle: Long): Int
    private external fun nativeGetChannelCount(handle: Long): Int
    private external fun nativeGetBitDepth(handle: Long): Int
    private external fun nativeGetFrameLength(handle: Long): Int
    private external fun nativeDestroy(handle: Long)
}
