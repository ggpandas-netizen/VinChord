package com.vinchord.player.playback

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import com.vinchord.player.audio.VinChordLogger
import com.vinchord.player.audio.blend.AutoMixClockSchedule
import com.vinchord.player.audio.blend.AutoMixEnvelope
import com.vinchord.player.audio.blend.AutoMixPlan
import com.vinchord.player.audio.blend.BlendSettings
import com.vinchord.player.audio.blend.BlendVisualState
import com.vinchord.player.audio.blend.PlannedTransitionKind
import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Clean VinChord AutoMix v2 Transition Renderer.
 *
 * Executes BeatWeave bar-locked blends and Equal-Power crossfades using PCM-frame-clocked
 * 64-bit DSP envelopes (`AutoMixClockSchedule` inside `VinChordDspAudioProcessor`) with
 * zero main-thread volume/EQ stepping, zero PhaseServo wobble, and guaranteed clean teardown.
 */
@OptIn(UnstableApi::class)
class VinChordCrossfadeRenderer(
    private val dspProcessor: VinChordDspAudioProcessor?,
    private val pingPongBridge: PingPongDeckBridge? = null
) {
    private var prewarmedTrackId: Long = -1L
    private var prewarmedStartMs: Long = 0L
    private var prewarmedQueueSize: Int = -1

    private fun snapshotQueueItems(deck: ExoPlayer): List<MediaItem> {
        val count = deck.mediaItemCount
        if (count <= 0) return emptyList()
        return List(count) { deck.getMediaItemAt(it) }
    }

    private fun resolveTargetIndex(
        items: List<MediaItem>,
        incomingTrackIdStr: String,
        preferredIndex: Int?,
        fallbackNextIndex: Int
    ): Int {
        if (preferredIndex != null && preferredIndex in items.indices && items[preferredIndex].mediaId == incomingTrackIdStr) {
            return preferredIndex
        }
        val byId = items.indexOfFirst { it.mediaId == incomingTrackIdStr }
        if (byId >= 0) return byId
        if (preferredIndex != null && preferredIndex in items.indices) return preferredIndex
        if (fallbackNextIndex in items.indices) return fallbackNextIndex
        return C.INDEX_UNSET
    }

    suspend fun prewarmNextTrack(
        incomingTrack: TrackEntity,
        startMs: Long = 0L,
        targetQueueIndex: Int? = null
    ) {
        val host = pingPongBridge?.host ?: return
        withContext(Dispatchers.Main.immediate) {
            val active = host.getActiveDeck() ?: return@withContext
            val standby = host.getOrCreateStandbyDeck() ?: return@withContext
            val queueItems = snapshotQueueItems(active)
            if (queueItems.isEmpty()) return@withContext

            if (prewarmedTrackId == incomingTrack.id &&
                abs(prewarmedStartMs - startMs) <= 40L &&
                prewarmedQueueSize == queueItems.size &&
                standby.playbackState != Player.STATE_IDLE
            ) {
                return@withContext
            }

            val resolvedIdx = resolveTargetIndex(queueItems, incomingTrack.id.toString(), targetQueueIndex, active.nextMediaItemIndex)
            if (resolvedIdx == C.INDEX_UNSET) return@withContext

            host.syncStandbyDspConfigFromActive()
            host.getStandbyDspProcessor().resetDjMixState()
            standby.playWhenReady = false
            standby.volume = 1.0f
            standby.playbackParameters = PlaybackParameters.DEFAULT
            standby.repeatMode = active.repeatMode
            standby.shuffleModeEnabled = active.shuffleModeEnabled
            standby.setMediaItems(queueItems, resolvedIdx, startMs.coerceAtLeast(0L))
            standby.prepare()

            prewarmedTrackId = incomingTrack.id
            prewarmedStartMs = startMs.coerceAtLeast(0L)
            prewarmedQueueSize = queueItems.size
        }
    }

    suspend fun executeTransition(
        primary: MediaController,
        incomingTrack: TrackEntity,
        plan: AutoMixPlan,
        blendSettings: BlendSettings,
        targetQueueIndex: Int? = null,
        onVisualStateChanged: (BlendVisualState) -> Unit = {}
    ) {
        if (plan.kind == PlannedTransitionKind.GAPLESS_ALBUM ||
            plan.kind == PlannedTransitionKind.BYPASS_BIT_PERFECT ||
            plan.fadeDurationMs < 350
        ) {
            withContext(Dispatchers.Main.immediate) {
                if (targetQueueIndex != null && targetQueueIndex in 0 until primary.mediaItemCount) {
                    primary.seekTo(targetQueueIndex, plan.incomingCueMs)
                    primary.play()
                } else if (primary.hasNextMediaItem()) {
                    primary.seekToNextMediaItem()
                    primary.play()
                }
            }
            return
        }

        val host = pingPongBridge?.host ?: return
        val overlapMs = plan.fadeDurationMs.toLong().coerceIn(450L, 32_000L)
        val isBeatWeave = plan.kind == PlannedTransitionKind.BEATWEAVE_BAR_BLEND
        val uiLabel = plan.badgeLabel.ifBlank { if (isBeatWeave) "BeatWeave AutoMix" else "Crossfade" }

        var outgoingDeck: ExoPlayer? = null
        var incomingDeck: ExoPlayer? = null
        var outgoingDsp: VinChordDspAudioProcessor? = null
        var incomingDsp: VinChordDspAudioProcessor? = null
        var promotedMidBlend = false
        var abortedByUserPause = false

        try {
            val prepOk = withContext(Dispatchers.Main.immediate) {
                val active = host.getActiveDeck() ?: return@withContext false
                val standby = host.getOrCreateStandbyDeck() ?: return@withContext false
                if (!active.playWhenReady) return@withContext false

                val queueItems = snapshotQueueItems(active)
                val incomingIdStr = incomingTrack.id.toString()
                if (active.currentMediaItem?.mediaId == incomingIdStr) {
                    active.volume = 1.0f
                    return@withContext false
                }

                val resolvedIdx = resolveTargetIndex(queueItems, incomingIdStr, targetQueueIndex, active.nextMediaItemIndex)
                if (resolvedIdx == C.INDEX_UNSET) return@withContext false

                outgoingDeck = active
                incomingDeck = standby
                outgoingDsp = host.getActiveDspProcessor()
                incomingDsp = host.getStandbyDspProcessor()

                host.syncStandbyDspConfigFromActive()

                val canReusePrewarm = prewarmedTrackId == incomingTrack.id &&
                    prewarmedQueueSize == queueItems.size &&
                    standby.currentMediaItem?.mediaId == incomingIdStr &&
                    standby.playbackState != Player.STATE_IDLE

                standby.volume = 1.0f
                standby.repeatMode = active.repeatMode
                standby.shuffleModeEnabled = active.shuffleModeEnabled

                if (!canReusePrewarm) {
                    standby.setMediaItems(queueItems, resolvedIdx, plan.incomingCueMs.coerceAtLeast(0L))
                    standby.prepare()
                } else if (abs(prewarmedStartMs - plan.incomingCueMs) > 45L) {
                    standby.seekTo(resolvedIdx, plan.incomingCueMs.coerceAtLeast(0L))
                }

                val initSpeed = AutoMixEnvelope.tempoGlideRatio(plan.tempoRatio, 0f)
                standby.playbackParameters = PlaybackParameters(initSpeed, 1.0f)
                true
            }

            if (!prepOk || outgoingDeck == null || incomingDeck == null) return
            val outDeck = outgoingDeck!!
            val inDeck = incomingDeck!!
            val outDspRef = outgoingDsp!!
            val inDspRef = incomingDsp!!

            // Wait up to 450ms for standby deck readiness
            val waitStart = SystemClock.elapsedRealtime()
            while (SystemClock.elapsedRealtime() - waitStart < 450L) {
                val st = withContext(Dispatchers.Main.immediate) {
                    if (!outDeck.playWhenReady) -1
                    else if (inDeck.playbackState == Player.STATE_READY) 1
                    else 0
                }
                if (st == -1) {
                    abortedByUserPause = true
                    return
                }
                if (st == 1) break
                delay(8L)
            }

            val isReady = withContext(Dispatchers.Main.immediate) {
                inDeck.playbackState == Player.STATE_READY && outDeck.playWhenReady
            }
            if (!isReady) {
                withContext(Dispatchers.Main.immediate) {
                    host.pauseStandbyDeck()
                    outDspRef.resetDjMixState()
                    inDspRef.resetDjMixState()
                }
                return
            }

            val outgoingMediaId = withContext(Dispatchers.Main.immediate) {
                if (!outDeck.playWhenReady) {
                    abortedByUserPause = true
                    return@withContext null
                }
                outDeck.currentMediaItem?.mediaId
            }
            if (abortedByUserPause) return

            val outSchedule = AutoMixClockSchedule(plan, blendSettings.fadeCurve, isIncoming = false, durationMs = overlapMs)
            val inSchedule = AutoMixClockSchedule(plan, blendSettings.fadeCurve, isIncoming = true, durationMs = overlapMs)

            VinChordLogger.log(
                "AUTOMIX",
                "Render ${plan.kind.name} (${overlapMs}ms · inCue=${plan.incomingCueMs}ms · ratio=${"%.3f".format(plan.tempoRatio)} · ${plan.reason})"
            )

            withContext(Dispatchers.Main.immediate) {
                outDeck.volume = 1.0f
                inDeck.volume = 1.0f
                outDspRef.armTransitionAutomation(outSchedule)
                inDspRef.armTransitionAutomation(inSchedule)
                inDeck.play()
                onVisualStateChanged(BlendVisualState(isBlending = true, isDjAutoMix = isBeatWeave, progress = 0.01f, label = uiLabel))
            }

            val startClockMs = SystemClock.elapsedRealtime()
            var lastUiMs = 0L

            while (true) {
                val nowMs = SystemClock.elapsedRealtime()
                val wallT = ((nowMs - startClockMs).coerceAtLeast(0L).toFloat() / overlapMs.toFloat()).coerceIn(0f, 1f)
                val audioT = if (promotedMidBlend) inDspRef.automationProgress() else outDspRef.automationProgress()
                val t = if (audioT > 0.001f) maxOf(audioT, wallT * 0.92f).coerceIn(0f, 1f) else wallT

                val keepGoing = withContext(Dispatchers.Main.immediate) {
                    val dominantPlaying = if (!promotedMidBlend) outDeck.playWhenReady else inDeck.playWhenReady
                    if (!dominantPlaying) {
                        abortedByUserPause = true
                        outDspRef.disarmTransitionAutomation(resetToNeutral = true)
                        inDspRef.disarmTransitionAutomation(resetToNeutral = true)
                        host.pauseBothDecks()
                        return@withContext false
                    }

                    if (!promotedMidBlend && t >= 0.55f) {
                        host.promoteStandbyToActiveMidBlend(newActive = inDeck, oldActive = outDeck)
                        promotedMidBlend = true
                    }

                    val outStillOnSource = outgoingMediaId == null || outDeck.currentMediaItem?.mediaId == outgoingMediaId
                    if (!outStillOnSource || !outDeck.isPlaying) {
                        outDspRef.disarmTransitionAutomation(resetToNeutral = true)
                        outDeck.volume = 0f
                        if (outDeck.isPlaying) outDeck.pause()
                    }

                    if (isBeatWeave && abs(plan.tempoRatio - 1.0f) >= 0.002f) {
                        val effSpeed = AutoMixEnvelope.tempoGlideRatio(plan.tempoRatio, t)
                        if (abs(inDeck.playbackParameters.speed - effSpeed) > 0.002f) {
                            inDeck.playbackParameters = PlaybackParameters(effSpeed, 1.0f)
                        }
                    }

                    if (nowMs - lastUiMs >= 45L || t >= 1.0f) {
                        lastUiMs = nowMs
                        onVisualStateChanged(BlendVisualState(isBlending = true, isDjAutoMix = isBeatWeave, progress = t, label = uiLabel))
                    }
                    true
                }
                if (!keepGoing || t >= 1.0f) break
                delay(40L)
            }

            if (!abortedByUserPause) {
                withContext(Dispatchers.Main.immediate) {
                    inDeck.volume = 1.0f
                    if (inDeck.playbackParameters != PlaybackParameters.DEFAULT) {
                        inDeck.playbackParameters = PlaybackParameters.DEFAULT
                    }
                    outDspRef.disarmTransitionAutomation(resetToNeutral = true)
                    inDspRef.disarmTransitionAutomation(resetToNeutral = true)
                    if (!promotedMidBlend) {
                        host.commitPingPongSwap(newActive = inDeck, oldActive = outDeck)
                        promotedMidBlend = true
                    } else {
                        host.finalizeOutgoingFadeOut(oldActive = outDeck)
                    }
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            VinChordLogger.log("AUTOMIX", "Transition recovered: ${t.message}")
        } finally {
            withContext(NonCancellable + Dispatchers.Main.immediate) {
                outgoingDsp?.disarmTransitionAutomation(resetToNeutral = true)
                incomingDsp?.disarmTransitionAutomation(resetToNeutral = true)
                onVisualStateChanged(BlendVisualState(isBlending = false))
                if (abortedByUserPause) {
                    host.pauseBothDecks()
                } else if (!promotedMidBlend) {
                    host.pauseStandbyDeck()
                    host.getActiveDeck()?.volume = 1.0f
                } else {
                    outgoingDeck?.let { host.finalizeOutgoingFadeOut(it) }
                    host.getActiveDeck()?.volume = 1.0f
                }
                prewarmedTrackId = -1L
                prewarmedStartMs = 0L
                prewarmedQueueSize = -1
            }
        }
    }

    fun releaseDeckB() {
        prewarmedTrackId = -1L
        prewarmedStartMs = 0L
        prewarmedQueueSize = -1
        pingPongBridge?.host?.releaseStandbyDeck()
        dspProcessor?.resetDjMixState()
    }
}
