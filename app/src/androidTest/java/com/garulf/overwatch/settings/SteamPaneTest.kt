package com.garulf.overwatch.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.garulf.overwatch.settings.ui.SteamActions
import com.garulf.overwatch.settings.ui.SteamIntegration
import com.garulf.overwatch.steam.SteamStatus
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SteamPaneTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val key = "00000000000000000000000000000000"
    private val keySet = MutableStateFlow(false)
    private val saved = mutableListOf<String>()

    private fun actions() = SteamActions(
        status = MutableStateFlow(SteamStatus.NotSetUp),
        keySet = keySet,
        steamId = MutableStateFlow(null),
        saveKey = { text ->
            if (text.length == 32) {
                saved += text
                keySet.value = true
                null
            } else {
                "A Steam Web API key is 32 letters and numbers."
            }
        },
        saveSteamId = { null },
        clearKey = { keySet.value = false },
    )

    private fun openKeyPanel() {
        rule.setContent { SteamIntegration(actions()) }
        rule.onNodeWithText("Steam").performClick()
        rule.onNodeWithText("API key").performClick()
    }

    @Test
    fun invalidKeyShowsHint() {
        openKeyPanel()
        rule.onNodeWithText("Save").assertIsDisplayed()
        rule.onAllNodesWithText("A Steam Web API key is 32 letters and numbers.").assertCountEquals(0)
        rule.onNodeWithText("Save").performClick()
        rule.onNodeWithText("A Steam Web API key is 32 letters and numbers.").assertIsDisplayed()
        assertEquals(emptyList<String>(), saved)
    }

    @Test
    fun savedKeyIsNeverDisplayed() {
        openKeyPanel()
        typeIntoField(key)
        rule.onNodeWithText("Save").performClick()
        rule.waitForIdle()
        assertEquals(listOf(key), saved)
        rule.onAllNodesWithText(key, substring = true, useUnmergedTree = true).assertCountEquals(0)
        rule.onNodeWithText("Set").assertIsDisplayed()
    }

    private fun typeIntoField(text: String) {
        rule.onNode(androidx.compose.ui.test.hasSetTextAction()).performTextInput(text)
    }
}
