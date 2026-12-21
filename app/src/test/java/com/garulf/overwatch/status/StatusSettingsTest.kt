package com.garulf.overwatch.status

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import com.garulf.overwatch.quick.QuickPins
import com.garulf.overwatch.quick.QuickSystemActions
import com.garulf.overwatch.quick.QuickSystemState
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import com.garulf.overwatch.apps.AppRepository
import com.garulf.overwatch.apps.AppSource
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.backup.dataStore
import com.garulf.overwatch.quick.QuickSettingsTab
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.StatusBarPane
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StatusSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    @get:Rule val folder = TemporaryFolder()
    private val scope = CoroutineScope(Dispatchers.Default)
    private val apps = AppRepository(object : AppSource {
        override fun query() = listOf(LaunchableApp("test.app", "Test", "Test player", true, 0))
    }, scope, Dispatchers.Default)
    private val syncing = MutableStateFlow(false)
    private val runtime by lazy {
        StatusRuntime(
            compose.activity, SettingsStore(dataStore(folder.root, "status"), TemperatureUnit.CELSIUS),
            apps, scope, syncing = syncing,
        )
    }

    @After fun cleanup() = scope.cancel()

    @Test fun homeShowsSyncEvenWithTheOverlayOff() {
        compose.setContent {
            CompositionLocalProvider(LocalStatusRuntime provides runtime) {
                OverwatchTheme { Row { HomeIndicators() } }
            }
        }
        val spinner = compose.onNodeWithContentDescription("Syncing changes")
        spinner.assertDoesNotExist()
        compose.runOnIdle { syncing.value = true }
        spinner.assertExists()
        compose.runOnIdle { syncing.value = false }
        spinner.assertDoesNotExist()
    }

    @Test fun displaySettingsAndQuickAccessControlTheSameBar() {
        val actions = SettingsActions({}, {}, {}, { emptyList() }, {}, {}, {})
        val quickAccess = mutableStateOf(false)
        apps.refresh()
        compose.setContent {
            CompositionLocalProvider(LocalStatusRuntime provides runtime) {
                OverwatchTheme {
                    if (quickAccess.value) {
                        val settings by runtime.settings.collectAsState()
                        val paused by runtime.paused.collectAsState()
                        QuickSettingsTab(
                            false, {}, {},
                            QuickSystemState(statusBarHidden = paused.takeIf { settings.enabled }),
                            QuickSystemActions(setStatusBarHidden = { runtime.paused.value = it }),
                            remember { FocusRequester() },
                            pins = QuickPins(),
                            homeAssistant = null,
                        )
                    } else {
                        Column(Modifier.verticalScroll(rememberScrollState())) { StatusBarPane(actions) }
                    }
                }
            }
        }
        compose.onNodeWithText("Show over other apps").performClick()
        compose.waitUntil(5000) { runtime.settings.value.enabled }
        val slider = compose.onNodeWithContentDescription("Background opacity")
        slider.performScrollTo().requestFocus().performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitUntil(5000) { runtime.settings.value.opacity == 37 }
        compose.onNodeWithText("Hide in apps").performScrollTo().performClick()
        compose.onNodeWithText("Test player").performScrollTo().performClick()
        compose.waitUntil(5000) { runtime.settings.value.excluded == setOf("test.app") }
        compose.runOnIdle { quickAccess.value = true }
        compose.onNodeWithText("Hide status bar").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertTrue(runtime.paused.value)
        assertTrue(runtime.settings.value.enabled)
    }
}
