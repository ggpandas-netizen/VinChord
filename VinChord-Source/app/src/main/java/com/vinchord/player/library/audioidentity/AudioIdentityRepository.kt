package com.vinchord.player.library.audioidentity

import android.content.Context
import com.vinchord.player.data.local.AudioIdentityDao
import com.vinchord.player.data.local.AudioIdentityEntity
import com.vinchord.player.data.local.TrackEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/**
 * Independent, non-blocking repository coordinating [AudioFileInspector], [AudioIdentityCache],
 * and Room [AudioIdentityDao]. Skips unchanged files and supports safe cancellation.
 */
class AudioIdentityRepository(
    context: Context,
    private val dao: AudioIdentityDao,
    private val inspector: AudioFileInspector = AudioFileInspector(context.applicationContext),
    private val cache: AudioIdentityCache = AudioIdentityCache()
) {
    private val scanSemaphore = Semaphore(permits = 4)

    fun observeAllIdentities(): Flow<Map<Long, AudioIdentity>> =
        dao.observeAll().map { entities ->
            val mapped = entities.map { it.toDomain() }
            cache.putAll(mapped)
            mapped.associateBy { it.mediaId }
        }

    suspend fun getOrInspect(track: TrackEntity): AudioIdentity {
        cache.getIfFresh(track.id, track.fileSizeBytes, track.dateModified)?.let { return it }

        val dbHit = withContext(Dispatchers.IO) { dao.getByMediaId(track.id)?.toDomain() }
        if (dbHit != null &&
            dbHit.analysisVersion == AUDIO_IDENTITY_ANALYSIS_VERSION &&
            dbHit.fileSizeBytes == track.fileSizeBytes &&
            dbHit.lastModifiedMs == track.dateModified
        ) {
            cache.put(dbHit)
            return dbHit
        }

        val inspected = withContext(Dispatchers.IO) {
            scanSemaphore.withPermit {
                inspector.inspectTrack(track)
            }
        }
        cache.put(inspected)
        withContext(Dispatchers.IO) {
            dao.upsert(inspected.toEntity())
        }
        return inspected
    }

    suspend fun inspectBatchAsync(tracks: List<TrackEntity>) = withContext(Dispatchers.IO) {
        if (tracks.isEmpty()) return@withContext
        val existing = dao.getAllSnapshot().associateBy { it.mediaId }
        val toInspect = tracks.filter { t ->
            val prev = existing[t.id]
            prev == null ||
                prev.analysisVersion != AUDIO_IDENTITY_ANALYSIS_VERSION ||
                prev.fileSizeBytes != t.fileSizeBytes ||
                prev.lastModifiedMs != t.dateModified
        }
        if (toInspect.isEmpty()) return@withContext

        coroutineScope {
            val results = toInspect.map { track ->
                async {
                    try {
                        scanSemaphore.withPermit {
                            inspector.inspectTrack(track)
                        }
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                        null
                    }
                }
            }.awaitAll().filterNotNull()

            if (results.isNotEmpty()) {
                cache.putAll(results)
                dao.upsertAll(results.map { it.toEntity() })
            }
        }
    }

    private fun AudioIdentityEntity.toDomain(): AudioIdentity = AudioIdentity(
        mediaId = mediaId,
        fileUri = fileUri,
        fileSizeBytes = fileSizeBytes,
        lastModifiedMs = lastModifiedMs,
        container = runCatching { AudioContainerFormat.valueOf(container) }.getOrDefault(AudioContainerFormat.UNKNOWN),
        codec = runCatching { AudioCodecId.valueOf(codec) }.getOrDefault(AudioCodecId.UNKNOWN),
        sampleRateHz = sampleRateHz,
        bitDepth = bitDepth,
        channelCount = channelCount,
        channelLayoutLabel = channelLayoutLabel,
        bitrateKbps = bitrateKbps,
        encodingMode = runCatching { EncodingMode.valueOf(encodingMode) }.getOrDefault(EncodingMode.UNKNOWN),
        encodingClass = runCatching { EncodingClass.valueOf(encodingClass) }.getOrDefault(EncodingClass.UNKNOWN),
        qualityClass = runCatching { QualityClass.valueOf(qualityClass) }.getOrDefault(QualityClass.UNKNOWN),
        verificationState = runCatching { VerificationState.valueOf(verificationState) }.getOrDefault(VerificationState.UNVERIFIED),
        provenanceConfidence = runCatching { ProvenanceConfidence.valueOf(provenanceConfidence) }.getOrDefault(ProvenanceConfidence.UNKNOWN_PROVENANCE),
        suspiciousTranscodeFlag = suspiciousTranscodeFlag,
        codecSpecificNotes = codecSpecificNotes,
        analysisVersion = analysisVersion
    )

    private fun AudioIdentity.toEntity(): AudioIdentityEntity = AudioIdentityEntity(
        mediaId = mediaId,
        fileUri = fileUri,
        fileSizeBytes = fileSizeBytes,
        lastModifiedMs = lastModifiedMs,
        container = container.name,
        codec = codec.name,
        sampleRateHz = sampleRateHz,
        bitDepth = bitDepth,
        channelCount = channelCount,
        channelLayoutLabel = channelLayoutLabel,
        bitrateKbps = bitrateKbps,
        encodingMode = encodingMode.name,
        encodingClass = encodingClass.name,
        qualityClass = qualityClass.name,
        verificationState = verificationState.name,
        provenanceConfidence = provenanceConfidence.name,
        suspiciousTranscodeFlag = suspiciousTranscodeFlag,
        codecSpecificNotes = codecSpecificNotes,
        analysisVersion = analysisVersion
    )
}
