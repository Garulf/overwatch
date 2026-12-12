package com.garulf.overwatch.settings

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.settings.ui.BackupActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.shell.Section
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.garulf.overwatch.settings.ui.HiddenApp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SettingsFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private val viewModel = ShellViewModel(flowOf(false))
    private val transientMessage = TransientMessage(CoroutineScope(Dispatchers.Main))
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
        rule.onNode(hasText(SettingsCategory.PROFILES.label) and hasClickAction()).assertIsFocused()

        press(Key.DirectionRight)
        rule.onNodeWithText("Owner").assertIsFocused()

        rule.runOnIdle { viewModel.dispatch(ShellEvent.Back) }
        rule.waitForIdle()
        assertEquals(Section.HOME, viewModel.state.value.section)
        rule.onNodeWithText("home-content").assertIsFocused()
    }

    private var settings by mutableStateOf(
        LauncherSettings(
            GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63),
            TemperatureUnit.FAHRENHEIT,
            lowEffects = false,
        ),
    )
    private var hidden by mutableStateOf(listOf(HiddenApp("com.a", null), HiddenApp("com.b", null)))

    private val springfield = GeoLocation("Springfield", "Illinois", "United States", 39.8, -89.64)
    private val shelbyville = GeoLocation("Shelbyville", "Illinois", "United States", 39.41, -88.8)

    private fun showSettings(backup: BackupActions = BackupActions.Unavailable) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val stateful = noActions.copy(
            setLocation = { settings = settings.copy(location = it) },
            searchPlaces = {
                delay(300)
                listOf(springfield, shelbyville)
            },
            unhide = { entry -> hidden = hidden - entry },
            backup = backup,
        )
        rule.setContent {
            Box {
                ShellScreen(
                    viewModel = viewModel,
                    home = { Text("home-content", Modifier.focusable()) },
                    apps = { Text("apps-content", Modifier.focusable()) },
                    settings = {
                        SettingsScreen(settings, hidden, ImageLoader.Builder(context).build(), stateful)
                    },
                    quickAccess = { Text("quick-content", Modifier.focusable()) },
                    search = { Text("search-content", Modifier.focusable()) },
                    power = { Text("power-content", Modifier.focusable()) },
                )
                val message by transientMessage.text.collectAsState()
                MessageBar(message, Modifier.align(Alignment.BottomEnd))
            }
        }
        rule.runOnIdle { viewModel.dispatch(ShellEvent.Choose(MenuItem.SETTINGS)) }
        rule.waitForIdle()
    }

    @Test
    fun clearingTheLocationKeepsFocusOnTheLocationRow() {
        showSettings()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        rule.onNodeWithText("Clear location").assertIsFocused()

        press(Key.DirectionCenter)
        assertEquals(null, settings.location)
        rule.waitForIdle()
        rule.onNodeWithText("Location").assertIsFocused()
    }

    @Test
    fun unhidingKeepsFocusInTheListThenReturnsToTheCategories() {
        showSettings()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        rule.onNodeWithText("com.a").assertIsFocused()

        press(Key.DirectionCenter)
        rule.waitForIdle()
        rule.onNodeWithText("com.b").assertIsFocused()

        press(Key.DirectionCenter)
        rule.waitForIdle()
        rule.onNode(hasText(SettingsCategory.HOME_ROWS.label) and hasClickAction()).assertIsFocused()
    }

    @Test
    fun cityResultsTakeFocusAndPickingReturnsToTheLocationRow() {
        showSettings()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.onNode(hasSetTextAction()).assertIsFocused().performTextInput("Spring")
        press(Key.DirectionDown)

        rule.waitUntil(5_000) { rule.onAllNodesWithText(springfield.displayLabel()).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
        rule.onNodeWithText(springfield.displayLabel()).assertIsFocused()

        press(Key.DirectionCenter)
        assertEquals(springfield, settings.location)
        rule.onNodeWithText("Location").assertIsFocused()
    }

    @Test
    fun downAfterAsyncExportWithMessageBarLandsOnImport() {
        showSettings(
            BackupActions.Unavailable.copy(
                folderPath = "/backups",
                export = {
                    delay(250)
                    "backup.json"
                },
                showMessage = transientMessage::show,
            ),
        )
        repeat(SettingsCategory.BACKUP.ordinal) { press(Key.DirectionDown) }
        rule.onNode(hasText(SettingsCategory.BACKUP.label) and hasClickAction()).assertIsFocused()
        press(Key.DirectionRight)
        rule.onNodeWithText("Export to file").assertIsFocused()

        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Folder").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Export to file").assertIsFocused()

        press(Key.DirectionDown)
        rule.onNodeWithText("Import from file").assertIsFocused()
    }
}
