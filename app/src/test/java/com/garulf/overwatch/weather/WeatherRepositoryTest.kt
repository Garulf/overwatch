package com.garulf.overwatch.weather

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.TemperatureUnit
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class WeatherRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val chicago = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)
    private val minute = 60_000L
    private var now = 10 * 60 * minute

    private class FakeCache(var stored: Forecast?) : ForecastCache {
        override suspend fun read() = stored
        override suspend fun write(f: Forecast) {
            stored = f
        }
    }

    private class FakeClient(var failure: Throwable? = null) : WeatherClient {
        var forecastCalls = 0
        var fetchedAt = 0L
        override suspend fun forecast(location: GeoLocation, unit: TemperatureUnit): Forecast {
            forecastCalls++
            failure?.let { throw it }
            return forecast(fetchedAt)
        }
        override suspend fun searchPlaces(query: String) = emptyList<GeoLocation>()
    }

    private fun TestScope.repository(
        client: WeatherClient,
        cache: ForecastCache,
        location: GeoLocation?,
    ): WeatherRepository {
        val store = SettingsStore(
            PreferenceDataStoreFactory.create(
                scope = CoroutineScope(Dispatchers.IO),
                produceFile = { File(folder.root, "settings.preferences_pb") },
            ),
            TemperatureUnit.CELSIUS,
        )
        if (location != null) runBlocking { store.setLocation(location) }
        val dispatcher = StandardTestDispatcher(testScheduler)
        return WeatherRepository(client, store, cache, { now }, TestScope(dispatcher))
    }

    private companion object {
        fun forecast(fetchedAt: Long) = Forecast(
            fetchedAt = fetchedAt,
            current = CurrentWeather(20.0, 0, true),
            hourly = emptyList(),
            daily = emptyList(),
        )
    }

    @Test
    fun noLocationMeansNoFetch() = runTest {
        val client = FakeClient()
        val repo = repository(client, FakeCache(null), location = null)
        repo.refreshIfStale()
        advanceUntilIdle()
        assertEquals(0, client.forecastCalls)
        assertNull(repo.state.value.forecast)
    }

    @Test
    fun freshCacheSkipsFetch() = runTest {
        val client = FakeClient()
        val repo = repository(client, FakeCache(forecast(now - 5 * minute)), chicago)
        repo.refreshIfStale()
        advanceUntilIdle()
        assertEquals(0, client.forecastCalls)
        assertNotNull(repo.state.value.forecast)
    }

    @Test
    fun staleCacheRefetches() = runTest {
        val client = FakeClient().apply { fetchedAt = now }
        val cache = FakeCache(forecast(now - 20 * minute))
        val repo = repository(client, cache, chicago)
        repo.refreshIfStale()
        advanceUntilIdle()
        assertEquals(1, client.forecastCalls)
        assertEquals(now, repo.state.value.forecast?.fetchedAt)
        assertEquals(now, cache.stored?.fetchedAt)
    }

    @Test
    fun serverErrorKeepsCachedForecast() = runTest {
        val client = FakeClient(IOException("down"))
        val cached = forecast(now - 20 * minute)
        val repo = repository(client, FakeCache(cached), chicago)
        repo.refreshIfStale()
        advanceUntilIdle()
        assertEquals(cached, repo.state.value.forecast)
    }

    @Test
    fun staleCacheHidden() = runTest {
        val client = FakeClient(IOException("down"))
        val repo = repository(client, FakeCache(forecast(now - 4 * 60 * minute)), chicago)
        repo.refreshIfStale()
        advanceUntilIdle()
        assertNull(repo.state.value.forecast)
    }
}
