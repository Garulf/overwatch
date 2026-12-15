package com.garulf.overwatch.update

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UpdateStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "updates.preferences_pb") }
    private val dataStore by lazy { PreferenceDataStoreFactory.create(produceFile = { file }) }
    private fun store() = UpdateStore(dataStore)

    @Test
    fun defaultsToStableWithAutoInstallOnEveryFifteenMinutes() = runBlocking {
        val store = store()

        assertEquals(UpdatePrefs(UpdateChannel.STABLE, true, UpdateInterval.MINUTES_15), store.prefs.first())
        assertNull(store.lastChecked())
        assertEquals(emptyMap<Int, Long>(), store.availableNotifiedAt())
        assertNull(store.declinedCode())
        assertNull(store.personInstall())
        assertNull(store.rejection())
    }

    @Test
    fun unknownIntervalFallsBackToDefault() = runBlocking {
        dataStore.edit { it[longPreferencesKey("interval_minutes")] = 2L }

        assertEquals(UpdateInterval.MINUTES_15, store().prefs.first().interval)
    }

    @Test
    fun settersRoundTrip() = runBlocking {
        val store = store()

        store.setChannel(UpdateChannel.BETA)
        store.setAutoInstall(false)
        store.setInterval(UpdateInterval.HOURS_12)
        store.setLastChecked(1_234L)
        store.setAvailableNotifiedAt(2_400_000, 5_000L)
        store.setAvailableNotifiedAt(2_500_000, 6_000L)
        store.setDeclinedCode(2_400_000)
        store.setPersonInstall(PersonInstall(2_500_000, 7_000L))
        store.setRejection(Rejection(2_600_000, UpdateError.SIGNATURE))

        val reread = store()
        assertEquals(UpdatePrefs(UpdateChannel.BETA, false, UpdateInterval.HOURS_12), reread.prefs.first())
        assertEquals(1_234L, reread.lastChecked())
        assertEquals(mapOf(2_400_000 to 5_000L, 2_500_000 to 6_000L), reread.availableNotifiedAt())
        assertEquals(2_400_000, reread.declinedCode())
        assertEquals(PersonInstall(2_500_000, 7_000L), reread.personInstall())
        assertEquals(Rejection(2_600_000, UpdateError.SIGNATURE), reread.rejection())

        reread.setPersonInstall(null)
        assertNull(reread.personInstall())
        reread.setRejection(null)
        assertNull(reread.rejection())
    }
}
