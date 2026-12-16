package com.vinchord.player.data.repository

import android.content.Context

import com.vinchord.player.audio.dsp.EqBandConfig
import com.vinchord.player.audio.eq.EqImportOutcome
import com.vinchord.player.audio.eq.EqMode
import com.vinchord.player.audio.eq.EqPreset
import com.vinchord.player.audio.eq.EqPresetCategory
import com.vinchord.player.audio.eq.EqPresetCodec
import com.vinchord.player.audio.eq.EqStudioConstants
import com.vinchord.player.audio.eq.EqStudioFactoryPresets
import kotlin.math.abs
import com.vinchord.player.audio.eq.HeadphoneProfile
import com.vinchord.player.data.local.EqPresetEntity
import com.vinchord.player.data.local.EqStudioDao
import com.vinchord.player.data.local.HeadphoneProfileEntity
import com.vinchord.player.playback.AudioRouteKind
import com.vinchord.player.playback.VinChordDspAudioProcessor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class EqStudioState(
    val enabled: Boolean = false,
    val activePreset: EqPreset = EqStudioFactoryPresets.builtInPresets().first(),
    val presets: List<EqPreset> = EqStudioFactoryPresets.builtInPresets(),
    val headphoneProfiles: List<HeadphoneProfile> = emptyList(),
    val manualOverrideActive: Boolean = false,
    val autoMatchedProfileName: String? = null,
    val activeDeviceLabel: String = ""
)

/**
 * Single authoritative EQ Studio state holder & Room-backed repository.
 * Pushes 64-bit EQ band updates directly to VinChordDspAudioProcessor lock-free
 * while respecting strict Bit-Perfect bypass.
 */
class EqStudioRepository(
    context: Context,
    private val dao: EqStudioDao,
    private val dspProcessor: VinChordDspAudioProcessor
) {
    private val prefs = context.applicationContext.getSharedPreferences("vinchord_eq_studio_state", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var savedActivePresetId: String = prefs.getString("active_preset_id", "factory_reference_flat") ?: "factory_reference_flat"

    private val _state = MutableStateFlow(
        EqStudioState(
            enabled = prefs.getBoolean("eq_enabled", false)
        )
    )
    val state: StateFlow<EqStudioState> = _state.asStateFlow()

    @Volatile
    private var cachedBands: List<EqBandConfig> = emptyList()

    @Volatile
    private var cachedPreampDb: Float = 0f

    @Volatile
    private var peerDspProcessor: VinChordDspAudioProcessor? = null

    @Volatile
    private var onDspChangedListener: (() -> Unit)? = null

    private var lastAutoRouteKey: String = ""

    init {
        scope.launch {
            seedFactoryPresetsIfNeeded()
        }
        scope.launch {
            dao.observeAllPresets().collect { entities ->
                val domain = entities.map { it.toDomain() }
                if (domain.isNotEmpty()) {
                    _state.update { cur ->
                        val targetId = if (cur.activePreset.id == "factory_reference_flat" && savedActivePresetId != "factory_reference_flat") savedActivePresetId else cur.activePreset.id
                        val refreshedActive = domain.firstOrNull { it.id == targetId } ?: cur.activePreset
                        cur.copy(presets = domain, activePreset = refreshedActive)
                    }
                    pushLiveDsp()
                }
            }
        }
        scope.launch {
            dao.observeAllHeadphoneProfiles().collect { entities ->
                _state.update { it.copy(headphoneProfiles = entities.map { e -> e.toDomain() }) }
            }
        }
    }

    fun attachPeerProcessor(peer: VinChordDspAudioProcessor?) {
        peerDspProcessor = peer
        if (peer != null) pushLiveDsp()
    }

    fun setOnDspChangedListener(listener: (() -> Unit)?) {
        onDspChangedListener = listener
    }

    fun activeDspBands(): List<EqBandConfig> = cachedBands
    fun activeEqPreampDb(): Float = cachedPreampDb

    private suspend fun seedFactoryPresetsIfNeeded() {
        val factory = EqStudioFactoryPresets.builtInPresets().map { EqPresetEntity.fromDomain(it) }
        dao.insertPresetsIfAbsent(factory)
    }

    fun setEnabled(enabled: Boolean) {
        prefs.edit().putBoolean("eq_enabled", enabled).apply()
        _state.update { it.copy(enabled = enabled) }
        pushLiveDsp()
    }

    fun selectPreset(presetId: String, manualOverride: Boolean = true) {
        val target = _state.value.presets.firstOrNull { it.id == presetId } ?: return
        val shouldAutoEnable = !_state.value.enabled && (!EqStudioConstants.isNeutral(target) || abs(target.preampDb) > 0.05)
        savedActivePresetId = target.id
        prefs.edit().apply {
            putString("active_preset_id", target.id)
            if (shouldAutoEnable) putBoolean("eq_enabled", true)
        }.apply()
        _state.update {
            it.copy(
                enabled = if (shouldAutoEnable) true else it.enabled,
                activePreset = target,
                manualOverrideActive = manualOverride,
                autoMatchedProfileName = if (manualOverride) null else it.autoMatchedProfileName
            )
        }
        pushLiveDsp()
    }

    fun updateLivePreset(updated: EqPreset, persistIfUser: Boolean = true) {
        val shouldAutoEnable = !_state.value.enabled && (!EqStudioConstants.isNeutral(updated) || abs(updated.preampDb) > 0.05)
        if (shouldAutoEnable) {
            prefs.edit().putBoolean("eq_enabled", true).apply()
        }
        _state.update {
            it.copy(
                enabled = if (shouldAutoEnable) true else it.enabled,
                activePreset = updated,
                manualOverrideActive = true
            )
        }
        pushLiveDsp()
        if (persistIfUser && !updated.isFactory) {
            scope.launch {
                dao.upsertPreset(EqPresetEntity.fromDomain(updated))
            }
        }
    }

    fun resetActiveToFlat() {
        val cur = _state.value.activePreset
        val flat = cur.copy(
            preampDb = 0.0,
            bassDb = 0.0,
            trebleDb = 0.0,
            bands31 = List(31) { 0.0 },
            parametricFilters = if (cur.mode == EqMode.PARAMETRIC) {
                cur.parametricFilters.map { it.copy(gainDb = 0.0) }
            } else cur.parametricFilters
        )
        updateLivePreset(flat, persistIfUser = !flat.isFactory)
    }

    fun saveAsNewPreset(name: String, description: String = "", base: EqPreset = _state.value.activePreset) {
        val cleanName = name.trim().ifBlank { "Custom Preset" }
        val created = base.copy(
            id = "usr_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            author = "You",
            description = description.ifBlank { "Custom ${base.mode.label} preset" },
            category = EqPresetCategory.USER,
            isFactory = false,
            isFavourite = false
        )
        _state.update { it.copy(activePreset = created, manualOverrideActive = true) }
        pushLiveDsp()
        scope.launch {
            dao.upsertPreset(EqPresetEntity.fromDomain(created))
        }
    }

    fun duplicatePreset(source: EqPreset) {
        saveAsNewPreset("${source.name} (Copy)", source.description, source)
    }

    fun renamePreset(id: String, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        scope.launch {
            dao.renameUserPreset(id, clean)
        }
    }

    fun deletePreset(id: String) {
        val cur = _state.value
        val target = cur.presets.firstOrNull { it.id == id } ?: return
        if (target.isFactory) return
        if (cur.activePreset.id == id) {
            val fallback = cur.presets.firstOrNull { it.id == "factory_reference_flat" }
                ?: EqStudioFactoryPresets.builtInPresets().first()
            _state.update { it.copy(activePreset = fallback) }
            pushLiveDsp()
        }
        scope.launch {
            dao.deleteUserPreset(id)
        }
    }

    fun toggleFavourite(id: String) {
        val current = _state.value.presets.firstOrNull { it.id == id } ?: return
        scope.launch {
            dao.setFavourite(id, !current.isFavourite)
        }
    }

    fun restoreFactoryPresets() {
        scope.launch {
            EqStudioFactoryPresets.builtInPresets().forEach { preset ->
                dao.upsertPreset(EqPresetEntity.fromDomain(preset))
            }
        }
    }

    suspend fun parseImportBytes(rawBytes: ByteArray, fileName: String): EqImportOutcome =
        withContext(Dispatchers.Default) {
            EqPresetCodec.importAuto(rawBytes, fileName)
        }

    fun commitImportedPreset(preset: EqPreset, activateImmediately: Boolean = true) {
        val clean = preset.copy(
            id = "imp_${UUID.randomUUID().toString().take(8)}",
            category = if (preset.headphoneModel.isNotBlank()) EqPresetCategory.HEADPHONE else EqPresetCategory.IMPORTED,
            isFactory = false
        )
        if (activateImmediately) {
            savedActivePresetId = clean.id
            prefs.edit()
                .putBoolean("eq_enabled", true)
                .putString("active_preset_id", clean.id)
                .apply()
            _state.update { it.copy(activePreset = clean, enabled = true, manualOverrideActive = true) }
            pushLiveDsp()
        }
        scope.launch {
            dao.upsertPreset(EqPresetEntity.fromDomain(clean))
        }
    }

    fun saveHeadphoneProfile(profile: HeadphoneProfile) {
        val clean = if (profile.id.isBlank()) profile.copy(id = "hp_${UUID.randomUUID().toString().take(8)}") else profile
        scope.launch {
            dao.upsertHeadphoneProfile(HeadphoneProfileEntity.fromDomain(clean))
        }
    }

    fun deleteHeadphoneProfile(id: String) {
        scope.launch {
            dao.deleteHeadphoneProfile(id)
        }
    }

    /**
     * Route-aware headphone auto-switching: matches bound device ID first, then route kind.
     * Never overrides an explicit manual selection until the physical route actually changes.
     */
    fun onAudioRouteChanged(routeKind: AudioRouteKind, deviceId: String, deviceLabel: String) {
        _state.update { it.copy(activeDeviceLabel = deviceLabel) }
        val routeKey = "${routeKind.name}|$deviceId|$deviceLabel"
        if (routeKey == lastAutoRouteKey) return
        lastAutoRouteKey = routeKey

        val cur = _state.value
        val matched = cur.headphoneProfiles.firstOrNull { prof ->
            prof.autoSwitchEnabled && (
                (prof.boundDeviceId.isNotBlank() && prof.boundDeviceId.equals(deviceId, ignoreCase = true)) ||
                    (prof.boundDeviceId.isBlank() && prof.boundRouteKind == routeKind)
                )
        }
        if (matched != null) {
            val preset = cur.presets.firstOrNull { it.id == matched.defaultPresetId } ?: return
            savedActivePresetId = preset.id
            prefs.edit()
                .putBoolean("eq_enabled", true)
                .putString("active_preset_id", preset.id)
                .apply()
            _state.update {
                it.copy(
                    enabled = true,
                    activePreset = preset,
                    manualOverrideActive = false,
                    autoMatchedProfileName = "${matched.manufacturer} ${matched.model}".trim()
                )
            }
            pushLiveDsp()
        }
    }

    private fun pushLiveDsp() {
        val st = _state.value
        val bands = if (st.enabled) EqPresetCodec.toDspBands(st.activePreset) else emptyList()
        val preamp = if (st.enabled) st.activePreset.preampDb.toFloat() else 0f
        cachedBands = bands
        cachedPreampDb = preamp

        fun applyTo(proc: VinChordDspAudioProcessor) {
            val cur = proc.currentConfig()
            val bypassed = cur.bypassedForBitPerfect || cur.bypassedForSpatial
            proc.updateConfig(
                cur.copy(
                    parametricEqBands = if (bypassed) emptyList() else bands,
                    eqPreampDb = if (bypassed) 0f else preamp
                )
            )
        }
        applyTo(dspProcessor)
        peerDspProcessor?.let { applyTo(it) }
        onDspChangedListener?.invoke()
    }
}
