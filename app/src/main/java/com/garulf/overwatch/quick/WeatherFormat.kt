package com.garulf.overwatch.quick

import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val MINUTE_MS = 60_000L
private const val MINUTES_PER_HOUR = 60

fun upcomingDays(forecast: Forecast, today: LocalDate, count: Int = 5): List<DayWeather> =
    forecast.daily.filter { LocalDate.parse(it.date).isAfter(today) }.take(count)

fun updatedAgo(fetchedAt: Long, now: Long): String {
    val minutes = ((now - fetchedAt) / MINUTE_MS).coerceAtLeast(0)
    return when {
        minutes < 1 -> "Updated just now"
        minutes < MINUTES_PER_HOUR -> "Updated $minutes min ago"
        else -> "Updated ${minutes / MINUTES_PER_HOUR} h ago"
    }
}

private val hourParse = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")

fun hourLabel(time: String, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String {
    return timeLabel(time, if (is24Hour) "HH:mm" else "h a", locale)
}

fun minuteLabel(time: String, is24Hour: Boolean, locale: Locale = Locale.getDefault()): String =
    timeLabel(time, if (is24Hour) "HH:mm" else "h:mm a", locale)

private fun timeLabel(time: String, pattern: String, locale: Locale) =
    LocalDateTime.parse(time, hourParse).format(DateTimeFormatter.ofPattern(pattern, locale))
