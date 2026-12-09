package com.garulf.overwatch.power

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Rule
import org.junit.Test

class PowerMenuTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show() = rule.setContent {
        PowerMenu(PowerController(isAdminActive = { false }, lockNow = {}), onClose = {})
    }

    @Test
    fun sleepIsFocusedFirst() {
        show()
        rule.waitForIdle()
        rule.onNodeWithText("Sleep").assertIsFocused()
    }

    @Test
    fun inactiveAdminShowsTheSetupMessage() {
        show()
        rule.onNodeWithText("Sleep").performClick()
        rule.onNodeWithText(SLEEP_SETUP_MESSAGE).assertExists()
    }
}
