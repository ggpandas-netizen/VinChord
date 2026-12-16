package com.vinchord.player.audio.usb

import java.nio.ByteBuffer

/**
 * Centralized typed outcomes mapped 1:1 from native JNI status codes in `usb_audio_transport.cpp`.
 * Separates physical-device diagnosis from exclusive-playback safety policy.
 */
enum class UsbOutputStatus(val nativeCode: Int, val isTerminalExclusiveLoss: Boolean) {
    USB_OUTPUT_READY(0, false),
    DEVICE_REMOVED_CONFIRMED(-10, true),       // ENODEV / -ENODEV / POLLHUP
    FILE_DESCRIPTOR_INVALID(-11, true),        // EBADF / POLLNVAL (not proven physical unplug)
    USB_ENDPOINT_SHUTDOWN(-12, true),          // ESHUTDOWN / ENOENT (not proven physical unplug)
    USB_TRANSPORT_FAILED(-13, true),           // EPROTO / EILSEQ / ETIME / EPIPE / POLLERR
    STALE_GENERATION(-14, false),              // Superseded stream generation
    QUARANTINE_CAPACITY_EXHAUSTED(-15, true),  // Process-wide URB quarantine limit reached
    TRANSIENT_TRANSFER_ERROR(-16, false),      // Recoverable transfer hiccup
    GENERIC_ERROR(-1, true);

    companion object {
        fun fromNativeCode(code: Int): UsbOutputStatus = when (code) {
            0 -> USB_OUTPUT_READY
            -10 -> DEVICE_REMOVED_CONFIRMED
            -11 -> FILE_DESCRIPTOR_INVALID
            -12 -> USB_ENDPOINT_SHUTDOWN
            -13 -> USB_TRANSPORT_FAILED
            -14 -> STALE_GENERATION
            -15 -> QUARANTINE_CAPACITY_EXHAUSTED
            -16 -> TRANSIENT_TRANSFER_ERROR
            else -> GENERIC_ERROR
        }
    }
}

sealed class UsbWriteResult {
    data class Accepted(val bytesAccepted: Int) : UsbWriteResult()
    data class Failed(val status: UsbOutputStatus) : UsbWriteResult()
}


/**
 * Structured native USB teardown & kernel-rebind ioctl outcome (Build 76).
 * Avoids fragile string parsing of informal debug logs.
 */
data class UsbTeardownResult(
    val kernelRebindAcceptable: Boolean = false,
    val altResetOk: Boolean = false,
    val altResetErrno: Int = 0,
    val streamReleaseOk: Boolean = false,
    val streamReleaseErrno: Int = 0,
    val streamConnectOk: Boolean = false,
    val streamConnectErrno: Int = 0,
    val ctrlReleaseOk: Boolean = true,
    val ctrlReleaseErrno: Int = 0,
    val ctrlConnectOk: Boolean = true,
    val ctrlConnectErrno: Int = 0,
    val terminalStatus: UsbOutputStatus = UsbOutputStatus.USB_OUTPUT_READY
) {
    fun summary(): String =
        "rebindOk=$kernelRebindAcceptable alt=${if (altResetOk) "ok" else "err$altResetErrno"} " +
            "sRel=${if (streamReleaseOk) "ok" else "err$streamReleaseErrno"} " +
            "sConn=${if (streamConnectOk) "ok" else "err$streamConnectErrno"} " +
            "cRel=${if (ctrlReleaseOk) "ok" else "err$ctrlReleaseErrno"} " +
            "cConn=${if (ctrlConnectOk) "ok" else "err$ctrlConnectErrno"}"
}

object NativeUsbAudioTransport {

    private val libraryLoaded: Boolean = runCatching {
        System.loadLibrary("vinchord_audio")
        true
    }.getOrDefault(false)

    private external fun nativeConfigure(
        fd: Int,
        controlInterfaceNumber: Int,
        interfaceNumber: Int,
        alternateSetting: Int,
        outEndpointAddress: Int,
        maxPacketSize: Int,
        interval: Int,
        feedbackEndpointAddress: Int,
        feedbackMaxPacketSize: Int,
        feedbackInterval: Int,
        sampleRateHz: Int,
        channels: Int,
        subslotBytes: Int,
        uacVersion: Int,
        clockSourceId: Int,
        clockSelectorId: Int,
        clockSelectorPin: Int,
        featureUnitId: Int,
        reconfigDelayMs: Int,
        sampleRateQuirk: Boolean,
        warmupMs: Int,
        generationId: Long,
        strictAltBarrier: Boolean
    ): Boolean

    private external fun nativeWritePcm(directBuffer: ByteBuffer, byteCount: Int, generationId: Long): Int
    private external fun nativeWritePcmOffset(directBuffer: ByteBuffer, byteOffset: Int, byteCount: Int, generationId: Long): Int
    private external fun nativeCompletePendingUnmute(): Boolean
    private external fun nativeSetPaused(paused: Boolean)
    private external fun nativeFlush()
    private external fun nativeGetConsumedFrames(): Long
    private external fun nativeGetQueuedBytes(): Long
    private external fun nativeGetFreeBytes(): Long
    private external fun nativeSetHardwareVolume(featureUnitId: Int, uacVersion: Int, volumePercent: Int): Boolean
    private external fun nativeSetSoftwareGain(linearGain: Float)
    private external fun nativeStop()
    private external fun nativeIsActive(): Boolean
    private external fun nativeIsDisconnected(): Boolean
    private external fun nativeHasTransportError(): Boolean
    private external fun nativeGetQuarantinedUrbCount(): Long
    private external fun nativeGetTerminalStatus(): Int
    private external fun nativeGetSubmittedUrbs(): Long
    private external fun nativeGetDebugStats(): String
    private external fun nativeQueryUac2SupportedRates(fd: Int, clockSourceId: Int, controlInterfaceNumber: Int): IntArray?
    private external fun nativeGetLastTeardownDiagnostics(): IntArray?

    fun configure(
        fd: Int,
        altSetting: UacStreamingAltSetting,
        sampleRateHz: Int,
        uacVersion: UacVersion,
        clockSourceId: Int,
        clockSelectorId: Int = 0,
        clockSelectorPin: Int = 0,
        controlInterfaceNumber: Int = 0,
        featureUnitId: Int = 0,
        reconfigDelayMs: Int = 0,
        sampleRateQuirk: Boolean = false,
        warmupMs: Int = 0,
        generationId: Long = 0L,
        strictAltBarrier: Boolean = false
    ): Boolean {
        if (!libraryLoaded || fd < 0 || uacVersion == UacVersion.UAC3) return false
        val verInt = when (uacVersion) {
            UacVersion.UAC2 -> 2
            UacVersion.UAC1 -> 1
            UacVersion.UAC3, UacVersion.UNKNOWN -> 1
        }
        return runCatching {
            nativeConfigure(
                fd = fd,
                controlInterfaceNumber = controlInterfaceNumber,
                interfaceNumber = altSetting.interfaceNumber,
                alternateSetting = altSetting.alternateSetting,
                outEndpointAddress = altSetting.outEndpointAddress,
                maxPacketSize = altSetting.maxPacketSize,
                interval = altSetting.interval,
                feedbackEndpointAddress = altSetting.feedbackEndpointAddress ?: 0,
                feedbackMaxPacketSize = altSetting.feedbackMaxPacketSize,
                feedbackInterval = altSetting.feedbackInterval,
                sampleRateHz = sampleRateHz,
                channels = altSetting.channels,
                subslotBytes = altSetting.subslotSizeBytes,
                uacVersion = verInt,
                clockSourceId = clockSourceId,
                clockSelectorId = clockSelectorId,
                clockSelectorPin = clockSelectorPin,
                featureUnitId = featureUnitId,
                reconfigDelayMs = reconfigDelayMs.coerceIn(0, 500),
                sampleRateQuirk = sampleRateQuirk,
                warmupMs = warmupMs.coerceIn(0, 150),
                generationId = generationId,
                strictAltBarrier = strictAltBarrier
            )
        }.getOrDefault(false)
    }

    fun writePcmOffsetTyped(
        directBuffer: ByteBuffer,
        byteOffset: Int,
        byteCount: Int,
        generationId: Long = 0L
    ): UsbWriteResult {
        if (!libraryLoaded || !directBuffer.isDirect || byteOffset < 0 || byteCount <= 0) {
            return UsbWriteResult.Failed(UsbOutputStatus.GENERIC_ERROR)
        }
        val rc = runCatching {
            nativeWritePcmOffset(directBuffer, byteOffset, byteCount, generationId)
        }.getOrDefault(UsbOutputStatus.GENERIC_ERROR.nativeCode)
        return if (rc >= 0) {
            UsbWriteResult.Accepted(rc)
        } else {
            UsbWriteResult.Failed(UsbOutputStatus.fromNativeCode(rc))
        }
    }

    fun getTerminalStatus(): UsbOutputStatus {
        if (!libraryLoaded) return UsbOutputStatus.USB_OUTPUT_READY
        val code = runCatching { nativeGetTerminalStatus() }.getOrDefault(0)
        return UsbOutputStatus.fromNativeCode(code)
    }

    fun hasTransportError(): Boolean {
        if (!libraryLoaded) return false
        return runCatching { nativeHasTransportError() }.getOrDefault(false)
    }

    fun getQuarantinedUrbCount(): Long {
        if (!libraryLoaded) return 0L
        return runCatching { nativeGetQuarantinedUrbCount() }.getOrDefault(0L)
    }

    fun writePcm(directBuffer: ByteBuffer, byteCount: Int, generationId: Long = 0L): Int {
        if (!libraryLoaded || !directBuffer.isDirect || byteCount <= 0) return -1
        return runCatching { nativeWritePcm(directBuffer, byteCount, generationId) }.getOrDefault(-1)
    }

    fun completePendingUnmute(): Boolean {
        if (!libraryLoaded) return false
        return runCatching { nativeCompletePendingUnmute() }.getOrDefault(false)
    }

    fun setPaused(paused: Boolean) {
        if (libraryLoaded) runCatching { nativeSetPaused(paused) }
    }

    fun flush() {
        if (libraryLoaded) runCatching { nativeFlush() }
    }

    fun getConsumedFrames(): Long {
        if (!libraryLoaded) return 0L
        return runCatching { nativeGetConsumedFrames() }.getOrDefault(0L)
    }

    fun getQueuedBytes(): Long {
        if (!libraryLoaded) return 0L
        return runCatching { nativeGetQueuedBytes() }.getOrDefault(0L)
    }

    fun getFreeBytes(): Long {
        if (!libraryLoaded) return 0L
        return runCatching { nativeGetFreeBytes() }.getOrDefault(0L)
    }

    fun setHardwareVolume(featureUnitId: Int, uacVersion: UacVersion, volumePercent: Int): Boolean {
        if (!libraryLoaded || featureUnitId <= 0) return false
        val verInt = if (uacVersion == UacVersion.UAC2) 2 else 1
        return runCatching { nativeSetHardwareVolume(featureUnitId, verInt, volumePercent) }.getOrDefault(false)
    }

    fun setSoftwareGain(linearGain: Float) {
        if (libraryLoaded) runCatching { nativeSetSoftwareGain(linearGain.coerceIn(0f, 1f)) }
    }

    fun stop() {
        if (libraryLoaded) runCatching { nativeStop() }
    }

    fun isDisconnected(): Boolean {
        if (!libraryLoaded) return false
        return runCatching { nativeIsDisconnected() }.getOrDefault(false)
    }

    fun isActive(): Boolean {
        if (!libraryLoaded) return false
        return runCatching { nativeIsActive() }.getOrDefault(false)
    }

    fun getSubmittedUrbs(): Long {
        if (!libraryLoaded) return 0L
        return runCatching { nativeGetSubmittedUrbs() }.getOrDefault(0L)
    }

    fun getDebugStats(): String {
        if (!libraryLoaded) return "not_loaded"
        return runCatching { nativeGetDebugStats() }.getOrDefault("unavailable")
    }

    fun queryUac2SupportedRates(
        fd: Int,
        clockSourceId: Int,
        controlInterfaceNumber: Int
    ): List<Int> {
        if (!libraryLoaded || fd < 0 || clockSourceId <= 0 || controlInterfaceNumber < 0) return emptyList()
        val arr = runCatching {
            nativeQueryUac2SupportedRates(fd, clockSourceId, controlInterfaceNumber)
        }.getOrNull() ?: return emptyList()
        return arr.filter { it > 0 }.distinct().sorted()
    }

    fun getLastTeardownDiagnostics(): UsbTeardownResult {
        if (!libraryLoaded) return UsbTeardownResult()
        val arr = runCatching { nativeGetLastTeardownDiagnostics() }.getOrNull() ?: return UsbTeardownResult()
        if (arr.size < 12) return UsbTeardownResult()
        return UsbTeardownResult(
            kernelRebindAcceptable = arr[0] == 1,
            altResetOk = arr[1] == 1,
            altResetErrno = arr[2],
            streamReleaseOk = arr[3] == 1,
            streamReleaseErrno = arr[4],
            streamConnectOk = arr[5] == 1,
            streamConnectErrno = arr[6],
            ctrlReleaseOk = arr[7] == 1,
            ctrlReleaseErrno = arr[8],
            ctrlConnectOk = arr[9] == 1,
            ctrlConnectErrno = arr[10],
            terminalStatus = UsbOutputStatus.fromNativeCode(arr[11])
        )
    }
}
