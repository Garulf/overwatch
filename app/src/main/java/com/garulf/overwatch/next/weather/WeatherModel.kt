package com.garulf.overwatch.next.weather

import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.weatherGlyph
import com.garulf.overwatch.quick.hourLabel
import com.garulf.overwatch.quick.minuteLabel
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.Conditions
import com.garulf.overwatch.weather.DayWeather
import com.garulf.overwatch.weather.Forecast
import com.garulf.overwatch.weather.WeatherKind
import com.garulf.overwatch.weather.label
import com.garulf.overwatch.weather.localNow
import com.garulf.overwatch.weather.nextHours
import com.garulf.overwatch.weather.weatherKind
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt

private const val HOURS_SHOWN = 24
internal const val NOW_LABEL = "Now"
private val compass = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

internal data class WeatherFact(val label: String, val value: String)

/** One column of a strip, and what the top of the page says while it has focus. [low] is set on days only. */
internal data class WeatherMoment(
    val key: String,
    val label: String,
    val spokenTime: String,
    val kind: WeatherKind,
    val isDay: Boolean,
    val temperature: Int,
    val facts: List<WeatherFact>,
    val low: Int? = null,
) {
    val glyph: NextGlyph get() = weatherGlyph(kind, isDay)
    val outlook: String get() = kind.label()
}

internal fun hourMoments(forecast: Forecast, now: Long, is24Hour: Boolean): List<WeatherMoment> {
    val local = forecast.localNow(now)
    val today = forecast.daily.firstOrNull { it.date == local.toLocalDate().toString() }
    return nextHours(forecast, local, HOURS_SHOWN).mapIndexed { index, hour ->
        val rain = percent("Precipitation", hour.precipitationChance)
        if (index == 0) {
            val current = forecast.current
            WeatherMoment(
                key = hour.time,
                label = NOW_LABEL,
                spokenTime = NOW_LABEL,
                kind = weatherKind(current.code),
                isDay = current.isDay,
                temperature = current.temperature.roundToInt(),
                facts = current.conditions.facts(forecast.unit, rain) + today?.sunFacts(is24Hour).orEmpty(),
            )
        } else {
            val time = hourLabel(hour.time, is24Hour)
            WeatherMoment(
                key = hour.time,
                label = time,
                spokenTime = time,
                kind = weatherKind(hour.code),
                isDay = hour.isDay,
                temperature = hour.temperature.roundToInt(),
                facts = hour.conditions.facts(forecast.unit, rain),
            )
        }
    }
}

internal fun dayMoments(forecast: Forecast, now: Long, is24Hour: Boolean): List<WeatherMoment> {
    val today = forecast.localNow(now).toLocalDate()
    return forecast.daily.map { LocalDate.parse(it.date) to it }.filterNot { (date, _) -> date.isBefore(today) }.map { (date, day) ->
        val near = when (date) {
            today -> "Today"
            today.plusDays(1) -> "Tomorrow"
            else -> null
        }
        WeatherMoment(
            key = day.date,
            label = near ?: date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault()),
            spokenTime = near ?: date.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.getDefault()),
            kind = weatherKind(day.code),
            isDay = true,
            temperature = day.max.roundToInt(),
            facts = listOfNotNull(percent("Precipitation", day.precipitationChance)) + day.sunFacts(is24Hour),
            low = day.min.roundToInt(),
        )
    }
}

internal val TemperatureUnit.symbol: String get() = if (this == TemperatureUnit.FAHRENHEIT) "°F" else "°C"

private fun Conditions.facts(unit: TemperatureUnit, rain: WeatherFact?): List<WeatherFact> = listOfNotNull(
    feelsLike?.let { WeatherFact("Feels like", "${it.roundToInt()}${unit.symbol}") },
    rain,
    percent("Humidity", humidity),
    windSpeed?.let { WeatherFact("Wind", windLabel(it.roundToInt(), windDirection, unit)) },
)

private fun DayWeather.sunFacts(is24Hour: Boolean): List<WeatherFact> = listOfNotNull(
    sunrise?.let { WeatherFact("Sunrise", minuteLabel(it, is24Hour)) },
    sunset?.let { WeatherFact("Sunset", minuteLabel(it, is24Hour)) },
)

private fun percent(label: String, value: Int?) = value?.let { WeatherFact(label, "$it%") }

private fun windLabel(speed: Int, direction: Int?, unit: TemperatureUnit): String {
    if (speed == 0) return "Calm"
    val pace = "$speed ${if (unit == TemperatureUnit.FAHRENHEIT) "mph" else "km/h"}"
    return direction?.let { "From ${compassPoint(it)} at $pace" } ?: pace
}

internal fun compassPoint(degrees: Int): String =
    compass[(degrees / (360f / compass.size)).roundToInt().mod(compass.size)]
