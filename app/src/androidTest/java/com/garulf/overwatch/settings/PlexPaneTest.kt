package com.garulf.overwatch.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.plex.PLEX_LINK_PROMPT
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.SignInState
import com.garulf.overwatch.settings.ui.PlexActions
import com.garulf.overwatch.settings.ui.PlexIntegration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class PlexPaneTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var starts = 0
    private var cancels = 0

    private fun actions(state: SignInState) = PlexActions(
        state = MutableStateFlow(state),
        status = MutableStateFlow(PlexStatus.SignedOut),
        serverName = flowOf(null),
        start = { starts++ },
        cancel = { cancels++ },
        choose = {},
        signOut = {},
    )

    @Test
    fun showCodeIsDisplayed() {
        val shown = SignInState.ShowCode("ABCD", System.currentTimeMillis() + 15 * 60_000L)
        rule.setContent { PlexIntegration(actions(shown)) }
        rule.onNodeWithText("Plex").performClick()
        rule.onNodeWithText("ABCD").assertIsDisplayed()
        rule.onNodeWithText(PLEX_LINK_PROMPT).assertIsDisplayed()
        assertEquals(1, starts)

        val before = cancels
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(before + 1, cancels)
    }
}
