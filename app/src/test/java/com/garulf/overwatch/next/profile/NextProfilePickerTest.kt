package com.garulf.overwatch.next.profile

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.ADD_TAG
import com.garulf.overwatch.profile.ui.AfterPick
import com.garulf.overwatch.profile.ui.GUEST_TAG
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.ProfilePicker
import com.garulf.overwatch.profile.ui.SWITCHING_PROFILES
import com.garulf.overwatch.profile.ui.profileTag
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ui.theme.color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextProfilePickerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val owner = OWNER_SEED
    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, "hash", null)
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.CITY, AccentColor.PINK, null, null)
    private val choosing = PickerState.Choosing(dismissible = true, focus = null)
    private var state by mutableStateOf<PickerState>(choosing)
    private var glow = Color.Unspecified
    private var guests = 0

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @Test
    fun theFocusedPersonLightsTheRoom() {
        show()
        card(owner).assertIsFocused()
        assertEquals(owner.accent.color, glow)
        press(Key.DirectionRight)
        card(person).assertIsFocused()
        assertEquals(person.accent.color, glow)
        press(Key.DirectionRight, times = 2)
        compose.onNodeWithTag(ADD_TAG).assertIsFocused()
        assertEquals(kid.accent.color, glow)
    }

    @Test
    fun focusStaysOnThePageAndGuestIsBelow() {
        show()
        press(Key.DirectionLeft)
        press(Key.DirectionUp)
        card(owner).assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithTag(GUEST_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, guests)
        press(Key.DirectionUp)
        card(owner).assertIsFocused()
    }

    @Test
    fun aPinTakesThePageAndBackingOutReturnsToThePerson() {
        show()
        state = entering()
        compose.waitForIdle()
        compose.onNodeWithTag("pin:1").assertIsFocused()
        card(owner).assertDoesNotExist()
        compose.onNodeWithText("Enter Test Person's PIN").assertExists()
        assertEquals(person.accent.color, glow)
        state = choosing.copy(focus = person.id)
        compose.waitForIdle()
        card(person).assertIsFocused()
    }

    @Test
    fun thePersonStaysUpWhileSwitching() {
        show(state = entering())
        state = PickerState.Switching(person.id, AfterPick.HOME)
        compose.waitForIdle()
        compose.onNodeWithTag(PORTRAIT_TAG).assertIsFocused()
        compose.onNodeWithText(SWITCHING_PROFILES).assertExists()
        compose.onNodeWithTag("pin:1").assertDoesNotExist()
    }

    @Test
    fun badgesAndNotes() {
        show(rooms = mapOf(kid.id to listOf("Bedroom")))
        compose.onAllNodesWithContentDescription("PIN", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Signed in", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Active on Bedroom", useUnmergedTree = true).assertDoesNotExist()
        press(Key.DirectionRight, times = 2)
        compose.onNodeWithText("Active on Bedroom", useUnmergedTree = true).assertExists()
    }

    @Test
    fun aFullHouseholdFitsWithNoRoomToAdd() {
        val full = listOf(owner) + (1 until MAX_PROFILES).map { kid.copy(id = ProfileId("p$it"), name = "Person $it") }
        show(profiles = full)
        compose.onNodeWithTag(ADD_TAG).assertDoesNotExist()
        assertTrue(card(full.first()).getUnclippedBoundsInRoot().left >= 60.dp)
        assertTrue(card(full.last()).getUnclippedBoundsInRoot().right <= 900.dp)
    }

    private fun entering() = PickerState.EnteringPin(person, 0, null, busy = false, dismissible = true, then = AfterPick.HOME)

    private fun show(
        state: PickerState = choosing,
        profiles: List<Profile> = listOf(owner, person, kid),
        rooms: Map<ProfileId, List<String>> = emptyMap(),
    ) {
        this.state = state
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) {
                    ProfilePicker(
                        this.state, profiles, owner.id, {}, {}, {}, {}, {},
                        activeRooms = rooms,
                        onGuest = { guests++ },
                        nextStage = { glow = LocalAccent.current },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun card(profile: Profile) = compose.onNodeWithTag(profileTag(profile.id))

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }
}
