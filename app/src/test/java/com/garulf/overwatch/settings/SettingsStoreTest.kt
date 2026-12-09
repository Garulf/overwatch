package com.garulf.overwatch.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.garulf.overwatch.shelf.AppOrder
import androidx.datastore.preferences.core.emptyPreferences
import com.garulf.overwatch.plex.PlexServerConfig
import java.io.IOException
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SettingsStoreTest {
    @get:Rule
    val folder = TemporaryFolder()

    private fun store() = SettingsStore(
        PreferenceDataStoreFactory.create(produceFile = { File(folder.root, "s.preferences_pb") }),
        TemperatureUnit.FAHRENHEIT,
    )

    @Test
    fun defaultsApplyWhenEmpty() = runBlocking {
        val settings = store().settings.first()
        assertNull(settings.location)
        assertEquals(TemperatureUnit.FAHRENHEIT, settings.unit)
        assertEquals(false, settings.lowEffects)
        assertEquals(AppOrder.A_TO_Z, settings.appsOrder)
    }

    @Test
    fun valuesRoundTrip() = runBlocking {
        val store = store()
        val place = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)
        store.setLocation(place)
        store.setUnit(TemperatureUnit.CELSIUS)
        store.setLowEffects(true)
        store.setAppsOrder(AppOrder.MOST_USED)
        assertEquals(
            LauncherSettings(place, TemperatureUnit.CELSIUS, true, AppOrder.MOST_USED),
            store.settings.first(),
        )
        store.setLocation(null)
        assertNull(store.settings.first().location)
    }

    @Test
    fun plexServerRoundTrip() = runBlocking {
        val store = store()
        val server = PlexServerConfig("0123456789abcdef0123456789abcdef01234567", "Test Server", listOf("http://192.168.1.10:32400"), "http://192.168.1.10:32400")
        store.setPlexServer(server)
        assertEquals(server, store.settings.first().plexServer)
        store.setPlexServer(null)
        assertNull(store.settings.first().plexServer)
    }

    @Test
    fun settingsFlowSurvivesReadError() = runBlocking {
        val backing = MutableStateFlow<Preferences>(emptyPreferences())
        var reads = 0
        val flaky = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow {
                if (reads++ == 0) throw IOException("disk")
                emitAll(backing)
            }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
                backing.value = transform(backing.value)
                return backing.value
            }
        }
        val store = SettingsStore(flaky, TemperatureUnit.CELSIUS, readRetryDelayMs = 1)
        val emitted = async { store.settings.transformWhile { emit(it); !it.lowEffects }.toList() }
        store.setLowEffects(true)
        val settings = withTimeout(5_000) { emitted.await() }
        assertEquals(LauncherSettings(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z), settings.first())
        assertTrue(settings.last().lowEffects)
    }

    @Test
    fun everyKeyIsListed() {
        assertEquals(
            setOf("location_json", "temperature_unit", "low_effects", "apps_order", "plex_server_json"),
            SettingsKeys.all.map { it.name }.toSet(),
        )
        assertTrue(SettingsKeys.all.size == 5)
    }

    @Test
    fun corruptFileResetsToDefaults() = runBlocking {
        val file = File(folder.root, "corrupt.preferences_pb").apply { writeBytes(byteArrayOf(1, 2, 3, 99, 100)) }
        val store = SettingsStore(
            PreferenceDataStoreFactory.create(corruptionHandler = resetOnCorruption(), produceFile = { file }),
            TemperatureUnit.FAHRENHEIT,
        )
        assertEquals(LauncherSettings(null, TemperatureUnit.FAHRENHEIT, false, AppOrder.A_TO_Z), store.settings.first())
        store.setLowEffects(true)
        assertEquals(true, store.settings.first().lowEffects)
    }

    @Test
    fun unreadableStoreEmitsDefaults() = runBlocking {
        val broken = object : DataStore<Preferences> {
            override val data: Flow<Preferences> = flow { throw IOException("disk") }
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
                throw IOException("disk")
        }
        val settings = SettingsStore(broken, TemperatureUnit.CELSIUS).settings.first()
        assertEquals(LauncherSettings(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z), settings)
    }
}
