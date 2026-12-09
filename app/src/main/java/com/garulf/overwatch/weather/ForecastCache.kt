package com.garulf.overwatch.weather

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.Json

interface ForecastCache {
    suspend fun read(): Forecast?
    suspend fun write(f: Forecast)
}

class DataStoreForecastCache(private val dataStore: DataStore<Preferences>) : ForecastCache {
    private val key = stringPreferencesKey("forecast_json")

    override suspend fun read(): Forecast? =
        dataStore.data.first()[key]?.let {
            runCatching { Json.decodeFromString(Forecast.serializer(), it) }.getOrNull()
        }

    override suspend fun write(f: Forecast) {
        dataStore.edit { it[key] = Json.encodeToString(Forecast.serializer(), f) }
    }
}
