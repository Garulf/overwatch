package com.garulf.overwatch.weather

import java.time.Instant
import java.time.LocalTime
import java.time.LocalDateTime
import java.time.ZoneId

private val usualSunrise = LocalTime.of(7, 0)
private val usualSunset = LocalTime.of(19, 0)

/** Whether the sun is up where the forecast is for. Without today's times it counts 7 in the morning to 7 at night. */
internal fun isDaylight(forecast: Forecast?, now: Instant, zone: ZoneId): Boolean {
    val local = forecast?.localNow(now.toEpochMilli()) ?: LocalDateTime.ofInstant(now, zone)
    val date = local.toLocalDate()
    val today = forecast?.daily?.firstOrNull { it.date == date.toString() }
    val sunrise = today?.sunrise?.let(LocalDateTime::parse) ?: date.atTime(usualSunrise)
    val sunset = today?.sunset?.let(LocalDateTime::parse) ?: date.atTime(usualSunset)
    return !local.isBefore(sunrise) && local.isBefore(sunset)
}
