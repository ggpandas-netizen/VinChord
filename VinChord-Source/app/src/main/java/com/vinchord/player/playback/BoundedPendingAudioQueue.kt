package com.vinchord.player.playback

import com.vinchord.player.audio.usb.UsbOutputStatus
import com.vinchord.player.audio.usb.UsbWriteResult
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Authoritative, thread-safe, strictly bounded FIFO queue for Direct USB pending PCM slices
 * and the optional FIR resampler EOS tail (Build 69 — Single 512 KiB Circular Direct Ring Arena).
 *
 * Storage & Memory Guarantees (independently measured and enforced under [lock]):
 * 1. **Logical pending-data bound:** `totalPendingBytes <= maxPendingBytes` (512 KiB) across ALL
 *    undelivered normal PCM, partial-write remainders, and staged/queued EOS bytes combined.
 * 2. **Queue-owned storage capacity bound:** ALL retained pending PCM and EOS bytes live inside a
 *    SINGLE lazily-allocated direct [ByteBuffer] circular ring arena of exact capacity
 *    `maxPendingBytes` (512 KiB). Partially consuming a slice immediately frees its ring bytes for
 *    subsequent wrapped writes inside the SAME arena — zero per-slice `allocateDirect`, zero
 *    retained old parent buffers, and zero temporary compaction buffers.
 *    - Idle / after `clear(releaseStorage = true)`: `currentAllocatedStorageBytes() == 0`.
 *    - Active: `currentAllocatedStorageBytes() == maxPendingBytes` (512 KiB exact, NEVER higher).
 * 3. **Frame-aligned wrap boundary:** `ringWrapBoundary = (maxPendingBytes / frameBytes) * frameBytes`
 *    guarantees no PCM frame (including 6-byte 24-bit packed stereo) ever straddles the ring wrap.
 * 4. **Slice-count bound:** `pendingQueue.size <= 4` (`3` normal PCM + `1` reserved EOS tail slot).
 * 5. **Lossless, FIFO, idempotent EOS:** If EOS arrives when `totalPendingBytes + estimatedMaxTailBytes`
 *    exceeds `ringWrapBoundary`, resampler drain is deferred until draining pending PCM frees enough
 *    ring space, then drained ONCE directly into the same 512 KiB arena.
 */
internal class BoundedPendingAudioQueue(
    val maxTotalSlices: Int = MAX_TOTAL_PENDING_SLICES,
    val maxNormalPcmSlices: Int = MAX_NORMAL_PCM_SLICES,
    val maxPendingBytes: Int = MAX_PENDING_QUEUE_BYTES
) {

    /**
     * Lightweight descriptor for a frame-aligned byte span inside the single circular ring [arena].
     * Owns zero [ByteBuffer] references.
     */
    internal class SliceMeta(
        var ringOffset: Int,
        var retainedBytes: Int,
        val frameBytes: Int,
        val generationId: Long,
        val isEosTail: Boolean
    )

    /**
     * Non-owning descriptor returned by a deferred EOS resampler drain provider so the queue can
     * copy the tail bytes directly into its bounded circular [arena] without allocating a separate
     * direct buffer.
     */
    data class EosTailSource(
        val buffer: ByteBuffer,
        val alignedOffset: Int,
        val alignedLimit: Int,
        val frameBytes: Int
    ) {
        val byteLength: Int get() = (alignedLimit - alignedOffset).coerceAtLeast(0)
    }

    sealed class DrainOutcome {
        object DrainedOrWaiting : DrainOutcome()
        data class Failed(val status: UsbOutputStatus, val wasEosTail: Boolean) : DrainOutcome()
    }

    private val lock = Any()

    // Single queue-owned direct-buffer circular ring arena (0 B when idle/released, maxPendingBytes when active).
    private var arena: ByteBuffer? = null
    private var ringWrapBoundary: Int = maxPendingBytes
    private var ringWritePos: Int = 0
    private var activeFrameBytes: Int = 0

    private val pendingQueue = ArrayDeque<SliceMeta>(maxTotalSlices)
    private var stagedEosTail: SliceMeta? = null
    private var totalPendingBytes: Int = 0

    // Deferred-drain EOS state (prevents draining resampler into an over-budget tail)
    private var eosRequested: Boolean = false
    private var eosTailDrained: Boolean = false
    private var deferredEosGenerationId: Long = 0L
    private var deferredEosMaxTailBytes: Int = 0
    private var deferredEosDrainProvider: (() -> EosTailSource?)? = null
    private var eosFailureReason: String? = null
    private var directEnded: Boolean = false

    fun isEmpty(): Boolean = synchronized(lock) {
        pendingQueue.isEmpty() && stagedEosTail == null
    }

    fun hasPendingOrStaged(): Boolean = synchronized(lock) {
        pendingQueue.isNotEmpty() || stagedEosTail != null || (eosRequested && !eosTailDrained)
    }

    fun queuedSliceCount(): Int = synchronized(lock) { pendingQueue.size }

    fun hasStagedEosTail(): Boolean = synchronized(lock) { stagedEosTail != null }

    fun currentSliceCount(): Int = synchronized(lock) {
        pendingQueue.size + if (stagedEosTail != null) 1 else 0
    }

    /** Undelivered logical PCM + EOS bytes currently retained in the queue (`0..maxPendingBytes`). */
    fun currentPendingByteCount(): Int = synchronized(lock) { totalPendingBytes }

    /** Actual queue-owned direct [ByteBuffer] storage capacity currently allocated (`0` or `maxPendingBytes`). */
    fun currentAllocatedStorageBytes(): Int = synchronized(lock) { arena?.capacity() ?: 0 }

    fun currentRingWrapBoundary(): Int = synchronized(lock) { ringWrapBoundary }

    fun isEosRequested(): Boolean = synchronized(lock) { eosRequested }

    fun isEosTailDrained(): Boolean = synchronized(lock) { eosTailDrained }

    fun isDirectEnded(): Boolean = synchronized(lock) { directEnded }

    fun lastEosFailureReason(): String? = synchronized(lock) { eosFailureReason }

    fun setEosFailureReason(reason: String?) = synchronized(lock) {
        eosFailureReason = reason
    }

    /**
     * Checks whether a normal PCM slice of [additionalBytes] (for [frameBytes]) can be reserved
     * without violating either the slice-count bound (`maxNormalPcmSlices`) or the frame-aligned
     * storage/logical bound (`<= maxPendingBytes`).
     */
    fun canAcceptNormalPcm(additionalBytes: Int = 0, frameBytes: Int = 1): Boolean = synchronized(lock) {
        canAcceptNormalPcmLocked(additionalBytes, frameBytes)
    }

    /**
     * Atomically checks slice & storage bounds and copies frame-aligned normal PCM into the single
     * bounded circular ring [arena]. Returns `false` (zero mutation to state, storage, or caller
     * buffer position) if capacity is unavailable.
     */
    fun enqueueNormalPcm(
        srcBuf: ByteBuffer,
        offset: Int,
        limit: Int,
        frameBytes: Int,
        generationId: Long
    ): Boolean {
        val safeFrameBytes = frameBytes.coerceAtLeast(1)
        val alignedOffset = (offset / safeFrameBytes) * safeFrameBytes
        val alignedLimit = (limit / safeFrameBytes) * safeFrameBytes
        val len = alignedLimit - alignedOffset
        if (len <= 0) return true

        synchronized(lock) {
            if (!canAcceptNormalPcmLocked(len, safeFrameBytes)) {
                return false
            }
            configureRingForFrameLocked(safeFrameBytes)
            val startOffset = writeToArenaLocked(srcBuf, alignedOffset, alignedLimit)
            val meta = SliceMeta(
                ringOffset = startOffset,
                retainedBytes = len,
                frameBytes = safeFrameBytes,
                generationId = generationId,
                isEosTail = false
            )
            pendingQueue.addLast(meta)
            totalPendingBytes += len
            directEnded = false
            eosRequested = false
            eosTailDrained = false
            deferredEosDrainProvider = null
            verifyInvariantsLocked()
            return true
        }
    }

    /**
     * Atomically stages an EOS tail into the single circular ring [arena] if storage/logical capacity
     * permits, counting its bytes exactly once, and promotes it to `pendingQueue` when a slot is open.
     * Returns `false` (zero mutation) if retaining the tail would exceed the bound.
     */
    fun stageEosTail(
        srcBuf: ByteBuffer,
        offset: Int,
        limit: Int,
        frameBytes: Int,
        generationId: Long,
        promoteImmediately: Boolean = true
    ): Boolean {
        val safeFrameBytes = frameBytes.coerceAtLeast(1)
        val alignedOffset = (offset / safeFrameBytes) * safeFrameBytes
        val alignedLimit = (limit / safeFrameBytes) * safeFrameBytes
        val len = alignedLimit - alignedOffset
        if (len <= 0) {
            synchronized(lock) {
                eosRequested = true
                eosTailDrained = true
                updateDirectEndedIfDrainedLocked()
                return true
            }
        }

        synchronized(lock) {
            if (stagedEosTail != null || hasEosTailInQueueLocked()) {
                if (promoteImmediately) tryPromoteStagedEosTailLocked(generationId)
                return true
            }
            val effectiveCap = effectiveWrapBoundaryForLocked(safeFrameBytes)
            if (totalPendingBytes.toLong() + len.toLong() > effectiveCap.toLong()) {
                return false
            }
            configureRingForFrameLocked(safeFrameBytes)
            val startOffset = writeToArenaLocked(srcBuf, alignedOffset, alignedLimit)
            stagedEosTail = SliceMeta(
                ringOffset = startOffset,
                retainedBytes = len,
                frameBytes = safeFrameBytes,
                generationId = generationId,
                isEosTail = true
            )
            totalPendingBytes += len
            eosRequested = true
            eosTailDrained = true
            if (promoteImmediately) {
                tryPromoteStagedEosTailLocked(generationId)
            }
            verifyInvariantsLocked()
            return true
        }
    }

    /**
     * Idempotent EOS entry point used by `VinChordUsbAudioSink.playToEndOfStream()`.
     * Defers invoking [drainTailProvider] whenever `totalPendingBytes + estimatedMaxTailBytes`
     * would exceed the ring arena capacity, then drains ONCE into the same arena as soon as
     * [drainWith] frees enough space.
     */
    fun requestEndOfStream(
        generationId: Long,
        estimatedMaxTailBytes: Int,
        drainTailProvider: (() -> EosTailSource?)?
    ) {
        synchronized(lock) {
            if (!eosRequested) {
                eosRequested = true
                eosFailureReason = null
                deferredEosGenerationId = generationId
                deferredEosMaxTailBytes = estimatedMaxTailBytes.coerceAtLeast(0)
                deferredEosDrainProvider = drainTailProvider
                if (drainTailProvider == null) {
                    eosTailDrained = true
                }
            }
            tryCompleteDeferredEosDrainLocked(generationId)
            tryPromoteStagedEosTailLocked(generationId)
            updateDirectEndedIfDrainedLocked()
            verifyInvariantsLocked()
        }
    }

    /**
     * Explicitly attempts to promote `stagedEosTail` into `pendingQueue` without copying or
     * double-counting. Returns `true` if promotion occurred on this call.
     */
    fun tryPromoteStagedEosTail(activeGenerationId: Long): Boolean = synchronized(lock) {
        val promoted = tryPromoteStagedEosTailLocked(activeGenerationId)
        verifyInvariantsLocked()
        promoted
    }

    /**
     * Drains pending slices strictly in FIFO order directly from the circular ring [arena] using
     * [writeFn]. Handles frame-aligned wrap boundaries seamlessly without temporary copy buffers.
     */
    fun drainWith(
        activeGenerationId: Long,
        writeFn: (buffer: ByteBuffer, offset: Int, length: Int, generationId: Long) -> UsbWriteResult
    ): DrainOutcome = synchronized(lock) {
        tryCompleteDeferredEosDrainLocked(activeGenerationId)
        tryPromoteStagedEosTailLocked(activeGenerationId)

        while (pendingQueue.isNotEmpty()) {
            val head = pendingQueue.first()
            if (head.generationId != activeGenerationId) {
                totalPendingBytes = (totalPendingBytes - head.retainedBytes).coerceAtLeast(0)
                pendingQueue.removeFirst()
                resetRingCursorsIfEmptyLocked()
                tryCompleteDeferredEosDrainLocked(activeGenerationId)
                tryPromoteStagedEosTailLocked(activeGenerationId)
                verifyInvariantsLocked()
                continue
            }
            if (head.retainedBytes <= 0) {
                pendingQueue.removeFirst()
                resetRingCursorsIfEmptyLocked()
                tryCompleteDeferredEosDrainLocked(activeGenerationId)
                tryPromoteStagedEosTailLocked(activeGenerationId)
                verifyInvariantsLocked()
                continue
            }

            val buf = arena
            if (buf == null) {
                pendingQueue.clear()
                stagedEosTail = null
                totalPendingBytes = 0
                resetRingCursorsIfEmptyLocked()
                verifyInvariantsLocked()
                break
            }

            // Frame-aligned contiguous span from head.ringOffset up to ringWrapBoundary (zero wrap copy!)
            val contiguousLen = minOf(head.retainedBytes, ringWrapBoundary - head.ringOffset)
            when (val res = writeFn(buf, head.ringOffset, contiguousLen, head.generationId)) {
                is UsbWriteResult.Accepted -> {
                    val clamped = res.bytesAccepted.coerceIn(0, contiguousLen)
                    val aligned = (clamped / head.frameBytes) * head.frameBytes
                    if (aligned <= 0) {
                        verifyInvariantsLocked()
                        return DrainOutcome.DrainedOrWaiting
                    }
                    head.ringOffset = (head.ringOffset + aligned) % ringWrapBoundary
                    head.retainedBytes -= aligned
                    totalPendingBytes = (totalPendingBytes - aligned).coerceAtLeast(0)
                    if (head.retainedBytes <= 0) {
                        pendingQueue.removeFirst()
                        resetRingCursorsIfEmptyLocked()
                    }
                    tryCompleteDeferredEosDrainLocked(activeGenerationId)
                    tryPromoteStagedEosTailLocked(activeGenerationId)
                    verifyInvariantsLocked()
                }
                is UsbWriteResult.Failed -> {
                    eosFailureReason = "USB write failed (${res.status.name}) while draining ${if (head.isEosTail) "EOS tail" else "pending PCM"}"
                    verifyInvariantsLocked()
                    return DrainOutcome.Failed(res.status, head.isEosTail)
                }
            }
        }

        // Final check in case draining the last normal PCM slice freed room for a deferred EOS tail
        tryCompleteDeferredEosDrainLocked(activeGenerationId)
        tryPromoteStagedEosTailLocked(activeGenerationId)
        if (pendingQueue.isNotEmpty() && arena != null) {
            val buf = arena!!
            while (pendingQueue.isNotEmpty()) {
                val tail = pendingQueue.first()
                if (tail.generationId != activeGenerationId || tail.retainedBytes <= 0) {
                    totalPendingBytes = (totalPendingBytes - tail.retainedBytes).coerceAtLeast(0)
                    pendingQueue.removeFirst()
                    resetRingCursorsIfEmptyLocked()
                    continue
                }
                val contiguousLen = minOf(tail.retainedBytes, ringWrapBoundary - tail.ringOffset)
                when (val res = writeFn(buf, tail.ringOffset, contiguousLen, tail.generationId)) {
                    is UsbWriteResult.Accepted -> {
                        val clamped = res.bytesAccepted.coerceIn(0, contiguousLen)
                        val aligned = (clamped / tail.frameBytes) * tail.frameBytes
                        if (aligned <= 0) break
                        tail.ringOffset = (tail.ringOffset + aligned) % ringWrapBoundary
                        tail.retainedBytes -= aligned
                        totalPendingBytes = (totalPendingBytes - aligned).coerceAtLeast(0)
                        if (tail.retainedBytes <= 0) {
                            pendingQueue.removeFirst()
                            resetRingCursorsIfEmptyLocked()
                        }
                    }
                    is UsbWriteResult.Failed -> {
                        eosFailureReason = "USB write failed (${res.status.name}) while draining EOS tail"
                        verifyInvariantsLocked()
                        return DrainOutcome.Failed(res.status, true)
                    }
                }
            }
        }

        updateDirectEndedIfDrainedLocked()
        verifyInvariantsLocked()
        DrainOutcome.DrainedOrWaiting
    }

    /**
     * Marks normal PCM direct-write acceptance (clearing any prior `directEnded`/`eosRequested` state).
     */
    fun onDirectWriteAccepted() = synchronized(lock) {
        directEnded = false
        eosRequested = false
        eosTailDrained = false
        deferredEosDrainProvider = null
    }

    /**
     * Clears all pending PCM slices, staged EOS tail, deferred EOS state, and resets logical accounting to 0.
     * When [releaseStorage] is `true` (default), releases the queue-owned direct [arena] reference so
     * `currentAllocatedStorageBytes()` returns to `0`.
     */
    fun clear(resetEosState: Boolean = true, releaseStorage: Boolean = true) = synchronized(lock) {
        pendingQueue.clear()
        stagedEosTail = null
        totalPendingBytes = 0
        ringWritePos = 0
        activeFrameBytes = 0
        ringWrapBoundary = maxPendingBytes
        deferredEosDrainProvider = null
        deferredEosMaxTailBytes = 0
        if (releaseStorage) {
            arena = null
        }
        if (resetEosState) {
            eosRequested = false
            eosTailDrained = false
            eosFailureReason = null
            directEnded = false
        }
        verifyInvariantsLocked()
    }

    fun updateDirectEndedIfDrained() = synchronized(lock) {
        updateDirectEndedIfDrainedLocked()
    }

    private fun ensureArenaLocked(): ByteBuffer {
        val existing = arena
        if (existing != null) return existing
        return ByteBuffer.allocateDirect(maxPendingBytes).order(ByteOrder.LITTLE_ENDIAN).also {
            arena = it
        }
    }

    private fun effectiveWrapBoundaryForLocked(frameBytes: Int): Int {
        val fb = frameBytes.coerceAtLeast(1)
        return if (pendingQueue.isEmpty() && stagedEosTail == null) {
            (maxPendingBytes / fb) * fb
        } else {
            ringWrapBoundary
        }
    }

    private fun configureRingForFrameLocked(frameBytes: Int) {
        val fb = frameBytes.coerceAtLeast(1)
        if (pendingQueue.isEmpty() && stagedEosTail == null) {
            activeFrameBytes = fb
            ringWrapBoundary = ((maxPendingBytes / fb) * fb).coerceAtLeast(fb)
            ringWritePos = 0
        }
    }

    private fun resetRingCursorsIfEmptyLocked() {
        if (pendingQueue.isEmpty() && stagedEosTail == null) {
            ringWritePos = 0
            activeFrameBytes = 0
            ringWrapBoundary = maxPendingBytes
        }
    }

    /**
     * Copies `[alignedOffset .. alignedLimit)` from [srcBuf] into the circular ring [arena] at
     * `ringWritePos` (wrapping cleanly at `ringWrapBoundary`), returning the slice's starting ringOffset.
     * Does NOT mutate [srcBuf]'s position or limit, and retains zero [ByteBuffer] views.
     */
    private fun writeToArenaLocked(srcBuf: ByteBuffer, alignedOffset: Int, alignedLimit: Int): Int {
        val len = alignedLimit - alignedOffset
        val dst = ensureArenaLocked()
        val startOffset = ringWritePos
        val firstPart = minOf(len, ringWrapBoundary - startOffset)
        val secondPart = len - firstPart

        val srcView = srcBuf.duplicate()
        val dstView = dst.duplicate()

        // First contiguous segment [startOffset .. startOffset + firstPart)
        srcView.position(alignedOffset)
        srcView.limit(alignedOffset + firstPart)
        dstView.position(startOffset)
        dstView.limit(startOffset + firstPart)
        dstView.put(srcView)

        // Optional wrapped segment [0 .. secondPart)
        if (secondPart > 0) {
            srcView.position(alignedOffset + firstPart)
            srcView.limit(alignedLimit)
            dstView.position(0)
            dstView.limit(secondPart)
            dstView.put(srcView)
        }

        ringWritePos = (startOffset + len) % ringWrapBoundary
        return startOffset
    }

    private fun normalPcmSliceCountLocked(): Int {
        var count = 0
        for (slice in pendingQueue) {
            if (!slice.isEosTail) count++
        }
        return count
    }

    private fun hasEosTailInQueueLocked(): Boolean {
        for (slice in pendingQueue) {
            if (slice.isEosTail) return true
        }
        return false
    }

    private fun canAcceptNormalPcmLocked(additionalBytes: Int, frameBytes: Int): Boolean {
        if (additionalBytes < 0) return false
        if (eosRequested || stagedEosTail != null) return false
        if (normalPcmSliceCountLocked() >= maxNormalPcmSlices) return false
        if (pendingQueue.size >= maxNormalPcmSlices) return false
        val effectiveCap = effectiveWrapBoundaryForLocked(frameBytes)
        if (totalPendingBytes.toLong() + additionalBytes.toLong() > effectiveCap.toLong()) return false
        return true
    }

    private fun tryCompleteDeferredEosDrainLocked(activeGenerationId: Long) {
        if (!eosRequested || eosTailDrained) return
        if (deferredEosGenerationId != activeGenerationId) {
            eosTailDrained = true
            deferredEosDrainProvider = null
            return
        }
        val provider = deferredEosDrainProvider
        if (provider == null) {
            eosTailDrained = true
            return
        }
        val effectiveCap = if (pendingQueue.isEmpty() && stagedEosTail == null) maxPendingBytes else ringWrapBoundary
        if (totalPendingBytes.toLong() + deferredEosMaxTailBytes.toLong() > effectiveCap.toLong()) {
            return
        }
        val tailSrc = provider.invoke()
        eosTailDrained = true
        deferredEosDrainProvider = null
        if (tailSrc != null && tailSrc.byteLength > 0) {
            val fb = tailSrc.frameBytes.coerceAtLeast(1)
            val len = tailSrc.byteLength
            val cap = effectiveWrapBoundaryForLocked(fb)
            check(totalPendingBytes + len <= cap) {
                "EOS tail ($len B) would exceed ring capacity ($cap B)"
            }
            configureRingForFrameLocked(fb)
            val startOffset = writeToArenaLocked(tailSrc.buffer, tailSrc.alignedOffset, tailSrc.alignedLimit)
            stagedEosTail = SliceMeta(
                ringOffset = startOffset,
                retainedBytes = len,
                frameBytes = fb,
                generationId = activeGenerationId,
                isEosTail = true
            )
            totalPendingBytes += len
        }
    }

    private fun tryPromoteStagedEosTailLocked(activeGenerationId: Long): Boolean {
        val staged = stagedEosTail ?: return false
        if (staged.generationId != activeGenerationId) {
            totalPendingBytes = (totalPendingBytes - staged.retainedBytes).coerceAtLeast(0)
            stagedEosTail = null
            resetRingCursorsIfEmptyLocked()
            return false
        }
        if (pendingQueue.size < maxTotalSlices) {
            // Ownership transfers 1-for-1 inside the same arena; totalPendingBytes & storage unchanged!
            pendingQueue.addLast(staged)
            stagedEosTail = null
            return true
        }
        return false
    }

    private fun updateDirectEndedIfDrainedLocked() {
        if (eosRequested &&
            eosTailDrained &&
            stagedEosTail == null &&
            pendingQueue.isEmpty() &&
            eosFailureReason == null
        ) {
            directEnded = true
        }
    }

    private fun verifyInvariantsLocked() {
        var actualBytes = 0
        for (slice in pendingQueue) {
            actualBytes += slice.retainedBytes
        }
        stagedEosTail?.let { actualBytes += it.retainedBytes }
        check(totalPendingBytes == actualBytes) {
            "Pending byte accounting drift: tracked=$totalPendingBytes actual=$actualBytes"
        }
        check(totalPendingBytes in 0..maxPendingBytes) {
            "Logical pending byte bound violated: $totalPendingBytes > $maxPendingBytes"
        }
        val allocatedCap = arena?.capacity() ?: 0
        check(allocatedCap <= maxPendingBytes) {
            "Queue-owned storage capacity bound violated: $allocatedCap > $maxPendingBytes"
        }
        check(pendingQueue.size <= maxTotalSlices) {
            "Pending slice bound violated: ${pendingQueue.size} > $maxTotalSlices"
        }
        check(normalPcmSliceCountLocked() <= maxNormalPcmSlices) {
            "Normal PCM slice bound violated: ${normalPcmSliceCountLocked()} > $maxNormalPcmSlices"
        }
    }

    companion object {
        // Reserved-slot FIFO capacity model backed by a single 512 KiB circular direct-buffer arena:
        // - Up to 3 normal PCM slices + 1 permanently reserved EOS tail slot = 4 slices max.
        // - Logical pending bytes <= 512 KiB AND queue-owned direct-buffer capacity <= 512 KiB.
        const val MAX_TOTAL_PENDING_SLICES = 4
        const val MAX_NORMAL_PCM_SLICES = MAX_TOTAL_PENDING_SLICES - 1
        const val MAX_PENDING_QUEUE_BYTES = 512 * 1024
    }
}
