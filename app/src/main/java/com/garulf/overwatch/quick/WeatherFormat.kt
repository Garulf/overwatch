package com.garulf.overwatch.quick

import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import java.time.LocalDate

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
