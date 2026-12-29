package com.garulf.overwatch.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.settings.ColorMode
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.weather.WeatherState
import com.garulf.overwatch.weather.isDaylight
import java.time.ZoneId
import kotlinx.coroutines.flow.StateFlow

@Composable
internal fun lightMode(display: DisplaySettings, weather: StateFlow<WeatherState>): Boolean =
    display.interfaceStyle == InterfaceStyle.NEXT && when (display.colorMode) {
        ColorMode.DARK -> false
        ColorMode.LIGHT -> true
        ColorMode.SUN -> sunIsUp(weather)
    }

@Composable
private fun sunIsUp(weather: StateFlow<WeatherState>): Boolean {
    val state = weather.collectAsStateWithLifecycle()
    val now = rememberMinuteTick()
    val up by remember(state, now) { derivedStateOf { isDaylight(state.value.forecast, now.value, ZoneId.systemDefault()) } }
    return up
}
