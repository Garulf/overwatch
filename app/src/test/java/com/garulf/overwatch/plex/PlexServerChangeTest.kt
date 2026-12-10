package com.garulf.overwatch.plex

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.data.FakeLaunchDao
import com.garulf.overwatch.data.FakePlayDefaultDao
import com.garulf.overwatch.data.LaunchStat
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.settings.SecretStore
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PlexServerChangeTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun serverChangeClearsEveryProfile() = runBlocking {
        val playDefaults = FakePlayDefaultDao(
            listOf(
                PlayDefaultEntity("owner", "plex:1", "a"),
                PlayDefaultEntity("p00000001", "plex:2", "b"),
                PlayDefaultEntity("owner", "steam:440", "c"),
                PlayDefaultEntity("p00000001", "youtube:x", "d"),
            ),
        )
        val launches = FakeLaunchDao(
            listOf(
                LaunchStat("owner", "plex:1", 1, 1),
                LaunchStat("p00000001", "plex:2", 1, 1),
                LaunchStat("owner", "steam:440", 1, 1),
                LaunchStat("p00000001", "youtube:x", 1, 1),
            ),
        )
        val secrets = SecretStore(
            PreferenceDataStoreFactory.create(produceFile = { File(folder.root, "secrets.preferences_pb") }),
        )
        secrets.updatePlexProfileTokens {
            mapOf(
                "owner" to PlexProfileTokens("test-uuid-1", "test-user-token", "test-server-token"),
                "p00000001" to PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2"),
            )
        }

        clearPlexForEveryProfile(playDefaults, launches, secrets)

        assertEquals(listOf("steam:440", "youtube:x"), playDefaults.rows.value.map { it.itemKey })
        assertEquals(listOf("steam:440", "youtube:x"), launches.rows.value.map { it.itemKey })
        val tokens = secrets.plexProfileTokens.first()
        assertEquals(listOf<String?>(null, null), tokens.values.map { it.serverToken })
        assertEquals(listOf("test-user-token", "test-user-token"), tokens.values.map { it.userToken })
        assertEquals(setOf("owner", "p00000001"), tokens.keys)
    }
}
