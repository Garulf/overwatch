package com.garulf.overwatch.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

object SettingsKeys {
    val LOCATION_JSON = stringPreferencesKey("location_json")
    val TEMPERATURE_UNIT = stringPreferencesKey("temperature_unit")
    val LOW_EFFECTS = booleanPreferencesKey("low_effects")

    val all: List<Preferences.Key<*>> = listOf(LOCATION_JSON, TEMPERATURE_UNIT, LOW_EFFECTS)
}

class SettingsStore(
    private val dataStore: DataStore<Preferences>,
    private val defaultUnit: TemperatureUnit,
) {
    val settings: Flow<LauncherSettings> = dataStore.data.map { prefs ->
        LauncherSettings(
            location = prefs[SettingsKeys.LOCATION_JSON]?.let(::decodeLocation),
            unit = prefs[SettingsKeys.TEMPERATURE_UNIT]?.let(::decodeUnit) ?: defaultUnit,
            lowEffects = prefs[SettingsKeys.LOW_EFFECTS] ?: false,
        )
    }

    suspend fun setLocation(location: GeoLocation?) {
        dataStore.edit { prefs ->
            if (location == null) {
                prefs.remove(SettingsKeys.LOCATION_JSON)
            } else {
                prefs[SettingsKeys.LOCATION_JSON] = Json.encodeToString(GeoLocation.serializer(), location)
            }
        }
    }

    suspend fun setUnit(unit: TemperatureUnit) {
        dataStore.edit { it[SettingsKeys.TEMPERATURE_UNIT] = unit.name }
    }

    suspend fun setLowEffects(enabled: Boolean) {
        dataStore.edit { it[SettingsKeys.LOW_EFFECTS] = enabled }
    }

    private fun decodeLocation(json: String): GeoLocation? =
        runCatching { Json.decodeFromString(GeoLocation.serializer(), json) }.getOrNull()

    private fun decodeUnit(name: String): TemperatureUnit? =
        TemperatureUnit.entries.firstOrNull { it.name == name }
}
