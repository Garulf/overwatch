package com.garulf.overwatch.home

import android.app.Application
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TopBarBackdropTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val search = FocusRequester()
    private val below = FocusRequester()

    private fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            Column(Modifier.fillMaxSize().background(Color.White)) {
                TopBar(
                    weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                    network = NetworkKind.WIFI,
                    now = Instant.EPOCH,
                    searchFocus = search,
                    notificationsFocus = FocusRequester(),
                    weatherFocus = FocusRequester(),
                    downFocus = below,
                    onOpenMenu = {},
                    onSearch = {},
                    onNotifications = {},
                    onWeather = {},
                    profile = null,
                    onProfiles = {},
                )
                Box(Modifier.size(40.dp).focusRequester(below).testTag("below").focusable())
            }
        }
        compose.waitForIdle()
    }

    private fun focus(requester: FocusRequester) {
        compose.runOnUiThread { requester.requestFocus() }
        compose.mainClock.advanceTimeBy(400)
        compose.waitForIdle()
    }

    private fun barLeftEdge(): Color = compose.onNodeWithTag(TOP_BAR_TAG).captureToImage().toPixelMap().let { it[2, it.height / 2] }

    @Test
    fun backdropShowsOnlyWhileTheBarHasFocus() {
        render()
        focus(below)
        assertEquals(1f, barLeftEdge().red, 0.01f)
        focus(search)
        assertEquals(0.5f, barLeftEdge().red, 0.02f)
        focus(below)
        assertEquals(1f, barLeftEdge().red, 0.01f)
    }
}
