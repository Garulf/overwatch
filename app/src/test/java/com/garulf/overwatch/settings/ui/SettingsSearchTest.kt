package com.garulf.overwatch.settings.ui

import android.app.Application
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.update.ui.UpdateActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SettingsSearchTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val launchedSettings = mutableListOf<String?>()

    @Test
    fun searchRanksNamesAndCategoriesAndMatchesAliasesAcrossWords() {
        assertEquals(Setting.REMOTE, findSettings(" REMOTE ").first())
        assertEquals(Setting.PLEX, findSettings("plex").first())
        assertEquals(Setting.EXPORT, findSettings("Backup").first())
        assertEquals(listOf(Setting.IMPORT), findSettings("backup restore"))
        assertEquals(listOf(Setting.WIFI), findSettings("wifi"))
        assertEquals(listOf(Setting.GOOGLE_ACCOUNT), findSettings("subscriptions account"))
        assertEquals(listOf(Setting.AMBIENT, Setting.ANDROID_SCREENSAVER), findSettings("ambient"))
        assertEquals(Setting.ANDROID_SCREENSAVER, findSettings("screen saver").first())
        assertEquals(Setting.RESUME_PLEX, findSettings("recent details first").single())
        assertEquals(Setting.SAVED_ROW, findSettings("saved videos").single())
        assertEquals(Setting.ACTIVITY, findSettings("watch time").first())
        assertEquals(Setting.TVS, findSettings("sync conflicts").single())
        assertEquals(Setting.REMOTE, findSettings("remote scenes").single())
        assertEquals(Setting.DOORBELL, findSettings("doorbell camera").single())
        assertEquals(Setting.CONTROLLERS, findSettings("gamepad test").single())
        assertEquals(Setting.CONTROLLERS, findSettings("pair controller").single())
        assertEquals(Setting.STORAGE, findSettings("cache").single())
        assertEquals(Setting.PLAYER, findSettings("hallmark holiday").single())
        assertEquals(Setting.FEATURED_ROW, findSettings("hero slideshow").single())
        assertEquals(Setting.PLEX_RECEIVER, findSettings("plex receiver").single())
        assertTrue(findSettings("  ").isEmpty())
        assertTrue(findSettings("nothing-matches").isEmpty())
    }

    private val verifiedOwnerHash = mutableStateOf<String?>(null)

    private fun render(
        locked: Boolean = false,
        initial: SettingsCategory = SettingsCategory.SEARCH,
        health: HealthActions = HealthActions(),
        hiddenApps: List<HiddenApp> = emptyList(),
        mainUser: Boolean = false,
    ) {
        val decor = compose.activity.window.decorView
        val info = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        info.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(info, false)
        val child = OWNER_SEED.copy(id = ProfileId("p00000002"), name = "Kid")
        val hidden = mutableStateOf(hiddenApps)
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = { hidden.value = hidden.value - it }, launchSettings = { launchedSettings += it.action }, openMenu = {},
            health = health,
            updates = UpdateActions.Unavailable.copy(mainUser = mainUser),
            profiles = ProfilesActions.Unavailable.copy(
                profiles = flowOf(listOf(OWNER_SEED.copy(pinHash = "hash"), child)),
                active = if (locked) child.id else OWNER_SEED.id,
                checkPin = { _, pin -> if (pin == "1234") PinCheck.Ok else PinCheck.Wrong },
            ),
        )
        val loader = ImageLoader.Builder(compose.activity).build()
        compose.setContent {
            OverwatchTheme {
                SettingsScreen(
                    LauncherSettings(null, TemperatureUnit.CELSIUS, false),
                    hidden.value, loader, actions, initial, ownerUnlock = verifiedOwnerHash,
                )
            }
        }
    }

    private fun openFirstResult(query: String, title: String) {
        compose.onNode(hasSetTextAction()).performTextInput(query)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText(title).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
    }

    private fun backToResult(query: String, title: String) {
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasSetTextAction() and hasText(query)).assertExists()
        compose.onNodeWithText(title).assertIsFocused()
    }

    @Test
    fun downFromEmptySearchOpensAShortcutAndBackRestoresItWithoutLaunching() {
        render(mainUser = true)
        compose.onNodeWithText("Software Updates").assertExists()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNode(hasSetTextAction()).assertIsFocused().performKeyInput { pressKey(Key.DirectionDown) }
        val wifi = compose.onNodeWithText("Wi-Fi")
        wifi.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("TV shortcuts").assertExists()
        wifi.assertIsFocused()
        compose.runOnIdle {
            assertTrue(launchedSettings.isEmpty())
            compose.activity.onBackPressedDispatcher.onBackPressed()
        }
        compose.onNodeWithText("Shortcuts").assertExists()
        wifi.assertIsFocused()
    }

    @Test
    fun clearingSearchRestoresOnlyAvailableShortcutsAndKeepsTheOwnerGate() {
        render(locked = true)
        val field = compose.onNode(hasSetTextAction())
        field.performTextInput("steam")
        compose.onNodeWithText("Shortcuts").assertDoesNotExist()
        compose.onNodeWithText("Wi-Fi").assertDoesNotExist()
        field.performTextClearance()
        compose.onNodeWithText("Shortcuts").assertExists()
        compose.onNodeWithText("Software Updates").assertDoesNotExist()
        compose.onNode(hasText("Wi-Fi") and hasText("Owner PIN")).performClick()
        compose.onNodeWithText(UNLOCK_ROW).assertIsFocused()
        compose.onNodeWithText("TV shortcuts").assertDoesNotExist()
        compose.runOnIdle { assertTrue(launchedSettings.isEmpty()) }
    }

    @Test
    fun remoteOpensTheNestedControlAndBackRestoresTheResult() {
        render()
        openFirstResult("steamid64", "SteamID64")
        compose.onNodeWithText("API key").assertExists()
        compose.onNodeWithText("SteamID64").assertIsFocused()
        backToResult("steamid64", "SteamID64")
    }

    @Test
    fun lockedResultWaitsForTheOwnerThenFocusesTheRequestedControl() {
        render(locked = true)
        compose.onNode(hasSetTextAction()).performTextInput("restore")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNode(hasText("Import from file") and hasText("Owner PIN")).assertIsFocused()
            .performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("Import from file").assertDoesNotExist()
        compose.onNodeWithText(UNLOCK_ROW).assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        val pad = compose.onNodeWithTag("pin:1")
        pad.assertIsFocused().performKeyInput { repeat(4) { pressKey(Key.Zero) } }
        compose.onNodeWithText("Wrong PIN.").assertExists()
        compose.runOnIdle { assertTrue(verifiedOwnerHash.value == null) }
        compose.onNodeWithText("Import from file").assertDoesNotExist()
        pad.assertIsFocused().performKeyInput {
            pressKey(Key.One)
            pressKey(Key.Two)
            pressKey(Key.Three)
            pressKey(Key.Four)
        }
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertDoesNotExist()
        compose.onNodeWithText("Import from file").assertIsFocused()
        compose.runOnIdle { assertEquals("hash", verifiedOwnerHash.value) }
        backToResult("restore", "Import from file")
    }

    @Test
    fun opensTheRequestedHomeRowAndReturnsToSearch() {
        render()
        openFirstResult("move unpinned", "Apps")
        compose.onNode(hasText("Apps") and hasText("Shown")).assertIsFocused()
        backToResult("move unpinned", "Apps")
    }

    @Test
    fun hiddenAppsFocusesTheFirstAppAndKeepsFocusAfterTheLastUnhide() {
        render(hiddenApps = listOf(HiddenApp("first.app", null), HiddenApp("second.app", null)))
        openFirstResult("unhide", "Hidden apps")
        compose.onNodeWithText("first.app").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("second.app").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("No hidden apps").assertIsFocused()
        backToResult("unhide", "Hidden apps")
    }

    @Test
    fun hiddenAppsFocusesTheEmptyMessage() {
        render()
        openFirstResult("unhide", "Hidden apps")
        compose.onNodeWithText("No hidden apps").assertIsFocused()
        backToResult("unhide", "Hidden apps")
    }

    @Test
    fun ambientLinksFocusThePreviewAndAndroidSettingsAndRestoreEachResult() {
        render()
        openFirstResult("ambient", "Preview Overwatch Ambient")
        compose.onNodeWithText("Screensaver").assertExists()
        compose.onNodeWithText("Preview Overwatch Ambient").assertIsFocused()
        backToResult("ambient", "Preview Overwatch Ambient")

        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        val android = compose.onNodeWithText("Android screensaver settings")
        android.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("Screensaver").assertExists()
        compose.runOnIdle { assertTrue(launchedSettings.isEmpty()) }
        android.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.runOnIdle { assertEquals(listOf(Settings.ACTION_DREAM_SETTINGS), launchedSettings) }
        backToResult("ambient", "Android screensaver settings")
    }

    @Test
    fun lockedDeviceKeepsTheAmbientPreviewButHidesAndroidSettings() {
        render(locked = true)
        openFirstResult("screensaver", "Preview Overwatch Ambient")
        compose.onNodeWithText("Screensaver").assertExists()
        compose.onNodeWithText("Preview Overwatch Ambient").assertIsFocused()
        compose.onNodeWithText("Android screensaver settings").assertDoesNotExist()
        backToResult("screensaver", "Preview Overwatch Ambient")
        compose.onNodeWithText("Android screensaver settings").assertDoesNotExist()
    }

    @Test
    fun lockedHealthHidesServiceDetailsAndRetryActions() {
        render(
            locked = true,
            initial = SettingsCategory.HEALTH,
            health = HealthActions(plexStatus = flowOf(PlexStatus.Unreachable), refreshPlex = {}),
        )
        compose.onNodeWithText("Server unreachable").assertDoesNotExist()
        compose.onNodeWithText("Retry Plex").assertDoesNotExist()
        compose.onNode(hasText("Integrations") and hasText("Unlock")).performClick()
        compose.onNodeWithText(UNLOCK_ROW).assertIsFocused()
    }

    @Test
    fun checklistOpensTheActiveProfilesPlexUser() {
        render(initial = SettingsCategory.SETUP, health = HealthActions(plexStatus = flowOf(PlexStatus.NotLinked)))
        compose.onNode(hasText("Plex") and hasText("Link user")).performClick()
        compose.onNodeWithText("Plex user").assertIsFocused()
    }

    @Test
    fun retryShowsTheLastSuccessAndTracksTheNewConnectionState() {
        val status = MutableStateFlow<PlexStatus>(PlexStatus.Unreachable)
        var calls = 0
        render(
            initial = SettingsCategory.HEALTH,
            health = HealthActions(
                plexStatus = status,
                plexRefresh = flowOf(1_700_000_000_000L),
                refreshPlex = { calls++; status.value = PlexStatus.Ready },
            ),
        )
        compose.onNodeWithText("Server unreachable  ·  Last successful refresh", substring = true).assertExists()
        compose.onNodeWithText("Retry Plex").performClick()
        compose.onNodeWithText("Connected  ·  Last successful refresh", substring = true).assertExists()
        compose.runOnIdle { assertEquals(1, calls) }
    }
}
