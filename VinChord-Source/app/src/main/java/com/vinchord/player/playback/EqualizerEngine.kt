package com.vinchord.player.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class EqBand(
    val index: Short,
    val centerFreqHz: Int,
    val levelMillibels: Short
)

data class EqualizerState(
    val isSupported: Boolean = false,
    val enabled: Boolean = false,
    val minLevelMb: Short = -1500,
    val maxLevelMb: Short = 1500,
    val bands: List<EqBand> = emptyList(),
    val presets: List<String> = emptyList(),
    val currentPreset: Int = -1,
    val bassBoostSupported: Boolean = false,
    val bassBoostStrength: Int = 0,
    val virtualizerSupported: Boolean = false,
    val virtualizerStrength: Int = 0
)

class EqualizerEngine {
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null
    private var attachedSessionId: Int = 0

    private val _state = MutableStateFlow(EqualizerState())
    val state: StateFlow<EqualizerState> = _state.asStateFlow()

    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == attachedSessionId) return
        release()
        attachedSessionId = audioSessionId

        val eq = runCatching { Equalizer(0, audioSessionId) }.getOrNull()
        val bass = runCatching { BassBoost(0, audioSessionId) }.getOrNull()
        val virt = runCatching { Virtualizer(0, audioSessionId) }.getOrNull()

        equalizer = eq
        bassBoost = bass
        virtualizer = virt

        if (eq == null) {
            _state.value = EqualizerState(isSupported = false)
            return
        }

        eq.enabled = _state.value.enabled
        bass?.enabled = _state.value.enabled && (bass.strengthSupported)
        virt?.enabled = _state.value.enabled && (virt.strengthSupported)
        publishState()
    }

    fun setEnabled(enabled: Boolean) {
        runCatching { equalizer?.enabled = enabled }
        runCatching {
            if (bassBoost?.strengthSupported == true) {
                bassBoost?.enabled = enabled
            }
        }
        runCatching {
            if (virtualizer?.strengthSupported == true) {
                virtualizer?.enabled = enabled
            }
        }
        publishState()
    }

    fun setBandLevel(bandIndex: Short, levelMillibels: Short) {
        val eq = equalizer ?: return
        runCatching {
            val range = eq.bandLevelRange
            val clamped = levelMillibels.coerceIn(range[0], range[1])
            eq.setBandLevel(bandIndex, clamped)
        }
        publishState()
    }

    fun usePreset(presetIndex: Int) {
        val eq = equalizer ?: return
        runCatching {
            if (presetIndex in 0 until eq.numberOfPresets) {
                eq.usePreset(presetIndex.toShort())
            }
        }
        publishState()
    }

    fun setBassBoost(strength: Int) {
        val bass = bassBoost ?: return
        if (!bass.strengthSupported) return
        runCatching {
            bass.setStrength(strength.coerceIn(0, 1000).toShort())
        }
        publishState()
    }

    fun setVirtualizer(strength: Int) {
        val virt = virtualizer ?: return
        if (!virt.strengthSupported) return
        runCatching {
            virt.setStrength(strength.coerceIn(0, 1000).toShort())
        }
        publishState()
    }

    private fun publishState() {
        val eq = equalizer
        if (eq == null) {
            _state.value = EqualizerState(isSupported = false)
            return
        }
        val range = runCatching { eq.bandLevelRange }.getOrElse { shortArrayOf(-1500, 1500) }
        val bandCount = runCatching { eq.numberOfBands.toInt() }.getOrDefault(0)
        val bands = (0 until bandCount).map { idx ->
            val shortIdx = idx.toShort()
            EqBand(
                index = shortIdx,
                centerFreqHz = runCatching { eq.getCenterFreq(shortIdx) / 1000 }.getOrDefault(0),
                levelMillibels = runCatching { eq.getBandLevel(shortIdx) }.getOrDefault(0)
            )
        }
        val presetCount = runCatching { eq.numberOfPresets.toInt() }.getOrDefault(0)
        val presets = (0 until presetCount).map { idx ->
            runCatching { eq.getPresetName(idx.toShort()) }.getOrDefault("Preset ${idx + 1}")
        }
        val currentPreset = runCatching { eq.currentPreset.toInt() }.getOrDefault(-1)

        _state.value = EqualizerState(
            isSupported = true,
            enabled = runCatching { eq.enabled }.getOrDefault(false),
            minLevelMb = range[0],
            maxLevelMb = range[1],
            bands = bands,
            presets = presets,
            currentPreset = currentPreset,
            bassBoostSupported = bassBoost?.strengthSupported == true,
            bassBoostStrength = runCatching { bassBoost?.roundedStrength?.toInt() ?: 0 }.getOrDefault(0),
            virtualizerSupported = virtualizer?.strengthSupported == true,
            virtualizerStrength = runCatching { virtualizer?.roundedStrength?.toInt() ?: 0 }.getOrDefault(0)
        )
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { virtualizer?.release() }
        equalizer = null
        bassBoost = null
        virtualizer = null
        attachedSessionId = 0
    }
}
