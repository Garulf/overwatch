package com.garulf.overwatch.quick

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.home.TOP_BAR_HEIGHT
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.weather.WeatherState
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class QuickAccessLayoutTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun tabTitlesSitBelowTheTopBar() {
        var shown by mutableStateOf(QuickTab.NOTIFICATIONS)
        rule.setContent {
            QuickAccessPanel(
                initialTab = shown,
                weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                lowEffects = false,
                onLowEffects = {},
                onOpenSettings = {},
                onLaunchSettings = {},
            )
        }
        QuickTab.entries.forEach { tab ->
            rule.runOnIdle { shown = tab }
            rule.waitForIdle()
            val titleTop = rule.onNodeWithText(tab.title()).getUnclippedBoundsInRoot().top
            assertTrue("${tab.title()} top $titleTop is inside the top bar", titleTop >= TOP_BAR_HEIGHT)
        }
    }
}
