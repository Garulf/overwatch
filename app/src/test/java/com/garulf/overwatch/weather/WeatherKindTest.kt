package com.garulf.overwatch.weather

import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.defaultUnitFor
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class WeatherKindTest {
    private fun assertKind(kind: WeatherKind, vararg codes: Int) =
        codes.forEach { assertEquals("code $it", kind, weatherKind(it)) }

    @Test
    fun codesMapToKinds() {
        assertKind(WeatherKind.CLEAR, 0)
        assertKind(WeatherKind.MOSTLY_CLEAR, 1)
        assertKind(WeatherKind.PARTLY_CLOUDY, 2)
        assertKind(WeatherKind.OVERCAST, 3)
        assertKind(WeatherKind.FOG, 45, 48)
        assertKind(WeatherKind.DRIZZLE, 51, 53, 55)
        assertKind(WeatherKind.FREEZING_DRIZZLE, 56, 57)
        assertKind(WeatherKind.RAIN, 61, 63, 65)
        assertKind(WeatherKind.FREEZING_RAIN, 66, 67)
        assertKind(WeatherKind.SNOW, 71, 73, 75, 77)
        assertKind(WeatherKind.RAIN_SHOWERS, 80, 81, 82)
        assertKind(WeatherKind.SNOW_SHOWERS, 85, 86)
        assertKind(WeatherKind.THUNDERSTORM, 95)
        assertKind(WeatherKind.THUNDERSTORM_HAIL, 96, 99)
        assertKind(WeatherKind.UNKNOWN, 42)
    }

    @Test
    fun labelIsReadable() {
        assertEquals("Partly cloudy", WeatherKind.PARTLY_CLOUDY.label())
    }

    @Test
    fun defaultUnitForUsIsFahrenheit() {
        assertEquals(TemperatureUnit.FAHRENHEIT, defaultUnitFor(Locale.US))
    }

    @Test
    fun defaultUnitForGermanyIsCelsius() {
        assertEquals(TemperatureUnit.CELSIUS, defaultUnitFor(Locale.GERMANY))
    }
}
