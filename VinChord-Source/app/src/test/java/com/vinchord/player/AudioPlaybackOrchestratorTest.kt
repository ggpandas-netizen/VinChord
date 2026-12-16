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
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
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
            val executedKeys = mutableListOf<String>()

            orch.requestConfigure(
                configKey = "dac|44100|24",
                isSwitchOnActive = false,
                onExecute = { _, _ ->
                    delay(60L) // Simulate active native USB configure/teardown
                    firstCompletedWithoutCancel.set(true)
                    executedKeys.add("dac|44100|24")
                    true
                },
                onFallback = {}
            )
            delay(15L) // First transition is now actively running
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
                orch.requestConfigure(
                    configKey = "dac|96000|$idx",
                    isSwitchOnActive = false,
                    onExecute = { _, _ -> false },
                    onFallback = { fallbackCount++ }
                )
                delay(50L)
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
            orch.requestRelease(reason = "DAC detached", targetState = OutputPipelineState.IDLE, terminal = true) {}
            val acceptedWhileBlocked = orch.requestConfigure(
                configKey = "dac|48000|24",
                isSwitchOnActive = false,
                onExecute = { _, _ -> true },
                onFallback = {}
            )
            assertFalse("Stale configure must be rejected after terminal disconnect release", acceptedWhileBlocked)
            orch.allowNewSession()
            val acceptedAfterAllow = orch.requestConfigure(
                configKey = "dac|48000|24",
                isSwitchOnActive = false,
                onExecute = { _, _ -> true },
                onFallback = {}
            )
            assertTrue(acceptedAfterAllow)
        } finally {
            orch.shutdown().join()
        }
    }
}
