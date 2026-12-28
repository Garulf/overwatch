package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.FrigateConnect
import com.garulf.overwatch.cameras.FrigateDetails
import com.garulf.overwatch.cameras.LiveStream
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FrigateIntegrationTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val owner = OWNER_SEED.copy(pinHash = "hash")
    private val details = MutableStateFlow<FrigateDetails?>(null)
    private val attempts = mutableListOf<List<String?>>()
    private var answer: (String?) -> FrigateConnect = { FrigateConnect.Connected }
    private val actions = FrigateActions(
        details = details,
        connect = { address, user, password, trusted ->
            attempts += listOf(address, user, password, trusted)
            answer(trusted).also { if (it == FrigateConnect.Connected) details.value = FrigateDetails(address, admin = true) }
        },
        disconnect = { details.value = null },
        cameras = {
            listOf(
                Camera("porch", "Porch", streams = listOf(LiveStream("Main", "porch"), LiveStream("Sub", "porch_sub"))),
                Camera("yard", "Yard"),
            )
        },
    )

    private fun render(active: Profile = owner, with: FrigateActions = actions) {
        compose.setContent { OverwatchTheme { Column { FrigateIntegration(with, active) } } }
    }

    private fun type(field: String, text: String) {
        compose.onNodeWithContentDescription(field).performTextReplacement(text)
    }

    private fun press(button: String) {
        compose.onNodeWithText(button).performClick()
        compose.waitForIdle()
    }

    private fun fillIn(address: String = "192.168.1.10") {
        press(FRIGATE_CONNECT)
        type(FRIGATE_ADDRESS, address)
        type(FRIGATE_USER, "tv")
        type(FRIGATE_PASSWORD, "drawn-picture")
        press("Connect")
    }

    @Test
    fun allFieldsShowAtOnceAndOnlyThePasswordIsHidden() {
        render()
        press(FRIGATE_CONNECT)
        val hidden = SemanticsMatcher.keyIsDefined(SemanticsProperties.Password)
        compose.onNodeWithContentDescription(FRIGATE_ADDRESS).assert(!hidden).assertIsFocused()
        compose.onNodeWithContentDescription(FRIGATE_USER).assert(!hidden)
        compose.onNodeWithContentDescription(FRIGATE_PASSWORD).assert(hidden)
    }

    @Test
    fun theWholeFormScrollsIntoViewFromTheBottomOfThePage() {
        compose.setContent {
            OverwatchTheme {
                Column(Modifier.height(400.dp).verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(340.dp))
                    FrigateIntegration(actions, owner)
                }
            }
        }
        press(FRIGATE_CONNECT)
        listOf(FRIGATE_ADDRESS, FRIGATE_USER, FRIGATE_PASSWORD).forEach {
            compose.onNodeWithContentDescription(it).assertIsDisplayed()
        }
        compose.onNodeWithText("Connect").assertIsDisplayed()
    }

    @Test
    fun aRefusedLoginKeepsWhatWasTyped() {
        answer = { FrigateConnect.Failed("Wrong username or password.") }
        render()
        fillIn()
        compose.onNodeWithText("Wrong username or password.").assertExists()
        answer = { FrigateConnect.Connected }
        type(FRIGATE_PASSWORD, "second-try")
        press("Connect")
        assertEquals(listOf("https://192.168.1.10:8971/", "tv", "second-try", null), attempts.last())
        compose.onNodeWithText(FRIGATE_CHANGE).assertExists()
    }

    @Test
    fun emptyFieldsNeverReachFrigate() {
        render()
        press(FRIGATE_CONNECT)
        type(FRIGATE_ADDRESS, "192.168.1.10")
        press("Connect")
        compose.onNodeWithText("Enter a username.").assertExists()
        type(FRIGATE_USER, "tv")
        press("Connect")
        compose.onNodeWithText("Enter the password.").assertExists()
        assertEquals(emptyList<List<String?>>(), attempts)
    }

    @Test
    fun theOwnerConnectsAndDisconnects() {
        render()
        fillIn()
        assertEquals(listOf(listOf("https://192.168.1.10:8971/", "tv", "drawn-picture", null)), attempts)
        compose.onNodeWithText(FRIGATE_CHANGE).assertExists()
        compose.onNodeWithText(FRIGATE_ADMIN).assertExists()
        compose.onNodeWithText("Porch overview").assertExists()
        compose.onNodeWithText("Yard overview").assertDoesNotExist()
        compose.onNodeWithText(FRIGATE_DISCONNECT).performClick()
        compose.onNodeWithText("Disconnect").performClick()
        compose.waitForIdle()
        assertNull(details.value)
    }

    @Test
    fun anUnknownCertificateConnectsOnlyAfterTrust() {
        answer = { trusted -> if (trusted == "AA:BB") FrigateConnect.Connected else FrigateConnect.Untrusted("AA:BB") }
        render()
        fillIn()
        assertNull(details.value)
        compose.onNodeWithText("AA:BB", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertEquals(1, attempts.size)
        compose.onNodeWithText("Connect").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Trust").performClick()
        compose.waitForIdle()
        assertEquals(listOf(null, null, "AA:BB"), attempts.map { it.last() })
        compose.onNodeWithText(FRIGATE_CHANGE).assertExists()
    }

    @Test
    fun aPortWithoutLoginIsRefusedBeforeSendingThePassword() {
        render()
        fillIn("http://192.168.1.10:5000")
        compose.onNodeWithText("Port 5000 has no login", substring = true).assertExists()
        assertEquals(emptyList<List<String?>>(), attempts)
    }

    @Test
    fun othersSeeOnlyThatTheOwnerDecides() {
        details.value = FrigateDetails("https://192.168.1.10:8971/", admin = false)
        render(owner.copy(id = ProfileId("p00000002"), name = "Test Kid"))
        compose.onNodeWithText(FRIGATE_OWNER_ONLY).assertExists()
        compose.onNodeWithText("192.168", substring = true).assertDoesNotExist()
        compose.onNodeWithText(FRIGATE_CHANGE).assertDoesNotExist()
    }

    @Test
    fun anOwnerWithoutPinIsAskedToSetOneFirst() {
        render(owner.copy(pinHash = null))
        compose.onNodeWithText(FRIGATE_NEEDS_PIN).assertExists()
        compose.onNodeWithText(FRIGATE_CONNECT).assertDoesNotExist()
    }

    @Test
    fun aSeparateAndroidUserHasNoForm() {
        render(with = actions.copy(mainUser = false))
        compose.onNodeWithText(SET_ON_MAIN_USER).assertExists()
        compose.onNodeWithText(FRIGATE_CONNECT).assertDoesNotExist()
    }
}
