package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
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

    private fun enter(text: String, button: String) {
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.onNodeWithText(button).performClick()
        compose.waitForIdle()
    }

    private fun fillIn() {
        compose.onNodeWithText(FRIGATE_CONNECT).performClick()
        enter("192.168.1.10", "Next")
        enter("tv", "Next")
        compose.onNode(hasSetTextAction()).assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Password))
        enter("drawn-picture", "Connect")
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
    fun aPortWithoutLoginIsRefusedBeforeAskingForAPassword() {
        render()
        compose.onNodeWithText(FRIGATE_CONNECT).performClick()
        enter("http://192.168.1.10:5000", "Next")
        compose.onNodeWithText("Port 5000 has no login", substring = true).assertExists()
        assertEquals(emptyList<List<String?>>(), attempts)
        compose.onNodeWithText("Frigate address").assertExists()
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
