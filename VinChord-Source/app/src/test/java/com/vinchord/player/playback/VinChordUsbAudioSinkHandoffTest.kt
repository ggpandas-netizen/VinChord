package com.vinchord.player.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.usb.UsbOutputStatus
import com.vinchord.player.audio.usb.UsbTeardownResult
import com.vinchord.player.audio.usb.UsbWriteResult
import java.lang.reflect.Proxy
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Dedicated Build 76 regression tests for [VinChordUsbAudioSink] driver-handoff lifecycle,
 * playback-thread delegate ownership, token guards, and terminal output-loss isolation.
 */
@OptIn(UnstableApi::class)
class VinChordUsbAudioSinkHandoffTest {

    private class RecordingDelegateSink {
        var playCalls = 0
        var pauseCalls = 0
        var flushCalls = 0
        var resetCalls = 0
        var handleBufferCalls = 0
        var failHandleBuffer = false
        val callThreads = ArrayList<String>()

        val proxy: AudioSink = Proxy.newProxyInstance(
            AudioSink::class.java.classLoader,
            arrayOf(AudioSink::class.java)
        ) { _, method, _ ->
            callThreads.add("${method.name}@${Thread.currentThread().name}")
            when (method.name) {
                "play" -> { playCalls++; null }
                "pause" -> { pauseCalls++; null }
                "flush" -> { flushCalls++; null }
                "reset" -> { resetCalls++; null }
                "handleBuffer" -> {
                    handleBufferCalls++
                    if (failHandleBuffer) {
                        throw AudioSink.WriteException(1, Format.Builder().build(), false)
                    }
                    true
                }
                else -> when (method.returnType) {
                    java.lang.Boolean.TYPE -> false
                    java.lang.Integer.TYPE -> 0
                    java.lang.Long.TYPE -> AudioSink.CURRENT_POSITION_NOT_SET
                    java.lang.Float.TYPE -> 0f
                    else -> null
                }
            }
        } as AudioSink
    }

    private class FakeTransport : UsbTransportBridge {
        var active = true
        var pausedValue = false
        var terminal = UsbOutputStatus.USB_OUTPUT_READY
        var usbWrites = 0
        override fun isActive(): Boolean = active
        override fun getTerminalStatus(): UsbOutputStatus = terminal
        override fun getFreeBytes(): Long = 64L * 1024L
        override fun getConsumedFrames(): Long = 4800L
        override fun getQueuedBytes(): Long = 0L
        override fun setPaused(paused: Boolean) { this.pausedValue = paused }
        override fun flush() {}
        override fun writePcmOffsetTyped(buffer: ByteBuffer, offset: Int, length: Int, generationId: Long): UsbWriteResult {
            usbWrites++
            return UsbWriteResult.Accepted(length)
        }
    }

    private fun makePcmBuffer(bytes: Int = 512): ByteBuffer =
        ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN)

    private fun configureAndEngageDirectUsb(sink: VinChordUsbAudioSink, transport: FakeTransport) {
        val fmt = Format.Builder()
            .setSampleRate(48_000)
            .setChannelCount(2)
            .setPcmEncoding(C.ENCODING_PCM_32BIT)
            .build()
        sink.configure(AudioSink.AudioSinkConfig.Builder(fmt).build())
        sink.setDirectUsbTarget(PcmFormat(48_000, 2, PcmSampleFormat.PCM_32), allowResample = false, generationId = 1L)
        sink.play()
        assertTrue(sink.handleBuffer(makePcmBuffer(), 0L, 1))
        assertTrue(sink.isDirectUsbEngaged())
        assertTrue(sink.isDelegatePausedForDirect())
        assertEquals(1, transport.usbWrites)
    }

    @Test
    fun activeDirectUsbToAndroidHandoffResumesDelegateOnceOnPlaybackThreadAndNeverFromControlThread() {
        val delegate = RecordingDelegateSink()
        val transport = FakeTransport()
        val sink = VinChordUsbAudioSink(delegate.proxy, isBitPerfectBypass = { true }, transport = transport)
        configureAndEngageDirectUsb(sink, transport)
        val initialPlayCalls = delegate.playCalls
        val initialFlushCalls = delegate.flushCalls

        // Phase 1-4 simulated on USB-control thread: ZERO delegate calls allowed!
        val controlThread = Thread({
            assertTrue(sink.beginDriverHandoff(1L))
            transport.active = false
            sink.setDirectUsbTarget(null)
            // setReconfiguring(false) MUST NOT clear driverHandoffHold
            sink.setReconfiguring(false)
        }, "vinchord-usb-ctl")
        controlThread.start()
        controlThread.join()

        assertTrue(sink.isDriverHandoffHeld())
        assertTrue(sink.isDelegatePausedForDirect())
        assertEquals(initialPlayCalls, delegate.playCalls)
        assertEquals(initialFlushCalls, delegate.flushCalls)
        assertFalse(delegate.callThreads.any { it.contains("vinchord-usb-ctl") })

        // During handoff hold, handleBuffer MUST reject without leaking to delegate
        assertFalse(sink.handleBuffer(makePcmBuffer(), 10_000L, 1))
        assertEquals(0, delegate.handleBufferCalls)

        // Phase 5: Playback-thread flush acknowledges handoff token
        var observedToken = 0L
        sink.setOnHandoffFlushObserved { observedToken = it }
        sink.flush()
        assertEquals(1L, observedToken)
        assertEquals(initialFlushCalls + 1, delegate.flushCalls)

        // Phase 6: Complete handoff -> first post-handoff buffer resumes delegate EXACTLY ONCE
        assertTrue(sink.completeDriverHandoff(1L))
        assertFalse(sink.isDriverHandoffHeld())

        assertTrue(sink.handleBuffer(makePcmBuffer(), 20_000L, 1))
        assertEquals(initialPlayCalls + 1, delegate.playCalls)
        assertEquals(1, delegate.handleBufferCalls)
        assertFalse(sink.isDelegatePausedForDirect())

        // Second post-handoff buffer does NOT call super.play() again
        assertTrue(sink.handleBuffer(makePcmBuffer(), 30_000L, 1))
        assertEquals(initialPlayCalls + 1, delegate.playCalls)
        assertEquals(2, delegate.handleBufferCalls)
    }

    @Test
    fun pausedDirectUsbToAndroidRemainsSilentUntilIntentionalPlay() {
        val delegate = RecordingDelegateSink()
        val transport = FakeTransport()
        val sink = VinChordUsbAudioSink(delegate.proxy, isBitPerfectBypass = { true }, transport = transport)
        configureAndEngageDirectUsb(sink, transport)

        // User pauses before switching driver
        sink.pause()
        val playsAfterPause = delegate.playCalls

        assertTrue(sink.beginDriverHandoff(1L))
        transport.active = false
        sink.setDirectUsbTarget(null)
        sink.flush()
        assertTrue(sink.completeDriverHandoff(1L))

        // Even if a buffer arrives while paused, delegate MUST NOT call super.play()
        assertTrue(sink.handleBuffer(makePcmBuffer(), 20_000L, 1))
        assertEquals(playsAfterPause, delegate.playCalls)

        // Intentional Play later resumes delegate cleanly
        sink.play()
        assertEquals(playsAfterPause + 1, delegate.playCalls)
        assertFalse(sink.isDelegatePausedForDirect())
    }

    @Test
    fun pauseAndPlayDuringHandoffRespectLatestIntentWithoutLeakingAudio() {
        val delegate = RecordingDelegateSink()
        val transport = FakeTransport()
        val sink = VinChordUsbAudioSink(delegate.proxy, isBitPerfectBypass = { true }, transport = transport)
        configureAndEngageDirectUsb(sink, transport)
        val playsBefore = delegate.playCalls

        assertTrue(sink.beginDriverHandoff(1L))
        // User pauses during handoff -> sinkPlaying becomes false
        sink.pause()
        assertFalse(sink.isSinkPlaying())
        assertTrue(transport.pausedValue)

        // User presses Play again during handoff -> sinkPlaying becomes true, but delegate & USB stay paused during hold
        sink.play()
        assertTrue(sink.isSinkPlaying())
        assertTrue(transport.pausedValue)
        assertEquals(playsBefore, delegate.playCalls)

        // User pauses once more before completion -> completes silently
        sink.pause()
        transport.active = false
        sink.setDirectUsbTarget(null)
        assertTrue(sink.completeDriverHandoff(1L))
        assertTrue(sink.handleBuffer(makePcmBuffer(), 40_000L, 1))
        assertEquals(playsBefore, delegate.playCalls)
    }

    @Test
    fun staleTokenAndStaleConfigureCannotClearNewerHandoffOrTerminalOutputLoss() {
        val delegate = RecordingDelegateSink()
        val transport = FakeTransport()
        val sink = VinChordUsbAudioSink(delegate.proxy, isBitPerfectBypass = { true }, transport = transport)
        configureAndEngageDirectUsb(sink, transport)

        assertTrue(sink.beginDriverHandoff(1L))
        assertTrue(sink.beginDriverHandoff(2L))
        // Stale token 1 cannot complete or fail token 2
        assertFalse(sink.completeDriverHandoff(1L))
        assertFalse(sink.failDriverHandoff(1L, "stale"))
        assertTrue(sink.isDriverHandoffHeld())
        assertEquals(2L, sink.currentHandoffToken())

        // Stale configure finally { setReconfiguring(false) } cannot clear handoff
        sink.setReconfiguring(false)
        assertTrue(sink.isDriverHandoffHeld())

        // Physical DAC disconnect during handoff triggers terminal outputLossHold which handoff completion CANNOT clear
        assertTrue(sink.markOutputLost(UsbOutputStatus.DEVICE_REMOVED_CONFIRMED))
        assertFalse(sink.completeDriverHandoff(2L))
        assertTrue(sink.isDisconnectHeld())
        assertFalse(sink.handleBuffer(makePcmBuffer(), 50_000L, 1))
        assertEquals(0, delegate.handleBufferCalls)
    }

    @Test
    fun failedHandoffPreservesHoldAndNeverFallsBackToSpeaker() {
        val delegate = RecordingDelegateSink()
        val transport = FakeTransport()
        val sink = VinChordUsbAudioSink(delegate.proxy, isBitPerfectBypass = { true }, transport = transport)
        configureAndEngageDirectUsb(sink, transport)

        assertTrue(sink.beginDriverHandoff(1L))
        // Simulate stale AudioDeviceInfo combined with native rebind failure
        val failedTeardown = UsbTeardownResult(
            kernelRebindAcceptable = false,
            streamReleaseOk = false,
            streamReleaseErrno = 22
        )
        assertFalse(failedTeardown.kernelRebindAcceptable)
        assertTrue(sink.failDriverHandoff(1L, "Native kernel rebind failed (${failedTeardown.summary()})"))
        assertTrue(sink.isDriverHandoffHeld())
        assertEquals(DriverHandoffPhase.FAILED, sink.currentHandoffPhase())
        assertFalse(sink.handleBuffer(makePcmBuffer(), 60_000L, 1))
        assertEquals(0, delegate.handleBufferCalls)
    }

    @Test
    fun freshDelegateWriteFailurePropagatesCleanlyAfterHandoff() {
        val delegate = RecordingDelegateSink()
        val transport = FakeTransport()
        val sink = VinChordUsbAudioSink(delegate.proxy, isBitPerfectBypass = { true }, transport = transport)
        configureAndEngageDirectUsb(sink, transport)

        assertTrue(sink.beginDriverHandoff(1L))
        transport.active = false
        sink.setDirectUsbTarget(null)
        assertTrue(sink.completeDriverHandoff(1L))

        delegate.failHandleBuffer = true
        var threw = false
        try {
            sink.handleBuffer(makePcmBuffer(), 70_000L, 1)
        } catch (_: AudioSink.WriteException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun serviceDestructionResetNeverResumesDelegate() {
        val delegate = RecordingDelegateSink()
        val transport = FakeTransport()
        val sink = VinChordUsbAudioSink(delegate.proxy, isBitPerfectBypass = { true }, transport = transport)
        configureAndEngageDirectUsb(sink, transport)
        val playsBefore = delegate.playCalls

        transport.active = false
        sink.setDirectUsbTarget(null)
        sink.reset()
        assertEquals(playsBefore, delegate.playCalls)
        assertFalse(sink.isSinkPlaying())
    }
}
