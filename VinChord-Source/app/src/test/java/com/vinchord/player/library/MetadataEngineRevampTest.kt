package com.vinchord.player.library

import com.vinchord.player.data.local.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Phase A — Metadata & Artwork Engine Revamp unit test suite:
 * - Image magic-byte validation (JPEG, PNG, WebP vs corrupt/empty payloads)
 * - Cached artwork health verification & stale MediaStore albumart detection
 * - External file edit detection via (dateModified, fileSizeBytes)
 * - Preserving original dateAdded while updating externally edited metadata/artwork/ISRC
 */
class MetadataEngineRevampTest {

    @Test
    fun imageValidator_acceptsRealHeadersAndRejectsCorruptPayloads() {
        val jpeg = ByteArray(64).apply { this[0] = 0xFF.toByte(); this[1] = 0xD8.toByte(); this[2] = 0xFF.toByte() }
        val png = ByteArray(64).apply { this[0] = 0x89.toByte(); this[1] = 0x50; this[2] = 0x4E; this[3] = 0x47 }
        val webp = ByteArray(64).apply {
            "RIFF".toByteArray().copyInto(this, 0)
            "WEBP".toByteArray().copyInto(this, 8)
        }
        val corrupt = ByteArray(64) { 0x00 }
        val tiny = byteArrayOf(0xFF.toByte(), 0xD8.toByte())

        assertTrue(AudioTagReader.isValidImageBytes(jpeg))
        assertTrue(AudioTagReader.isValidImageBytes(png))
        assertTrue(AudioTagReader.isValidImageBytes(webp))
        assertFalse(AudioTagReader.isValidImageBytes(corrupt))
        assertFalse(AudioTagReader.isValidImageBytes(tiny))
        assertFalse(AudioTagReader.isValidImageBytes(null))
    }

    @Test
    fun artworkHealth_detectsMissingCorruptAndStaleMediaStoreUris() {
        val tempDir = kotlin.io.path.createTempDirectory("vinchord_art_test").toFile()
        try {
            val goodJpeg = File(tempDir, "good.jpg").apply {
                writeBytes(ByteArray(64).apply { this[0] = 0xFF.toByte(); this[1] = 0xD8.toByte(); this[2] = 0xFF.toByte() })
            }
            val brokenFile = File(tempDir, "broken.jpg").apply {
                writeBytes(ByteArray(64) { 0x11 })
            }
            val missingFile = File(tempDir, "deleted.jpg")

            assertTrue(AudioTagReader.isCachedArtworkHealthy(goodJpeg.toURI().toString()))
            assertFalse(AudioTagReader.isCachedArtworkHealthy(brokenFile.toURI().toString()))
            assertFalse(AudioTagReader.isCachedArtworkHealthy(missingFile.toURI().toString()))
            assertFalse(AudioTagReader.isCachedArtworkHealthy(""))

            assertTrue(AudioTagReader.isStaleMediaStoreAlbumArt("content://media/external/audio/albumart/42"))
            assertFalse(AudioTagReader.isStaleMediaStoreAlbumArt(goodJpeg.toURI().toString()))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun scanner_detectsExternalFileModificationByMtimeOrSize() {
        val base = TrackEntity(
            id = 10L,
            contentUri = "content://local/10",
            filePath = "/Music/Aahista.flac",
            title = "Aahista",
            artist = "Khatth",
            album = "Aahista",
            durationMs = 262_000L,
            fileSizeBytes = 32_000_000L,
            dateAdded = 1_700_000_000_000L,
            dateModified = 1_700_000_100_000L
        )
        val unchanged = base.copy()
        val mtimeChanged = base.copy(dateModified = 1_700_000_999_000L)
        val sizeChanged = base.copy(fileSizeBytes = 32_450_000L)

        assertFalse(LocalMusicScanner.hasExternalFileChanged(base, unchanged))
        assertTrue(LocalMusicScanner.hasExternalFileChanged(base, mtimeChanged))
        assertTrue(LocalMusicScanner.hasExternalFileChanged(base, sizeChanged))
    }

    @Test
    fun mergeRefreshedTrack_preservesDateAddedAndUserStateWhileUpdatingMetaAndArtwork() {
        val existing = TrackEntity(
            id = 55L,
            contentUri = "content://local/55",
            filePath = "/Music/Japanese/Hanagumori.flac",
            title = "Old Title",
            artist = "Old Artist",
            album = "Old Album",
            artworkUri = "file:///old_broken.jpg",
            isrc = "",
            embeddedLyrics = "",
            isFavourite = true,
            playCount = 14,
            dateAdded = 1_650_000_000_000L,
            dateModified = 1_650_000_000_000L,
            fileSizeBytes = 25_000_000L
        )
        val refreshed = existing.copy(
            title = "花曇り",
            artist = "CHIAKI SATO",
            album = "Hanagumori",
            artworkUri = "file:///art_cache/newhash.jpg",
            isrc = "JPPO02300123",
            embeddedLyrics = "[00:10.00]渡しそびれたまま",
            isFavourite = false,
            playCount = 0,
            dateAdded = 1_790_000_000_000L,
            dateModified = 1_790_000_000_000L,
            fileSizeBytes = 25_500_000L
        )

        val merged = LocalMusicScanner.mergePreservingUserHistory(existing, refreshed)
        assertEquals(55L, merged.id)
        assertEquals("花曇り", merged.title)
        assertEquals("CHIAKI SATO", merged.artist)
        assertEquals("file:///art_cache/newhash.jpg", merged.artworkUri)
        assertEquals("JPPO02300123", merged.isrc)
        assertEquals("[00:10.00]渡しそびれたまま", merged.embeddedLyrics)
        // User history & original dateAdded strictly preserved!
        assertTrue(merged.isFavourite)
        assertEquals(14, merged.playCount)
        assertEquals(1_650_000_000_000L, merged.dateAdded)
        assertEquals(1_790_000_000_000L, merged.dateModified)
    }
}
