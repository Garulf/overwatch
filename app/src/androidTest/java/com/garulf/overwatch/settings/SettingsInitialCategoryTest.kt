package com.garulf.overwatch.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SettingsScreen
import org.junit.Rule
import org.junit.Test

class SettingsInitialCategoryTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun initialCategorySurvivesFirstFocus() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val actions = SettingsActions({}, {}, {}, { emptyList() }, {}, {}, {})
        rule.setContent {
            SettingsScreen(
                com.garulf.overwatch.settings.LauncherSettings(null, TemperatureUnit.CELSIUS, false),
                emptyList(),
                ImageLoader.Builder(context).build(),
                actions,
                initialCategory = SettingsCategory.INTEGRATIONS,
            )
        }
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithText("WEATHER").assertIsDisplayed()
    }
}
