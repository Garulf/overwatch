package com.garulf.overwatch.quick

import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.CurrentWeather
import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.localNow
import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherFormatTest {
    private fun forecastWithDays(vararg dates: String) = Forecast(
        fetchedAt = 0,
        latitude = 0.0,
        longitude = 0.0,
        unit = TemperatureUnit.CELSIUS,
        utcOffsetSeconds = 0,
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
    fun upcomingDaysSkipsTheLocationsTodayWhenItDiffersFromTheDevicesDate() {
        val forecast = forecastWithDays("2026-12-08", "2026-12-09", "2026-12-10").copy(utcOffsetSeconds = 9 * 3600)
        val deviceDate = LocalDate.of(2026, 12, 8)
        val locationToday = forecast.localNow(java.time.Instant.parse("2026-12-08T20:00:00Z").toEpochMilli()).toLocalDate()
        assertEquals(LocalDate.of(2026, 12, 9), locationToday)
        assertEquals(listOf("2026-12-09", "2026-12-10"), upcomingDays(forecast, deviceDate).map { it.date })
        assertEquals(listOf("2026-12-10"), upcomingDays(forecast, locationToday).map { it.date })
    }

    @Test
    fun hourLabelFollowsTheClockSetting() {
        assertEquals("14:00", hourLabel("2026-12-08T14:00", is24Hour = true, Locale.US))
        assertEquals("2 PM", hourLabel("2026-12-08T14:00", is24Hour = false, Locale.US))
        assertEquals("12 AM", hourLabel("2026-12-08T00:00", is24Hour = false, Locale.US))
        assertEquals("00:00", hourLabel("2026-12-08T00:00", is24Hour = true, Locale.US))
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
