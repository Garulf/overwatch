package com.garulf.overwatch.quick

import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.CurrentWeather
import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherFormatTest {
    private fun forecastWithDays(vararg dates: String) = Forecast(
        fetchedAt = 0,
        latitude = 0.0,
        longitude = 0.0,
        unit = TemperatureUnit.CELSIUS,
        current = CurrentWeather(20.0, 0, true),
        hourly = emptyList(),
        daily = dates.map { DayWeather(it, 0, 20.0, 10.0) },
    )

    private val today = LocalDate.of(2026, 12, 8)

    @Test
    fun upcomingDaysSkipsTodayAndTakesFive() {
        val forecast = forecastWithDays(
            "2026-12-08", "2026-12-09", "2026-12-10", "2026-12-11",
            "2026-12-12", "2026-12-13", "2026-12-14", "2026-12-15",
        )
        assertEquals(
            listOf("2026-12-09", "2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13"),
            upcomingDays(forecast, today).map { it.date },
        )
    }

    @Test
    fun upcomingDaysReturnsFewerWhenForecastIsShort() {
        val forecast = forecastWithDays("2026-12-08", "2026-12-09")
        assertEquals(listOf("2026-12-09"), upcomingDays(forecast, today).map { it.date })
    }

    @Test
    fun upcomingDaysDropsDaysBeforeToday() {
        val forecast = forecastWithDays("2026-12-07", "2026-12-08", "2026-12-09")
        assertEquals(listOf("2026-12-09"), upcomingDays(forecast, today).map { it.date })
    }

    @Test
    fun updatedUnderAMinuteIsJustNow() {
        assertEquals("Updated just now", updatedAgo(fetchedAt = 1_000, now = 30_000))
    }

    @Test
    fun updatedShowsWholeMinutes() {
        assertEquals("Updated 1 min ago", updatedAgo(fetchedAt = 0, now = 60_000))
        assertEquals("Updated 12 min ago", updatedAgo(fetchedAt = 0, now = 12 * 60_000L + 59_000))
    }

    @Test
    fun updatedSwitchesToHoursAfterAnHour() {
        assertEquals("Updated 1 h ago", updatedAgo(fetchedAt = 0, now = 60 * 60_000L))
        assertEquals("Updated 2 h ago", updatedAgo(fetchedAt = 0, now = 150 * 60_000L))
    }

    @Test
    fun updatedInTheFutureIsJustNow() {
        assertEquals("Updated just now", updatedAgo(fetchedAt = 5_000, now = 1_000))
    }
}
