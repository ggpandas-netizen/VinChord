package com.vinchord.player.playback

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * In-process bridge connecting VinChordCrossfadeRenderer to VinChordPlaybackService's
 * peer ExoPlayer decks (Deck A <-> Deck B) for sample-continuous, zero-seek,
 * zero-break Ping-Pong role-swap transitions.
 */
@OptIn(UnstableApi::class)
interface PingPongServiceHost {
    fun getActiveDeck(): ExoPlayer?
    fun getOrCreateStandbyDeck(): ExoPlayer?
    fun getActiveDspProcessor(): VinChordDspAudioProcessor
    fun getStandbyDspProcessor(): VinChordDspAudioProcessor
    fun syncStandbyDspConfigFromActive()

    /**
     * Atomically promotes [newActive] (Song B) to become the MediaSession player right at the
     * bass-swap midpoint (~56%) when Song B becomes the dominant track — WITHOUT stopping
     * [oldActive] (Song A), so Song A can finish its smooth 3-band EQ fade-out tail while
     * the Player UI & timeline already show Song B's true elapsed seconds.
     */
    fun promoteStandbyToActiveMidBlend(newActive: ExoPlayer, oldActive: ExoPlayer)

    /**
     * Cleanly pauses and resets [oldActive] once its fade-out tail reaches 0.0 (or on abort).
     */
    fun finalizeOutgoingFadeOut(oldActive: ExoPlayer)

    /**
     * Convenience single-step swap + stop for short transitions.
     */
    fun commitPingPongSwap(newActive: ExoPlayer, oldActive: ExoPlayer)

    /**
     * Immediately pauses BOTH decks when the user taps Pause mid-blend.
     */
    fun pauseBothDecks()

    fun pauseStandbyDeck()
    fun releaseStandbyDeck()
}

@OptIn(UnstableApi::class)
class PingPongDeckBridge {
    @Volatile
    var host: PingPongServiceHost? = null
        private set

    fun attachHost(serviceHost: PingPongServiceHost) {
        host = serviceHost
    }

    fun detachHost(serviceHost: PingPongServiceHost) {
        if (host === serviceHost) {
            host = null
        }
    }
}
