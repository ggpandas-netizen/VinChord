package com.vinchord.player.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import com.vinchord.player.audio.eq.EqMode
import com.vinchord.player.audio.eq.EqPreset
import com.vinchord.player.audio.eq.EqPresetCategory
import com.vinchord.player.audio.eq.EqPresetCodec
import com.vinchord.player.audio.eq.HeadphoneProfile
import com.vinchord.player.playback.AudioRouteKind
import kotlinx.coroutines.flow.Flow

@Entity(
    tableName = "eq_presets",
    indices = [Index("category"), Index("isFavourite")]
)
data class EqPresetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val author: String,
    val description: String,
    val createdAtIso: String,
    val category: String,
    val modeWire: String,
    val preampDb: Double,
    val bassDb: Double,
    val trebleDb: Double,
    val payloadJson: String,
    val headphoneManufacturer: String,
    val headphoneModel: String,
    val targetCurve: String,
    val sourceFormat: String,
    val sourceUrl: String,
    val attribution: String,
    val isFavourite: Boolean,
    val isFactory: Boolean,
    val updatedAtMs: Long
) {
    fun toDomain(): EqPreset {
        val parsed = EqPresetCodec.parseVineqJson(payloadJson, name)
        val base = (parsed as? com.vinchord.player.audio.eq.EqImportOutcome.Success)?.preset
        return EqPreset(
            id = id,
            name = name,
            author = author,
            description = description,
            createdAtIso = createdAtIso,
            category = runCatching { EqPresetCategory.valueOf(category) }.getOrDefault(EqPresetCategory.USER),
            mode = EqMode.fromWire(modeWire),
            preampDb = preampDb,
            bassDb = bassDb,
            trebleDb = trebleDb,
            bands31 = base?.bands31 ?: List(31) { 0.0 },
            parametricFilters = base?.parametricFilters ?: emptyList(),
            headphoneManufacturer = headphoneManufacturer,
            headphoneModel = headphoneModel,
            targetCurve = targetCurve,
            sourceFormat = sourceFormat,
            sourceUrl = sourceUrl,
            attribution = attribution,
            isFavourite = isFavourite,
            isFactory = isFactory
        )
    }

    companion object {
        fun fromDomain(preset: EqPreset, nowMs: Long = System.currentTimeMillis()): EqPresetEntity = EqPresetEntity(
            id = preset.id,
            name = preset.name,
            author = preset.author,
            description = preset.description,
            createdAtIso = preset.createdAtIso,
            category = preset.category.name,
            modeWire = preset.mode.wireName,
            preampDb = preset.preampDb,
            bassDb = preset.bassDb,
            trebleDb = preset.trebleDb,
            payloadJson = EqPresetCodec.exportVineqJson(preset),
            headphoneManufacturer = preset.headphoneManufacturer,
            headphoneModel = preset.headphoneModel,
            targetCurve = preset.targetCurve,
            sourceFormat = preset.sourceFormat,
            sourceUrl = preset.sourceUrl,
            attribution = preset.attribution,
            isFavourite = preset.isFavourite,
            isFactory = preset.isFactory,
            updatedAtMs = nowMs
        )
    }
}

@Entity(
    tableName = "headphone_profiles",
    indices = [Index("boundDeviceId"), Index("boundRouteKind")]
)
data class HeadphoneProfileEntity(
    @PrimaryKey val id: String,
    val manufacturer: String,
    val model: String,
    val notes: String,
    val defaultPresetId: String,
    val boundRouteKind: String,
    val boundDeviceId: String,
    val boundDeviceLabel: String,
    val autoSwitchEnabled: Boolean,
    val updatedAtMs: Long
) {
    fun toDomain(): HeadphoneProfile = HeadphoneProfile(
        id = id,
        manufacturer = manufacturer,
        model = model,
        notes = notes,
        defaultPresetId = defaultPresetId,
        boundRouteKind = boundRouteKind.takeIf { it.isNotBlank() }?.let { runCatching { AudioRouteKind.valueOf(it) }.getOrNull() },
        boundDeviceId = boundDeviceId,
        boundDeviceLabel = boundDeviceLabel,
        autoSwitchEnabled = autoSwitchEnabled
    )

    companion object {
        fun fromDomain(profile: HeadphoneProfile, nowMs: Long = System.currentTimeMillis()): HeadphoneProfileEntity =
            HeadphoneProfileEntity(
                id = profile.id,
                manufacturer = profile.manufacturer,
                model = profile.model,
                notes = profile.notes,
                defaultPresetId = profile.defaultPresetId,
                boundRouteKind = profile.boundRouteKind?.name.orEmpty(),
                boundDeviceId = profile.boundDeviceId,
                boundDeviceLabel = profile.boundDeviceLabel,
                autoSwitchEnabled = profile.autoSwitchEnabled,
                updatedAtMs = nowMs
            )
    }
}

@Dao
interface EqStudioDao {
    @Query("SELECT * FROM eq_presets ORDER BY isFavourite DESC, isFactory DESC, name ASC")
    fun observeAllPresets(): Flow<List<EqPresetEntity>>

    @Query("SELECT * FROM eq_presets WHERE id = :id LIMIT 1")
    suspend fun getPresetById(id: String): EqPresetEntity?

    @Query("SELECT COUNT(*) FROM eq_presets WHERE isFactory = 1")
    suspend fun countFactoryPresets(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreset(preset: EqPresetEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPresetsIfAbsent(presets: List<EqPresetEntity>)

    @Query("UPDATE eq_presets SET isFavourite = :fav, updatedAtMs = :nowMs WHERE id = :id")
    suspend fun setFavourite(id: String, fav: Boolean, nowMs: Long = System.currentTimeMillis())

    @Query("UPDATE eq_presets SET name = :newName, updatedAtMs = :nowMs WHERE id = :id AND isFactory = 0")
    suspend fun renameUserPreset(id: String, newName: String, nowMs: Long = System.currentTimeMillis())

    @Query("DELETE FROM eq_presets WHERE id = :id AND isFactory = 0")
    suspend fun deleteUserPreset(id: String)

    @Query("SELECT * FROM headphone_profiles ORDER BY manufacturer ASC, model ASC")
    fun observeAllHeadphoneProfiles(): Flow<List<HeadphoneProfileEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHeadphoneProfile(profile: HeadphoneProfileEntity)

    @Query("DELETE FROM headphone_profiles WHERE id = :id")
    suspend fun deleteHeadphoneProfile(id: String)
}
