package com.vinchord.player.library.audioidentity

import java.util.concurrent.ConcurrentHashMap

/**
 * Lock-free in-memory cache of verified [AudioIdentity] records keyed by mediaId.
 * Automatically invalidates when fileSizeBytes, lastModifiedMs, or analysisVersion changes.
 */
class AudioIdentityCache {
    private val map = ConcurrentHashMap<Long, AudioIdentity>()

    fun getIfFresh(mediaId: Long, fileSizeBytes: Long, lastModifiedMs: Long): AudioIdentity? {
        val hit = map[mediaId] ?: return null
        return if (hit.analysisVersion == AUDIO_IDENTITY_ANALYSIS_VERSION &&
            hit.fileSizeBytes == fileSizeBytes &&
            hit.lastModifiedMs == lastModifiedMs
        ) {
            hit
        } else {
            null
        }
    }

    fun get(mediaId: Long): AudioIdentity? = map[mediaId]

    fun put(identity: AudioIdentity) {
        map[identity.mediaId] = identity
    }

    fun putAll(identities: List<AudioIdentity>) {
        for (id in identities) {
            map[id.mediaId] = id
        }
    }

    fun snapshot(): Map<Long, AudioIdentity> = map.toMap()

    fun clear() = map.clear()
}
