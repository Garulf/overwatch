package com.garulf.overwatch.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.shell.Section
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private val viewModel = ShellViewModel(flowOf(false))
    private val noActions = SettingsActions(
        setUnit = {},
        setLocation = {},
        setLowEffects = {},
        searchPlaces = { emptyList() },
        unhide = {},
        launchSettings = {},
        openMenu = { viewModel.dispatch(ShellEvent.OpenMenu) },
    )

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @Test
    fun settingsFocusesCategoriesThenRowsAndBackGoesHome() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.setContent {
            ShellScreen(
                viewModel = viewModel,
                home = { Text("home-content", Modifier.focusable()) },
                apps = { Text("apps-content", Modifier.focusable()) },
                settings = {
                    SettingsScreen(
                        settings = LauncherSettings(null, TemperatureUnit.FAHRENHEIT, lowEffects = false),
                        hiddenApps = emptyList(),
                        imageLoader = ImageLoader.Builder(context).build(),
                        actions = noActions,
                    )
                },
                quickAccess = { Text("quick-content", Modifier.focusable()) },
                search = { Text("search-content", Modifier.focusable()) },
                power = { Text("power-content", Modifier.focusable()) },
            )
        }
        rule.runOnIdle { viewModel.dispatch(ShellEvent.Choose(MenuItem.SETTINGS)) }
        rule.waitForIdle()
        rule.onNodeWithText(SettingsCategory.PROFILES.label).assertIsFocused()

        press(Key.DirectionRight)
        rule.onNodeWithText("Owner").assertIsFocused()

        rule.runOnIdle { viewModel.dispatch(ShellEvent.Back) }
        rule.waitForIdle()
        assertEquals(Section.HOME, viewModel.state.value.section)
        rule.onNodeWithText("home-content").assertIsFocused()
    }
}
