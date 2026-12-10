package com.garulf.overwatch.games.play

import com.garulf.overwatch.data.FakePlayDefaultDao
import com.garulf.overwatch.data.PlayDefaultEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GameDefaultsTest {
    @Test
    fun roundTripAndUnknownIgnored() = runTest {
        val dao = FakePlayDefaultDao(listOf(PlayDefaultEntity("owner", "steam:620", "FROM_START")))
        val store: GameDefaultStore = RoomGameDefaultStore(dao)
        assertNull(store.observe("owner", "steam:620").first())
        store.set("owner", "steam:620", GameOption.STEAM_LINK)
        assertEquals(GameOption.STEAM_LINK, store.observe("owner", "steam:620").first())
        assertNull(store.observe("guest", "steam:620").first())
    }
}
