package com.garulf.overwatch.power

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.profile.OWNER_PROFILE
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test

class PowerMenuTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show() = rule.setContent {
        val scope = rememberCoroutineScope()
        val timer = remember {
            SleepTimer(scope, MutableStateFlow(OWNER_PROFILE), PowerController(isAdminActive = { false }, lockNow = {}))
        }
        PowerMenu(timer, OWNER_PROFILE) {}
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
