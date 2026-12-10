package com.garulf.overwatch.plex.play

import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.data.PlayDefaultEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoomPlayDefaultStoreTest {
    private class FakeDao(initial: List<PlayDefaultEntity> = emptyList()) : PlayDefaultDao {
        val rows = MutableStateFlow(initial)

        override fun observe(profileId: String, itemKey: String): Flow<String?> =
            rows.map { list -> list.firstOrNull { it.profileId == profileId && it.itemKey == itemKey }?.option }

        override suspend fun all(): List<PlayDefaultEntity> = rows.value

        override suspend fun upsert(entity: PlayDefaultEntity) {
            rows.value = rows.value.filterNot { it.profileId == entity.profileId && it.itemKey == entity.itemKey } + entity
        }

        override suspend fun deleteProfile(profileId: String) {
            rows.value = rows.value.filter { it.profileId != profileId }
        }

        override suspend fun clearPlex(profileId: String) {
            rows.value = rows.value.filterNot { it.profileId == profileId && it.itemKey.startsWith("plex:") }
        }

        override suspend fun insertAll(entities: List<PlayDefaultEntity>) {
            rows.value = rows.value + entities
        }
    }

    @Test
    fun setThenObserveMapsTheEnum() = runTest {
        val store = RoomPlayDefaultStore(FakeDao())
        store.set("owner", "plex:7", PlayOption.FROM_START)
        assertEquals(PlayOption.FROM_START, store.observe("owner", "plex:7").first())
    }

    @Test
    fun unknownStoredStringMapsToNull() = runTest {
        val store = RoomPlayDefaultStore(FakeDao(listOf(PlayDefaultEntity("owner", "plex:7", "BOGUS"))))
        assertNull(store.observe("owner", "plex:7").first())
    }

    @Test
    fun serverChangeKeepsGameDefaults() = runTest {
        val dao = FakeDao(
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
        val dao = FakeDao(listOf(PlayDefaultEntity("owner", "plex:1", "RESUME"), PlayDefaultEntity("guest", "plex:2", "RESUME")))
        RoomPlayDefaultStore(dao).replaceProfile("owner", listOf(PlayDefaultEntity("owner", "plex:7", "FROM_START")))
        assertEquals(
            setOf(PlayDefaultEntity("guest", "plex:2", "RESUME"), PlayDefaultEntity("owner", "plex:7", "FROM_START")),
            dao.rows.value.toSet(),
        )
    }
}
