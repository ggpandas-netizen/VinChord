package com.vinchord.player

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.vinchord.player.data.local.TrackEntity
import com.vinchord.player.data.local.VinChordDatabase
import com.vinchord.player.update.UpdateChangelogStore
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class VinChordBetaInstrumentedTest {

    private lateinit var db: VinChordDatabase

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        db = Room.inMemoryDatabaseBuilder(context, VinChordDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun trackDao_persistsAndUpdatesStarRating() = runBlocking {
        val track = TrackEntity(
            contentUri = "content://media/external/audio/beta_test_1",
            title = "Beta Test Track",
            artist = "VinChord Artist",
            codec = "FLAC",
            sampleRateHz = 96_000,
            bitDepth = 24,
            rating = 0
        )
        val insertedId = db.trackDao().insertTrack(track)
        val inserted = db.trackDao().getById(insertedId)
        assertNotNull(inserted)
        assertEquals(0, inserted!!.rating)

        db.trackDao().setRating(insertedId, 5)
        val reloaded = db.trackDao().getById(insertedId)
        assertNotNull(reloaded)
        assertEquals(5, reloaded!!.rating)
    }

    @Test
    fun updateChangelogStore_loadsBundledBeta1Entry() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = UpdateChangelogStore(context)
        val entries = store.loadMergedHistory(installedVersionCode = 303)
        assertTrue(entries.isNotEmpty())
        assertEquals(303, entries.first().versionCode)
        assertEquals("1.0.0-beta.1", entries.first().versionName)
    }
}
