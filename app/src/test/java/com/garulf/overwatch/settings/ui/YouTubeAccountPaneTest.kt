package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.SyncResult
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeSignInState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class YouTubeAccountPaneTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val clientId = "123456789012-abcdefghijklmnopqrstuvwxyz012345.apps.googleusercontent.com"
    private val events = mutableListOf<String>()
    private val clientSet = MutableStateFlow(false)
    private val account = MutableStateFlow<YouTubeAccount?>(null)
    private val signIn = MutableStateFlow<YouTubeSignInState>(YouTubeSignInState.Idle)
    private val removed = mutableListOf<ChannelId>()
    private val syncedCount = MutableStateFlow(2)

    private val accountActions = YouTubeAccountActions(
        clientSet = clientSet,
        saveClient = { id, secret ->
            val error = checkClientId(id) ?: checkClientSecret(secret)
            if (error == null) {
                events += "saveClient"
                clientSet.value = true
            }
            error
        },
        clearClient = { events += "clearClient" },
        account = account,
        syncedCount = syncedCount,
        signIn = signIn,
        start = { events += "start" },
        cancel = { events += "cancel" },
        syncNow = {
            events += "sync"
            SyncResult.Synced(2)
        },
        signOut = { events += "signOut" },
    )

    private val actions = YouTubeActions(
        status = MutableStateFlow(YouTubeStatus.Ready(0)),
        channels = flowOf(
            listOf(
                ChannelInfo(ChannelId("UC0000000000000000000001"), "Manual Channel", 1796828400000L, 1796828400000L, false),
                ChannelInfo(ChannelId("UC0000000000000000000002"), "Synced Channel", 1796828400000L, 1796828400000L, false, synced = true),
            ),
        ),
        addChannel = { null },
        removeChannel = { removed += it },
        refresh = {},
        youtubeInstalled = { true },
        account = accountActions,
    )

    private fun render(paired: Boolean = false) {
        val shown = if (!paired) actions else actions.copy(
            account = accountActions.copy(peerSignOut = {
                PeerSignOut(listOf("Another TV")) { expected -> events += "everywhere ${expected.accountTitle}" }
            }),
        )
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent { OverwatchTheme { Column { YouTubeIntegration(shown) } } }
        compose.onNodeWithText("YouTube").performClick()
        compose.waitForIdle()
    }

    private fun click(text: String) {
        compose.onNodeWithText(text).performClick()
        compose.waitForIdle()
    }

    @Test
    fun withoutAClientOnlyTheClientRowShows() {
        render()
        compose.onNodeWithText("Google Cloud client").assertExists()
        compose.onNodeWithText("Google account").assertDoesNotExist()
    }

    @Test
    fun clientIsEnteredInTwoSteps() {
        render()
        click("Google Cloud client")
        compose.onNode(hasSetTextAction()).performTextInput("hello")
        click("Save")
        compose.onNodeWithText(INVALID_CLIENT_ID).assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement(clientId)
        click("Save")
        compose.onNodeWithText("OAuth client secret").assertExists()
        compose.onNode(hasSetTextAction()).performTextInput("test-client-secret-0001")
        click("Save")
        assertEquals(listOf("saveClient"), events)
        compose.onNodeWithText("Google account").assertExists()
        compose.onNodeWithText("Google Cloud client").assertIsFocused()
    }

    @Test
    fun signInShowsTheCodeAndCancelStops() {
        clientSet.value = true
        render()
        click("Google account")
        assertEquals(listOf("start"), events)
        signIn.value = YouTubeSignInState.ShowCode("ABCD-EFGH", "https://www.google.com/device", Long.MAX_VALUE)
        compose.waitForIdle()
        compose.onNodeWithText("ABCD-EFGH").assertExists()
        compose.onNodeWithText(youtubeCodePrompt("www.google.com/device")).assertExists()
        click("Cancel")
        assertEquals(listOf("start", "cancel"), events)
        compose.onNodeWithText("ABCD-EFGH").assertDoesNotExist()
    }

    @Test
    fun failedSignInOffersTryAgain() {
        clientSet.value = true
        render()
        click("Google account")
        signIn.value = YouTubeSignInState.Failed("Sign-in was declined.")
        compose.waitForIdle()
        click("Try again")
        assertEquals(listOf("start", "start"), events)
    }

    @Test
    fun signedInProfileCanSyncAndSignOut() {
        clientSet.value = true
        account.value = YouTubeAccount("t", "Test Channel", 0)
        render()
        compose.onNodeWithText("Signed in as Test Channel · not synced yet").assertExists()
        click("Sync now")
        compose.onNodeWithText("Synced 2 channels").assertExists()
        click("Sign out of Google")
        click("Sign out")
        assertEquals(listOf("sync", "signOut"), events)
    }

    @Test
    fun syncedChannelIsNotRemovedFromTheTv() {
        render()
        click("Synced Channel")
        compose.onNodeWithText(SYNCED_CHANNEL_PROMPT).assertExists()
        click("OK")
        assertEquals(emptyList<ChannelId>(), removed)
    }

    @Test
    fun syncedChannelsWithoutAnAccountCanBeForgotten() {
        render()
        click("Forget synced channels")
        click("Forget")
        assertEquals(listOf("signOut"), events)
    }

    @Test
    fun nothingToForgetWithoutSyncedChannels() {
        syncedCount.value = 0
        render()
        compose.onNodeWithText("Forget synced channels").assertDoesNotExist()
        compose.onNodeWithText("Sign out of Google").assertDoesNotExist()
    }

    @Test
    fun sharedAccountCanBeRemovedLocallyWithoutGlobalRevocation() {
        clientSet.value = true
        account.value = YouTubeAccount("t", "Test Channel", 0)
        render(paired = true)
        compose.onNodeWithText("Sign out of Google").assertDoesNotExist()
        click("Remove from this TV")
        click("Remove")
        assertEquals(listOf("signOut"), events)
    }

    @Test
    fun signingOutEverywhereNamesTheAccountAndLinkedDevicesAndRequiresConfirmation() {
        clientSet.value = true
        account.value = YouTubeAccount("t", "Test Channel", 0)
        render(paired = true)
        click("Sign out everywhere")
        compose.onNodeWithText("Test Channel from Overwatch on this TV and Another TV", substring = true).assertExists()
        compose.onNodeWithText("Google may revoke access", substring = true).assertExists()
        click("Cancel")
        assertEquals(emptyList<String>(), events)
        click("Sign out everywhere")
        click("Sign out")
        assertEquals(listOf("everywhere Test Channel"), events)
    }

    @Test
    fun accountReplacementInvalidatesOpenSignOutConfirmation() {
        clientSet.value = true
        account.value = YouTubeAccount("t", "Test Channel", 0)
        render(paired = true)
        click("Sign out everywhere")
        account.value = YouTubeAccount("replacement", "Other Channel", 10)
        compose.waitForIdle()
        compose.onNodeWithText("Sign out everywhere?").assertDoesNotExist()
        assertEquals(emptyList<String>(), events)
    }
}
