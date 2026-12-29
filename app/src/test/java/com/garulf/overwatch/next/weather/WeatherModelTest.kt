package com.garulf.overwatch.next.weather

import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.Conditions
import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WeatherModelTest {
    private val now = WEATHER_NOW.toEpochMilli()
    private val locale = Locale.getDefault()

    @Before
    fun english() = Locale.setDefault(Locale.US)

    @After
    fun restoreLocale() = Locale.setDefault(locale)

    @Test
    fun nowShowsTheCurrentConditions() {
        val moment = hourMoments(testForecast, now, is24Hour = false).first()
        assertEquals("Now", moment.label)
        assertEquals("Overcast", moment.outlook)
        assertEquals(
            listOf(
                WeatherFact("Feels like", "4°C"), WeatherFact("Precipitation", "40%"), WeatherFact("Humidity", "79%"),
                WeatherFact("Wind", "From SE at 6 km/h"), WeatherFact("Sunrise", "7:23 AM"), WeatherFact("Sunset", "4:56 PM"),
            ),
            moment.facts,
        )
    }

    @Test
    fun laterHoursNameTheirTimeAndAStillWindIsCalm() {
        val moment = hourMoments(testForecast, now, is24Hour = false)[1]
        assertEquals("3 PM", moment.label)
        assertEquals("Calm", moment.facts.first { it.label == "Wind" }.value)
        assertEquals("15:00", hourMoments(testForecast, now, is24Hour = true)[1].label)
    }

    @Test
    fun factsNobodySentAreLeftOut() {
        val bare = testForecast.copy(current = testForecast.current.copy(conditions = Conditions()), daily = emptyList())
        assertEquals(listOf("Precipitation"), hourMoments(bare, now, is24Hour = false).first().facts.map { it.label })
    }

    @Test
    fun fahrenheitForecastsUseMilesPerHour() {
        val forecast = testForecast.copy(unit = TemperatureUnit.FAHRENHEIT)
        val facts = hourMoments(forecast, now, is24Hour = false).first().facts
        assertEquals("4°F", facts.first { it.label == "Feels like" }.value)
        assertEquals("From SE at 6 mph", facts.first { it.label == "Wind" }.value)
    }

    @Test
    fun daysStartTodayAndCarryTheirLow() {
        val dayLater = now + 24 * 60 * 60_000L
        assertEquals(listOf("Today", "Tomorrow", "Sun"), dayMoments(testForecast, now, is24Hour = false).take(3).map { it.label })
        assertEquals("Sunday", dayMoments(testForecast, now, is24Hour = false)[2].spokenTime)
        assertEquals(9, dayMoments(testForecast, dayLater, is24Hour = false).size)
        assertEquals(10, dayMoments(testForecast, dayLater, is24Hour = false).first().low)
    }

    @Test
    fun compassPointsWrapAroundNorth() {
        assertEquals(listOf("N", "N", "SE", "W", "N"), listOf(0, 22, 135, 270, 359).map(::compassPoint))
    }

    @Test
    fun curvesShareAScale() {
        val (highs, lows) = temperatureCurves(listOf(10, 20), listOf(0, 5))
        assertEquals(listOf(0.5f, 1f), highs.heights)
        assertEquals(listOf(0f, 0.25f), lows.heights)
        assertTrue(temperatureCurves(listOf(7, 7)).single().heights.all { it == 0.5f })
    }
}
