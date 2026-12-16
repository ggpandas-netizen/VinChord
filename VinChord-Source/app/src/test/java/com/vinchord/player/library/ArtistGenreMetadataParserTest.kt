package com.vinchord.player.library

import com.vinchord.player.data.local.TrackEntity
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Build 79 regression tests for [ArtistMetadataParser] and [GenreMetadataParser].
 */
class ArtistGenreMetadataParserTest {

    private fun track(
        id: Long,
        artist: String = "Unknown Artist",
        featured: String = "",
        genre: String = "",
        playCount: Int = 0,
        art: String = ""
    ) = TrackEntity(
        id = id,
        contentUri = "content://media/$id",
        title = "Track $id",
        artist = artist,
        featuredArtists = featured,
        genre = genre,
        playCount = playCount,
        artworkUri = art
    )

    @Test
    fun splitsCollaborationsIntoIndividualCanonicalArtists() {
        val parsed = ArtistMetadataParser.parseArtists(
            artist = "Arjun Kanungo, Momina Mustehsan",
            featuredArtists = "Kunaal Vermaa"
        )
        assertEquals(listOf("Arjun Kanungo", "Momina Mustehsan", "Kunaal Vermaa"), parsed)
    }

    @Test
    fun preservesProtectedBandNamesContainingAmpersandOrComma() {
        assertEquals(
            listOf("Simon & Garfunkel"),
            ArtistMetadataParser.parseArtists("Simon & Garfunkel")
        )
        assertEquals(
            listOf("Above & Beyond", "Zoë Johnston"),
            ArtistMetadataParser.parseArtists("Above & Beyond feat. Zoë Johnston")
        )
    }

    @Test
    fun aggregatesPrimaryAndCollaborationTracksAcrossCanonicalArtists() {
        val t1 = track(1L, artist = "Arijit Singh", playCount = 10)
        val t2 = track(2L, artist = "Martin Garrix; Arijit Singh", playCount = 5)
        val buckets = ArtistMetadataParser.buildCanonicalArtists(listOf(t1, t2))
        val arijit = buckets.first { it.name == "Arijit Singh" }
        assertEquals(2, arijit.tracks.size)
        assertEquals(1, arijit.primaryTracks.size)
        assertEquals(1, arijit.collaborationTracks.size)
        assertEquals(15, arijit.totalPlayCount)
    }

    @Test
    fun decodesId3v1NumericGenreCodesAndNormalizesSynonyms() {
        assertEquals(listOf("Rock"), GenreMetadataParser.parseGenres("(17)"))
        assertEquals(listOf("Pop"), GenreMetadataParser.parseGenres("13"))
        assertEquals(listOf("Hip-Hop", "R&B"), GenreMetadataParser.parseGenres("hip hop / RnB"))
        assertEquals(listOf("Bollywood", "Soundtrack"), GenreMetadataParser.parseGenres("Hindi Film; OST"))
        assertEquals(listOf("Uncategorized"), GenreMetadataParser.parseGenres("   "))
    }

    @Test
    fun buildsGenreBucketsWithDeduplicatedCollageAndArtistCounts() {
        val list = listOf(
            track(1L, artist = "Artist A, Artist B", genre = "Pop / Indie", playCount = 4, art = "art1"),
            track(2L, artist = "Artist B", genre = "pop", playCount = 6, art = "art2")
        )
        val buckets = GenreMetadataParser.buildCanonicalGenres(list)
        val pop = buckets.first { it.name == "Pop" }
        assertEquals(2, pop.tracks.size)
        assertEquals(2, pop.artistCount)
        assertEquals(10, pop.totalPlayCount)
        assertEquals(listOf("art1", "art2"), pop.collageArtUris)
    }
}
