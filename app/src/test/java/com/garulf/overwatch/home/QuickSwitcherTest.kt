package com.garulf.overwatch.home

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.weather.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Test

class QuickSwitcherTest {
    @Test fun ordersByActivityAndIgnoresUnusedPins() {
        fun app(name: String, time: Long?) = ShelfEntry(LaunchableApp(name, name, name, true), time, true)
        val a = app("first", 1L)
        val b = app("second", 2L)
        val state = HomeUiState(listOf(a), WeatherState(null, null, com.garulf.overwatch.settings.TemperatureUnit.CELSIUS), false, null, listOf(b, a, app("unused", null)))
        assertEquals(listOf(b, a), switcherItems(state))
    }
}
