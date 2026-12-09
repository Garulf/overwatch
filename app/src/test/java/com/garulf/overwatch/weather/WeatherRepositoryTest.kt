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
import kotlinx.coroutines.withContext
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
        var reads = 0
        override suspend fun read(): Forecast? {
            reads++
            return stored
        }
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
            return forecast(fetchedAt, location, unit)
        }
        override suspend fun searchPlaces(query: String) = emptyList<GeoLocation>()
    }

    private lateinit var store: SettingsStore

    private fun TestScope.repository(
        client: WeatherClient,
        cache: ForecastCache,
        location: GeoLocation?,
    ): WeatherRepository {
        store = SettingsStore(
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
        private val chicagoPlace = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)

        fun forecast(
            fetchedAt: Long,
            location: GeoLocation = chicagoPlace,
            unit: TemperatureUnit = TemperatureUnit.CELSIUS,
        ) = Forecast(
            fetchedAt = fetchedAt,
            latitude = location.latitude,
            longitude = location.longitude,
            unit = unit,
            utcOffsetSeconds = 0,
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

    private val berlin = GeoLocation("Berlin", "Berlin", "Germany", 52.52, 13.41)

    private suspend fun TestScope.settle(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            advanceUntilIdle()
            withContext(Dispatchers.Default) { Thread.sleep(20) }
        }
        advanceUntilIdle()
    }

    @Test
    fun cachedForecastForOtherLocationIsHidden() = runTest {
        val berlinSettingsClient = FakeClient(IOException("offline"))
        val repo = repository(berlinSettingsClient, FakeCache(forecast(now - minute)), berlin)
        repo.refreshNow()
        advanceUntilIdle()
        assertNull(repo.state.value.forecast)
    }

    @Test
    fun cachedForecastForOtherUnitIsHidden() = runTest {
        val client = FakeClient(IOException("offline"))
        val repo = repository(client, FakeCache(forecast(now - minute)), chicago)
        runBlocking { store.setUnit(TemperatureUnit.FAHRENHEIT) }
        repo.refreshNow()
        advanceUntilIdle()
        assertNull(repo.state.value.forecast)
    }

    @Test
    fun cachedForecastForOtherLocationIsRefetched() = runTest {
        val client = FakeClient().apply { fetchedAt = now }
        val repo = repository(client, FakeCache(forecast(now - minute)), berlin)
        repo.refreshIfStale()
        advanceUntilIdle()
        assertEquals(1, client.forecastCalls)
        assertEquals(berlin.latitude, repo.state.value.forecast?.latitude)
    }

    @Test
    fun firstSettingsEmissionDoesNotFetch() = runTest {
        val client = FakeClient().apply { fetchedAt = now }
        val repo = repository(client, FakeCache(forecast(now - minute)), chicago)
        settle { repo.state.value.forecast != null }
        assertEquals(0, client.forecastCalls)
        assertNotNull(repo.state.value.forecast)
    }

    @Test
    fun locationChangeTriggersFetch() = runTest {
        val client = FakeClient().apply { fetchedAt = now }
        val repo = repository(client, FakeCache(forecast(now - minute)), chicago)
        settle { repo.state.value.forecast != null }
        store.setLocation(berlin)
        settle { repo.state.value.forecast?.latitude == berlin.latitude }
        assertEquals(1, client.forecastCalls)
        assertEquals(berlin, repo.state.value.location)
        assertEquals(berlin.latitude, repo.state.value.forecast?.latitude)
    }

    @Test
    fun unitChangeTriggersFetch() = runTest {
        val client = FakeClient().apply { fetchedAt = now }
        val repo = repository(client, FakeCache(forecast(now - minute)), chicago)
        settle { repo.state.value.forecast != null }
        store.setUnit(TemperatureUnit.FAHRENHEIT)
        settle { repo.state.value.forecast?.unit == TemperatureUnit.FAHRENHEIT }
        assertEquals(1, client.forecastCalls)
        assertEquals(TemperatureUnit.FAHRENHEIT, repo.state.value.forecast?.unit)
    }

    @Test
    fun stateIsNotLoadedBeforeTheFirstPublish() = runTest {
        val repo = repository(FakeClient(), FakeCache(null), location = null)
        assertEquals(false, repo.state.value.loaded)
        settle { repo.state.value.loaded }
        assertEquals(true, repo.state.value.loaded)
    }

    @Test
    fun cacheIsReadFromDiskOnlyOnce() = runTest {
        val cache = FakeCache(forecast(now - minute))
        val repo = repository(FakeClient(), cache, chicago)
        settle { repo.state.value.forecast != null }
        repo.refreshIfStale()
        repo.refreshIfStale()
        advanceUntilIdle()
        assertEquals(1, cache.reads)
        assertNotNull(repo.state.value.forecast)
    }

    @Test
    fun freshFetchIsServedFromMemory() = runTest {
        val client = FakeClient().apply { fetchedAt = now }
        val cache = FakeCache(null)
        val repo = repository(client, cache, chicago)
        settle { repo.state.value.loaded }
        repo.refreshIfStale()
        cache.stored = null
        repo.refreshIfStale()
        advanceUntilIdle()
        assertEquals(1, client.forecastCalls)
        assertEquals(now, repo.state.value.forecast?.fetchedAt)
    }
}
