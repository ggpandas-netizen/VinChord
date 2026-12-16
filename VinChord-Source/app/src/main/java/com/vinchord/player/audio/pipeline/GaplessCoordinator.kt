package com.vinchord.player.audio.pipeline

import com.vinchord.player.audio.decoder.AudioDecoder
import com.vinchord.player.audio.decoder.AudioSource
import com.vinchord.player.audio.decoder.DecoderInfo
import com.vinchord.player.audio.decoder.DecoderRegistry

data class GaplessHandoverResult(
    val seamless: Boolean,
    val nextDecoder: AudioDecoder?,
    val nextInfo: DecoderInfo?,
    val reason: String
)

/**
 * Coordinates preloading the next track's decoder and verifying whether
 * a continuous sample-aligned gapless handover is possible.
 */
class GaplessCoordinator(
    private val decoderRegistry: DecoderRegistry
) {
    private var preloadedSource: AudioSource? = null
    private var preloadedDecoder: AudioDecoder? = null
    private var preloadedInfo: DecoderInfo? = null

    fun canHandoverSeamlessly(current: DecoderInfo, next: DecoderInfo): Boolean {
        return current.sampleRate == next.sampleRate &&
            current.channelCount == next.channelCount &&
            current.decodedSampleFormat == next.decodedSampleFormat
    }

    @Synchronized
    fun preloadNext(source: AudioSource): DecoderInfo? {
        if (preloadedSource == source && preloadedDecoder != null) {
            return preloadedInfo
        }
        cancelPreload()
        val (sel, info) = decoderRegistry.selectAndOpen(source)
        if (sel.decoder != null && info != null) {
            preloadedSource = source
            preloadedDecoder = sel.decoder
            preloadedInfo = info
            return info
        }
        return null
    }

    @Synchronized
    fun handover(currentInfo: DecoderInfo?): GaplessHandoverResult {
        val dec = preloadedDecoder
        val inf = preloadedInfo
        preloadedSource = null
        preloadedDecoder = null
        preloadedInfo = null

        if (dec == null || inf == null) {
            return GaplessHandoverResult(
                seamless = false,
                nextDecoder = null,
                nextInfo = null,
                reason = "No preloaded next track."
            )
        }
        val seamless = currentInfo != null && canHandoverSeamlessly(currentInfo, inf)
        return GaplessHandoverResult(
            seamless = seamless,
            nextDecoder = dec,
            nextInfo = inf,
            reason = if (seamless) {
                "Seamless gapless handover (${inf.sampleRate} Hz · ${inf.channelCount}ch)."
            } else {
                "Output reconfiguration required (${currentInfo?.sampleRate ?: 0} Hz -> ${inf.sampleRate} Hz)."
            }
        )
    }

    @Synchronized
    fun cancelPreload() {
        runCatching { preloadedDecoder?.close() }
        preloadedSource = null
        preloadedDecoder = null
        preloadedInfo = null
    }
}
