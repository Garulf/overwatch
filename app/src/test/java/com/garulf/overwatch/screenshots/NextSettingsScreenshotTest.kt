package com.garulf.overwatch.screenshots

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.garulf.overwatch.next.settings.NextSettingsBackdrop
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.power.PowerMenu
import com.garulf.overwatch.power.rememberTestSleepTimer
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the Next interface's settings, dialogs and power menu at the TV's 1920x1080. Writes PNGs only; it asserts nothing. */
@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextSettingsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val imageLoader = fakeImageLoader(ApplicationProvider.getApplicationContext<Context>(), FakeArtBook())
    private val sceneLoader = NextSceneLoader(ApplicationProvider.getApplicationContext(), imageLoader, worker = Dispatchers.Unconfined)
    private val display = DisplaySettings(autoUiScale = false, autoScreenSize = false, interfaceStyle = InterfaceStyle.NEXT)
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.WAVES, AccentColor.GREEN, null, null)
    private val actions = SettingsActions(
        setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
        unhide = {}, launchSettings = {}, openMenu = {},
        profiles = ProfilesActions.Unavailable.copy(profiles = flowOf(listOf(OWNER_SEED, kid))),
    )

    @Before
    fun remote() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        compose.activity.useRemoteInput()
    }

    @Test
    fun categories() {
        showSettings(SettingsCategory.PROFILES)
        capture("next-settings-categories")
    }

    @Test
    fun slider() {
        showSettings(SettingsCategory.DISPLAY)
        compose.onNodeWithContentDescription("UI Scale").requestFocus()
        settle()
        capture("next-settings-display")
    }

    @Test
    fun toggles() {
        showSettings(SettingsCategory.NOTIFICATIONS)
        focusRow("Show toasts")
        capture("next-settings-notifications")
    }

    @Test
    fun integrationsAndAList() {
        showSettings(SettingsCategory.INTEGRATIONS)
        focusRow("Temperature unit")
        capture("next-settings-integrations")
        choose("Temperature unit")
        capture("next-settings-list")
    }

    @Test
    fun textField() {
        showSettings(SettingsCategory.INTEGRATIONS)
        choose("Location")
        capture("next-settings-text-field")
    }

    @Test
    fun confirmDialog() {
        showSettings(SettingsCategory.PROFILES)
        choose("Test Kid")
        choose("Remove Test Kid")
        capture("next-settings-dialog")
    }

    @Test
    fun search() {
        showSettings(SettingsCategory.SEARCH)
        press(Key.DirectionRight)
        capture("next-settings-search")
    }

    @Test
    fun power() {
        render { PowerMenu(rememberTestSleepTimer(admin = true), OWNER_PROFILE) {} }
        capture("next-power")
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        capture("next-bedtime")
    }

    private fun showSettings(category: SettingsCategory) = render {
        SettingsScreen(
            settings = LauncherSettings(
                GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63),
                TemperatureUnit.FAHRENHEIT,
                lowEffects = false,
                noticeFamilies = NoticeFamily.entries.toSet() - NoticeFamily.GAME_HOST,
                display = display,
            ),
            hiddenApps = emptyList(),
            imageLoader = imageLoader,
            actions = actions,
            initialCategory = category,
        )
    }

    private fun render(content: @Composable () -> Unit) {
        compose.setContent {
            LauncherDisplay(display) {
                OverwatchTheme {
                    modes.Page {
                        Box(Modifier.fillMaxSize()) {
                            NextSettingsBackdrop(sceneLoader)
                            content()
                        }
                    }
                }
            }
        }
        settle()
    }

    private fun focusRow(title: String) {
        compose.onNode(hasText(title) and hasClickAction()).requestFocus()
        settle()
    }

    private fun choose(title: String) {
        focusRow(title)
        compose.onNode(hasText(title) and hasClickAction()).performKeyInput { pressKey(Key.DirectionCenter) }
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
        captureScreenRoboImage("build/outputs/roborazzi/$name.png")
    }

    private fun capture(name: String) = modes.capture(name)
}
