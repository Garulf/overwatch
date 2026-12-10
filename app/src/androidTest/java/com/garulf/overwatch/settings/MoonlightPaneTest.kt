package com.garulf.overwatch.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.PairingState
import com.garulf.overwatch.settings.ui.MoonlightActions
import com.garulf.overwatch.settings.ui.MoonlightIntegration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class MoonlightPaneTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private var cancels = 0

    private fun actions(state: PairingState) = MoonlightActions(
        config = MutableStateFlow(GameHostConfig("192.168.1.20", name = "testhost")),
        paired = flowOf(false),
        pairing = MutableStateFlow(state),
        moonlightInstalled = { true },
        setAddress = {},
        start = {},
        cancel = { cancels++ },
        forget = {},
    )

    @Test
    fun pinIsDisplayed() {
        rule.setContent { MoonlightIntegration(actions(PairingState.ShowPin("4821", "testhost"))) }
        rule.onNodeWithText("Moonlight").performClick()
        rule.onNodeWithText("4821").assertIsDisplayed()
        rule.onNodeWithText(
            "Enter this PIN on testhost, on Moonshine's Clients page or in its pairing notification.",
        ).assertIsDisplayed()
    }

    @Test
    fun backCancelsPairing() {
        rule.setContent { MoonlightIntegration(actions(PairingState.ShowPin("4821", "testhost"))) }
        rule.onNodeWithText("Moonlight").performClick()
        val before = cancels
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(before + 1, cancels)
    }
}
