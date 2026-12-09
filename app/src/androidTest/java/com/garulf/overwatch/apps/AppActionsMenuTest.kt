package com.garulf.overwatch.apps

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.apps.ui.AppActionsMenu
import org.junit.Rule
import org.junit.Test

class AppActionsMenuTest {
    @get:Rule
    val rule = createComposeRule()

    private val app = LaunchableApp("com.example", "Example.Main", "Example", isLeanback = true)

    private fun show(pinned: Boolean, canMoveLeft: Boolean, canMoveRight: Boolean) = rule.setContent {
        AppActionsMenu(
            app = app,
            pinned = pinned,
            onTogglePin = {},
            canMoveLeft = canMoveLeft,
            canMoveRight = canMoveRight,
            onMoveLeft = {},
            onMoveRight = {},
            onHide = {},
            onDismiss = {},
        )
    }

    @Test
    fun firstRowGetsFocus() {
        show(pinned = false, canMoveLeft = false, canMoveRight = false)
        rule.waitForIdle()
        rule.onNodeWithText("Pin to Home").assertIsFocused()
    }

    @Test
    fun moveRowsHiddenWhenTheyWouldDoNothing() {
        show(pinned = true, canMoveLeft = false, canMoveRight = true)
        rule.onNodeWithText("Move left").assertDoesNotExist()
        rule.onNodeWithText("Move right").assertExists()
    }
}
