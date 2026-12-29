package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.next.weather.NextWeatherPage
import com.garulf.overwatch.next.weather.WEATHER_NOW
import com.garulf.overwatch.next.weather.testWeather
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextWeatherScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun hoursAndDays() {
        show(testWeather)
        capture("next-weather")
        press(Key.DirectionDown)
        repeat(6) { press(Key.DirectionRight) }
        capture("next-weather-day")
    }

    @Test
    fun noLocation() {
        show(testWeather.copy(location = null, forecast = null))
        capture("next-weather-no-location")
    }

    private fun show(weather: WeatherState) {
        compose.setContent { OverwatchTheme { modes.Page { NextWeatherPage(weather, WEATHER_NOW) {} } } }
        settle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private val modes = BothModes(settle = ::settle) { name ->
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun capture(name: String) = modes.capture(name)
}
