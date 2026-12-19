package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasSetTextAction
import com.garulf.overwatch.profile.ui.LocalLockClock
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.foundation.layout.Column
import com.garulf.overwatch.plex.HomeUsersResult
import com.garulf.overwatch.plex.LinkResult
import com.garulf.overwatch.plex.PlexHomeUser
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.NameCheck
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.checkName
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ProfilesPaneTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val hash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, null, null)
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.WAVES, AccentColor.GREEN, null, null)

    private val profiles = MutableStateFlow(listOf(OWNER_SEED))
    private val rule = MutableStateFlow(PickerRule.AFTER_30_MIN)
    private val savedPins = mutableListOf<Pair<String, String>>()
    private val checkedPins = mutableListOf<String>()
    private val linked = mutableListOf<Triple<String, Long, String?>>()
    private val removed = mutableListOf<String>()
    private var plexUsers: HomeUsersResult = HomeUsersResult.NotSignedIn
    private var linkResult: LinkResult = LinkResult.Linked
    private var nextId = 1

    private fun actions(active: ProfileId = OWNER_SEED.id, openAddOnStart: Boolean = false) = ProfilesActions(
        profiles = profiles,
        active = active,
        add = { text ->
            when (val check = checkName(text, profiles.value)) {
                is NameCheck.Invalid -> ProfileChange.Invalid(check.message)
                is NameCheck.Ok -> {
                    val added = Profile(ProfileId("p0000000${nextId++}"), check.name, AvatarArt.ORBIT, AccentColor.BLUE, null, null)
                    profiles.value = profiles.value + added
                    ProfileChange.Done(added)
                }
            }
        },
        rename = { _, _ -> ProfileChange.Invalid("Enter a name.") },
        setAvatar = { id, art -> update(id.value) { it.copy(avatar = art) } },
        setAccent = { id, color -> update(id.value) { it.copy(accent = color) } },
        setPin = { id, pin -> savedPins += id.value to pin },
        removePin = {},
        remove = { id ->
            removed += id.value
            profiles.value = profiles.value.filterNot { it.id == id }
        },
        checkPin = { _, pin ->
            checkedPins += pin
            if (pin == "1234") PinCheck.Ok else PinCheck.Wrong
        },
        pickerRule = rule,
        setPickerRule = { rule.value = it },
        plexUsers = { plexUsers },
        linkPlex = { id, user, pin ->
            linked += Triple(id.value, user.id, pin)
            linkResult
        },
        unlinkPlex = {},
        openAddOnStart = openAddOnStart,
    )

    private fun update(id: String, change: (Profile) -> Profile) {
        profiles.value = profiles.value.map { if (it.id.value == id) change(it) else it }
    }

    private fun render(actions: ProfilesActions, unlocked: Boolean = true) {
        compose.setContent {
            OverwatchTheme {
                Column { ProfilesPane(actions, unlocked) }
            }
        }
        compose.waitForIdle()
    }

    private fun enter(vararg digits: Int) {
        digits.forEach { compose.onNodeWithTag("pin:$it").performClick() }
    }

    private fun waitForText(text: String) = compose.waitUntil(5_000) { count(text) >= 1 }

    private fun count(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().size

    private fun submitName(text: String) {
        if (text.isNotEmpty()) compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.onNodeWithText("Save").performClick()
    }

    @Test
    fun creatingAndDeletingSeparateAppDataRequireConfirmation() {
        profiles.value = listOf(OWNER_SEED, person)
        val ids = MutableStateFlow(emptySet<ProfileId>())
        val users = AndroidProfileActions(ids, { ids.value += it.id }, { ids.value -= it }, {})
        render(actions().copy(androidUsers = users))
        compose.onNodeWithText(person.name).performClick()
        compose.onNodeWithText("Separate app sign-ins").performClick()
        assertTrue(ids.value.isEmpty())
        compose.onNodeWithText("Create user").performClick()
        waitForText("Delete separate app data")
        assertEquals(setOf(person.id), ids.value)
        assertEquals(0, count("Remove Test Person"))
        assertEquals(0, count("Plex user"))
        compose.onNodeWithText("Switch to Test Person and choose Settings > Profiles > Plex user.").assertExists()
        compose.onNodeWithText("Delete separate app data").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertEquals(setOf(person.id), ids.value)
        compose.onNodeWithText("Delete separate app data").performClick()
        compose.onNodeWithText("Delete data").performClick()
        waitForText("Separate app sign-ins")
        assertTrue(ids.value.isEmpty())
        compose.onNodeWithText("Plex user").assertExists()
    }

    @Test
    fun lockedManagedSecondaryOffersOnlyReturnToPicker() {
        var returned = false
        render(actions().copy(managedSecondary = true, returnToPicker = { returned = true }), unlocked = false)
        assertEquals(0, count("Add a person"))
        assertEquals(0, count("Plex user"))
        compose.onNodeWithText("Switch person").performClick()
        assertTrue(returned)
    }

    @Test
    fun managedSecondaryCanLinkAndUnlinkItsOwnPlexUserWithoutManagingProfiles() {
        plexUsers = HomeUsersResult.Ok(listOf(PlexHomeUser(1002, "test-uuid-2", "Test Viewer")))
        var unlinked: ProfileId? = null
        render(actions().copy(managedSecondary = true, returnToPicker = {}, unlinkPlex = { unlinked = it }))
        compose.onNodeWithText("Switch person").assertExists()
        compose.onNodeWithText("Add a person").assertDoesNotExist()
        compose.onNodeWithText("Show the picker").assertDoesNotExist()
        compose.onNodeWithText("Plex user").performClick()
        waitForText("Test Viewer")
        compose.onNodeWithText("Use the account owner").assertDoesNotExist()
        compose.onNodeWithText("Test Viewer").performClick()
        compose.waitForIdle()
        assertEquals(listOf(Triple("owner", 1002L, null)), linked)
        compose.onNodeWithText("Plex user").performClick()
        waitForText("Don't use Plex")
        compose.onNodeWithText("Don't use Plex").performClick()
        assertEquals(OWNER_SEED.id, unlinked)
    }

    @Test
    fun managedSecondaryAsksForProtectedPlexAdminPin() {
        val admin = PlexHomeUser(1001, "test-uuid-1", "Test Owner", admin = true, protected = true)
        plexUsers = HomeUsersResult.Ok(listOf(admin))
        render(actions().copy(managedSecondary = true, returnToPicker = {}))
        compose.onNodeWithText("Plex user").performClick()
        waitForText("Test Owner")
        compose.onNodeWithText("Test Owner").performClick()
        waitForText("Enter Test Owner's Plex PIN")
        assertTrue(linked.isEmpty())
        enter(1, 2, 3, 4)
        compose.waitUntil(5_000) { linked.isNotEmpty() }
        assertEquals(listOf(Triple("owner", 1001L, "1234")), linked)
    }

    @Test
    fun addPersonShowsInList() {
        render(actions())
        compose.onNodeWithText("Add a person").performClick()
        compose.waitForIdle()
        submitName("Test Person")
        compose.waitUntil(5_000) { profiles.value.size == 2 }
        waitForText("Owner \u00B7 No PIN")
        assertEquals("Test Person", profiles.value[1].name)
        assertTrue(count("Test Person") >= 1)
    }

    @Test
    fun nameErrorsShown() {
        render(actions())
        compose.onNodeWithText("Add a person").performClick()
        compose.waitForIdle()
        submitName("")
        waitForText("Enter a name.")
        compose.onNode(hasSetTextAction()).performTextInput("owner")
        compose.onNodeWithText("Save").performClick()
        waitForText("Someone on this TV already has that name.")
        assertEquals(1, profiles.value.size)
    }

    @Test
    fun setPinTwiceSaves() {
        render(actions())
        compose.onNodeWithText("Owner").performClick()
        compose.onNodeWithText("Set PIN").performClick()
        waitForText("Choose a 4-digit PIN")
        compose.onNodeWithTag("pin:1").assert(hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG)))
        enter(1, 2, 3, 4)
        waitForText("Enter it again")
        enter(1, 2, 3, 4)
        compose.waitUntil(5_000) { savedPins.size == 1 }
        assertEquals(listOf("owner" to "1234"), savedPins)
        waitForText("PIN saved.")
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun pinMismatchAsksAgain() {
        render(actions())
        compose.onNodeWithText("Owner").performClick()
        compose.onNodeWithText("Set PIN").performClick()
        waitForText("Choose a 4-digit PIN")
        enter(1, 2, 3, 4)
        waitForText("Enter it again")
        enter(4, 3, 2, 1)
        waitForText("The PINs don't match. Try again.")
        waitForText("Choose a 4-digit PIN")
        assertTrue(savedPins.isEmpty())
    }

    @Test
    fun removeAsksFirst() {
        profiles.value = listOf(OWNER_SEED, kid)
        render(actions())
        compose.onNodeWithText("Test Kid").performClick()
        compose.onNodeWithText("Remove Test Kid").performClick()
        waitForText("Their shelf, pins and links on this TV are deleted. Their accounts in other apps are untouched.")
        assertTrue(removed.isEmpty())
        compose.onNodeWithText("Remove").performClick()
        compose.waitUntil(5_000) { removed == listOf("p00000002") }
    }

    @Test
    fun removeNamesThePairedTvs() {
        profiles.value = listOf(OWNER_SEED, kid)
        val asked = mutableListOf<String>()
        render(actions().copy(pairedTvs = { id -> asked += id.value; listOf("Bedroom") }))
        compose.onNodeWithText("Test Kid").performClick()
        compose.onNodeWithText("Remove Test Kid").performClick()
        waitForText(
            "Test Kid is also removed from Bedroom. Their shelf, pins and links on these TVs are deleted. " +
                "Offline TVs update when they reconnect. Their accounts in other apps are untouched.",
        )
        assertTrue("p00000002" in asked)
    }

    @Test
    fun nonOwnerSeesOnlyOwnRow() {
        profiles.value = listOf(OWNER_SEED, person)
        render(actions(active = person.id), unlocked = false)
        compose.onNodeWithText("Test Person").assertExists()
        compose.onNodeWithText("Owner \u00B7 No PIN").assertDoesNotExist()
        compose.onNodeWithText("Add a person").assertDoesNotExist()
        compose.onNodeWithText("Show the picker").assertDoesNotExist()
        compose.onNodeWithText("Test Person").performClick()
        compose.onNodeWithText("Avatar").assertExists()
        compose.onNodeWithText("Remove Test Person").assertDoesNotExist()
        compose.onNodeWithText("Plex user").assertDoesNotExist()
    }

    @Test
    fun nonOwnerPinChangeAsksCurrentPin() {
        val pinned = person.copy(pinHash = hash)
        profiles.value = listOf(OWNER_SEED, pinned)
        render(actions(active = pinned.id), unlocked = false)
        compose.onNodeWithText("Test Person").performClick()
        compose.onNodeWithText("Change PIN").performClick()
        waitForText("Enter your current PIN")
        enter(0, 0, 0, 0)
        waitForText("Wrong PIN.")
        enter(1, 2, 3, 4)
        waitForText("Choose a 4-digit PIN")
        assertEquals(listOf("0000", "1234"), checkedPins)
    }

    @Test
    fun lockedPinMessageCountsDownAndClears() {
        var now = 1_000_000L
        val pinned = person.copy(pinHash = hash)
        profiles.value = listOf(OWNER_SEED, pinned)
        compose.setContent {
            CompositionLocalProvider(LocalLockClock provides { now }) {
                OverwatchTheme {
                    Column { ProfilesPane(actions(active = pinned.id).copy(checkPin = { _, _ -> PinCheck.Locked(now + 30_000) }), false) }
                }
            }
        }
        compose.onNodeWithText("Test Person").performClick()
        compose.onNodeWithText("Change PIN").performClick()
        compose.waitForIdle()
        enter(0, 0, 0, 0)
        compose.waitUntil(5_000) { count("Too many tries. Try again in 30 s.") == 1 }
        compose.mainClock.autoAdvance = false
        repeat(3) { now += 1_000; compose.mainClock.advanceTimeBy(1_000) }
        assertTrue(count("Too many tries. Try again in 27 s.") == 1)
        now += 27_000
        compose.mainClock.advanceTimeBy(27_000)
        assertTrue(count("Too many tries") == 0)
    }

    @Test
    fun pickerRuleIsPickedFromAList() {
        render(actions())
        waitForText("After 30 min off")
        compose.onNodeWithText("Show the picker").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Every wake").performClick()
        compose.waitUntil(5_000) { rule.value == PickerRule.EVERY_WAKE }
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Show the picker").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Only from the avatar").performClick()
        compose.waitUntil(5_000) { rule.value == PickerRule.ON_DEMAND }
    }

    @Test
    fun avatarAndAccentArePickedFromAList() {
        profiles.value = listOf(OWNER_SEED, person)
        render(actions())
        compose.onNodeWithText("Test Person").performClick()
        compose.onNodeWithText("Accent color").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(AccentColor.GREEN.label).performClick()
        compose.waitUntil(5_000) { profiles.value[1].accent == AccentColor.GREEN }
        compose.onNodeWithText("Avatar").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(AvatarArt.WAVES.label).performClick()
        compose.waitUntil(5_000) { profiles.value[1].avatar == AvatarArt.WAVES }
    }

    @Test
    fun protectedPlexUserAsksPlexPin() {
        plexUsers = HomeUsersResult.Ok(
            listOf(
                PlexHomeUser(1001, "test-uuid-1", "Test Owner", admin = true),
                PlexHomeUser(1002, "test-uuid-2", "Kid User", protected = true),
            ),
        )
        linkResult = LinkResult.WrongPin
        render(actions())
        compose.onNodeWithText("Owner").performClick()
        compose.onNodeWithText("Plex user").performClick()
        waitForText("Kid User")
        waitForText("Use the account owner")
        compose.onNodeWithText("Kid User").performClick()
        waitForText("Enter Kid User's Plex PIN")
        compose.onNodeWithTag("pin:1").assert(hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG)))
        assertTrue(linked.isEmpty())
        enter(0, 0, 0, 0)
        waitForText("Plex didn't accept that PIN.")
        assertEquals(listOf(Triple("owner", 1002L, "0000")), linked)
    }

    @Test
    fun openAddOnStartOpensPanel() {
        render(actions(openAddOnStart = true))
        waitForText("Up to 20 letters. Each person needs a different name.")
        compose.onNode(hasSetTextAction()).assertExists()
    }

    @Test
    fun unavailableShowsOwnerRow() {
        render(ProfilesActions.Unavailable)
        compose.onNodeWithText("Owner").assertExists()
        compose.onNodeWithText("Owner \u00B7 No PIN").assertExists()
    }
}
