package com.vinchord.player

import com.vinchord.player.audio.orchestrator.AudioPlaybackOrchestrator
import com.vinchord.player.audio.orchestrator.OutputPipelineState
import com.vinchord.player.audio.pcm.AudioBlock
import com.vinchord.player.audio.pcm.PcmBuffer
import com.vinchord.player.audio.pcm.PcmConverter
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AudioPlaybackOrchestratorTest {

    @Test
    fun orchestratorIncrementsGenerationAndTransitionsToRunning() = runBlocking {
        val orch = AudioPlaybackOrchestrator(
            scope = this,
            controlDispatcher = Dispatchers.Default,
            coalesceDelayMs = 0L
        )
        try {
            var capturedGen = 0L
            orch.requestConfigure(
                configKey = "dac|48000|24",
                isSwitchOnActive = false,
                onExecute = { gen, transition ->
                    capturedGen = gen
                    transition(OutputPipelineState.VALIDATING, "Validating")
                    transition(OutputPipelineState.PRIMING, "Priming")
                    true
                },
                onFallback = {}
            )
            delay(80L)
            assertEquals(1L, capturedGen)
            assertEquals(OutputPipelineState.RUNNING, orch.snapshot.value.state)
            assertEquals("dac|48000|24", orch.snapshot.value.activeConfigKey)
            assertFalse(orch.isCircuitBreakerOpen())
        } finally {
            orch.shutdown()
        }
    }

    @Test
    fun newerRequestDoesNotInterruptActiveHardwareTransitionAndLatestWins() = runBlocking {
        val orch = AudioPlaybackOrchestrator(
            scope = this,
            controlDispatcher = Dispatchers.Default,
            coalesceDelayMs = 10L
        )
        try {
            val firstCompletedWithoutCancel = AtomicBoolean(false)
            val firstTransitionStarted = CompletableDeferred<Unit>()
            val finishFirstTransition = CompletableDeferred<Unit>()
            val executedKeys = mutableListOf<String>()

            orch.requestConfigure(
                configKey = "dac|44100|24",
                isSwitchOnActive = false,
                onExecute = { _, _ ->
                    firstTransitionStarted.complete(Unit)
                    finishFirstTransition.await() // Hold simulated native USB transition in-flight
                    firstCompletedWithoutCancel.set(true)
                    executedKeys.add("dac|44100|24")
                    true
                },
                onFallback = {}
            )
            // Synchronize on the actual start of the hardware transition. A fixed sleep
            // can expire before Dispatchers.Default has scheduled the worker on a busy host.
            withTimeout(1_000L) { firstTransitionStarted.await() }
            // Rapid track skips arrive while first transition is active
            orch.requestConfigure(
                configKey = "dac|96000|24",
                isSwitchOnActive = true,
                onExecute = { _, _ ->
                    executedKeys.add("dac|96000|24")
                    true
                },
                onFallback = {}
            )
            orch.requestConfigure(
                configKey = "dac|192000|24",
                isSwitchOnActive = true,
                onExecute = { _, _ ->
                    executedKeys.add("dac|192000|24")
                    true
                },
                onFallback = {}
            )
            // Only release the first transition after both newer requests have arrived.
            finishFirstTransition.complete(Unit)
            delay(200L)
            assertTrue("Active hardware transition must never be cancelled mid-flight", firstCompletedWithoutCancel.get())
            assertEquals("dac|192000|24", orch.snapshot.value.activeConfigKey)
            assertEquals(OutputPipelineState.RUNNING, orch.snapshot.value.state)
            assertFalse("Superseded intermediate 96kHz request should be coalesced away", executedKeys.contains("dac|96000|24"))
        } finally {
            orch.shutdown()
        }
    }

    @Test
    fun orchestratorTripsCircuitBreakerAfterRepeatedFailures() = runBlocking {
        var fakeNow = 1_000L
        val orch = AudioPlaybackOrchestrator(
            scope = this,
            controlDispatcher = Dispatchers.Default,
            coalesceDelayMs = 0L,
            maxConsecutiveFailures = 2,
            circuitBreakerCooldownMs = 10_000L,
            nowMs = { fakeNow }
        )
        try {
            var fallbackCount = 0
            repeat(2) { idx ->
                // Wait for each failure to finish before submitting the next request.
                // A fixed delay can race the Dispatchers.Default worker and let the
                // conflated mailbox replace the first request before it is processed.
                val fallbackCompleted = CompletableDeferred<Unit>()
                val accepted = orch.requestConfigure(
                    configKey = "dac|96000|$idx",
                    isSwitchOnActive = false,
                    onExecute = { _, _ -> false },
                    onFallback = {
                        fallbackCount++
                        fallbackCompleted.complete(Unit)
                    }
                )
                assertTrue("Configure request $idx should be accepted", accepted)
                withTimeout(1_000L) { fallbackCompleted.await() }
                withTimeout(1_000L) {
                    while (orch.snapshot.value.consecutiveFailures < idx + 1) {
                        delay(1L)
                    }
                }
            }
            assertEquals(2, fallbackCount)
            assertEquals(OutputPipelineState.FALLBACK, orch.snapshot.value.state)
            assertTrue(orch.isCircuitBreakerOpen())

            orch.resetCircuitBreaker()
            assertFalse(orch.isCircuitBreakerOpen())
        } finally {
            orch.shutdown()
        }
    }

    @Test
    fun pcmConverterUpmixesMonoToStereoWithoutError() {
        val srcFmt = PcmFormat(44_100, 1, PcmSampleFormat.PCM_16)
        val dstFmt = PcmFormat(44_100, 2, PcmSampleFormat.PCM_24_PACKED)
        val srcBlock = AudioBlock(PcmBuffer(256, direct = false), srcFmt)
        val dstBlock = AudioBlock(PcmBuffer(512, direct = false), dstFmt)

        val sBuf = srcBlock.buffer.byteBuffer.order(ByteOrder.LITTLE_ENDIAN)
        sBuf.clear()
        sBuf.putShort(16384.toShort())
        sBuf.putShort((-16384).toShort())
        srcBlock.setValidFrames(2)

        val outFrames = PcmConverter.convertBlock(srcBlock, dstBlock, applyTpdfDither = false)
        assertEquals(2, outFrames)
        assertEquals(2 * 2 * 3, dstBlock.validByteCount)
    }

    @Test
    fun terminalReleaseBlocksStaleConfigureUntilAllowNewSession() = runBlocking {
        val orch = AudioPlaybackOrchestrator(
            scope = this,
            controlDispatcher = Dispatchers.Default,
            coalesceDelayMs = 0L
        )
        try {
            val releaseCompleted = CompletableDeferred<Unit>()
            orch.requestRelease(
                reason = "DAC detached",
                targetState = OutputPipelineState.IDLE,
                terminal = true
            ) { releaseCompleted.complete(Unit) }
            val acceptedWhileBlocked = orch.requestConfigure(
                configKey = "dac|48000|24",
                isSwitchOnActive = false,
                onExecute = { _, _ -> true },
                onFallback = {}
            )
            assertFalse("Stale configure must be rejected after terminal disconnect release", acceptedWhileBlocked)
            // allowNewSession is defined for use after the release has completed. Await the
            // callback and final state instead of racing the asynchronous release worker.
            withTimeout(1_000L) { releaseCompleted.await() }
            withTimeout(1_000L) {
                while (orch.snapshot.value.state != OutputPipelineState.IDLE ||
                    orch.snapshot.value.lastReason != "DAC detached") {
                    delay(1L)
                }
            }
            orch.allowNewSession()
            var acceptedAfterAllow = false
            withTimeout(1_000L) {
                while (!acceptedAfterAllow) {
                    acceptedAfterAllow = orch.requestConfigure(
                        configKey = "dac|48000|24",
                        isSwitchOnActive = false,
                        onExecute = { _, _ -> true },
                        onFallback = {}
                    )
                    if (!acceptedAfterAllow) delay(1L)
                }
            }
            assertTrue(acceptedAfterAllow)
        } finally {
            orch.shutdown().join()
        }
    }
}
