package com.garulf.overwatch.backup

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shelf.AppOrder
import java.time.Instant
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupServiceTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val chicago = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)
    private val owner = "owner"

    private fun service(store: com.garulf.overwatch.settings.SettingsStore, prefs: AppPrefStore) =
        BackupService(store, prefs, deviceName = { "Test TV" }, clock = { Instant.parse("2026-12-08T18:05:00Z") })

    @Test
    fun roundTripRestoresEverything() = runBlocking {
        val store = settingsStore(dataStore(folder.root, "a"))
        val prefs = FakeAppPrefStore(
            listOf(
                AppPref(owner, "plex", pinned = true, hidden = false, pinOrder = 0),
                AppPref(owner, "crossyroad", pinned = false, hidden = true, pinOrder = 0),
            ),
        )
        store.setLocation(chicago)
        store.setUnit(TemperatureUnit.CELSIUS)
        store.setLowEffects(true)
        store.setAppsOrder(AppOrder.MOST_USED)
        val originalPrefs = prefs.prefs
        val service = service(store, prefs)
        val snapshot = service.snapshot(includeSecrets = false)

        store.setLocation(null)
        store.setUnit(TemperatureUnit.FAHRENHEIT)
        store.setLowEffects(false)
        store.setAppsOrder(AppOrder.A_TO_Z)
        prefs.prefs = listOf(AppPref(owner, "plex", pinned = false, hidden = true, pinOrder = 5))

        service.apply(snapshot)

        val restored = store.settings.first()
        assertEquals(chicago, restored.location)
        assertEquals(TemperatureUnit.CELSIUS, restored.unit)
        assertTrue(restored.lowEffects)
        assertEquals(AppOrder.MOST_USED, restored.appsOrder)
        assertEquals(originalPrefs.toSet(), prefs.prefs.toSet())
    }

    private val sampleValues: Map<Preferences.Key<*>, Any> = mapOf(
        Pair(SettingsKeys.LOCATION_JSON, Json.encodeToString(GeoLocation.serializer(), chicago)),
        Pair(SettingsKeys.TEMPERATURE_UNIT, TemperatureUnit.CELSIUS.name),
        Pair(SettingsKeys.LOW_EFFECTS, true),
        Pair(SettingsKeys.APPS_ORDER, AppOrder.MOST_USED.name),
    )

    @Test
    fun everyDeclaredSettingsKeyIsListedInAll() {
        val declared = SettingsKeys::class.java.declaredFields
            .filter { Preferences.Key::class.java.isAssignableFrom(it.type) }
            .map { field -> field.isAccessible = true; field.get(SettingsKeys) as Preferences.Key<*> }
        assertEquals(declared.toSet(), SettingsKeys.all.toSet())
    }

    @Test
    fun everySettingsKeyIsCovered() = runBlocking {
        assertEquals(SettingsKeys.all.toSet(), sampleValues.keys)
        val a = dataStore(folder.root, "a")
        val b = dataStore(folder.root, "b")
        a.edit { prefs ->
            sampleValues.forEach { (key, value) -> prefs.setAny(key, value) }
        }
        val snapshot = service(settingsStore(a), FakeAppPrefStore()).snapshot(includeSecrets = false)

        service(settingsStore(b), FakeAppPrefStore()).apply(snapshot)

        val copied = b.data.first()
        SettingsKeys.all.forEach { key ->
            assertEquals(key.name, sampleValues[key], copied[key])
        }
    }

    @Test
    fun pinsForMissingAppsKept() = runBlocking {
        val prefs = FakeAppPrefStore()
        val backup = service(settingsStore(dataStore(folder.root, "a")), prefs).snapshot(false).copy(
            profiles = listOf(ProfileSection(owner, listOf(AppPrefEntry("not.installed.app", true, false, 0)))),
        )
        service(settingsStore(dataStore(folder.root, "b")), prefs).apply(backup)
        assertEquals(listOf(AppPref(owner, "not.installed.app", true, false, 0)), prefs.prefs)
    }

    @Test
    fun secretsOmittedByDefault() = runBlocking {
        val service = service(settingsStore(dataStore(folder.root, "a")), FakeAppPrefStore())
        assertNull(service.snapshot(false).secrets)
        assertTrue(service.snapshot(true).secrets != null)
    }
}

@Suppress("UNCHECKED_CAST")
private fun androidx.datastore.preferences.core.MutablePreferences.setAny(key: Preferences.Key<*>, value: Any) {
    when (value) {
        is String -> this[key as Preferences.Key<String>] = value
        is Boolean -> this[key as Preferences.Key<Boolean>] = value
        else -> error("add a sample type for ${key.name}")
    }
}
