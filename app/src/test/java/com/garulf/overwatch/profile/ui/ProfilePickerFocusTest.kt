package com.garulf.overwatch.profile.ui

import android.app.Application
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.shellEventFor
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val FIXTURE_HASH = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ProfilePickerFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val owner = OWNER_SEED
    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, FIXTURE_HASH, null)
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.CITY, AccentColor.PINK, null, null)
    private val choosing = PickerState.Choosing(dismissible = true, focus = null)

    private fun touchModeOff() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun renderPicker(profiles: List<Profile>, active: ProfileId?, state: PickerState = choosing) {
        touchModeOff()
        compose.setContent {
            OverwatchTheme { ProfilePicker(state, profiles, active, {}, {}, {}, {}, {}) }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun initialFocusOnActive() {
        renderPicker(listOf(owner, person, kid), active = kid.id)
        compose.onNodeWithTag("profile:p00000002").assertIsFocused()
    }

    @Test
    fun signedInPersonStaysVisibleAsFocusMoves() {
        renderPicker(listOf(owner, person, kid), active = person.id)
        compose.onNodeWithText("Signed in as Test Person").assertExists()
        press(Key.DirectionRight)
        compose.onNodeWithTag(profileTag(kid.id)).assertIsFocused()
        compose.onNodeWithText("Signed in as Test Person").assertExists()
        compose.onNodeWithText("Signed in as Test Kid").assertDoesNotExist()
    }

    @Test
    fun activeBadgeLeavesPinAndFocusAloneAndShowsRoomOnlyOnFocus() {
        touchModeOff()
        val rooms = androidx.compose.runtime.mutableStateOf(mapOf(person.id to listOf("Bedroom")))
        compose.setContent {
            OverwatchTheme {
                ProfilePicker(choosing, listOf(owner, person), owner.id, {}, {}, {}, {}, {}, activeRooms = rooms.value)
            }
        }
        compose.onNodeWithTag("profile-active:p00000001", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithContentDescription("PIN", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Signed in as Owner").assertExists()
        press(Key.DirectionRight)
        compose.onNodeWithText("Active on Bedroom").assertExists()
        press(Key.DirectionLeft)
        compose.onNodeWithText("Signed in as Owner").assertExists()
        press(Key.DirectionRight)
        compose.runOnIdle { rooms.value = emptyMap() }
        compose.onNodeWithTag(profileTag(person.id)).assertIsFocused()
        compose.onNodeWithText("Signed in as Owner").assertExists()
        compose.onNodeWithTag("profile-active:p00000001", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun missingActiveProfileDoesNotLabelFocusedPersonAsSignedIn() {
        renderPicker(listOf(owner, person), active = kid.id)
        compose.onNodeWithText("Signed in as", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Select a profile or add someone new").assertExists()
    }

    @Test
    fun pickerMessagesStillTakePriorityOverSignedInName() {
        renderPicker(listOf(owner, person), owner.id, choosing.copy(message = "Couldn’t switch profiles."))
        compose.onNodeWithText("Couldn’t switch profiles.").assertExists()
        compose.onNodeWithText("Signed in as Owner").assertDoesNotExist()
    }

    @Test
    fun addTileOnlyUnderLimit() {
        val five = (1..5).map { Profile(ProfileId("p0000000$it"), "Person $it", AvatarArt.ORBIT, AccentColor.BLUE, null, null) }
        renderPicker(listOf(owner) + five.take(4), owner.id)
        compose.onNodeWithTag("profile:add").assertExists()
    }

    @Test
    fun noAddTileAtTheLimit() {
        val five = (1..5).map { Profile(ProfileId("p0000000$it"), "Person $it", AvatarArt.ORBIT, AccentColor.BLUE, null, null) }
        renderPicker(listOf(owner) + five, owner.id)
        compose.onNodeWithTag("profile:add").assertDoesNotExist()
        compose.onNodeWithTag("profile:p00000005").assertExists()
    }

    @Test
    fun guestHasItsOwnFocusTargetEvenAtTheProfileLimit() {
        touchModeOff()
        var started = false
        val full = listOf(owner) + (1..5).map { owner.copy(id = ProfileId("p$it"), name = "Person $it") }
        compose.setContent {
            OverwatchTheme {
                ProfilePicker(choosing, full, full[2].id, {}, {}, {}, {}, {}, onGuest = { started = true })
            }
        }
        compose.onNodeWithTag(profileTag(full[2].id)).assertIsFocused()
        compose.onNodeWithTag(ADD_TAG).assertDoesNotExist()
        press(Key.DirectionDown)
        compose.onNodeWithTag("profile:guest")
            .assertIsFocused()
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        compose.onNodeWithText("Temporary launcher session", substring = true).assertDoesNotExist()
        press(Key.Enter)
        assertEquals(true, started)
    }

    @Test
    fun emptyGuestLibraryStillHasAnExitAndNoProfileActions() {
        touchModeOff()
        var ended = false
        compose.setContent {
            OverwatchTheme {
                GuestScreen(emptyList(), { error("No apps available") }, onEnd = { ended = true })
            }
        }
        compose.onNodeWithText("Guest").assertExists()
        compose.onNodeWithText("current Android sign-ins", substring = true).assertExists()
        compose.onNodeWithTag(ADD_TAG).assertDoesNotExist()
        compose.onNodeWithText("ALL APPS").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("RECENT").assertIsFocused()
        press(Key.DirectionUp)
        press(Key.Enter)
        compose.runOnIdle { assertEquals(true, ended) }
    }

    @Test
    fun lockBadgeForPinProfiles() {
        renderPicker(listOf(owner, person, kid), owner.id)
        compose.onAllNodesWithContentDescription("PIN", useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun focusStaysInPicker() {
        renderPicker(listOf(owner, person), owner.id)
        compose.onNodeWithTag("profile:owner").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithTag("profile:owner").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag("profile:owner").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag("profile:owner").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        compose.onNodeWithTag("profile:add").assertIsFocused()
    }

    @Test
    fun pinEntryFocusesTheFirstKeyAndLocksTheTiles() {
        val entering = PickerState.EnteringPin(person, 0, null, busy = false, dismissible = true, then = AfterPick.HOME)
        renderPicker(listOf(owner, person), owner.id, entering)
        compose.onNodeWithTag("pin:1").assertIsFocused()
        compose.onNodeWithTag("profile:owner").assertIsNotFocused()
    }

    @Test
    fun menuKeyIgnoredWhilePickerOpen() {
        assertNull(shellEventFor(KeyEvent.KEYCODE_MENU, pickerVisible = true))
        assertNull(shellEventFor(KeyEvent.KEYCODE_SEARCH, pickerVisible = true))
        assertEquals(ShellEvent.OpenMenu, shellEventFor(KeyEvent.KEYCODE_MENU, pickerVisible = false))
        assertEquals(ShellEvent.OpenSearch, shellEventFor(KeyEvent.KEYCODE_SEARCH, pickerVisible = false))
    }

    private var pickerOpen by mutableStateOf(true)

    private fun renderShell() {
        touchModeOff()
        val shell = ShellViewModel(flowOf(false))
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.size(960.dp, 540.dp)) {
                    ShellScreen(
                        viewModel = shell,
                        home = { overlayOpen ->
                            val capsule = remember { FocusRequester() }
                            LaunchedEffect(overlayOpen) { if (!overlayOpen) capsule.requestFocus() }
                            Box(Modifier.size(80.dp).focusRequester(capsule).testTag("capsule").focusable())
                        },
                        apps = {},
                        settings = {},
                        quickAccess = {},
                        search = {},
                        power = {},
                        pickerOpen = pickerOpen,
                    )
                    if (pickerOpen) ProfilePicker(choosing, listOf(owner, person), owner.id, {}, {}, {}, {}, {})
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun homeDoesNotTakeFocusUnderPicker() {
        renderShell()
        compose.onNodeWithTag("profile:owner").assertIsFocused()
        compose.onNodeWithTag("capsule").assertIsNotFocused()
    }

    @Test
    fun firstCapsuleFocusedAfterSwitch() {
        renderShell()
        compose.runOnUiThread { pickerOpen = false }
        compose.waitForIdle()
        compose.onNodeWithTag("capsule").assertIsFocused()
    }
}
