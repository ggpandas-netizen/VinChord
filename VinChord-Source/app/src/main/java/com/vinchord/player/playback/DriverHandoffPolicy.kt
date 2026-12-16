package com.vinchord.player.playback

import androidx.media3.common.PlaybackException

/**
 * Separated playback error categories so AudioTrack/AudioSink failures are never misclassified
 * as decoder errors (Build 77).
 */
enum class PlaybackErrorCategory {
    AUDIO_TRACK_INIT,
    AUDIO_TRACK_WRITE,
    AUDIO_SINK_OTHER,
    DECODER,
    SOURCE_OR_IO,
    OTHER
}

/**
 * Pure error classification helper for Media3 [PlaybackException].
 */
object PlaybackErrorClassifier {

    fun classify(errorCode: Int, causeClassNames: List<String> = emptyList()): PlaybackErrorCategory {
        if (errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_INIT_FAILED ||
            causeClassNames.any { it.contains("InitializationException") }
        ) {
            return PlaybackErrorCategory.AUDIO_TRACK_INIT
        }
        if (errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED ||
            errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_OFFLOAD_WRITE_FAILED ||
            causeClassNames.any { it.contains("WriteException") }
        ) {
            return PlaybackErrorCategory.AUDIO_TRACK_WRITE
        }
        if (causeClassNames.any { it.contains("AudioSink") || it.contains("ConfigurationException") }) {
            return PlaybackErrorCategory.AUDIO_SINK_OTHER
        }
        if (errorCode in 4000..4999) {
            return PlaybackErrorCategory.DECODER
        }
        if (errorCode in 2000..3999) {
            return PlaybackErrorCategory.SOURCE_OR_IO
        }
        return PlaybackErrorCategory.OTHER
    }

    fun isRetryableAudioOutputFailure(category: PlaybackErrorCategory): Boolean =
        category == PlaybackErrorCategory.AUDIO_TRACK_INIT ||
            category == PlaybackErrorCategory.AUDIO_TRACK_WRITE
}

/**
 * Pure verification of required handoff checkpoints.
 * Guarantees that skipped seeks/resets, timed-out acknowledgements, failed rebinds,
 * or stale tokens can NEVER report [DriverHandoffPhase.COMPLETED].
 */
object HandoffCheckpointValidator {

    data class Verdict(val canComplete: Boolean, val failureReason: String?)

    fun validateBeforeCompletion(
        token: Long,
        activeSinkToken: Long,
        dacStillAttached: Boolean,
        outputLossHeld: Boolean,
        kernelRebindAcceptable: Boolean,
        routePresent: Boolean,
        lifecycleResetIssued: Boolean,
        preparationAcknowledged: Boolean,
        preparationFailed: Boolean,
        restoredItemMatched: Boolean
    ): Verdict {
        if (token <= 0L || token != activeSinkToken) {
            return Verdict(false, "Stale handoff token ($token != $activeSinkToken)")
        }
        if (outputLossHeld || !dacStillAttached) {
            return Verdict(false, "DAC detached or terminal output-loss active during handoff")
        }
        if (!kernelRebindAcceptable) {
            return Verdict(false, "Native kernel interface release/rebind failed")
        }
        if (!routePresent) {
            return Verdict(false, "Android USB audio route unavailable after kernel rebind")
        }
        if (!lifecycleResetIssued) {
            return Verdict(false, "Playback-thread lifecycle reset was not issued")
        }
        if (preparationFailed) {
            return Verdict(false, "Media3 player preparation failed during handoff")
        }
        if (!preparationAcknowledged) {
            return Verdict(false, "Media3 playback-thread preparation acknowledgement timed out")
        }
        if (!restoredItemMatched) {
            return Verdict(false, "Current media item changed during handoff reset")
        }
        return Verdict(true, null)
    }
}

/**
 * Bounded one-shot post-handoff AudioTrack recovery gate.
 *
 * Allows at most ONE automatic retry per handoff token when an AudioTrack init/write error
 * occurs within [recoveryWindowMs] after handoff completion, and cancels cleanly on pause,
 * DAC removal/change, driver switch, newer handoff token, or non-AudioTrack (e.g. decoder) errors.
 */
class PostHandoffRecoveryGate(
    private val recoveryWindowMs: Long = DEFAULT_RECOVERY_WINDOW_MS,
    val retryDelayMs: Long = DEFAULT_RETRY_DELAY_MS
) {
    private val lock = Any()
    private var armedToken: Long = 0L
    private var armedAtMs: Long = 0L
    private var armedDacKey: String = ""
    private var savedMediaItemIndex: Int = -1
    private var savedPositionMs: Long = 0L
    private var retryConsumed: Boolean = false
    private var cancelledReason: String? = null

    fun arm(
        token: Long,
        nowMs: Long,
        dacKey: String,
        mediaItemIndex: Int,
        positionMs: Long
    ) {
        synchronized(lock) {
            armedToken = token
            armedAtMs = nowMs
            armedDacKey = dacKey
            savedMediaItemIndex = mediaItemIndex
            savedPositionMs = positionMs.coerceAtLeast(0L)
            retryConsumed = false
            cancelledReason = null
        }
    }

    fun cancel(reason: String) {
        synchronized(lock) {
            armedToken = 0L
            armedAtMs = 0L
            armedDacKey = ""
            retryConsumed = false
            cancelledReason = reason
        }
    }

    fun lastCancelledReason(): String? = synchronized(lock) { cancelledReason }

    data class RecoveryDecision(
        val shouldRetry: Boolean,
        val token: Long = 0L,
        val savedMediaItemIndex: Int = -1,
        val savedPositionMs: Long = 0L,
        val rejectReason: String? = null
    )

    fun tryConsumeRetry(
        category: PlaybackErrorCategory,
        nowMs: Long,
        currentDacKey: String?,
        isUsbRouteSelected: Boolean,
        outputLossHeld: Boolean,
        userIntendsPlayback: Boolean,
        latestHandoffToken: Long
    ): RecoveryDecision {
        synchronized(lock) {
            if (armedToken <= 0L) {
                return RecoveryDecision(false, rejectReason = "No armed post-handoff recovery window")
            }
            if (latestHandoffToken != armedToken) {
                return RecoveryDecision(false, rejectReason = "Superseded by newer handoff token $latestHandoffToken")
            }
            if (retryConsumed) {
                return RecoveryDecision(false, rejectReason = "One-shot retry already consumed for tok=$armedToken")
            }
            if (!PlaybackErrorClassifier.isRetryableAudioOutputFailure(category)) {
                return RecoveryDecision(false, rejectReason = "Error category $category is not a retryable AudioTrack failure")
            }
            if (outputLossHeld) {
                return RecoveryDecision(false, rejectReason = "Terminal output-loss hold active")
            }
            if (!userIntendsPlayback) {
                return RecoveryDecision(false, rejectReason = "User paused playback")
            }
            if (!isUsbRouteSelected) {
                return RecoveryDecision(false, rejectReason = "Selected route is no longer USB DAC")
            }
            if (currentDacKey.isNullOrBlank() || currentDacKey != armedDacKey) {
                return RecoveryDecision(false, rejectReason = "USB DAC detached or changed")
            }
            if (nowMs - armedAtMs > recoveryWindowMs) {
                return RecoveryDecision(false, rejectReason = "Outside post-handoff recovery window (${nowMs - armedAtMs} ms)")
            }
            retryConsumed = true
            return RecoveryDecision(
                shouldRetry = true,
                token = armedToken,
                savedMediaItemIndex = savedMediaItemIndex,
                savedPositionMs = savedPositionMs
            )
        }
    }

    companion object {
        const val DEFAULT_RECOVERY_WINDOW_MS = 2_500L
        const val DEFAULT_RETRY_DELAY_MS = 350L
    }
}
