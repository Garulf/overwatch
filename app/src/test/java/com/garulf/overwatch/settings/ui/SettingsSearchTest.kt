package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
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

    @Test
    fun searchRanksNamesAndCategoriesAndMatchesAliasesAcrossWords() {
        assertEquals(Setting.REMOTE, findSettings(" REMOTE ").first())
        assertEquals(Setting.PLEX, findSettings("plex").first())
        assertEquals(Setting.EXPORT, findSettings("Backup").first())
        assertEquals(listOf(Setting.IMPORT), findSettings("backup restore"))
        assertEquals(listOf(Setting.WIFI), findSettings("wifi"))
        assertEquals(listOf(Setting.GOOGLE_ACCOUNT), findSettings("subscriptions account"))
        assertTrue(findSettings("  ").isEmpty())
        assertTrue(findSettings("nothing-matches").isEmpty())
    }

    private fun render(
        locked: Boolean = false,
        initial: SettingsCategory = SettingsCategory.SEARCH,
        health: HealthActions = HealthActions(),
    ) {
        val decor = compose.activity.window.decorView
        val info = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        info.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(info, false)
        val child = OWNER_SEED.copy(id = ProfileId("p00000002"), name = "Kid")
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
            health = health,
            profiles = ProfilesActions.Unavailable.copy(
                profiles = flowOf(listOf(OWNER_SEED.copy(pinHash = "hash"), child)),
                active = if (locked) child.id else OWNER_SEED.id,
                checkPin = { _, _ -> PinCheck.Ok },
            ),
        )
        val loader = ImageLoader.Builder(compose.activity).build()
        compose.setContent {
            OverwatchTheme {
                SettingsScreen(
                    LauncherSettings(null, TemperatureUnit.CELSIUS, false),
                    emptyList(), loader, actions, initial,
                )
            }
        }
    }

    @Test
    fun remoteOpensTheNestedControlAndBackRestoresTheResult() {
        render()
        compose.onNode(hasSetTextAction()).performTextInput("steamid64")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText("SteamID64").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("API key").assertExists()
        compose.onNodeWithText("SteamID64").assertIsFocused()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNode(hasSetTextAction() and hasText("steamid64")).assertExists()
        compose.onNodeWithText("SteamID64").assertIsFocused()
    }

    @Test
    fun lockedResultWaitsForTheOwnerThenFocusesTheRequestedControl() {
        render(locked = true)
        compose.onNode(hasSetTextAction()).performTextInput("restore")
        compose.onNode(hasText("Import from file") and hasText("Owner PIN")).performClick()
        compose.onNodeWithText("Import from file").assertDoesNotExist()
        compose.onNodeWithText(UNLOCK_ROW).assertIsFocused().performClick()
        (1..4).forEach { compose.onNodeWithTag("pin:$it").performClick() }
        compose.onNodeWithText("Import from file").assertIsFocused()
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
