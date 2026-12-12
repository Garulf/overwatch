package com.garulf.overwatch.settings.ui

import android.app.Application
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ShareFrameStateTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun frames() = compose.onAllNodes(hasTestTag(SETTINGS_DIALOG_TAG)).fetchSemanticsNodes().size

    @Test
    fun theFrameIsUpWhileTheIdentityLoadsAndStaysOneFrameAfter() {
        val identity = CompletableDeferred<ShareIdentity>()
        val actions = ShareActions.Unavailable.copy(lanIp = { "127.0.0.1" }, identity = { identity.await() })
        compose.setContent { OverwatchTheme { ShareOverNetworkScreen(actions, includeSecrets = false, onClose = {}, code = "424242") } }
        compose.waitForIdle()
        assertEquals(1, frames())
        compose.onNodeWithText("Share over network").assertIsDisplayed()

        identity.complete(ShareIdentity("tv", "id"))
        compose.waitUntil(5_000) { compose.onAllNodesWithText("424242").fetchSemanticsNodes().isNotEmpty() }
        assertEquals(1, frames())
        compose.onNodeWithText("Share over network").assertIsDisplayed()
    }

    @Test
    fun noNetworkIsTheSameFrame() {
        val actions = ShareActions.Unavailable.copy(lanIp = { null })
        compose.setContent { OverwatchTheme { ShareOverNetworkScreen(actions, includeSecrets = false, onClose = {}) } }
        compose.waitForIdle()
        assertEquals(1, frames())
    }
}
