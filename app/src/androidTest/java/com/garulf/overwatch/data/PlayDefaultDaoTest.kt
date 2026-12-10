package com.garulf.overwatch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class PlayDefaultDaoTest {
    private lateinit var db: OverwatchDatabase

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OverwatchDatabase::class.java).build()
    }

    @After
    fun close() = db.close()

    @Test
    fun clearPlexKeepsNonPlexAndOtherProfiles() = runBlocking {
        val dao = db.playDefaultDao()
        val survivors = listOf(
            PlayDefaultEntity("owner", "game:12", "RESUME"),
            PlayDefaultEntity("owner", "steam:440", "MOONLIGHT"),
            PlayDefaultEntity("owner", "hostapp:desktop", "MOONLIGHT"),
            PlayDefaultEntity("guest", "plex:7", "RESUME"),
        )
        dao.insertAll(survivors + PlayDefaultEntity("owner", "plex:7", "FROM_START"))
        dao.clearPlex("owner")
        assertEquals(survivors.toSet(), dao.all().toSet())
    }
}
