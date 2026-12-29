package com.garulf.overwatch.next.weather

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextWeatherScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var settingsOpened = 0

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun theFocusedColumnFillsTheTopOfThePage() {
        show(testWeather)
        column("Now, Overcast, 6 degrees").assertIsFocused()
        compose.onNodeWithText("From SE at 6 km/h").assertExists()
        press(Key.DirectionRight)
        compose.onNodeWithText("Calm").assertExists()
        press(Key.DirectionLeft)
        press(Key.DirectionDown)
        column("Today, Rain, high 14, low 11 degrees").assertIsFocused()
        compose.onNodeWithText("/ 11°C").assertExists()
        press(Key.DirectionUp)
        column("Now, Overcast, 6 degrees").assertIsFocused()
    }

    @Test
    fun aMissingLocationLeadsToSettings() {
        show(testWeather.copy(location = null, forecast = null))
        compose.onNodeWithText("No location is set yet").assertExists()
        press(Key.DirectionCenter)
        assertEquals(1, settingsOpened)
    }

    private fun column(description: String) = compose.onNode(hasContentDescription(description))

    private fun show(weather: WeatherState) {
        compose.setContent { OverwatchTheme { NextWeatherPage(weather, WEATHER_NOW) { settingsOpened++ } } }
        settle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
