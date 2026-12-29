package com.garulf.overwatch.weather

import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlinx.serialization.Serializable

@Serializable
data class Forecast(
    val fetchedAt: Long,
    val latitude: Double,
    val longitude: Double,
    val unit: TemperatureUnit,
    val utcOffsetSeconds: Int,
    val current: CurrentWeather,
    val hourly: List<HourWeather>,
    val daily: List<DayWeather>,
)

@Serializable
data class CurrentWeather(
    val temperature: Double,
    val code: Int,
    val isDay: Boolean,
    val conditions: Conditions = Conditions(),
)

/** Wind speed is in miles per hour for a Fahrenheit forecast, otherwise in kilometres per hour. */
@Serializable
data class Conditions(
    val feelsLike: Double? = null,
    val humidity: Int? = null,
    val windSpeed: Double? = null,
    val windDirection: Int? = null,
)

@Serializable
data class HourWeather(
    val time: String,
    val temperature: Double,
    val code: Int,
    val isDay: Boolean,
    val precipitationChance: Int?,
    val conditions: Conditions = Conditions(),
)

@Serializable
data class DayWeather(
    val date: String,
    val code: Int,
    val max: Double,
    val min: Double,
    val precipitationChance: Int? = null,
    val sunrise: String? = null,
    val sunset: String? = null,
)

fun Forecast.matches(location: GeoLocation, unit: TemperatureUnit) =
    latitude == location.latitude && longitude == location.longitude && this.unit == unit

private val hourFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

fun nextHours(forecast: Forecast, nowLocal: LocalDateTime, count: Int = 6): List<HourWeather> {
    val currentHour = nowLocal.withMinute(0).withSecond(0).withNano(0)
    return forecast.hourly
        .filter { !LocalDateTime.parse(it.time, hourFormat).isBefore(currentHour) }
        .take(count)
}

fun Forecast.localNow(nowMillis: Long): LocalDateTime =
    LocalDateTime.ofInstant(Instant.ofEpochMilli(nowMillis), ZoneOffset.ofTotalSeconds(utcOffsetSeconds))
