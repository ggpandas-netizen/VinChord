package com.vinchord.player.playback

import androidx.media3.common.C
import androidx.media3.common.Format
import java.lang.reflect.Proxy
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import com.vinchord.player.audio.pcm.PcmFormat
import com.vinchord.player.audio.pcm.PcmSampleFormat
import com.vinchord.player.audio.usb.UsbOutputStatus
import com.vinchord.player.audio.usb.UsbWriteResult
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Focused Build 69 tests for [BoundedPendingAudioQueue] and [VinChordUsbAudioSink] covering Tests A–F:
 * - Test A: Reproduces and closes the Build 68 retained direct-buffer capacity gap on partial consumption
 * - Test B: Exact logical & storage boundaries (including 6-byte 24-bit packed stereo frame alignment)
 * - Test C: Deterministic sink-level integration test for partial direct-write, retry, and FIFO order
 * - Test D: EOS deferred drain, staging, promotion, idempotency, and FIFO delivery within both bounds
 * - Test E: Full lifecycle logical + storage accounting returning to 0 on clear/reset/output-loss/release
 * - Test F: Concurrent enqueue/drain/reset stress test across production call paths
 */
@OptIn(UnstableApi::class)
class BoundedPendingAudioQueueTest {

    private val frameBytes = 8 // 2ch x 32-bit PCM (8 bytes/frame)
    private val genId = 42L

    private fun makePatternBuffer(sizeBytes: Int, seed: Int): ByteBuffer {
        val buf = ByteBuffer.allocateDirect(sizeBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until sizeBytes) {
            buf.put(((seed + i) and 0xFF).toByte())
        }
        buf.flip()
        return buf
    }

    private fun drainAllBytes(queue: BoundedPendingAudioQueue, activeGen: Long = genId): ByteArray {
        val out = ArrayList<Byte>()
        queue.drainWith(activeGen) { buf, off, len, _ ->
            val dup = buf.duplicate()
            dup.position(off)
            dup.limit(off + len)
            val tmp = ByteArray(len)
            dup.get(tmp)
            for (b in tmp) out.add(b)
            UsbWriteResult.Accepted(len)
        }
        return out.toByteArray()
    }

    @Test
    fun testA_reproducesAndClosesRetainedCapacityGapOnPartialConsumption() {
        val queue = BoundedPendingAudioQueue()
        val limit = BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES // 512 KiB
        val partialConsume = 504 * 1024 // Leaves 8 KiB logical remaining from slice 1
        val remainder1 = limit - partialConsume // 8 KiB

        // 1. Enqueue full 512 KiB slice
        val slice1 = makePatternBuffer(limit, 10)
        assertTrue(queue.enqueueNormalPcm(slice1, 0, limit, frameBytes, genId))
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())

        // 2. Partially consume 504 KiB from slice 1
        val consumed1 = ArrayList<Byte>(partialConsume)
        var didPartial = false
        queue.drainWith(genId) { buf, off, len, _ ->
            if (!didPartial) {
                didPartial = true
                val take = minOf(len, partialConsume)
                val dup = buf.duplicate()
                dup.position(off)
                dup.limit(off + take)
                val tmp = ByteArray(take)
                dup.get(tmp)
                for (b in tmp) consumed1.add(b)
                UsbWriteResult.Accepted(take)
            } else {
                UsbWriteResult.Accepted(0)
            }
        }
        assertEquals(remainder1, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())

        // 3. Admit 504 KiB second slice using newly freed logical budget.
        // In Build 68, this allocated a second 504 KiB direct buffer (~1,016 KiB total retained).
        // In Build 69, it wraps into the SAME 512 KiB circular arena -> storage remains strictly 512 KiB!
        val slice2 = makePatternBuffer(partialConsume, 77)
        assertTrue(queue.enqueueNormalPcm(slice2, 0, partialConsume, frameBytes, genId))
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())
        assertTrue(queue.currentAllocatedStorageBytes() <= BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES)

        // 4. Drain remaining 512 KiB (8 KiB remainder of slice 1 + wrapped 504 KiB of slice 2)
        val drainedRest = drainAllBytes(queue)
        assertEquals(0, queue.currentPendingByteCount())
        assertEquals(limit, drainedRest.size)

        // Verify byte-for-byte FIFO integrity across the ring wrap boundary
        val expectedTail1 = ByteArray(remainder1)
        slice1.duplicate().apply { position(partialConsume); limit(limit); get(expectedTail1) }
        val expectedSlice2 = ByteArray(partialConsume)
        slice2.duplicate().apply { position(0); limit(partialConsume); get(expectedSlice2) }

        assertArrayEquals(expectedTail1, drainedRest.copyOfRange(0, remainder1))
        assertArrayEquals(expectedSlice2, drainedRest.copyOfRange(remainder1, limit))
    }

    @Test
    fun testB_exactLogicalAndStorageBoundariesIncluding24BitPackedFrames() {
        val queue = BoundedPendingAudioQueue()
        val limit = BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES // 512 KiB
        val half = limit / 2
        val buf1 = makePatternBuffer(half, 1)
        val buf2 = makePatternBuffer(half, 2)
        val oneFrameBuf = makePatternBuffer(frameBytes, 3)

        assertTrue(queue.enqueueNormalPcm(buf1, 0, half, frameBytes, genId))
        assertTrue(queue.enqueueNormalPcm(buf2, 0, half, frameBytes, genId))
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())

        // +1 complete PCM frame beyond 512 KiB MUST be rejected without consuming caller buffer
        val posBefore = oneFrameBuf.position()
        assertFalse(queue.enqueueNormalPcm(oneFrameBuf, 0, frameBytes, frameBytes, genId))
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())
        assertEquals(posBefore, oneFrameBuf.position())

        // Drain exactly 1 frame, then verify previously rejected frame is accepted
        var drainedOne = false
        queue.drainWith(genId) { _, _, _, _ ->
            if (!drainedOne) {
                drainedOne = true
                UsbWriteResult.Accepted(frameBytes)
            } else {
                UsbWriteResult.Accepted(0)
            }
        }
        assertEquals(limit - frameBytes, queue.currentPendingByteCount())
        assertTrue(queue.enqueueNormalPcm(oneFrameBuf, 0, frameBytes, frameBytes, genId))
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())

        // Verify 6-byte 24-bit packed stereo frame alignment at wrap boundary (524,286 B max aligned <= 512 KiB)
        queue.clear(resetEosState = true, releaseStorage = true)
        assertEquals(0, queue.currentAllocatedStorageBytes())
        val packed24Frame = 6
        val maxPacked24 = (limit / packed24Frame) * packed24Frame // 524,286
        assertTrue(queue.enqueueNormalPcm(makePatternBuffer(maxPacked24, 9), 0, maxPacked24, packed24Frame, genId))
        assertEquals(maxPacked24, queue.currentPendingByteCount())
        assertFalse(queue.enqueueNormalPcm(makePatternBuffer(packed24Frame, 10), 0, packed24Frame, packed24Frame, genId))
        assertEquals(limit, queue.currentAllocatedStorageBytes())
    }

    @Test
    fun testC_sinkIntegrationPartialDirectWriteRetryAndFifoOrder() {
        // Deterministic sink-level integration test using narrow UsbTransportBridge seam (NOT physical USB)
        val receivedBytes = ArrayList<Byte>()
        val fakeTransport = object : UsbTransportBridge {
            var active = true
            var freeBytesValue = 64L * 1024L
            var queuedBytesValue = 0L
            var callCount = 0

            override fun isActive(): Boolean = active
            override fun getTerminalStatus(): UsbOutputStatus = UsbOutputStatus.USB_OUTPUT_READY
            override fun getFreeBytes(): Long = freeBytesValue
            override fun getConsumedFrames(): Long = 0L
            override fun getQueuedBytes(): Long = queuedBytesValue
            override fun setPaused(paused: Boolean) {}
            override fun flush() { queuedBytesValue = 0L }
            override fun writePcmOffsetTyped(buffer: ByteBuffer, offset: Int, length: Int, generationId: Long): UsbWriteResult {
                callCount++
                // First call simulates partial unaligned native write (103 B -> sink must align to 96 B for 8 B/frame)
                val rawAccepted = if (callCount == 1) minOf(length, 103) else length
                val alignedAccepted = (rawAccepted / 8) * 8
                val dup = buffer.duplicate()
                dup.position(offset)
                dup.limit(offset + alignedAccepted)
                val tmp = ByteArray(alignedAccepted)
                dup.get(tmp)
                for (b in tmp) receivedBytes.add(b)
                return UsbWriteResult.Accepted(rawAccepted)
            }
        }

        val sink = VinChordUsbAudioSink(
            delegate = createNoOpAudioSink(),
            isBitPerfectBypass = { true },
            transport = fakeTransport
        )
        val targetFmt = PcmFormat(48_000, 2, PcmSampleFormat.PCM_32)
        sink.configure(
            AudioSink.AudioSinkConfig.Builder(
                Format.Builder()
                    .setSampleRate(48_000)
                    .setChannelCount(2)
                    .setPcmEncoding(C.ENCODING_PCM_32BIT)
                    .build()
            ).build()
        )
        sink.setDirectUsbTarget(targetFmt, allowResample = false, generationId = 100L)

        // Feed 1,024 bytes (128 frames of 32-bit stereo)
        val payload = makePatternBuffer(1024, 33)
        val expected = ByteArray(1024)
        payload.duplicate().get(expected)

        assertTrue(sink.handleBuffer(payload, 0L, 1))
        // 96 bytes accepted directly; 928 bytes retained in BoundedPendingAudioQueue circular arena
        assertEquals(928, sink.currentPendingByteCount())
        assertEquals(BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES, sink.currentPendingStorageCapacityBytes())

        // Play to EOS -> drains remaining 928 bytes in FIFO order and completes
        sink.playToEndOfStream()
        assertEquals(0, sink.currentPendingByteCount())
        assertTrue(sink.isEnded())
        assertArrayEquals(expected, receivedBytes.toByteArray())

        // Reset releases queue-owned direct storage back to 0
        sink.reset()
        assertEquals(0, sink.currentPendingStorageCapacityBytes())
    }

    @Test
    fun testD_eosStagingDeferredDrainAndPromotionWithinBothBounds() {
        val queue = BoundedPendingAudioQueue()
        val limit = BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES
        val tailBytes = 2048

        assertTrue(queue.enqueueNormalPcm(makePatternBuffer(limit / 2, 1), 0, limit / 2, frameBytes, genId))
        assertTrue(queue.enqueueNormalPcm(makePatternBuffer(limit / 2, 2), 0, limit / 2, frameBytes, genId))
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())

        var drainCount = 0
        val tailBuf = makePatternBuffer(tailBytes, 99)
        val provider: () -> BoundedPendingAudioQueue.EosTailSource = {
            drainCount++
            BoundedPendingAudioQueue.EosTailSource(tailBuf, 0, tailBytes, frameBytes)
        }

        // Repeated EOS requests while queue is full at 512 KiB MUST defer drain
        repeat(4) { queue.requestEndOfStream(genId, tailBytes, provider) }
        assertEquals(0, drainCount)
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())
        assertFalse(queue.isDirectEnded())

        // Free exactly tailBytes -> deferred drain runs ONCE into the SAME 512 KiB arena
        var calls = 0
        queue.drainWith(genId) { _, _, _, _ ->
            calls++
            if (calls == 1) UsbWriteResult.Accepted(tailBytes) else UsbWriteResult.Accepted(0)
        }
        assertEquals(1, drainCount)
        assertEquals(limit, queue.currentPendingByteCount())
        assertEquals(limit, queue.currentAllocatedStorageBytes())

        // Drain rest -> delivers remaining PCM followed strictly by EOS tail
        val rest = drainAllBytes(queue)
        assertEquals(limit, rest.size)
        assertEquals(0, queue.currentPendingByteCount())
        assertTrue(queue.isDirectEnded())
        assertEquals(99.toByte(), rest[limit - tailBytes])

        // Post-completion repeated EOS remains idempotent
        queue.requestEndOfStream(genId, tailBytes, provider)
        assertEquals(1, drainCount)
    }

    @Test
    fun testE_lifecycleAndStorageAccountingReturnsToZero() {
        val queue = BoundedPendingAudioQueue()
        assertEquals(0, queue.currentPendingByteCount())
        assertEquals(0, queue.currentAllocatedStorageBytes())

        // Enqueue + partial dequeue + stale-generation discard
        assertTrue(queue.enqueueNormalPcm(makePatternBuffer(4096, 1), 0, 4096, frameBytes, genId))
        assertEquals(4096, queue.currentPendingByteCount())
        assertEquals(BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES, queue.currentAllocatedStorageBytes())

        var first = true
        queue.drainWith(genId) { _, _, _, _ ->
            if (first) { first = false; UsbWriteResult.Accepted(1024) } else UsbWriteResult.Accepted(0)
        }
        assertEquals(3072, queue.currentPendingByteCount())

        // Stale generation discards remaining logical bytes cleanly to 0
        queue.drainWith(activeGenerationId = genId + 1) { _, _, _, _ -> UsbWriteResult.Accepted(0) }
        assertEquals(0, queue.currentPendingByteCount())

        // Stage EOS tail, then promote once without double-counting
        assertTrue(queue.enqueueNormalPcm(makePatternBuffer(2048, 2), 0, 2048, frameBytes, genId + 1))
        assertTrue(queue.stageEosTail(makePatternBuffer(512, 3), 0, 512, frameBytes, genId + 1, promoteImmediately = false))
        assertEquals(2560, queue.currentPendingByteCount())
        assertTrue(queue.tryPromoteStagedEosTail(genId + 1))
        assertEquals(2560, queue.currentPendingByteCount())

        // Output-loss / reset / release clears BOTH logical bytes AND allocated storage to 0
        queue.clear(resetEosState = true, releaseStorage = true)
        assertEquals(0, queue.currentPendingByteCount())
        assertEquals(0, queue.currentAllocatedStorageBytes())
        assertEquals(0, queue.currentSliceCount())
        assertFalse(queue.hasStagedEosTail())
        assertFalse(queue.isDirectEnded())
    }

    @Test
    fun testF_concurrentEnqueueDrainAndResetPreservesInvariants() {
        val queue = BoundedPendingAudioQueue()
        val error = AtomicReference<Throwable?>(null)
        val latch = CountDownLatch(3)

        val producer = Thread {
            try {
                val chunk = makePatternBuffer(16 * 1024, 5)
                repeat(400) {
                    queue.enqueueNormalPcm(chunk, 0, 16 * 1024, frameBytes, genId)
                    assertTrue(queue.currentPendingByteCount() <= BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES)
                    assertTrue(queue.currentAllocatedStorageBytes() <= BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES)
                }
            } catch (t: Throwable) {
                error.compareAndSet(null, t)
            } finally {
                latch.countDown()
            }
        }

        val consumer = Thread {
            try {
                repeat(400) {
                    queue.drainWith(genId) { _, _, len, _ ->
                        UsbWriteResult.Accepted(minOf(len, 4096))
                    }
                    assertTrue(queue.currentPendingByteCount() >= 0)
                    assertTrue(queue.currentAllocatedStorageBytes() <= BoundedPendingAudioQueue.MAX_PENDING_QUEUE_BYTES)
                }
            } catch (t: Throwable) {
                error.compareAndSet(null, t)
            } finally {
                latch.countDown()
            }
        }

        val resetter = Thread {
            try {
                repeat(40) {
                    Thread.sleep(1)
                    queue.clear(resetEosState = true, releaseStorage = (it % 2 == 0))
                }
            } catch (t: Throwable) {
                error.compareAndSet(null, t)
            } finally {
                latch.countDown()
            }
        }

        producer.start()
        consumer.start()
        resetter.start()
        assertTrue(latch.await(15, TimeUnit.SECONDS))
        assertNull("Concurrent access raised error: ${error.get()}", error.get())

        queue.clear(resetEosState = true, releaseStorage = true)
        assertEquals(0, queue.currentPendingByteCount())
        assertEquals(0, queue.currentAllocatedStorageBytes())
    }

    /** Version-safe no-op Media3 AudioSink proxy for deterministic JVM integration testing. */
    private fun createNoOpAudioSink(): AudioSink {
        return Proxy.newProxyInstance(
            AudioSink::class.java.classLoader,
            arrayOf(AudioSink::class.java)
        ) { _, method, _ ->
            when (method.returnType) {
                java.lang.Boolean.TYPE -> false
                java.lang.Integer.TYPE -> 0
                java.lang.Long.TYPE -> AudioSink.CURRENT_POSITION_NOT_SET
                java.lang.Float.TYPE -> 0f
                else -> null
            }
        } as AudioSink
    }
}
