package com.garulf.overwatch.weather

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

interface ForecastCache {
    suspend fun read(): Forecast?
    suspend fun write(f: Forecast)
}

class DataStoreForecastCache(
    private val dataStore: DataStore<Preferences>,
    private val codec: CoroutineDispatcher = Dispatchers.Default,
) : ForecastCache {
    private val key = stringPreferencesKey("forecast_json")

    override suspend fun read(): Forecast? {
        val json = dataStore.data.first()[key] ?: return null
        return withContext(codec) { runCatching { Json.decodeFromString(Forecast.serializer(), json) }.getOrNull() }
    }

    override suspend fun write(f: Forecast) {
        val json = withContext(codec) { Json.encodeToString(Forecast.serializer(), f) }
        dataStore.edit { it[key] = json }
    }
}
