package com.garulf.overwatch.settings

import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.shelf.AppOrder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException
import kotlinx.serialization.json.Json

object SettingsKeys {
    val LOCATION_JSON = stringPreferencesKey("location_json")
    val TEMPERATURE_UNIT = stringPreferencesKey("temperature_unit")
    val LOW_EFFECTS = booleanPreferencesKey("low_effects")

    val APPS_ORDER = stringPreferencesKey("apps_order")

    val all: List<Preferences.Key<*>> = listOf(LOCATION_JSON, TEMPERATURE_UNIT, LOW_EFFECTS, APPS_ORDER)
}

fun resetOnCorruption() = ReplaceFileCorruptionHandler<Preferences> { emptyPreferences() }

class SettingsStore(
    private val dataStore: DataStore<Preferences>,
    private val defaultUnit: TemperatureUnit,
) {
    val settings: Flow<LauncherSettings> = dataStore.data.catch { if (it is IOException) emit(emptyPreferences()) else throw it }.map { prefs ->
        LauncherSettings(
            location = prefs[SettingsKeys.LOCATION_JSON]?.let(::decodeLocation),
            unit = prefs[SettingsKeys.TEMPERATURE_UNIT]?.let(::decodeUnit) ?: defaultUnit,
            lowEffects = prefs[SettingsKeys.LOW_EFFECTS] ?: false,
            appsOrder = prefs[SettingsKeys.APPS_ORDER]?.let(::decodeAppOrder) ?: AppOrder.A_TO_Z,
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

    suspend fun setAppsOrder(order: AppOrder) {
        dataStore.edit { it[SettingsKeys.APPS_ORDER] = order.name }
    }

    suspend fun replaceAll(location: GeoLocation?, unit: TemperatureUnit, lowEffects: Boolean, appsOrder: AppOrder) {
        dataStore.edit { prefs ->
            if (location == null) {
                prefs.remove(SettingsKeys.LOCATION_JSON)
            } else {
                prefs[SettingsKeys.LOCATION_JSON] = Json.encodeToString(GeoLocation.serializer(), location)
            }
            prefs[SettingsKeys.TEMPERATURE_UNIT] = unit.name
            prefs[SettingsKeys.LOW_EFFECTS] = lowEffects
            prefs[SettingsKeys.APPS_ORDER] = appsOrder.name
        }
    }

    private fun decodeAppOrder(name: String): AppOrder? =
        AppOrder.entries.firstOrNull { it.name == name }

    private fun decodeLocation(json: String): GeoLocation? =
        runCatching { Json.decodeFromString(GeoLocation.serializer(), json) }.getOrNull()

    private fun decodeUnit(name: String): TemperatureUnit? =
        TemperatureUnit.entries.firstOrNull { it.name == name }
}
