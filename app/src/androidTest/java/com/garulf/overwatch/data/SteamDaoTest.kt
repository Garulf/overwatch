package com.garulf.overwatch.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class SteamDaoTest {
    private lateinit var db: OverwatchDatabase
    private lateinit var dao: SteamDao

    @Before
    fun open() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, OverwatchDatabase::class.java).build()
        dao = db.steamDao()
    }

    @After
    fun close() = db.close()

    private fun game(profile: String, appId: Int) = SteamGameEntity(profile, appId, "Game $appId", 60, 0, null)

    private fun assets(appId: Int, fetchedAt: Long) = SteamAssetsEntity(appId, "c", "h", "r", "l", fetchedAt)

    @Test
    fun gamesArePerProfile() = runBlocking {
        dao.replaceGames("owner", "76561198000000001", listOf(game("owner", 1), game("owner", 2)), 10)
        dao.replaceGames("guest", "76561198000000002", listOf(game("guest", 1)), 10)
        assertEquals(listOf(1, 2), dao.observeGames("owner").first().map { it.appId })
        assertEquals(listOf(1), dao.observeGames("guest").first().map { it.appId })
        dao.clearProfile("guest")
        assertEquals(2, dao.observeGames("owner").first().size)
        assertNull(dao.storedSteamId("guest"))
    }

    @Test
    fun staleAssetIdsIncludesMissing() = runBlocking {
        dao.upsertAssets(listOf(assets(1, fetchedAt = 500), assets(2, fetchedAt = 100)))
        assertEquals(listOf(2, 3), dao.staleAssetIds(listOf(1, 2, 3), olderThan = 400))
    }

    @Test
    fun replaceGamesKeepsOnlyCurrentSteamIdRow() = runBlocking {
        dao.replaceGames("owner", "76561198000000001", listOf(game("owner", 1)), 10)
        dao.replaceGames("owner", "76561198000000002", listOf(game("owner", 2)), 20)
        assertEquals("76561198000000002", dao.storedSteamId("owner"))
        assertNull(dao.fetchedAt("owner", "steam:owned:76561198000000001"))
        assertEquals(20L, dao.fetchedAt("owner", "steam:owned:76561198000000002"))
        assertEquals(listOf(2), dao.observeGames("owner").first().map { it.appId })
    }

    @Test
    fun gameNameIsPerProfile() = runBlocking {
        dao.replaceGames("owner", "76561198000000001", listOf(game("owner", 1)), 10)
        assertEquals("Game 1", dao.gameName("owner", 1))
        assertNull(dao.gameName("guest", 1))
        assertNull(dao.gameName("owner", 2))
    }
}
