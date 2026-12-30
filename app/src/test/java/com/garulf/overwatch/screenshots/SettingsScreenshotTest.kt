package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.garulf.overwatch.ambient.AmbientPanel
import com.garulf.overwatch.ambient.AmbientScreen
import com.garulf.overwatch.backup.BackupEntry
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.settings.ui.BackupActions
import com.garulf.overwatch.settings.ui.FRIGATE_CONNECT
import com.garulf.overwatch.settings.ui.FRIGATE_USER
import com.garulf.overwatch.settings.ui.MUSIC_CONNECT
import com.garulf.overwatch.settings.ui.MUSIC_USER
import com.garulf.overwatch.settings.ui.NotificationActions
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.settings.ui.ShareActions
import com.garulf.overwatch.settings.ui.ShareOverNetworkScreen
import com.garulf.overwatch.settings.ui.YouTubeAccountActions
import com.garulf.overwatch.settings.ui.YouTubeActions
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.SyncResult
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeSignInState
import kotlinx.coroutines.flow.MutableStateFlow
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ui.footer.WithFooter
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.Instant
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders Settings categories, the list picker, a confirm dialog and a text field at 1920x1080; writes PNGs only. */
@OptIn(ExperimentalTestApi::class)
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SettingsScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val chicago = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)

    private val backup = BackupActions.Unavailable.copy(
        folderPath = "/storage/emulated/0/Download/Overwatch",
        list = { listOf(BackupEntry("overwatch-2026-12-10.json", 1_796_900_000_000L, 4_200)) },
    )

    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.WAVES, AccentColor.GREEN, null, null)

    private val actions = SettingsActions(
        setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
        unhide = {}, launchSettings = {}, openMenu = {}, backup = backup,
        profiles = ProfilesActions.Unavailable.copy(profiles = flowOf(listOf(OWNER_SEED, kid))),
        notifications = NotificationActions.Unavailable.copy(access = MutableStateFlow(true)),
    )

    @Test
    fun searchResults() {
        show(SettingsCategory.SEARCH)
        capture("settings-shortcuts")
        compose.onNode(hasSetTextAction()).performTextInput("Plex")
        settle()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        settle()
        compose.onNode(hasText("Plex") and hasText("Integrations")).assertIsFocused()
        capture("settings-search-results")
    }

    @Test
    fun setupChecklist() {
        show(SettingsCategory.SETUP)
        capture("settings-setup")
    }

    @Test
    fun homeRows() {
        show(SettingsCategory.HOME_ROWS)
        focusRow("Recommended")
        capture("settings-home-rows")
        press("Recommended")
        capture("settings-home-row-content")
    }

    @Test
    fun ambientWeather() {
        compose.setContent {
            OverwatchTheme {
                AmbientScreen(
                    now = Instant.parse("2026-12-11T20:30:00Z"),
                    weather = AmbientPanel("Chicago", "38°F", "Partly cloudy"),
                )
            }
        }
        settle()
        capture("ambient-weather")
    }

    @Test
    fun profiles() {
        show(SettingsCategory.PROFILES)
        capture("settings-profiles")
    }

    @Test
    fun device() {
        show(SettingsCategory.DEVICE)
        capture("settings-device")
    }

    @Test
    fun system() {
        show(SettingsCategory.SYSTEM)
        capture("settings-system")
    }

    @Test
    fun about() {
        show(SettingsCategory.ABOUT)
        capture("settings-about")
    }

    @Test
    fun backupWithToggles() {
        show(SettingsCategory.BACKUP, lowEffects = true)
        focusRow("Include sign-ins and keys")
        capture("settings-backup")
    }

    @Test
    fun integrationsWithValueRows() {
        show(SettingsCategory.INTEGRATIONS)
        focusRow("Temperature unit")
        capture("settings-integrations")
    }

    @Test
    fun appearance() {
        show(SettingsCategory.APPEARANCE, lowEffects = true)
        focusRow("Accent color")
        capture("settings-appearance")
    }

    @Test
    fun displayScaling() {
        show(SettingsCategory.DISPLAY, display = DisplaySettings(110, 90, autoUiScale = false, autoScreenSize = false))
        compose.onNodeWithContentDescription("UI Scale").requestFocus()
        settle()
        capture("settings-display")
    }

    @Test
    fun notifications() {
        show(SettingsCategory.NOTIFICATIONS, noticeFamilies = NoticeFamily.entries.toSet() - NoticeFamily.GAME_HOST)
        focusRow("Show toasts")
        capture("settings-notifications")
    }

    @Test
    fun listPicker() {
        show(SettingsCategory.INTEGRATIONS)
        press("Temperature unit")
        capture("settings-list-picker")
    }

    @Test
    fun confirmDialog() {
        show(SettingsCategory.PROFILES)
        press("Test Kid")
        press("Remove Test Kid")
        capture("settings-confirm-dialog")
    }

    @Test
    fun textField() {
        show(SettingsCategory.INTEGRATIONS)
        press("Location")
        capture("settings-text-field")
    }

    private val lastSync = System.currentTimeMillis() - 2 * 3_600_000L

    private fun youtube(account: YouTubeAccount?, signIn: YouTubeSignInState) = actions.copy(
        youtube = YouTubeActions.Unavailable.copy(
            status = MutableStateFlow(YouTubeStatus.Ready(0)),
            channels = flowOf(
                listOf(
                    ChannelInfo(ChannelId("UC0000000000000000000001"), "Test Channel One", lastSync, lastSync, false),
                    ChannelInfo(ChannelId("UC0000000000000000000002"), "Test Channel Two", lastSync, lastSync, false, synced = true),
                ),
            ),
            youtubeInstalled = { true },
            account = YouTubeAccountActions.Unavailable.copy(
                clientSet = flowOf(true),
                account = flowOf(account),
                syncedCount = flowOf(42),
                signIn = MutableStateFlow(signIn),
                syncNow = { SyncResult.Synced(42) },
            ),
        ),
    )

    @Test
    fun youtubeSignInCode() {
        val code = YouTubeSignInState.ShowCode("ABCD-EFGH", "https://www.google.com/device", System.currentTimeMillis() + 29 * 60_000L)
        show(SettingsCategory.INTEGRATIONS, actions = youtube(null, code))
        press("YouTube")
        press("Google account")
        focusRow("Cancel")
        capture("settings-youtube-signin-code")
    }

    @Test
    fun youtubePane() {
        val account = YouTubeAccount("unused", "Test Channel", lastSync, lastSync)
        show(SettingsCategory.INTEGRATIONS, actions = youtube(account, YouTubeSignInState.Idle))
        press("YouTube")
        focusRow("Test Channel Two")
        focusRow("Sync now")
        capture("settings-youtube-pane")
    }

    @Test
    fun shareOverNetwork() {
        leaveTouchMode()
        val share = ShareActions.Unavailable.copy(lanIp = { "192.168.0.113" })
        render { ShareOverNetworkScreen(share, includeSecrets = false, onClose = {}, code = "424242") }
        capture("settings-share-over-network")
    }

    @Test
    fun frigateLogin() {
        val owner = OWNER_SEED.copy(pinHash = "hash")
        show(
            SettingsCategory.INTEGRATIONS,
            actions = actions.copy(profiles = ProfilesActions.Unavailable.copy(profiles = flowOf(listOf(owner)))),
        )
        press(FRIGATE_CONNECT)
        compose.onNodeWithContentDescription(FRIGATE_USER).performTextInput("viewer")
        settle()
        capture("settings-frigate-login")
    }

    @Test
    fun musicLogin() {
        show(SettingsCategory.INTEGRATIONS)
        press(MUSIC_CONNECT)
        compose.onNodeWithContentDescription(MUSIC_USER).performTextInput("tv")
        settle()
        capture("settings-music-login")
    }

    private fun show(
        category: SettingsCategory,
        lowEffects: Boolean = false,
        actions: SettingsActions = this.actions,
        noticeFamilies: Set<NoticeFamily> = NoticeFamily.entries.toSet(),
        display: DisplaySettings = DisplaySettings(),
    ) {
        leaveTouchMode()
        render(display) {
            SettingsScreen(
                settings = LauncherSettings(chicago, TemperatureUnit.FAHRENHEIT, lowEffects = lowEffects, noticeFamilies = noticeFamilies, display = display),
                hiddenApps = emptyList(),
                imageLoader = ImageLoader.Builder(compose.activity).build(),
                actions = actions,
                initialCategory = category,
            )
        }
    }

    private fun focusRow(title: String) {
        compose.onNode(hasText(title) and hasClickAction()).requestFocus()
        settle()
    }

    private fun press(title: String) {
        focusRow(title)
        compose.onNode(hasText(title) and hasClickAction()).performKeyInput { pressKey(Key.DirectionCenter) }
        settle()
    }

    private fun render(display: DisplaySettings = DisplaySettings(), content: @Composable () -> Unit) {
        compose.setContent {
            LauncherDisplay(display) {
                OverwatchTheme { WithFooter { Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) { content() } } }
            }
        }
        settle()
    }

    /** Dialog windows read the global touch mode when they open, so leave it there as well. */
    private fun leaveTouchMode() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun settle() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    private fun capture(name: String) {
        captureScreenRoboImage("$OUT_DIR/$name.png")
    }
}
