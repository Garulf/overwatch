package com.garulf.overwatch.settings

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.shelf.AppOrder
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
    fun everyKeyIsListed() {
        assertEquals(
            setOf("location_json", "temperature_unit", "low_effects", "apps_order"),
            SettingsKeys.all.map { it.name }.toSet(),
        )
        assertTrue(SettingsKeys.all.size == 4)
    }
}
