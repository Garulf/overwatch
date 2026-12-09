package com.garulf.overwatch.weather

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import java.io.IOException
import java.time.LocalDateTime
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class OpenMeteoClientTest {
    private val server = MockWebServer()
    private lateinit var client: OpenMeteoClient
    private val chicago = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)

    @Before
    fun setUp() {
        server.start()
        client = OpenMeteoClient(
            http = OkHttpClient(),
            forecastBase = server.url("/"),
            geocodingBase = server.url("/"),
            clock = { 1_000L },
        )
    }

    @After
    fun tearDown() = server.shutdown()

    private fun resource(name: String) =
        javaClass.getResource("/open-meteo/$name")!!.readText()

    private fun enqueue(body: String, code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    @Test
    fun forecastRequestHasPinnedParams() = runTest {
        enqueue(resource("forecast.json"))
        client.forecast(chicago, TemperatureUnit.CELSIUS)
        val url = server.takeRequest().requestUrl!!
        assertEquals("/v1/forecast", url.encodedPath)
        mapOf(
            "latitude" to "41.88",
            "longitude" to "-87.63",
            "current" to "temperature_2m,weather_code,is_day",
            "hourly" to "temperature_2m,weather_code,precipitation_probability,is_day",
            "daily" to "weather_code,temperature_2m_max,temperature_2m_min",
            "temperature_unit" to "celsius",
            "timezone" to "auto",
            "forecast_days" to "6",
        ).forEach { (name, value) -> assertEquals(name, value, url.queryParameter(name)) }
    }

    @Test
    fun forecastParsesFixture() = runTest {
        enqueue(resource("forecast.json"))
        val forecast = client.forecast(chicago, TemperatureUnit.FAHRENHEIT)
        assertEquals(34.8, forecast.current.temperature, 0.0)
        assertEquals(0, forecast.current.code)
        assertEquals(false, forecast.current.isDay)
        assertEquals(6, forecast.daily.size)
        assertEquals(1_000L, forecast.fetchedAt)
        assertEquals("2026-12-08T00:00", forecast.hourly.first().time)
        assertEquals(-21_600, forecast.utcOffsetSeconds)
    }

    @Test
    fun hourlyIsDayFollowsTheFixture() = runTest {
        enqueue(resource("forecast.json"))
        val hours = client.forecast(chicago, TemperatureUnit.FAHRENHEIT).hourly
        assertEquals(false, hours.first { it.time.endsWith("T03:00") }.isDay)
        assertEquals(true, hours.first { it.time.endsWith("T12:00") }.isDay)
    }

    @Test
    fun localNowUsesTheLocationsOffsetNotTheDeviceZone() = runTest {
        enqueue(resource("forecast.json"))
        val chicagoForecast = client.forecast(chicago, TemperatureUnit.FAHRENHEIT)
        val instant = java.time.Instant.parse("2026-12-09T02:35:00Z").toEpochMilli()
        assertEquals(LocalDateTime.parse("2026-12-08T20:35"), chicagoForecast.localNow(instant))
        val tokyo = chicagoForecast.copy(utcOffsetSeconds = 9 * 3600)
        assertEquals(LocalDateTime.parse("2026-12-09T11:35"), tokyo.localNow(instant))
    }

    @Test
    fun nextHoursForAFarAwayZoneStartsAtThatZonesHour() = runTest {
        enqueue(resource("forecast.json"))
        val forecast = client.forecast(chicago, TemperatureUnit.FAHRENHEIT)
        val instant = java.time.Instant.parse("2026-12-09T02:35:00Z").toEpochMilli()
        val hours = nextHours(forecast, forecast.localNow(instant))
        assertEquals("2026-12-08T20:00", hours.first().time)
    }

    @Test
    fun searchParsesResults() = runTest {
        enqueue(resource("geocoding.json"))
        val places = client.searchPlaces("Chicago")
        assertEquals("Chicago", places.first().name)
        assertNotNull(places.first().region)
        val path = server.takeRequest().path!!
        assertTrue(path, path.contains("name=Chicago") && path.contains("count=8"))
        assertTrue(path, path.contains("language=en") && path.contains("format=json"))
    }

    @Test
    fun searchWithoutResultsIsEmpty() = runTest {
        enqueue("""{"generationtime_ms":0.1}""")
        assertEquals(emptyList<GeoLocation>(), client.searchPlaces("zzzz"))
    }

    @Test
    fun serverErrorThrows() = runTest {
        enqueue("oops", 500)
        try {
            client.forecast(chicago, TemperatureUnit.CELSIUS)
            throw AssertionError("expected IOException")
        } catch (expected: IOException) {
        }
    }

    @Test
    fun nextHoursStartsAtCurrentHour() = runTest {
        enqueue(resource("forecast.json"))
        val forecast = client.forecast(chicago, TemperatureUnit.FAHRENHEIT)
        val hours = nextHours(forecast, LocalDateTime.parse("2026-12-08T14:35"))
        assertTrue(hours.first().time.endsWith("T14:00"))
        assertEquals(6, hours.size)
    }

    @Test
    fun nullTemperaturesAreSkipped() = runTest {
        val body = resource("forecast.json")
            .replaceFirst(Regex("(\"hourly\":\\{\"time\":\\[[^\\]]*\\],\"temperature_2m\":\\[)[^,\\]]+"), "$1null")
        enqueue(body)
        val forecast = client.forecast(chicago, TemperatureUnit.FAHRENHEIT)
        assertEquals("2026-12-08T01:00", forecast.hourly.first().time)
        assertEquals(143, forecast.hourly.size)
    }
}
