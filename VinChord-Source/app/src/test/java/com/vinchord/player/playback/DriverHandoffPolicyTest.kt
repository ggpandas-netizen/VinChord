package com.vinchord.player.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Build 77 regression tests for [PlaybackErrorClassifier], [HandoffCheckpointValidator],
 * and [PostHandoffRecoveryGate].
 */
class DriverHandoffPolicyTest {

    @Test
    fun errorClassifierSeparatesAudioTrackInitWriteAndDecoderErrors() {
        assertEquals(
            PlaybackErrorCategory.AUDIO_TRACK_INIT,
            PlaybackErrorClassifier.classify(PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED)
        )
        assertEquals(
            PlaybackErrorCategory.AUDIO_TRACK_WRITE,
            PlaybackErrorClassifier.classify(PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED)
        )
        assertEquals(
            PlaybackErrorCategory.DECODER,
            PlaybackErrorClassifier.classify(PlaybackException.ERROR_CODE_DECODING_FAILED)
        )
        assertEquals(
            PlaybackErrorCategory.AUDIO_TRACK_INIT,
            PlaybackErrorClassifier.classify(
                PlaybackException.ERROR_CODE_UNSPECIFIED,
                listOf("ExoPlaybackException", "InitializationException")
            )
        )
        assertTrue(PlaybackErrorClassifier.isRetryableAudioOutputFailure(PlaybackErrorCategory.AUDIO_TRACK_INIT))
        assertTrue(PlaybackErrorClassifier.isRetryableAudioOutputFailure(PlaybackErrorCategory.AUDIO_TRACK_WRITE))
        assertFalse(PlaybackErrorClassifier.isRetryableAudioOutputFailure(PlaybackErrorCategory.DECODER))
    }

    @Test
    fun checkpointValidatorRejectsSkippedResetTimeoutPrepFailureAndStaleToken() {
        // Skipped seek / reset (issuedSeek == false) MUST NOT complete
        val skipped = HandoffCheckpointValidator.validateBeforeCompletion(
            token = 1L, activeSinkToken = 1L, dacStillAttached = true, outputLossHeld = false,
            kernelRebindAcceptable = true, routePresent = true,
            lifecycleResetIssued = false, preparationAcknowledged = false,
            preparationFailed = false, restoredItemMatched = true
        )
        assertFalse(skipped.canComplete)
        assertNotNull(skipped.failureReason)

        // Timed-out preparation ack MUST NOT complete
        val timedOut = HandoffCheckpointValidator.validateBeforeCompletion(
            token = 1L, activeSinkToken = 1L, dacStillAttached = true, outputLossHeld = false,
            kernelRebindAcceptable = true, routePresent = true,
            lifecycleResetIssued = true, preparationAcknowledged = false,
            preparationFailed = false, restoredItemMatched = true
        )
        assertFalse(timedOut.canComplete)

        // Failed preparation MUST NOT complete
        val prepFailed = HandoffCheckpointValidator.validateBeforeCompletion(
            token = 1L, activeSinkToken = 1L, dacStillAttached = true, outputLossHeld = false,
            kernelRebindAcceptable = true, routePresent = true,
            lifecycleResetIssued = true, preparationAcknowledged = true,
            preparationFailed = true, restoredItemMatched = true
        )
        assertFalse(prepFailed.canComplete)

        // Stale token MUST NOT complete
        val stale = HandoffCheckpointValidator.validateBeforeCompletion(
            token = 1L, activeSinkToken = 2L, dacStillAttached = true, outputLossHeld = false,
            kernelRebindAcceptable = true, routePresent = true,
            lifecycleResetIssued = true, preparationAcknowledged = true,
            preparationFailed = false, restoredItemMatched = true
        )
        assertFalse(stale.canComplete)

        // Native rebind failure MUST NOT complete
        val rebindFailed = HandoffCheckpointValidator.validateBeforeCompletion(
            token = 1L, activeSinkToken = 1L, dacStillAttached = true, outputLossHeld = false,
            kernelRebindAcceptable = false, routePresent = true,
            lifecycleResetIssued = true, preparationAcknowledged = true,
            preparationFailed = false, restoredItemMatched = true
        )
        assertFalse(rebindFailed.canComplete)

        // All verified checkpoints -> allowed to complete
        val ok = HandoffCheckpointValidator.validateBeforeCompletion(
            token = 2L, activeSinkToken = 2L, dacStillAttached = true, outputLossHeld = false,
            kernelRebindAcceptable = true, routePresent = true,
            lifecycleResetIssued = true, preparationAcknowledged = true,
            preparationFailed = false, restoredItemMatched = true
        )
        assertTrue(ok.canComplete)
    }

    @Test
    fun recoveryGateAllowsExactlyOneRetryForAudioTrackInitAndRejectsSecondAttempt() {
        val gate = PostHandoffRecoveryGate(recoveryWindowMs = 2_500L, retryDelayMs = 350L)
        gate.arm(token = 5L, nowMs = 1_000L, dacKey = "/dev/bus/usb/001/002", mediaItemIndex = 3, positionMs = 42_000L)

        val first = gate.tryConsumeRetry(
            category = PlaybackErrorCategory.AUDIO_TRACK_INIT,
            nowMs = 1_400L,
            currentDacKey = "/dev/bus/usb/001/002",
            isUsbRouteSelected = true,
            outputLossHeld = false,
            userIntendsPlayback = true,
            latestHandoffToken = 5L
        )
        assertTrue(first.shouldRetry)
        assertEquals(5L, first.token)
        assertEquals(3, first.savedMediaItemIndex)
        assertEquals(42_000L, first.savedPositionMs)

        // Second retry for same token MUST be rejected (max 1 retry per token)
        val second = gate.tryConsumeRetry(
            category = PlaybackErrorCategory.AUDIO_TRACK_WRITE,
            nowMs = 1_800L,
            currentDacKey = "/dev/bus/usb/001/002",
            isUsbRouteSelected = true,
            outputLossHeld = false,
            userIntendsPlayback = true,
            latestHandoffToken = 5L
        )
        assertFalse(second.shouldRetry)
    }

    @Test
    fun recoveryGateRejectsDecoderErrorPauseDacRemovalDifferentDacAndNewerToken() {
        val gate = PostHandoffRecoveryGate(recoveryWindowMs = 2_500L)
        gate.arm(token = 7L, nowMs = 10_000L, dacKey = "dac-A", mediaItemIndex = 0, positionMs = 5_000L)

        // Decoder error must NOT trigger AudioTrack retry
        assertFalse(
            gate.tryConsumeRetry(
                PlaybackErrorCategory.DECODER, 10_200L, "dac-A", true, false, true, 7L
            ).shouldRetry
        )
        // User paused -> reject
        assertFalse(
            gate.tryConsumeRetry(
                PlaybackErrorCategory.AUDIO_TRACK_INIT, 10_200L, "dac-A", true, false, false, 7L
            ).shouldRetry
        )
        // DAC removed -> reject
        assertFalse(
            gate.tryConsumeRetry(
                PlaybackErrorCategory.AUDIO_TRACK_INIT, 10_200L, null, true, false, true, 7L
            ).shouldRetry
        )
        // Different DAC attached -> reject
        assertFalse(
            gate.tryConsumeRetry(
                PlaybackErrorCategory.AUDIO_TRACK_INIT, 10_200L, "dac-B", true, false, true, 7L
            ).shouldRetry
        )
        // Newer handoff token -> reject
        assertFalse(
            gate.tryConsumeRetry(
                PlaybackErrorCategory.AUDIO_TRACK_INIT, 10_200L, "dac-A", true, false, true, 8L
            ).shouldRetry
        )
        // Terminal output loss -> reject
        assertFalse(
            gate.tryConsumeRetry(
                PlaybackErrorCategory.AUDIO_TRACK_WRITE, 10_200L, "dac-A", true, true, true, 7L
            ).shouldRetry
        )
        // Explicit cancel clears armed state
        gate.cancel("User switched driver")
        assertFalse(
            gate.tryConsumeRetry(
                PlaybackErrorCategory.AUDIO_TRACK_INIT, 10_200L, "dac-A", true, false, true, 7L
            ).shouldRetry
        )
    }
}
