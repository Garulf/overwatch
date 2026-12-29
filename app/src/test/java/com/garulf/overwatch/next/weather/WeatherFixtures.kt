package com.garulf.overwatch.next.weather

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.Conditions
import com.garulf.overwatch.weather.CurrentWeather
import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.HourWeather
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

internal val WEATHER_NOW: Instant = Instant.parse("2026-12-11T14:20:00Z")

private val temperatures = listOf(6, 5, 6, 8, 9, 12, 13, 14, 14, 13, 13, 13, 13, 12, 13, 11, 10, 9, 8, 8, 7, 6, 6, 5)
private val hourCodes = listOf(3, 61, 3, 2, 3, 3, 0, 1, 3, 3, 3, 61)
private val highs = listOf(14, 14, 16, 14, 15, 14, 17, 15, 13, 14)
private val lows = listOf(11, 10, 6, 9, 8, 13, 14, 12, 10, 11)
private val dayCodes = listOf(61, 2, 61, 2, 3, 71, 95, 45, 0, 61)

internal val testForecast = Forecast(
    fetchedAt = WEATHER_NOW.toEpochMilli() - 12 * 60_000L,
    latitude = 47.6,
    longitude = -122.3,
    unit = TemperatureUnit.CELSIUS,
    utcOffsetSeconds = 0,
    current = CurrentWeather(6.2, 3, isDay = true, conditions = Conditions(4.4, 79, 6.3, 135)),
    hourly = temperatures.mapIndexed { index, degrees ->
        val time = LocalDateTime.parse("2026-12-11T14:00").plusHours(index.toLong())
        HourWeather(time.toString(), degrees.toDouble(), hourCodes[index % hourCodes.size], time.hour in 8..16, 40, Conditions(degrees - 2.0, 70, 0.2, 90))
    },
    daily = highs.indices.map { index ->
        val date = LocalDate.parse("2026-12-11").plusDays(index.toLong())
        DayWeather("$date", dayCodes[index], highs[index].toDouble(), lows[index].toDouble(), 40, "${date}T07:23", "${date}T16:56")
    },
)

internal val testWeather = WeatherState(
    location = GeoLocation("Seattle", "Washington", "US", 47.6, -122.3),
    forecast = testForecast,
    unit = TemperatureUnit.CELSIUS,
)
