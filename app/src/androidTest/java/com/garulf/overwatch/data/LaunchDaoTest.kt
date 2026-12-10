package com.garulf.overwatch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class LaunchDaoTest {
    private lateinit var db: OverwatchDatabase

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OverwatchDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun clearPlexStatsAllClearsEveryProfileAndKeepsNonPlex() = runBlocking {
        val dao = db.launchDao()
        dao.recordLaunch("owner", "plex:7", 100)
        dao.recordLaunch("owner", "app:pkg.a", 100)
        dao.recordLaunch("owner", "steam:440", 100)
        dao.recordLaunch("guest", "plex:7", 100)
        dao.recordLaunch("guest", "youtube:abc", 100)
        dao.clearPlexStatsAll()
        assertEquals(listOf("app:pkg.a", "steam:440"), dao.observe("owner").first().map { it.itemKey }.sorted())
        assertEquals(listOf("youtube:abc"), dao.observe("guest").first().map { it.itemKey })
    }

    @Test
    fun recordTwiceIncrementsCount() = runBlocking {
        val dao = db.launchDao()
        dao.recordLaunch("owner", "app:pkg.a", 100)
        dao.recordLaunch("owner", "app:pkg.a", 250)
        val stat = dao.observe("owner").first().single()
        assertEquals(2, stat.launchCount)
        assertEquals(250L, stat.lastLaunchedAt)
    }

    @Test
    fun latestIsTheMostRecentLaunchOfThatProfile() = runBlocking {
        val dao = db.launchDao()
        dao.recordLaunch("owner", "app:pkg.a", 100)
        dao.recordLaunch("owner", "plex:7", 300)
        dao.recordLaunch("guest", "steam:440", 500)
        assertEquals("plex:7", dao.latest("owner")?.itemKey)
        assertNull(dao.latest("nobody"))
    }
}
