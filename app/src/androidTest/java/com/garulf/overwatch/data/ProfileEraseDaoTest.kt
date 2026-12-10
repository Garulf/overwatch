package com.garulf.overwatch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.plex.ListKeys
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.RoomPlexCache
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class ProfileEraseDaoTest {
    private lateinit var db: OverwatchDatabase

    private val owner = "owner"
    private val kid = "p00000001"

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OverwatchDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    private fun movie(key: String, viewOffsetMs: Long) = PlexItem(
        ratingKey = key, kind = PlexKind.MOVIE, title = "Title $key", titleSort = null, year = null, summary = null,
        thumb = null, art = null, durationMs = null, addedAt = null, sectionKey = null, parentRatingKey = null,
        grandparentRatingKey = null, parentTitle = null, grandparentTitle = null, grandparentThumb = null,
        grandparentArt = null, index = null, parentIndex = null, leafCount = null, childCount = null,
        resolution = null, viewOffsetMs = viewOffsetMs, viewCount = 0, lastViewedAt = null, viewedLeafCount = null,
    )

    private fun game(profile: String) = SteamGameEntity(profile, 440, "Test Game", 10, 1, null)

    private suspend fun seed(profile: String) {
        db.launchDao().recordLaunch(profile, "app:test", 1)
        db.appPrefDao().upsert(AppPref(profile, "test.pkg", pinned = true, hidden = false, pinOrder = 0))
        db.playDefaultDao().upsert(PlayDefaultEntity(profile, "plex:1", "RESUME"))
        RoomPlexCache(db.plexDao()).replaceList(profile, ListKeys.CONTINUE, listOf(movie("1", 5_000)), 10)
        db.steamDao().replaceGames(profile, "76561198000000001", listOf(game(profile)), 10)
    }

    private suspend fun assertSeeded(profile: String) {
        assertEquals(1, db.launchDao().observe(profile).first().size)
        assertEquals(1, db.appPrefDao().observe(profile).first().size)
        assertEquals("RESUME", db.playDefaultDao().observe(profile, "plex:1").first())
        assertEquals(10L, db.plexDao().fetchedAt(profile, ListKeys.CONTINUE))
        assertEquals(1, db.plexDao().observeRows(profile, ListKeys.CONTINUE).first().size)
        assertEquals(5_000L, db.plexDao().observeRow(profile, "1").first()?.viewOffsetMs)
        assertEquals(1, db.steamDao().observeGames(profile).first().size)
        assertEquals(10L, db.steamDao().fetchedAt(profile, "steam:owned:76561198000000001"))
    }

    @Test
    fun deleteProfileTouchesOnlyThatProfile() = runBlocking {
        seed(owner)
        seed(kid)

        db.appPrefDao().deleteProfile(kid)
        db.launchDao().deleteProfile(kid)
        db.playDefaultDao().deleteProfile(kid)
        db.plexDao().deleteProfile(kid)
        db.steamDao().clearProfile(kid)

        assertSeeded(owner)
        assertEquals(0, db.launchDao().observe(kid).first().size)
        assertEquals(0, db.appPrefDao().observe(kid).first().size)
        assertNull(db.playDefaultDao().observe(kid, "plex:1").first())
        assertNull(db.plexDao().fetchedAt(kid, ListKeys.CONTINUE))
        assertEquals(0, db.plexDao().observeRows(kid, ListKeys.CONTINUE).first().size)
        assertNull(db.plexDao().observeRow(kid, "1").first()?.viewOffsetMs)
        assertEquals(0, db.steamDao().observeGames(kid).first().size)
        assertNull(db.steamDao().fetchedAt(kid, "steam:owned:76561198000000001"))
    }
}
