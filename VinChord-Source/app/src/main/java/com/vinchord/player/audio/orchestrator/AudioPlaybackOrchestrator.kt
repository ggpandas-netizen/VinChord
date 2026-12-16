package com.vinchord.player.audio.orchestrator

import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Serialized, cancellation-safe output reconfiguration state machine (Build 65 hardened).
 *
 * Guarantees:
 * - A single persistent serialized worker executes hardware transitions one at a time.
 * - New configuration requests NEVER cancel an in-flight USB teardown or native configuration.
 * - Monotonic lifecycleEpoch rejects stale configure requests after a release or disconnect.
 * - Terminal releases (e.g. DAC disconnect) block new configures until allowNewSession() is called.
 * - shutdown() returns the worker Job so callers can observe completion off the Main thread.
 * - Cleanup failures are surfaced explicitly in OutputPipelineState.FAILED rather than hidden.
 */
enum class OutputPipelineState {
    IDLE,
    REQUESTED,
    PREPARING,
    QUIESCING,
    DRAINING,
    STOPPING,
    RELEASING,
    CONFIGURING,
    VALIDATING,
    PRIMING,
    RUNNING,
    FALLBACK,
    FAILED
}

data class OrchestratorSnapshot(
    val state: OutputPipelineState = OutputPipelineState.IDLE,
    val generationId: Long = 0L,
    val lifecycleEpoch: Long = 0L,
    val activeConfigKey: String? = null,
    val consecutiveFailures: Int = 0,
    val circuitBreakerTripped: Boolean = false,
    val circuitBreakerUntilMs: Long = 0L,
    val lastReason: String = ""
)

class AudioPlaybackOrchestrator(
    private val scope: CoroutineScope,
    private val controlDispatcher: CoroutineDispatcher,
    private val coalesceDelayMs: Long = 150L,
    private val maxConsecutiveFailures: Int = 3,
    private val circuitBreakerCooldownMs: Long = 30_000L,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private sealed class PendingAction {
        data class Configure(
            val configKey: String,
            val isSwitchOnActive: Boolean,
            val epoch: Long,
            val onExecute: suspend (generationId: Long, transition: (OutputPipelineState, String) -> Unit) -> Boolean,
            val onFallback: suspend (reason: String) -> Unit
        ) : PendingAction()

        data class Release(
            val reason: String,
            val targetState: OutputPipelineState,
            val epoch: Long,
            val terminal: Boolean,
            val onRelease: suspend () -> Unit
        ) : PendingAction()
    }

    private val mailboxLock = Any()
    private var pendingAction: PendingAction? = null
    private var releaseInProgressOrQueued: Boolean = false
    private var terminalReleaseBlocked: Boolean = false

    @Volatile
    private var isShutdown: Boolean = false

    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)
    private val generationCounter = AtomicLong(0L)
    private val lifecycleEpoch = AtomicLong(0L)

    private val _snapshot = MutableStateFlow(OrchestratorSnapshot())
    val snapshot: StateFlow<OrchestratorSnapshot> = _snapshot.asStateFlow()

    private val workerJob: Job = scope.launch(controlDispatcher) {
        workerLoop()
    }

    fun currentGenerationId(): Long = generationCounter.get()
    fun currentLifecycleEpoch(): Long = lifecycleEpoch.get()

    fun isCircuitBreakerOpen(): Boolean {
        val snap = _snapshot.value
        if (!snap.circuitBreakerTripped) return false
        return nowMs() < snap.circuitBreakerUntilMs
    }

    fun resetCircuitBreaker() {
        val cur = _snapshot.value
        if (cur.circuitBreakerTripped || cur.consecutiveFailures > 0) {
            _snapshot.value = cur.copy(
                consecutiveFailures = 0,
                circuitBreakerTripped = false,
                circuitBreakerUntilMs = 0L,
                lastReason = ""
            )
        }
    }

    /**
     * Explicitly opens a new session epoch after a terminal release (e.g. verified DAC reconnect
     * or explicit user route switch), allowing fresh configuration requests.
     */
    fun allowNewSession() {
        synchronized(mailboxLock) {
            if (isShutdown) return
            terminalReleaseBlocked = false
            lifecycleEpoch.incrementAndGet()
        }
    }

    /**
     * Enqueues a configuration request in the conflated mailbox without cancelling any
     * in-flight native USB teardown or configuration. Rejected immediately if shutdown or
     * blocked by a terminal release/disconnect.
     */
    fun requestConfigure(
        configKey: String,
        isSwitchOnActive: Boolean,
        onExecute: suspend (generationId: Long, transition: (OutputPipelineState, String) -> Unit) -> Boolean,
        onFallback: suspend (reason: String) -> Unit
    ): Boolean {
        synchronized(mailboxLock) {
            if (isShutdown || terminalReleaseBlocked || releaseInProgressOrQueued) {
                return false
            }
            val currentEpoch = lifecycleEpoch.get()
            pendingAction = PendingAction.Configure(
                configKey = configKey,
                isSwitchOnActive = isSwitchOnActive,
                epoch = currentEpoch,
                onExecute = onExecute,
                onFallback = onFallback
            )
        }
        if (_snapshot.value.state == OutputPipelineState.IDLE) {
            transitionState(OutputPipelineState.REQUESTED, "Queued configure ($configKey)")
        }
        wakeSignal.trySend(Unit)
        return true
    }

    /**
     * Enqueues a serialized release that invalidates any older-epoch configure requests.
     * When [terminal] is true (e.g. DAC disconnect), new configures stay blocked until
     * [allowNewSession] is called explicitly.
     */
    fun requestRelease(
        reason: String,
        targetState: OutputPipelineState = OutputPipelineState.IDLE,
        terminal: Boolean = false,
        onRelease: suspend () -> Unit
    ) {
        synchronized(mailboxLock) {
            if (isShutdown) return
            val nextEpoch = lifecycleEpoch.incrementAndGet()
            releaseInProgressOrQueued = true
            if (terminal) {
                terminalReleaseBlocked = true
            }
            pendingAction = PendingAction.Release(
                reason = reason,
                targetState = targetState,
                epoch = nextEpoch,
                terminal = terminal,
                onRelease = onRelease
            )
        }
        wakeSignal.trySend(Unit)
    }

    /**
     * Non-blocking shutdown: stops accepting new configures, closes the wakeup channel so
     * the worker drains any final queued release cleanly, and returns the worker [Job] so
     * the owning service can observe completion without blocking the Android Main thread.
     */
    fun shutdown(): Job {
        synchronized(mailboxLock) {
            isShutdown = true
            terminalReleaseBlocked = true
            lifecycleEpoch.incrementAndGet()
            if (pendingAction is PendingAction.Configure) {
                pendingAction = null
            }
        }
        wakeSignal.close()
        return workerJob
    }

    /**
     * Single-owner serialized shutdown: stops accepting new configures, enqueues a final
     * release action to run strictly AFTER any in-flight configure completes, closes the
     * wakeup channel, and returns the worker [Job] so callers can close executors cleanly
     * off the Main thread via `invokeOnCompletion`.
     */
    fun shutdownWithRelease(reason: String, onRelease: suspend () -> Unit): Job {
        val finalEpoch = synchronized(mailboxLock) {
            isShutdown = true
            terminalReleaseBlocked = true
            releaseInProgressOrQueued = true
            val ep = lifecycleEpoch.incrementAndGet()
            pendingAction = PendingAction.Release(
                reason = reason,
                targetState = OutputPipelineState.IDLE,
                epoch = ep,
                terminal = true,
                onRelease = onRelease
            )
            ep
        }
        wakeSignal.trySend(Unit)
        wakeSignal.close()
        return workerJob
    }

    private suspend fun workerLoop() {
        for (signal in wakeSignal) {
            while (true) {
                val action = synchronized(mailboxLock) {
                    val next = pendingAction
                    pendingAction = null
                    next
                } ?: break

                when (action) {
                    is PendingAction.Configure -> handleConfigure(action)
                    is PendingAction.Release -> handleRelease(action)
                }
            }
        }
    }

    private suspend fun handleConfigure(req: PendingAction.Configure) {
        if (isShutdown || req.epoch != lifecycleEpoch.get()) {
            return // Reject stale configure superseded by release/disconnect/shutdown
        }
        if (isCircuitBreakerOpen()) {
            val reason = _snapshot.value.lastReason.ifBlank {
                "Direct USB temporarily paused after repeated errors — using Android audio."
            }
            transitionState(OutputPipelineState.FALLBACK, reason)
            executeCleanupSafely { req.onFallback(reason) }
            return
        }

        if (req.isSwitchOnActive && coalesceDelayMs > 0L) {
            transitionState(OutputPipelineState.PREPARING, "Coalescing rapid format switch")
            delay(coalesceDelayMs)
            val staleOrSuperseded = synchronized(mailboxLock) {
                isShutdown || terminalReleaseBlocked || req.epoch != lifecycleEpoch.get() || pendingAction != null
            }
            if (staleOrSuperseded) {
                return
            }
        }

        if (isShutdown || req.epoch != lifecycleEpoch.get()) {
            return
        }

        val cur = _snapshot.value
        if (cur.state == OutputPipelineState.RUNNING && cur.activeConfigKey == req.configKey) {
            return
        }
        if (cur.state == OutputPipelineState.RUNNING) {
            transitionState(OutputPipelineState.QUIESCING, "Quiescing active stream for format change")
            transitionState(OutputPipelineState.DRAINING, "Draining ring buffer before reconfigure")
        }

        val nextGen = generationCounter.incrementAndGet()
        transitionState(OutputPipelineState.CONFIGURING, "Configuring output (gen=$nextGen)", generationId = nextGen)

        val ok: Boolean = try {
            req.onExecute(nextGen) { st, msg ->
                transitionState(st, msg, generationId = nextGen)
            }
        } catch (ce: CancellationException) {
            executeCleanupSafely {
                transitionState(OutputPipelineState.STOPPING, "Orchestrator cancelled during configure", generationId = nextGen)
                req.onFallback("Orchestrator stopped")
            }
            throw ce
        } catch (t: Throwable) {
            transitionState(OutputPipelineState.FAILED, "Configure exception: ${t.message}", generationId = nextGen)
            false
        }

        // If a terminal release or disconnect occurred while configure was executing, do not claim RUNNING
        if (ok && (isShutdown || req.epoch != lifecycleEpoch.get())) {
            executeCleanupSafely { req.onFallback("Configure superseded by release/disconnect") }
            return
        }

        if (ok) {
            _snapshot.value = OrchestratorSnapshot(
                state = OutputPipelineState.RUNNING,
                generationId = nextGen,
                lifecycleEpoch = req.epoch,
                activeConfigKey = req.configKey,
                consecutiveFailures = 0,
                circuitBreakerTripped = false,
                circuitBreakerUntilMs = 0L,
                lastReason = "Active (${req.configKey})"
            )
        } else {
            val failures = _snapshot.value.consecutiveFailures + 1
            val trip = failures >= maxConsecutiveFailures
            val cooldownUntil = if (trip) nowMs() + circuitBreakerCooldownMs else 0L
            val reason = if (trip) {
                "Direct USB disabled for ${circuitBreakerCooldownMs / 1000L}s after $failures consecutive failures — using Android audio."
            } else {
                "Direct USB configure failed ($failures/$maxConsecutiveFailures) — fell back cleanly to Android audio."
            }
            transitionState(OutputPipelineState.STOPPING, reason, generationId = nextGen)
            transitionState(OutputPipelineState.RELEASING, reason, generationId = nextGen)
            val cleanupErr = executeCleanupSafely { req.onFallback(reason) }
            val finalState = if (cleanupErr != null) OutputPipelineState.FAILED else OutputPipelineState.FALLBACK
            val finalReason = if (cleanupErr != null) "$reason (cleanup error: ${cleanupErr.message})" else reason
            _snapshot.value = OrchestratorSnapshot(
                state = finalState,
                generationId = nextGen,
                lifecycleEpoch = req.epoch,
                activeConfigKey = null,
                consecutiveFailures = failures,
                circuitBreakerTripped = trip,
                circuitBreakerUntilMs = cooldownUntil,
                lastReason = finalReason
            )
        }
    }

    private suspend fun handleRelease(req: PendingAction.Release) {
        val nextGen = generationCounter.incrementAndGet()
        transitionState(OutputPipelineState.QUIESCING, req.reason, generationId = nextGen)
        transitionState(OutputPipelineState.STOPPING, req.reason, generationId = nextGen)
        transitionState(OutputPipelineState.RELEASING, req.reason, generationId = nextGen)
        try {
            val cleanupErr = executeCleanupSafely { req.onRelease() }
            if (cleanupErr != null) {
                _snapshot.value = _snapshot.value.copy(
                    state = OutputPipelineState.FAILED,
                    generationId = nextGen,
                    lifecycleEpoch = req.epoch,
                    activeConfigKey = null,
                    lastReason = "Release cleanup failed: ${cleanupErr.message}"
                )
            } else {
                _snapshot.value = _snapshot.value.copy(
                    state = req.targetState,
                    generationId = nextGen,
                    lifecycleEpoch = req.epoch,
                    activeConfigKey = null,
                    lastReason = req.reason
                )
            }
        } finally {
            synchronized(mailboxLock) {
                if (pendingAction !is PendingAction.Release) {
                    releaseInProgressOrQueued = false
                }
            }
        }
    }

    private suspend fun executeCleanupSafely(block: suspend () -> Unit): Throwable? {
        return withContext(NonCancellable) {
            try {
                block()
                null
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                t
            }
        }
    }

    private fun transitionState(
        state: OutputPipelineState,
        reason: String,
        generationId: Long = _snapshot.value.generationId
    ) {
        _snapshot.value = _snapshot.value.copy(
            state = state,
            generationId = generationId,
            lifecycleEpoch = lifecycleEpoch.get(),
            lastReason = reason
        )
    }
}
