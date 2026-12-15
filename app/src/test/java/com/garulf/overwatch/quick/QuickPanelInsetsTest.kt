package com.garulf.overwatch.quick

import android.app.Application
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.MENU_TOP_INSET
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.weather.WeatherState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class QuickPanelInsetsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun show(bottomInset: Dp?) {
        compose.setContent {
            OverwatchTheme {
                val weather = WeatherState(null, null, TemperatureUnit.CELSIUS)
                if (bottomInset == null) {
                    QuickAccessPanel(QuickTab.QUICK_SETTINGS, weather, false, {}, {}, {})
                } else {
                    QuickAccessPanel(QuickTab.QUICK_SETTINGS, weather, false, {}, {}, {}, bottomInset = bottomInset)
                }
            }
        }
    }

    private fun gapBelowPanel(): Dp {
        val screen = compose.onRoot().getBoundsInRoot()
        val panel = compose.onNodeWithTag(QUICK_PANEL_TAG).getBoundsInRoot()
        assertEquals(MENU_TOP_INSET, panel.top)
        return screen.bottom - panel.bottom
    }

    @Test fun launcherPanelStopsAboveTheFooter() {
        show(bottomInset = null)
        assertEquals(FOOTER_HEIGHT, gapBelowPanel())
    }

    @Test fun overlayPanelReachesTheBottomOfTheScreen() {
        show(bottomInset = 0.dp)
        assertEquals(0.dp, gapBelowPanel())
    }
}
