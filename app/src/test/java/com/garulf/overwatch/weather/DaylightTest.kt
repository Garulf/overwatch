package com.garulf.overwatch.weather

import com.garulf.overwatch.settings.TemperatureUnit
import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private val utc = ZoneId.of("UTC")
private const val PACIFIC_WINTER = -8 * 3600

class DaylightTest {
    @Test
    fun followsTodaysSunAtTheForecastsPlace() {
        assertFalse(isDaylight(forecast(), Instant.parse("2026-12-29T15:55:00Z"), utc))
        assertTrue(isDaylight(forecast(), Instant.parse("2026-12-29T15:56:00Z"), utc))
        assertTrue(isDaylight(forecast(), Instant.parse("2026-12-30T00:24:00Z"), utc))
        assertFalse(isDaylight(forecast(), Instant.parse("2026-12-30T00:25:00Z"), utc))
    }

    @Test
    fun usesUsualHoursWithoutAForecast() {
        assertFalse(isDaylight(null, Instant.parse("2026-12-29T06:59:00Z"), utc))
        assertTrue(isDaylight(null, Instant.parse("2026-12-29T07:00:00Z"), utc))
        assertFalse(isDaylight(null, Instant.parse("2026-12-29T19:00:00Z"), utc))
    }

    @Test
    fun usesUsualHoursWhenTheForecastIsTooOld() =
        assertTrue(isDaylight(forecast(), Instant.parse("2027-01-05T15:30:00Z"), utc))

    private fun forecast() = Forecast(
        fetchedAt = 0,
        latitude = 47.6,
        longitude = -122.3,
        unit = TemperatureUnit.CELSIUS,
        utcOffsetSeconds = PACIFIC_WINTER,
        current = CurrentWeather(4.0, 0, isDay = true),
        hourly = emptyList(),
        daily = listOf(DayWeather("2026-12-29", 0, 8.0, 2.0, sunrise = "2026-12-29T07:56", sunset = "2026-12-29T16:25")),
    )
}
