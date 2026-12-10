package com.garulf.overwatch.plex.play

import com.garulf.overwatch.data.FakePlayDefaultDao
import com.garulf.overwatch.data.PlayDefaultEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoomPlayDefaultStoreTest {
    @Test
    fun setThenObserveMapsTheEnum() = runTest {
        val store = RoomPlayDefaultStore(FakePlayDefaultDao())
        store.set("owner", "plex:7", PlayOption.FROM_START)
        assertEquals(PlayOption.FROM_START, store.observe("owner", "plex:7").first())
    }

    @Test
    fun unknownStoredStringMapsToNull() = runTest {
        val store = RoomPlayDefaultStore(FakePlayDefaultDao(listOf(PlayDefaultEntity("owner", "plex:7", "BOGUS"))))
        assertNull(store.observe("owner", "plex:7").first())
    }

    @Test
    fun serverChangeKeepsGameDefaults() = runTest {
        val dao = FakePlayDefaultDao(
            listOf(
                PlayDefaultEntity("owner", "plex:7", "FROM_START"),
                PlayDefaultEntity("owner", "plex:8", "RESUME"),
                PlayDefaultEntity("owner", "steam:440", "MOONLIGHT"),
                PlayDefaultEntity("owner", "hostapp:desktop", "MOONLIGHT"),
            ),
        )
        RoomPlayDefaultStore(dao).clearPlex("owner")
        assertEquals(
            setOf(PlayDefaultEntity("owner", "steam:440", "MOONLIGHT"), PlayDefaultEntity("owner", "hostapp:desktop", "MOONLIGHT")),
            dao.rows.value.toSet(),
        )
    }

    @Test
    fun replaceProfileKeepsOtherProfiles() = runTest {
        val dao = FakePlayDefaultDao(listOf(PlayDefaultEntity("owner", "plex:1", "RESUME"), PlayDefaultEntity("guest", "plex:2", "RESUME")))
        RoomPlayDefaultStore(dao).replaceProfile("owner", listOf(PlayDefaultEntity("owner", "plex:7", "FROM_START")))
        assertEquals(
            setOf(PlayDefaultEntity("guest", "plex:2", "RESUME"), PlayDefaultEntity("owner", "plex:7", "FROM_START")),
            dao.rows.value.toSet(),
        )
    }
}
