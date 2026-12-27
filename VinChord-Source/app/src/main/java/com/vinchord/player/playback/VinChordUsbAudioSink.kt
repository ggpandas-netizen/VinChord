package com.vinchord.player.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmBufferPool
import com.vinchord.player.audio.pcm.PcmConverter
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.pcm.PolyphaseFirResampler
import com.vinchord.player.audio.pcm.SrcQuality
import com.vinchord.player.audio.usb.NativeUsbAudioTransport
import com.vinchord.player.audio.usb.UsbOutputStatus
import com.vinchord.player.audio.usb.UsbWriteResult
import com.vinchord.player.audio.VinChordLogger
import java.nio.ByteBuffer
import java.nio.ByteOrder

enum class DisconnectClearReason {
    VERIFIED_USB_RECONNECT,
    EXPLICIT_USER_ROUTE_SWITCH
}

enum class DriverHandoffPhase {
    IDLE,
    QUIESCING,
    TEARING_DOWN_USB,
    WAITING_ANDROID_ROUTE,
    REINITIALIZING_SINK,
    COMPLETED,
    FAILED
}

/**
 * Narrow, production-safe seam abstracting static [NativeUsbAudioTransport] calls so JVM unit
 * tests can deterministically exercise [VinChordUsbAudioSink] partial-write, handoff & retry paths.
 */
interface UsbTransportBridge {
    fun isActive(): Boolean
    fun getTerminalStatus(): UsbOutputStatus
    fun getFreeBytes(): Long
    fun getConsumedFrames(): Long
    fun getQueuedBytes(): Long
    fun setPaused(paused: Boolean)
    fun flush()
    fun writePcmOffsetTyped(buffer: ByteBuffer, offset: Int, length: Int, generationId: Long): UsbWriteResult
}

object NativeUsbTransportBridge : UsbTransportBridge {
    override fun isActive(): Boolean = NativeUsbAudioTransport.isActive()
    override fun getTerminalStatus(): UsbOutputStatus = NativeUsbAudioTransport.getTerminalStatus()
    override fun getFreeBytes(): Long = NativeUsbAudioTransport.getFreeBytes()
    override fun getConsumedFrames(): Long = NativeUsbAudioTransport.getConsumedFrames()
    override fun getQueuedBytes(): Long = NativeUsbAudioTransport.getQueuedBytes()
    override fun setPaused(paused: Boolean) = NativeUsbAudioTransport.setPaused(paused)
    override fun flush() = NativeUsbAudioTransport.flush()
    override fun writePcmOffsetTyped(buffer: ByteBuffer, offset: Int, length: Int, generationId: Long): UsbWriteResult =
        NativeUsbAudioTransport.writePcmOffsetTyped(buffer, offset, length, generationId)
}

/**
 * Clean-room Media3 ForwardingAudioSink bypassing Android's AudioTrack/AudioFlinger
 * whenever Direct USB Exclusive streaming is active (Build 76 hardened).
 *
 * Build 76 guarantees:
 * - Independent token-guarded `driverHandoffHold` state machine (`beginDriverHandoff`,
 *   `completeDriverHandoff`, `failDriverHandoff`) strictly separate from `reconfiguring`,
 *   `outputLossHold`, `directModeEngaged`, `delegatePausedForDirect`, and `sinkPlaying`.
 * - ZERO wrapped-delegate (`super.*`) calls from service or USB-control threads: `setDirectUsbTarget(null)`
 *   is a pure metadata/state transition and keeps `delegatePausedForDirect` intact until ExoPlayer's
 *   own playback thread resumes the delegate on the first eligible post-handoff `handleBuffer()`
 *   (or intentional `play()`).
 * - Preserves Build 69's single 512 KiB circular direct-buffer ring arena, Build 67's idempotent
 *   `markOutputLost()`, and zero speaker fallback on terminal exclusive output loss.
 */
@OptIn(UnstableApi::class)
class VinChordUsbAudioSink(
    delegate: AudioSink,
    private val isBitPerfectBypass: () -> Boolean,
    private val onDecodedFormatChanged: (sampleRateHz: Int, channelCount: Int, bitDepth: Int) -> Unit = { _, _, _ -> },
    private val onFallbackRequested: (reason: String) -> Unit = {},
    private val onExclusiveOutputLost: (status: UsbOutputStatus, reason: String) -> Unit = { _, _ -> },
    private val transport: UsbTransportBridge = NativeUsbTransportBridge,
    private val dspProcessor: VinChordDspAudioProcessor? = null,
    private val speakerRateGuard: SpeakerRateGuardAudioProcessor? = null
) : ForwardingAudioSink(delegate) {

    private val outputLossLock = Any()
    private val handoffLock = Any()

    @Volatile
    private var directTargetFormat: PcmFormat? = null

    @Volatile
    private var activeGenerationId: Long = 0L

    @Volatile
    private var directModeEngaged: Boolean = false

    @Volatile
    private var reconfiguring: Boolean = false

    @Volatile
    private var outputLossHold: Boolean = false

    @Volatile
    private var lastOutputLossStatus: UsbOutputStatus = UsbOutputStatus.USB_OUTPUT_READY

    @Volatile
    private var lastFrozenPositionUs: Long = AudioSink.CURRENT_POSITION_NOT_SET

    // Independent Build 76 driver-handoff state (NEVER cleared by setReconfiguring(false) or stale tokens)
    @Volatile
    private var driverHandoffHold: Boolean = false

    @Volatile
    private var activeHandoffToken: Long = 0L

    @Volatile
    private var handoffPhase: DriverHandoffPhase = DriverHandoffPhase.IDLE

    @Volatile
    private var lastHandoffFailureReason: String? = null

    @Volatile
    private var handoffFrozenPositionUs: Long = AudioSink.CURRENT_POSITION_NOT_SET

    @Volatile
    private var onHandoffFlushObserved: ((token: Long) -> Unit)? = null

    @Volatile
    private var allowResampleToTarget: Boolean = false

    @Volatile
    private var inputPcmFormat: PcmFormat? = null

    @Volatile
    private var inputRawEncoding: Int = C.ENCODING_INVALID

    @Volatile
    private var startPresentationTimeUs: Long = C.TIME_UNSET

    @Volatile
    private var baseConsumedFrames: Long = 0L

    @Volatile
    private var delegatePausedForDirect: Boolean = false

    @Volatile
    private var sinkPlaying: Boolean = false

    @Volatile
    private var mismatchHoldStartedAtMs: Long = 0L

    @Volatile
    private var mismatchHoldRateHz: Int = 0

    private val inputBufferPool = PcmBufferPool(
        bufferCapacityBytes = INPUT_POOL_BUFFER_BYTES,
        maxPoolSize = 2,
        preallocateCount = 1,
        direct = false
    )
    private val usbBufferPool = PcmBufferPool(
        bufferCapacityBytes = USB_POOL_BUFFER_BYTES,
        maxPoolSize = 2,
        preallocateCount = 1,
        direct = true
    )
    @Volatile private var currentResamplerQuality: SrcQuality = SrcQuality.HIGH
    @Volatile private var polyphaseResampler = PolyphaseFirResampler(quality = SrcQuality.HIGH)

    fun setResamplerQuality(quality: SrcQuality) {
        if (currentResamplerQuality != quality) {
            currentResamplerQuality = quality
            polyphaseResampler = PolyphaseFirResampler(quality = quality)
        }
    }
    private var scratchInBlock: AudioBlock? = null
    private var scratchDspBlock: AudioBlock? = null
    private var scratchSpeakerGuardBlock: AudioBlock? = null
    private var scratchUsbBlock: AudioBlock? = null
    private var delegateSpeakerTargetFormat: PcmFormat? = null
    private var delegatePendingOutBuf: ByteBuffer? = null
    private var delegateDspPending: Boolean = false
    private var delegateDspPendingBytes: Int = 0
    private var delegateDspPendingPtsUs: Long = C.TIME_UNSET
    private var scratchEosTailBlock: AudioBlock? = null

    // Single authoritative, synchronized, strictly bounded pending PCM + EOS ring arena (<= 512 KiB logical & storage)
    private val pendingAudioQueue = BoundedPendingAudioQueue(
        maxTotalSlices = MAX_TOTAL_PENDING_SLICES,
        maxNormalPcmSlices = MAX_NORMAL_PCM_SLICES,
        maxPendingBytes = MAX_PENDING_QUEUE_BYTES
    )

    fun isDisconnectHeld(): Boolean = outputLossHold

    fun lastOutputLossStatus(): UsbOutputStatus = lastOutputLossStatus

    fun isDriverHandoffHeld(): Boolean = driverHandoffHold

    fun currentHandoffToken(): Long = activeHandoffToken

    fun currentHandoffPhase(): DriverHandoffPhase = handoffPhase

    fun lastHandoffFailureReason(): String? = lastHandoffFailureReason

    fun isDelegatePausedForDirect(): Boolean = delegatePausedForDirect

    fun isSinkPlaying(): Boolean = sinkPlaying

    fun lastEosFailureReason(): String? = pendingAudioQueue.lastEosFailureReason()

    fun currentPendingSliceCount(): Int = pendingAudioQueue.currentSliceCount()

    fun currentPendingByteCount(): Int = pendingAudioQueue.currentPendingByteCount()

    fun currentPendingStorageCapacityBytes(): Int = pendingAudioQueue.currentAllocatedStorageBytes()

    fun setOnHandoffFlushObserved(listener: ((token: Long) -> Unit)?) {
        onHandoffFlushObserved = listener
    }

    /**
     * Phase 1: Begins an explicit Direct USB -> Android driver handoff synchronously BEFORE
     * enqueuing asynchronous native teardown.
     *
     * - Rejects stale tokens (`token <= activeHandoffToken`).
     * - Never clears terminal `outputLossHold`.
     * - Never calls any wrapped `super.*` delegate method (safe from service/USB-control threads).
     * - Pauses native USB submissions without altering user `sinkPlaying` intent.
     */
    fun beginDriverHandoff(token: Long): Boolean {
        if (token <= 0L) return false
        synchronized(handoffLock) {
            if (outputLossHold) return false
            if (token <= activeHandoffToken) return false
            val pos = captureDirectPositionOnly()
            if (pos != AudioSink.CURRENT_POSITION_NOT_SET) {
                handoffFrozenPositionUs = pos
            }
            activeHandoffToken = token
            driverHandoffHold = true
            handoffPhase = DriverHandoffPhase.QUIESCING
            lastHandoffFailureReason = null
            transport.setPaused(true)
            pendingAudioQueue.clear(resetEosState = true, releaseStorage = true)
            return true
        }
    }

    fun updateDriverHandoffPhase(token: Long, phase: DriverHandoffPhase): Boolean {
        synchronized(handoffLock) {
            if (!driverHandoffHold || token != activeHandoffToken) return false
            handoffPhase = phase
            return true
        }
    }

    /**
     * Phase 6: Completes the matching driver handoff and reopens Android delegate PCM flow.
     * - Rejects stale tokens.
     * - Never clears terminal `outputLossHold`.
     * - Keeps `delegatePausedForDirect` intact so ExoPlayer's playback thread resumes `super.play()`
     *   exactly once on the first eligible post-handoff `handleBuffer()` (if `sinkPlaying == true`).
     */
    fun completeDriverHandoff(token: Long): Boolean {
        synchronized(handoffLock) {
            if (outputLossHold) return false
            if (!driverHandoffHold || token != activeHandoffToken) return false
            driverHandoffHold = false
            handoffPhase = DriverHandoffPhase.COMPLETED
            handoffFrozenPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
            lastHandoffFailureReason = null
            return true
        }
    }

    /**
     * Fails the matching handoff safely, preserving `driverHandoffHold = true` so audio cannot
     * silently route to the phone speaker when the replacement Android USB route is unavailable.
     */
    fun failDriverHandoff(token: Long, reason: String): Boolean {
        synchronized(handoffLock) {
            if (token != activeHandoffToken) return false
            driverHandoffHold = true
            handoffPhase = DriverHandoffPhase.FAILED
            lastHandoffFailureReason = reason
            transport.setPaused(true)
            return true
        }
    }

    /**
     * Explicitly clears a non-terminal failed handoff hold (e.g. when user switches back to
     * USB Exclusive or explicitly picks another route). Never clears terminal `outputLossHold`.
     */
    fun clearDriverHandoffForNewRoute() {
        synchronized(handoffLock) {
            driverHandoffHold = false
            handoffPhase = DriverHandoffPhase.IDLE
            handoffFrozenPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
            lastHandoffFailureReason = null
        }
    }

    /**
     * Idempotent transition into exclusive output-loss hold.
     * - First call: captures best Direct USB position BEFORE mutating state.
     * - Subsequent calls: never overwrite `lastFrozenPositionUs`; allow only monotonic upgrade
     *   to `DEVICE_REMOVED_CONFIRMED`.
     */
    fun markOutputLost(status: UsbOutputStatus = UsbOutputStatus.DEVICE_REMOVED_CONFIRMED): Boolean {
        synchronized(outputLossLock) {
            if (outputLossHold) {
                if (status == UsbOutputStatus.DEVICE_REMOVED_CONFIRMED &&
                    lastOutputLossStatus != UsbOutputStatus.DEVICE_REMOVED_CONFIRMED
                ) {
                    lastOutputLossStatus = status
                }
                return false
            }
            val capturedPos = captureBestPositionBeforeLossLocked()
            if (capturedPos != AudioSink.CURRENT_POSITION_NOT_SET) {
                lastFrozenPositionUs = capturedPos
            }
            lastOutputLossStatus = status
            outputLossHold = true
            directModeEngaged = false
            reconfiguring = false
            pendingAudioQueue.clear(resetEosState = true, releaseStorage = true)
            synchronized(handoffLock) {
                if (driverHandoffHold) {
                    handoffPhase = DriverHandoffPhase.FAILED
                    lastHandoffFailureReason = "Terminal USB output loss (${status.name}) during handoff"
                }
            }
            return true
        }
    }

    /**
     * Centralized, explicit exit from the exclusive output-loss hold.
     * Call ONLY after verified matching-DAC reconnect + configure success, or explicit user route switch.
     */
    fun clearDisconnectedForVerifiedRoute(reason: DisconnectClearReason) {
        synchronized(outputLossLock) {
            when (reason) {
                DisconnectClearReason.VERIFIED_USB_RECONNECT,
                DisconnectClearReason.EXPLICIT_USER_ROUTE_SWITCH -> {
                    outputLossHold = false
                    lastOutputLossStatus = UsbOutputStatus.USB_OUTPUT_READY
                    lastFrozenPositionUs = AudioSink.CURRENT_POSITION_NOT_SET
                }
            }
        }
    }

    /**
     * Controls USB-reconfigure pause during sample-rate/format changes.
     * Strictly independent of `driverHandoffHold` (`setReconfiguring(false)` NEVER clears a handoff).
     */
    fun setReconfiguring(active: Boolean) {
        reconfiguring = active
        if (active) {
            startPresentationTimeUs = C.TIME_UNSET
            baseConsumedFrames = 0L
            mismatchHoldStartedAtMs = 0L
            mismatchHoldRateHz = 0
            pendingAudioQueue.clear(resetEosState = true, releaseStorage = true)
        } else {
            mismatchHoldStartedAtMs = 0L
            mismatchHoldRateHz = 0
        }
    }

    /**
     * Pure metadata/state transition for attaching or clearing the Direct USB target.
     *
     * Build 76 thread-safety contract:
     * - NEVER calls `super.flush()`, `super.play()`, or any wrapped delegate method (this method
     *   is invoked from `usbControlDispatcher` / service threads, NOT ExoPlayer's playback thread).
     * - Preserves `delegatePausedForDirect` when `target == null` so ExoPlayer's playback thread
     *   resumes the delegate safely on the first post-handoff `handleBuffer()` if `sinkPlaying == true`.
     * - NEVER clears `driverHandoffHold` or `outputLossHold`.
     */
    fun setDirectUsbTarget(target: PcmFormat?, allowResample: Boolean = false, generationId: Long = 0L) {
        directTargetFormat = target
        activeGenerationId = if (target != null) generationId else 0L
        allowResampleToTarget = target != null && allowResample
        startPresentationTimeUs = C.TIME_UNSET
        baseConsumedFrames = transport.getConsumedFrames()
        mismatchHoldStartedAtMs = 0L
        mismatchHoldRateHz = 0
        pendingAudioQueue.clear(resetEosState = true, releaseStorage = (target == null))
        if (target != null) {
            // Preserve actual pause state when attaching Direct USB target (zero audio leak while paused)
            transport.setPaused(!sinkPlaying || driverHandoffHold || outputLossHold)
        } else {
            directModeEngaged = false
            reconfiguring = false
        }
    }

    fun isDirectUsbEngaged(): Boolean = directModeEngaged && transport.isActive()

    override fun configure(config: AudioSink.AudioSinkConfig) {
        val inputFormat = config.format
        inputRawEncoding = inputFormat.pcmEncoding
        val sampleFmt = when (inputFormat.pcmEncoding) {
            C.ENCODING_PCM_8BIT -> PcmSampleFormat.PCM_16
            C.ENCODING_PCM_16BIT -> PcmSampleFormat.PCM_16
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> PcmSampleFormat.PCM_24_PACKED
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> PcmSampleFormat.PCM_32
            C.ENCODING_PCM_FLOAT -> PcmSampleFormat.FLOAT_32
            else -> null
        }
        val newInput = if (sampleFmt != null && inputFormat.sampleRate > 0 && inputFormat.channelCount > 0) {
            PcmFormat(
                sampleRateHz = inputFormat.sampleRate,
                channelCount = inputFormat.channelCount,
                sampleFormat = sampleFmt
            )
        } else {
            null
        }
        inputPcmFormat = newInput
        startPresentationTimeUs = C.TIME_UNSET
        baseConsumedFrames = transport.getConsumedFrames()
        mismatchHoldStartedAtMs = 0L
        mismatchHoldRateHz = 0
        pendingAudioQueue.clear(resetEosState = true, releaseStorage = false)
        polyphaseResampler.reset()
        delegateDspPending = false
        delegatePendingOutBuf = null
        dspProcessor?.flushDirect()
        speakerRateGuard?.resetDirect()

        val speakerTargetRateHz = if (newInput != null && newInput.channelCount in 1..2 &&
            (inputRawEncoding == C.ENCODING_PCM_16BIT ||
                inputRawEncoding == C.ENCODING_PCM_24BIT ||
                inputRawEncoding == C.ENCODING_PCM_32BIT ||
                inputRawEncoding == C.ENCODING_PCM_FLOAT)
        ) {
            speakerRateGuard?.resolveSafeSpeakerTargetRate(newInput.sampleRateHz)
        } else {
            null
        }
        val delegateConfig = if (newInput != null && speakerTargetRateHz != null && speakerTargetRateHz != newInput.sampleRateHz) {
            delegateSpeakerTargetFormat = newInput.copy(sampleRateHz = speakerTargetRateHz)
            VinChordLogger.log(
                "GUARD",
                "Pre-sink built-in speaker rate guard active: ${newInput.sampleRateHz}Hz -> ${speakerTargetRateHz}Hz (${newInput.channelCount}ch, ${newInput.sampleFormat})"
            )
            AudioSink.AudioSinkConfig.Builder(
                inputFormat.buildUpon().setSampleRate(speakerTargetRateHz).build()
            ).build()
        } else {
            delegateSpeakerTargetFormat = null
            config
        }

        if (newInput != null) {
            val bits = when (sampleFmt) {
                PcmSampleFormat.PCM_16 -> 16
                PcmSampleFormat.PCM_24_PACKED, PcmSampleFormat.PCM_24_IN_32 -> 24
                PcmSampleFormat.PCM_32 -> 32
                else -> 24
            }
            onDecodedFormatChanged(newInput.sampleRateHz, newInput.channelCount, bits)
        }
        super.configure(delegateConfig)
    }

    override fun play() {
        sinkPlaying = true
        if (outputLossHold) {
            transport.setPaused(true)
            return
        }
        if (driverHandoffHold) {
            // Respect user play intent in sinkPlaying, but do NOT engage Direct USB,
            // do NOT unpause native USB, and do NOT resume delegate until handoff completes.
            transport.setPaused(true)
            return
        }
        if (isDirectEligible() || reconfiguring) {
            directModeEngaged = true
            transport.setPaused(false)
            if (!delegatePausedForDirect) {
                super.pause()
                delegatePausedForDirect = true
            }
        } else {
            directModeEngaged = false
            delegatePausedForDirect = false
            super.play()
        }
    }

    override fun pause() {
        sinkPlaying = false
        transport.setPaused(true)
        if (!driverHandoffHold) {
            super.pause()
        }
    }

    override fun flush() {
        if (directModeEngaged || transport.isActive()) {
            transport.flush()
        }
        startPresentationTimeUs = C.TIME_UNSET
        baseConsumedFrames = 0L
        mismatchHoldStartedAtMs = 0L
        mismatchHoldRateHz = 0
        pendingAudioQueue.clear(resetEosState = true, releaseStorage = true)
        polyphaseResampler.reset()
        delegateDspPending = false
        delegatePendingOutBuf = null
        dspProcessor?.flushDirect()
        speakerRateGuard?.resetDirect()
        // Media3 1.4.1 DefaultAudioSink.flush() releases the pre-detach AudioTrack via
        // releaseAudioTrackAsync() and sets audioTrack = null for lazy recreation on next write.
        super.flush()
        if (driverHandoffHold) {
            val tok = activeHandoffToken
            onHandoffFlushObserved?.invoke(tok)
        }
    }

    override fun reset() {
        sinkPlaying = false
        directModeEngaged = false
        delegatePausedForDirect = false
        reconfiguring = false
        startPresentationTimeUs = C.TIME_UNSET
        baseConsumedFrames = 0L
        mismatchHoldStartedAtMs = 0L
        mismatchHoldRateHz = 0
        pendingAudioQueue.clear(resetEosState = true, releaseStorage = true)
        polyphaseResampler.reset()
        delegateDspPending = false
        delegatePendingOutBuf = null
        delegateSpeakerTargetFormat = null
        dspProcessor?.flushDirect()
        speakerRateGuard?.resetDirect()
        super.reset()
        if (driverHandoffHold) {
            val tok = activeHandoffToken
            onHandoffFlushObserved?.invoke(tok)
        }
    }

    override fun handleDiscontinuity() {
        startPresentationTimeUs = C.TIME_UNSET
        baseConsumedFrames = transport.getConsumedFrames()
        pendingAudioQueue.clear(resetEosState = true, releaseStorage = false)
        polyphaseResampler.reset()
        delegateDspPending = false
        delegatePendingOutBuf = null
        dspProcessor?.flushDirect()
        speakerRateGuard?.resetDirect()
        super.handleDiscontinuity()
    }

    override fun handleBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        // 1. Check terminal output-loss hold FIRST (never route to Android/speaker on terminal loss)
        if (outputLossHold) {
            return false
        }
        // 2. Check driver-handoff hold SECOND (zero PCM leaks during USB teardown & route settling).
        // During silent Phase 5 (REINITIALIZING_SINK with playWhenReady=false and direct target cleared),
        // allow pre-roll buffering into the paused delegate so AudioTrack initializes and Media3 reaches STATE_READY.
        if (driverHandoffHold) {
            val allowSilentPreroll = synchronized(handoffLock) {
                handoffPhase == DriverHandoffPhase.REINITIALIZING_SINK &&
                    directTargetFormat == null &&
                    !sinkPlaying
            }
            if (allowSilentPreroll) {
                directModeEngaged = false
                return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            }
            return false
        }
        // 3. While actively reconfiguring (rate switch / retry), hold PCM without latching transient
        // endpoint errors as terminal output-loss (only confirmed physical unplug may break through).
        if (reconfiguring) {
            if (directModeEngaged && transport.getTerminalStatus() == UsbOutputStatus.DEVICE_REMOVED_CONFIRMED) {
                triggerExclusiveOutputLoss(UsbOutputStatus.DEVICE_REMOVED_CONFIRMED)
            }
            return false
        }
        if (directModeEngaged) {
            val termStatus = transport.getTerminalStatus()
            if (termStatus.isTerminalExclusiveLoss) {
                triggerExclusiveOutputLoss(termStatus)
                return false
            }
        }

        if (pendingAudioQueue.hasPendingOrStaged()) {
            val ok = drainPendingQueue()
            if (!ok || !pendingAudioQueue.canAcceptNormalPcm()) {
                return false
            }
        }

        val target = directTargetFormat
        val inFmt = inputPcmFormat
        val genId = activeGenerationId
        val rateCompatible = target != null && inFmt != null &&
            (inFmt.sampleRateHz == target.sampleRateHz || allowResampleToTarget)
        val channelsCompatible = target != null && inFmt != null &&
            (inFmt.channelCount == target.channelCount || (inFmt.channelCount >= 1 && target.channelCount == 2))

        if (target != null &&
            inFmt != null &&
            channelsCompatible &&
            rateCompatible &&
            transport.isActive()
        ) {
            mismatchHoldStartedAtMs = 0L
            mismatchHoldRateHz = 0
            if (!directModeEngaged) {
                directModeEngaged = true
                transport.setPaused(!sinkPlaying)
                if (!delegatePausedForDirect) {
                    super.pause()
                    delegatePausedForDirect = true
                }
            }

            val remaining = buffer.remaining()
            if (remaining <= 0) return true

            val rawEnc = inputRawEncoding
            val rawBytesPerSample = when (rawEnc) {
                C.ENCODING_PCM_8BIT -> 1
                C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 3
                C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN, C.ENCODING_PCM_FLOAT -> 4
                else -> 2
            }
            val rawFrameBytes = rawBytesPerSample * inFmt.channelCount
            val frames = if (rawFrameBytes > 0) remaining / rawFrameBytes else 0
            if (frames <= 0) {
                buffer.position(buffer.limit())
                return true
            }

            val needsResample = inFmt.sampleRateHz != target.sampleRateHz
            val outFramesEst = if (needsResample) {
                ((frames.toLong() * target.sampleRateHz.toLong() + (inFmt.sampleRateHz / 2L)) / inFmt.sampleRateHz.toLong())
                    .toInt()
                    .coerceAtLeast(1) + 4
            } else {
                frames
            }
            val usbBytesNeeded = target.framesToBytes(outFramesEst)
            val targetFrameBytes = target.bytesPerFrame.coerceAtLeast(1)

            if (!pendingAudioQueue.canAcceptNormalPcm(usbBytesNeeded, targetFrameBytes)) {
                return false
            }
            if (pendingAudioQueue.isEmpty() && transport.getFreeBytes() < usbBytesNeeded.toLong()) {
                return false
            }

            if (startPresentationTimeUs == C.TIME_UNSET) {
                startPresentationTimeUs = presentationTimeUs
                baseConsumedFrames = transport.getConsumedFrames()
            }

            val normalizedInBytes = inFmt.framesToBytes(frames)
            val inBlock = ensureBlock(scratchInBlock, normalizedInBytes, inFmt, direct = false).also {
                scratchInBlock = it
            }
            inBlock.reset(inFmt)
            val inBuf = inBlock.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
            inBuf.clear()
            val savedInputPosition = buffer.position()
            copyAndNormalizeInput(buffer, inBuf, frames * inFmt.channelCount, rawEnc)
            inBlock.setValidFrames(frames)

            // Run the 64-bit VinChord DSP engine (EQ, AutoEQ, Bass/Treble, Preamp, ReplayGain,
            // Limiter, L/R Balance, Mono Downmix, Stereo Swap, DJ AutoMix) inline on Direct USB
            // PCM whenever Strict Bit-Perfect bypass is OFF; stay 100% zero-touch when ON.
            val sourceBlock = if (!isBitPerfectBypass() && dspProcessor != null) {
                val dspBlock = ensureBlock(scratchDspBlock, normalizedInBytes, inFmt, direct = true).also {
                    scratchDspBlock = it
                }
                if (dspProcessor.processDirectBlock(inBlock, dspBlock)) dspBlock else inBlock
            } else {
                inBlock
            }

            val usbBlock = ensureBlock(scratchUsbBlock, usbBytesNeeded, target, direct = true).also {
                scratchUsbBlock = it
            }
            usbBlock.reset(target)
            if (needsResample) {
                polyphaseResampler.processBlock(
                    src = sourceBlock,
                    dst = usbBlock,
                    applyTpdfDither = !isBitPerfectBypass()
                )
            } else {
                PcmConverter.convertBlock(
                    src = sourceBlock,
                    dst = usbBlock,
                    applyTpdfDither = !isBitPerfectBypass()
                )
            }

            val totalBytes = usbBlock.validByteCount
            if (totalBytes <= 0) return true

            if (!pendingAudioQueue.isEmpty()) {
                val enqueued = pendingAudioQueue.enqueueNormalPcm(
                    srcBuf = usbBlock.buffer.byteBuffer,
                    offset = 0,
                    limit = totalBytes,
                    frameBytes = targetFrameBytes,
                    generationId = genId
                )
                if (!enqueued) {
                    buffer.position(savedInputPosition)
                    return false
                }
                drainPendingQueue()
                return true
            }

            when (val res = transport.writePcmOffsetTyped(usbBlock.buffer.byteBuffer, 0, totalBytes, genId)) {
                is UsbWriteResult.Accepted -> {
                    val accepted = (res.bytesAccepted.coerceIn(0, totalBytes) / targetFrameBytes) * targetFrameBytes
                    if (accepted < totalBytes) {
                        val enqueued = pendingAudioQueue.enqueueNormalPcm(
                            srcBuf = usbBlock.buffer.byteBuffer,
                            offset = accepted,
                            limit = totalBytes,
                            frameBytes = targetFrameBytes,
                            generationId = genId
                        )
                        check(enqueued) {
                            "Partial-write remainder (${totalBytes - accepted} B) unexpectedly rejected after pre-check"
                        }
                    } else {
                        pendingAudioQueue.onDirectWriteAccepted()
                    }
                    return true
                }
                is UsbWriteResult.Failed -> {
                    buffer.position(savedInputPosition)
                    handleWriteFailure(res.status)
                    return false
                }
            }
        }

        if (target != null && transport.isActive() && inFmt != null && inFmt.sampleRateHz != target.sampleRateHz) {
            val now = SystemClock.elapsedRealtime()
            if (mismatchHoldStartedAtMs == 0L || mismatchHoldRateHz != inFmt.sampleRateHz) {
                mismatchHoldStartedAtMs = now
                mismatchHoldRateHz = inFmt.sampleRateHz
                val bits = inFmt.sampleFormat.validBitsPerSample.coerceIn(16, 32)
                onDecodedFormatChanged(inFmt.sampleRateHz, inFmt.channelCount, bits)
            }
            if (now - mismatchHoldStartedAtMs < MISMATCH_HOLD_TIMEOUT_MS) {
                return false
            }
            mismatchHoldStartedAtMs = 0L
            mismatchHoldRateHz = 0
            onFallbackRequested("USB DAC did not switch to ${inFmt.sampleRateHz} Hz within ${MISMATCH_HOLD_TIMEOUT_MS}ms — releasing to Android audio")
        } else if (transport.isActive() && inFmt == null) {
            onFallbackRequested("Unsupported PCM encoding ($inputRawEncoding) for Direct USB — releasing to Android audio")
        }

        // First-buffer playback-thread delegate recovery (Build 76):
        // Runs strictly on ExoPlayer's playback thread after handoff/Direct USB exit.
        // Resumes the previously paused DefaultAudioSink exactly once ONLY when sinkPlaying == true.
        if (directModeEngaged) {
            directModeEngaged = false
        }
        if (delegatePausedForDirect && sinkPlaying) {
            super.play()
            delegatePausedForDirect = false
        }
        return handleDelegateBufferWithDsp(buffer, presentationTimeUs, encodedAccessUnitCount)
    }

    /**
     * Runs VinChord's 64-bit [VinChordDspAudioProcessor] BEFORE [DefaultAudioSink] on Android
     * AudioTrack / AAudio / Hi-Res routes.
     *
     * Why this is mandatory: Media3's [DefaultAudioSink] with `enableFloatOutput = true` routes
     * high-resolution PCM (24-bit, 32-bit, Float32) through `toFloatPcmAvailableAudioProcessors`,
     * which skips all custom `AudioProcessor`s registered via `setAudioProcessors(...)`.
     * Running DSP here preserves full 32-bit Float hi-res output to AudioTrack while guaranteeing
     * EQ, AutoEQ, Bass/Treble, Preamp, Limiter, Balance, Mono Downmix, Stereo Swap, and AutoMix
     * work identically on 16-bit, 24-bit, 32-bit, and Float32 tracks.
     */
    private fun handleDelegateBufferWithDsp(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int
    ): Boolean {
        val proc = dspProcessor
        val inFmt = inputPcmFormat
        val isLittleEndianPcm = inputRawEncoding == C.ENCODING_PCM_16BIT ||
            inputRawEncoding == C.ENCODING_PCM_24BIT ||
            inputRawEncoding == C.ENCODING_PCM_32BIT ||
            inputRawEncoding == C.ENCODING_PCM_FLOAT

        val guardTarget = delegateSpeakerTargetFormat
        val needsSpeakerResample = guardTarget != null &&
            speakerRateGuard != null &&
            inFmt != null &&
            inFmt.sampleRateHz != guardTarget.sampleRateHz &&
            isLittleEndianPcm &&
            inFmt.channelCount in 1..2
        val needsDsp = proc != null &&
            inFmt != null &&
            isLittleEndianPcm &&
            inFmt.channelCount <= 2 &&
            !isBitPerfectBypass() &&
            proc.isProcessingNeeded()

        if (inFmt == null || (!needsDsp && !needsSpeakerResample)) {
            delegateDspPending = false
            delegatePendingOutBuf = null
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        if (delegateDspPending && delegateDspPendingPtsUs == presentationTimeUs) {
            val outBuf = delegatePendingOutBuf
            if (outBuf != null && outBuf.hasRemaining()) {
                val accepted = super.handleBuffer(outBuf, presentationTimeUs, encodedAccessUnitCount)
                if (accepted) {
                    buffer.position((buffer.position() + delegateDspPendingBytes).coerceAtMost(buffer.limit()))
                    delegateDspPending = false
                    delegatePendingOutBuf = null
                }
                return accepted
            }
            delegateDspPending = false
            delegatePendingOutBuf = null
        }

        val remaining = buffer.remaining()
        val frames = inFmt.bytesToFrames(remaining)
        if (frames <= 0) {
            return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
        }

        val alignedBytes = inFmt.framesToBytes(frames)
        val inBlock = ensureBlock(scratchInBlock, alignedBytes, inFmt, direct = false).also {
            scratchInBlock = it
        }
        inBlock.reset(inFmt, presentationTimeUs)
        val inBuf = inBlock.buffer.byteBuffer
        inBuf.order(ByteOrder.LITTLE_ENDIAN)
        inBuf.clear()

        val origPos = buffer.position()
        val origLimit = buffer.limit()
        buffer.limit(origPos + alignedBytes)
        inBuf.put(buffer)
        buffer.limit(origLimit)
        buffer.position(origPos)
        inBlock.setValidFrames(frames)

        val postDspBlock = if (needsDsp && proc != null) {
            val dspBlock = ensureBlock(scratchDspBlock, alignedBytes, inFmt, direct = true).also {
                scratchDspBlock = it
            }
            if (proc.processDirectBlock(inBlock, dspBlock)) dspBlock else inBlock
        } else {
            inBlock
        }

        val finalBlock: AudioBlock
        val finalLimitBytes: Int
        if (needsSpeakerResample && guardTarget != null && speakerRateGuard != null) {
            val estOutFrames = ((postDspBlock.frameCount.toLong() * guardTarget.sampleRateHz.toLong() + (inFmt.sampleRateHz / 2L)) /
                inFmt.sampleRateHz.toLong()).toInt().coerceAtLeast(1) + 8
            val outCapBytes = guardTarget.framesToBytes(estOutFrames)
            val guardBlock = ensureBlock(scratchSpeakerGuardBlock, outCapBytes, guardTarget, direct = true).also {
                scratchSpeakerGuardBlock = it
            }
            val producedFrames = speakerRateGuard.processDirectResample(postDspBlock, guardBlock, guardTarget)
            val producedBytes = guardTarget.framesToBytes(producedFrames)
            if (producedBytes <= 0) {
                buffer.position((origPos + alignedBytes).coerceAtMost(origLimit))
                delegateDspPending = false
                delegatePendingOutBuf = null
                return true
            }
            finalBlock = guardBlock
            finalLimitBytes = producedBytes
        } else {
            if (postDspBlock === inBlock) {
                return super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount)
            }
            finalBlock = postDspBlock
            finalLimitBytes = postDspBlock.validByteCount.coerceAtMost(alignedBytes)
        }

        val outBuf = finalBlock.buffer.byteBuffer
        outBuf.order(ByteOrder.LITTLE_ENDIAN)
        outBuf.position(0)
        outBuf.limit(finalLimitBytes)

        val accepted = super.handleBuffer(outBuf, presentationTimeUs, encodedAccessUnitCount)
        if (accepted) {
            buffer.position((origPos + alignedBytes).coerceAtMost(origLimit))
            delegateDspPending = false
            delegatePendingOutBuf = null
        } else {
            delegateDspPending = true
            delegatePendingOutBuf = outBuf
            delegateDspPendingBytes = alignedBytes
            delegateDspPendingPtsUs = presentationTimeUs
        }
        return accepted
    }

    override fun playToEndOfStream() {
        if (outputLossHold || driverHandoffHold) return
        if (directModeEngaged && transport.isActive()) {
            val target = directTargetFormat
            val inFmt = inputPcmFormat
            val needsResamplerTail = target != null && inFmt != null && inFmt.sampleRateHz != target.sampleRateHz
            val maxTailBytes = if (needsResamplerTail && target != null) {
                target.framesToBytes(EOS_TAIL_CAPACITY_FRAMES)
            } else {
                0
            }
            val genId = activeGenerationId

            val drainProvider: (() -> BoundedPendingAudioQueue.EosTailSource?)? =
                if (needsResamplerTail && target != null) {
                    {
                        val tailBlock = ensureBlock(
                            scratchEosTailBlock,
                            maxTailBytes,
                            target,
                            direct = true
                        ).also {
                            scratchEosTailBlock = it
                        }
                        tailBlock.reset(target)
                        val drainedFrames = polyphaseResampler.drainTail(tailBlock, applyTpdfDither = !isBitPerfectBypass())
                        if (drainedFrames > 0 && tailBlock.validByteCount > 0) {
                            val frameBytes = target.bytesPerFrame.coerceAtLeast(1)
                            val alignedLimit = (tailBlock.validByteCount / frameBytes) * frameBytes
                            if (alignedLimit > 0) {
                                BoundedPendingAudioQueue.EosTailSource(
                                    buffer = tailBlock.buffer.byteBuffer,
                                    alignedOffset = 0,
                                    alignedLimit = alignedLimit,
                                    frameBytes = frameBytes
                                )
                            } else {
                                null
                            }
                        } else {
                            null
                        }
                    }
                } else {
                    null
                }

            pendingAudioQueue.requestEndOfStream(
                generationId = genId,
                estimatedMaxTailBytes = maxTailBytes,
                drainTailProvider = drainProvider
            )
            drainPendingQueue()
        } else {
            super.playToEndOfStream()
        }
    }

    override fun isEnded(): Boolean {
        if (outputLossHold || driverHandoffHold) return false
        if (directModeEngaged && transport.isActive()) {
            if (pendingAudioQueue.hasPendingOrStaged()) {
                drainPendingQueue()
                if (pendingAudioQueue.hasPendingOrStaged()) return false
            }
            return pendingAudioQueue.isDirectEnded() &&
                pendingAudioQueue.lastEosFailureReason() == null &&
                transport.getQueuedBytes() <= 0L
        }
        return super.isEnded()
    }

    override fun hasPendingData(): Boolean {
        if (outputLossHold || driverHandoffHold) return false
        if (directModeEngaged && transport.isActive()) {
            if (pendingAudioQueue.hasPendingOrStaged()) {
                drainPendingQueue()
                if (pendingAudioQueue.hasPendingOrStaged()) return true
            }
            return transport.getQueuedBytes() > 0L
        }
        return super.hasPendingData()
    }

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        if (outputLossHold) {
            return lastFrozenPositionUs
        }
        if (driverHandoffHold) {
            return handoffFrozenPositionUs
        }
        val target = directTargetFormat
        if (directModeEngaged && target != null && target.sampleRateHz > 0 && transport.isActive()) {
            if (startPresentationTimeUs == C.TIME_UNSET) {
                return AudioSink.CURRENT_POSITION_NOT_SET
            }
            val elapsedFrames = (transport.getConsumedFrames() - baseConsumedFrames).coerceAtLeast(0L)
            return startPresentationTimeUs + (elapsedFrames * 1_000_000L) / target.sampleRateHz.toLong()
        }
        return super.getCurrentPositionUs(sourceEnded)
    }

    private fun captureDirectPositionOnly(): Long {
        val target = directTargetFormat
        if (directModeEngaged && target != null && target.sampleRateHz > 0 && startPresentationTimeUs != C.TIME_UNSET) {
            val elapsedFrames = (transport.getConsumedFrames() - baseConsumedFrames).coerceAtLeast(0L)
            return startPresentationTimeUs + (elapsedFrames * 1_000_000L) / target.sampleRateHz.toLong()
        }
        return AudioSink.CURRENT_POSITION_NOT_SET
    }

    private fun captureBestPositionBeforeLossLocked(): Long {
        val directPos = captureDirectPositionOnly()
        if (directPos != AudioSink.CURRENT_POSITION_NOT_SET) return directPos
        return super.getCurrentPositionUs(false)
    }

    private fun drainPendingQueue(): Boolean {
        return when (
            val outcome = pendingAudioQueue.drainWith(activeGenerationId) { buf, off, len, gen ->
                transport.writePcmOffsetTyped(buf, off, len, gen)
            }
        ) {
            is BoundedPendingAudioQueue.DrainOutcome.DrainedOrWaiting -> true
            is BoundedPendingAudioQueue.DrainOutcome.Failed -> {
                handleWriteFailure(outcome.status)
                false
            }
        }
    }

    private fun handleWriteFailure(status: UsbOutputStatus) {
        when {
            status == UsbOutputStatus.STALE_GENERATION -> {
                pendingAudioQueue.clear(resetEosState = true, releaseStorage = false)
            }
            status.isTerminalExclusiveLoss -> {
                triggerExclusiveOutputLoss(status)
            }
            else -> {
                directModeEngaged = false
                pendingAudioQueue.clear(resetEosState = true, releaseStorage = true)
                onFallbackRequested("USB transient error (${status.name}) — releasing DAC cleanly")
            }
        }
    }

    private fun triggerExclusiveOutputLoss(status: UsbOutputStatus) {
        val msg = when (status) {
            UsbOutputStatus.DEVICE_REMOVED_CONFIRMED -> "USB DAC disconnected. Playback paused."
            UsbOutputStatus.FILE_DESCRIPTOR_INVALID -> "USB DAC session lost (invalid descriptor). Playback paused."
            UsbOutputStatus.USB_ENDPOINT_SHUTDOWN -> "USB DAC endpoint stopped. Playback paused."
            UsbOutputStatus.QUARANTINE_CAPACITY_EXHAUSTED -> "USB safety limit reached. Playback paused — restart app or switch output."
            else -> "USB DAC transport error (${status.name}). Playback paused."
        }
        val enteredHold = markOutputLost(status)
        if (enteredHold) {
            onExclusiveOutputLost(status, msg)
        }
    }

    private fun copyAndNormalizeInput(src: ByteBuffer, dst: ByteBuffer, sampleCount: Int, rawEncoding: Int) {
        when (rawEncoding) {
            C.ENCODING_PCM_8BIT -> {
                for (i in 0 until sampleCount) {
                    val unsigned8 = src.get().toInt() and 0xFF
                    val signed16 = (unsigned8 - 128) shl 8
                    dst.putShort(signed16.toShort())
                }
            }
            C.ENCODING_PCM_24BIT_BIG_ENDIAN -> {
                for (i in 0 until sampleCount) {
                    val b2 = src.get()
                    val b1 = src.get()
                    val b0 = src.get()
                    dst.put(b0)
                    dst.put(b1)
                    dst.put(b2)
                }
            }
            C.ENCODING_PCM_32BIT_BIG_ENDIAN -> {
                for (i in 0 until sampleCount) {
                    val b3 = src.get()
                    val b2 = src.get()
                    val b1 = src.get()
                    val b0 = src.get()
                    dst.put(b0)
                    dst.put(b1)
                    dst.put(b2)
                    dst.put(b3)
                }
            }
            else -> dst.put(src)
        }
    }

    private fun isDirectEligible(): Boolean {
        val target = directTargetFormat ?: return false
        val inFmt = inputPcmFormat ?: return false
        val chOk = inFmt.channelCount == target.channelCount || (inFmt.channelCount >= 1 && target.channelCount == 2)
        return chOk &&
            (inFmt.sampleRateHz == target.sampleRateHz || allowResampleToTarget) &&
            transport.isActive()
    }

    private fun ensureBlock(
        existing: AudioBlock?,
        neededBytes: Int,
        fmt: PcmFormat,
        direct: Boolean
    ): AudioBlock {
        if (existing != null && existing.buffer.capacityBytes >= neededBytes) {
            return existing
        }
        val pool = if (direct) usbBufferPool else inputBufferPool
        if (neededBytes <= pool.bufferCapacityBytes) {
            pool.acquire()?.let { pooled -> return AudioBlock(pooled, fmt) }
        }
        val cap = maxOf(neededBytes, MIN_FALLBACK_BLOCK_BYTES)
        return AudioBlock(PcmBuffer(cap, direct = direct), fmt)
    }

    companion object {
        const val MAX_TOTAL_PENDING_SLICES = BoundedPendingAudioQueue.MAX_TOTAL_PENDING_SLICES
        const val MAX_NORMAL_PCM_SLICES = BoundedPendingAudioQueue.MAX_NORMAL_PCM_SLICES
        const val MAX_PENDING_QUEUE_BYTES = BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES

        private const val MISMATCH_HOLD_TIMEOUT_MS = 3_500L
        private const val INPUT_POOL_BUFFER_BYTES = 64 * 1024
        private const val USB_POOL_BUFFER_BYTES = 96 * 1024
        private const val MIN_FALLBACK_BLOCK_BYTES = 32 * 1024
        private const val EOS_TAIL_CAPACITY_FRAMES = 256
    }
}
