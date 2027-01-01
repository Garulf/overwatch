package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import coil3.ImageLoader
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.theme.OverwatchTheme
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
class SettingsLocksTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val owner = OWNER_SEED.copy(pinHash = "hash")
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.SUN, AccentColor.ORANGE, null, null)
    private val areaChanges = mutableListOf<Pair<SettingsArea, Boolean>>()
    private val permissionChanges = mutableListOf<Pair<ProfileId, Boolean>>()
    private val cameraChanges = mutableListOf<Pair<ProfileId, Boolean>>()
    private val liveChanges = mutableListOf<Pair<ProfileId, Boolean>>()

    private fun render(active: Profile, locks: SettingsLocks, category: SettingsCategory, owner: Profile = this.owner) {
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
            profiles = ProfilesActions.Unavailable.copy(
                profiles = flowOf(listOf(owner, kid)),
                active = active.id,
                locks = flowOf(locks),
                setAreaLocked = { area, locked -> areaChanges += area to locked },
                setCanChangeSettings = { id, allowed -> permissionChanges += id to allowed },
                setCanViewCameras = { id, allowed -> cameraChanges += id to allowed },
                setCanWatchLive = { id, allowed -> liveChanges += id to allowed },
            ),
        )
        compose.setContent {
            OverwatchTheme {
                SettingsScreen(
                    settings = LauncherSettings(null, TemperatureUnit.CELSIUS, false, locks = locks),
                    hiddenApps = emptyList(),
                    imageLoader = ImageLoader.Builder(compose.activity).build(),
                    actions = actions,
                    initialCategory = category,
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun homeRowsAndHiddenAppsUseTheSameOwnerLock() {
        render(kid, SettingsLocks(), SettingsCategory.HOME_ROWS)
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        compose.onNodeWithText("What's New").assertDoesNotExist()
        compose.onNodeWithText("Hidden apps").assertDoesNotExist()
    }

    @Test
    fun anAllowedPersonCanEditTheirHomeRows() {
        render(kid, SettingsLocks(allowed = setOf(kid.id)), SettingsCategory.HOME_ROWS)
        compose.onNodeWithText("What's New").assertExists()
        compose.onNodeWithText("Hidden apps").assertExists()
        compose.onNodeWithText("Ask the owner to unlock").assertDoesNotExist()
    }

    @Test
    fun aLockedDisplayAsksForTheOwnersPin() {
        render(kid, SettingsLocks(locked = setOf(SettingsArea.DISPLAY)), SettingsCategory.DISPLAY)
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        compose.onNodeWithText("Automatically Scale User Interface").assertDoesNotExist()
    }

    @Test
    fun aLockedAppearanceKeepsTheAccentRowOpen() {
        render(kid, SettingsLocks(locked = setOf(SettingsArea.APPEARANCE)), SettingsCategory.APPEARANCE)
        compose.onNodeWithText("Accent color").assertExists()
        compose.onNodeWithText("Low effects").assertDoesNotExist()
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
    }

    @Test
    fun anAllowedPersonOpensLockedAreasWithoutThePin() {
        render(kid, SettingsLocks(allowed = setOf(kid.id)), SettingsCategory.DEVICE)
        compose.onNodeWithText("Wi-Fi").assertExists()
        compose.onNodeWithText("Ask the owner to unlock").assertDoesNotExist()
        compose.onNodeWithText("Test Kid · can change locked settings").assertExists()
    }

    @Test
    fun anAreaTheOwnerOpenedNeedsNoPin() {
        render(kid, SettingsLocks(locked = emptySet()), SettingsCategory.DEVICE)
        compose.onNodeWithText("Wi-Fi").assertExists()
    }

    @Test
    fun allowedPeopleStillNeedTheOwnerForProfiles() {
        render(kid, SettingsLocks(allowed = setOf(kid.id)), SettingsCategory.PROFILES)
        compose.onNodeWithText(LOCKED_SECTION).assertDoesNotExist()
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
    }

    @Test
    fun ownerLocksAnArea() {
        render(owner, SettingsLocks(), SettingsCategory.PROFILES)
        compose.onNodeWithText(SettingsArea.DISPLAY.detail).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(SettingsArea.DISPLAY to true), areaChanges)
    }

    @Test
    fun ownerLetsAPersonChangeLockedSettings() {
        render(owner, SettingsLocks(), SettingsCategory.PROFILES)
        compose.onNodeWithText("Test Kid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(CAN_CHANGE_TITLE).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(kid.id to true), permissionChanges)
    }

    @Test
    fun ownerLetsAPersonViewCameras() {
        render(owner, SettingsLocks(), SettingsCategory.PROFILES)
        compose.onNodeWithText("Test Kid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(CAN_VIEW_CAMERAS_TITLE).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(kid.id to true), cameraChanges)
        assertTrue(permissionChanges.isEmpty())
    }

    @Test
    fun camerasCannotBeSharedBeforeTheOwnerHasAPin() {
        render(owner.copy(pinHash = null), SettingsLocks(), SettingsCategory.PROFILES, owner.copy(pinHash = null))
        compose.onNodeWithText("Test Kid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(CAMERAS_NEED_PIN).performScrollTo().assertExists()
    }

    @Test
    fun ownerTurnsLiveTvOnAndOffForAPerson() {
        render(owner, SettingsLocks(liveViewers = setOf(kid.id)), SettingsCategory.PROFILES)
        compose.onNodeWithText("Test Kid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(CAN_WATCH_LIVE_TITLE).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(kid.id to false), liveChanges)
        assertTrue(cameraChanges.isEmpty())
    }

    @Test
    fun liveTvNeedsNoOwnerPin() {
        val open = owner.copy(pinHash = null)
        render(open, SettingsLocks(), SettingsCategory.PROFILES, open)
        compose.onNodeWithText("Test Kid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(CAN_WATCH_LIVE_TITLE).performScrollTo().performClick()
        compose.waitForIdle()
        assertEquals(listOf(kid.id to true), liveChanges)
    }

    @Test
    fun aPersonCannotGiveThemselvesLiveTv() {
        render(kid, SettingsLocks(allowed = setOf(kid.id)), SettingsCategory.PROFILES)
        compose.onNodeWithText("Test Kid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(CAN_WATCH_LIVE_TITLE).assertDoesNotExist()
    }

    @Test
    fun aPersonCannotGiveThemselvesCameras() {
        render(kid, SettingsLocks(allowed = setOf(kid.id)), SettingsCategory.PROFILES)
        compose.onNodeWithText("Test Kid").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(CAN_VIEW_CAMERAS_TITLE).assertDoesNotExist()
    }
}
