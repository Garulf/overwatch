package com.garulf.overwatch.settings.ui

import android.app.Application
import android.content.Context
import android.view.KeyEvent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.hasText
import com.garulf.overwatch.profile.ui.LocalLockClock
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import coil3.ImageLoader
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteButton
import com.garulf.overwatch.remote.RemoteControls
import com.garulf.overwatch.remote.RemoteKey
import com.garulf.overwatch.remote.RemoteModel
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class OwnerGateTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val hash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.SUN, AccentColor.ORANGE, null, null)
    private var unlocked = 0
    private val tried = mutableListOf<String>()

    private fun renderGate(result: (String) -> PinCheck) {
        compose.setContent {
            OverwatchTheme {
                OwnerGatePane(
                    ownerName = "Owner",
                    check = { pin -> tried += pin; result(pin) },
                    onUnlocked = { unlocked++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun enter(vararg digits: Int) {
        digits.forEach { compose.onNodeWithTag("pin:$it").performClick() }
    }

    private fun renderSettings(profiles: List<Profile>, active: Profile, controls: RemoteControls? = null) {
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
            profiles = ProfilesActions.Unavailable.copy(profiles = flowOf(profiles), active = active.id),
        )
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalRemoteControls provides controls) {
                    SettingsScreen(
                        settings = LauncherSettings(null, TemperatureUnit.CELSIUS, false),
                        hiddenApps = emptyList(),
                        imageLoader = ImageLoader.Builder(compose.activity).build(),
                        actions = actions,
                        initialCategory = SettingsCategory.DEVICE,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun gatedCategoryAsksOwnerPin() {
        renderGate { if (it == "1234") PinCheck.Ok else PinCheck.Wrong }
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        compose.onNodeWithText("Owner's PIN unlocks these settings until you leave Settings.").assertExists()
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("pin:1").assert(hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG)))
        enter(0, 0, 0, 0)
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("Wrong PIN.") == 1 }
        assertEquals(0, unlocked)
        enter(1, 2, 3, 4)
        compose.waitUntil(5_000) { unlocked == 1 }
        assertEquals(listOf("0000", "1234"), tried)
    }

    @Test
    fun lockedMessageShown() {
        renderGate { PinCheck.Locked(System.currentTimeMillis() + 30_000) }
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        compose.waitForIdle()
        enter(0, 0, 0, 0)
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("Too many tries. Try again in 30 s.") == 1 }
        assertEquals(0, unlocked)
    }

    @Test
    fun lockedMessageCountsDownAndClears() {
        var now = 1_000_000L
        compose.setContent {
            CompositionLocalProvider(LocalLockClock provides { now }) {
                OverwatchTheme {
                    OwnerGatePane("Owner", { PinCheck.Locked(now + 30_000) }, {})
                }
            }
        }
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        compose.waitForIdle()
        enter(0, 0, 0, 0)
        compose.waitUntil(5_000) { shown("Too many tries. Try again in 30 s.") }
        compose.mainClock.autoAdvance = false
        repeat(3) { now += 1_000; compose.mainClock.advanceTimeBy(1_000) }
        assertTrue(shown("Too many tries. Try again in 27 s."))
        now += 27_000
        compose.mainClock.advanceTimeBy(27_000)
        assertTrue(!shown("Too many tries", substring = true))
    }

    private fun shown(text: String, substring: Boolean = false) =
        compose.onAllNodes(hasText(text, substring = substring)).fetchSemanticsNodes().isNotEmpty()

    @Test
    fun otherProfileSeesGateWhenOwnerHasPin() {
        renderSettings(listOf(OWNER_SEED.copy(pinHash = hash), kid), kid)
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        compose.onNodeWithText("Wi-Fi").assertDoesNotExist()
        compose.onNodeWithText("Hold Home for quick settings").assertDoesNotExist()
        compose.onNodeWithText("Test Kid \u00B7 some settings need the owner's PIN").assertExists()
    }

    private fun remoteForKid(allow: Boolean): RemoteControls {
        val active = MutableStateFlow<ProfileId?>(OWNER_SEED.id)
        val controls = RemoteControls(
            compose.activity.getSharedPreferences("remote", Context.MODE_PRIVATE), MutableStateFlow(null), active = active,
        )
        val guide = RemoteKey("onn", KeyEvent.KEYCODE_GUIDE, 362)
        controls.assign(controls.editor.value, null, Binding(RemoteModel.ONN, RemoteButton.GUIDE, guide, RemoteAction.QUICK))
        if (allow) controls.setAllowOverrides(controls.editor.value, true)
        active.value = kid.id
        controls.refresh()
        return controls
    }

    @Test
    fun personalBindingsDoNotUnlockDeviceOrAccessibilitySettings() {
        renderSettings(listOf(OWNER_SEED.copy(pinHash = hash), kid), kid, remoteForKid(allow = true))
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        compose.onNodeWithText("Wi-Fi").assertDoesNotExist()
        compose.onNodeWithText("Remote buttons").performClick()
        compose.onNodeWithText("Remote model").assertExists()
        compose.onNodeWithText("Allow personal bindings").assertDoesNotExist()
        compose.onNodeWithText("Use across apps").assertDoesNotExist()
    }

    @Test
    fun lockedProfileCanResumePausedButtonsWithoutEditingThem() {
        val controls = remoteForKid(allow = false)
        val back = KeyEvent(0L, 3_000L, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK, 0)
        assertTrue(controls.pauseOnBack(back) {})
        renderSettings(listOf(OWNER_SEED.copy(pinHash = hash), kid), kid, controls)
        compose.onNodeWithText("Resume remote buttons").performClick()
        compose.onNodeWithText("Resume remote buttons").assertDoesNotExist()
        compose.onNodeWithText("Remote buttons").assertDoesNotExist()
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        assertTrue(controls.layout.enabled)
    }

    @Test
    fun ownerWithoutPinNeverGates() {
        renderSettings(listOf(OWNER_SEED, kid), kid)
        compose.onNodeWithText("Wi-Fi").assertExists()
        compose.onNodeWithText("Ask the owner to unlock").assertDoesNotExist()
        compose.onNodeWithText("Test Kid").assertExists()
    }

    @Test
    fun ownerNeverGated() {
        renderSettings(listOf(OWNER_SEED.copy(pinHash = hash), kid), OWNER_SEED.copy(pinHash = hash))
        compose.onNodeWithText("Wi-Fi").assertExists()
        compose.onNodeWithText("Owner \u00B7 owner, all settings unlocked").assertExists()
    }

    private fun renderLiveSettings(
        profiles: kotlinx.coroutines.flow.Flow<List<Profile>>,
        active: androidx.compose.runtime.State<ProfileId>,
        lockGeneration: androidx.compose.runtime.State<Int>,
        initialCategory: SettingsCategory = SettingsCategory.DEVICE,
    ) {
        compose.setContent {
            OverwatchTheme {
                val actions = SettingsActions(
                    setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
                    unhide = {}, launchSettings = {}, openMenu = {},
                    profiles = ProfilesActions.Unavailable.copy(
                        profiles = profiles,
                        active = active.value,
                        checkPin = { _, _ -> PinCheck.Ok },
                    ),
                )
                SettingsScreen(
                    settings = LauncherSettings(null, TemperatureUnit.CELSIUS, false),
                    hiddenApps = emptyList(),
                    imageLoader = ImageLoader.Builder(compose.activity).build(),
                    actions = actions,
                    initialCategory = initialCategory,
                    ownerLockGeneration = lockGeneration.value,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun unlockWithOwnerPin() {
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        compose.waitForIdle()
        enter(1, 2, 3, 4)
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("Wi-Fi") == 1 }
    }

    @Test
    fun gatedCategoryIsLockedUntilProfilesLoad() {
        val loaded = kotlinx.coroutines.flow.MutableSharedFlow<List<Profile>>()
        renderLiveSettings(loaded, mutableStateOf(kid.id), mutableStateOf(0))
        compose.onNodeWithText("Wi-Fi").assertDoesNotExist()
        compose.onNodeWithText("Owner \u00B7 owner, all settings unlocked").assertDoesNotExist()
    }

    @Test
    fun ownerUnlockResetsWhenTheWakePickerShows() {
        val wakes = mutableStateOf(0)
        renderLiveSettings(flowOf(listOf(OWNER_SEED.copy(pinHash = hash), kid)), mutableStateOf(kid.id), wakes)
        unlockWithOwnerPin()
        wakes.value++
        compose.waitForIdle()
        compose.onNodeWithText("Wi-Fi").assertDoesNotExist()
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
    }

    @Test
    fun ownerUnlockResetsWhenTheActiveProfileChanges() {
        val other = kid.copy(id = ProfileId("p00000003"), name = "Test Person")
        val active = mutableStateOf(kid.id)
        renderLiveSettings(flowOf(listOf(OWNER_SEED.copy(pinHash = hash), kid, other)), active, mutableStateOf(0))
        unlockWithOwnerPin()
        active.value = other.id
        compose.waitForIdle()
        compose.onNodeWithText("Wi-Fi").assertDoesNotExist()
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
    }

    @Test
    fun lockedProfilesPaneOffersTheOwnerUnlock() {
        renderLiveSettings(
            flowOf(listOf(OWNER_SEED.copy(pinHash = hash), kid)), mutableStateOf(kid.id), mutableStateOf(0),
            SettingsCategory.PROFILES,
        )
        compose.onNodeWithText("Test Kid").assertExists()
        compose.onNodeWithText("Add a person").assertDoesNotExist()
        compose.onNodeWithText("Ask the owner to unlock").assertExists()
        compose.onNodeWithText("Owner's PIN unlocks these settings until you leave Settings.").assertExists()
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        compose.waitForIdle()
        enter(1, 2, 3, 4)
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("Add a person") == 1 }
        compose.onNodeWithText("Ask the owner to unlock").assertDoesNotExist()
    }

    @Test
    fun unlockingFromTheProfilesPaneUnlocksTheGatedCategories() {
        renderLiveSettings(
            flowOf(listOf(OWNER_SEED.copy(pinHash = hash), kid)), mutableStateOf(kid.id), mutableStateOf(0),
            SettingsCategory.PROFILES,
        )
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        compose.waitForIdle()
        enter(1, 2, 3, 4)
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("Add a person") == 1 }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        repeat(SettingsCategory.DEVICE.ordinal - SettingsCategory.PROFILES.ordinal) {
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
        }
        compose.waitUntil(5_000) { compose.onAllNodesWithTextCount("Wi-Fi") == 1 }
        compose.onNodeWithText("Ask the owner to unlock").assertDoesNotExist()
    }

    @Test
    fun ownerSeesNoUnlockRowInTheProfilesPane() {
        renderLiveSettings(
            flowOf(listOf(OWNER_SEED.copy(pinHash = hash), kid)), mutableStateOf(OWNER_SEED.id), mutableStateOf(0),
            SettingsCategory.PROFILES,
        )
        compose.onNodeWithText("Add a person").assertExists()
        compose.onNodeWithText("Ask the owner to unlock").assertDoesNotExist()
    }

    @Test
    fun unavailableShowsOwner() = runBlocking {
        assertEquals(listOf(OWNER_SEED), ProfilesActions.Unavailable.profiles.first())
        assertTrue(ProfilesActions.Unavailable.active.isOwner)
    }

    private fun androidx.compose.ui.test.junit4.AndroidComposeTestRule<*, *>.onAllNodesWithTextCount(text: String) =
        onAllNodes(androidx.compose.ui.test.hasText(text)).fetchSemanticsNodes().size
}
