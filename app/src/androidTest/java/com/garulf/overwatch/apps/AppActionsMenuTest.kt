package com.garulf.overwatch.apps

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.games.GameLists
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileMenu
import com.garulf.overwatch.ui.modal.ChoiceModal
import org.junit.Rule
import org.junit.Test

class AppActionsMenuTest {
    @get:Rule
    val rule = createComposeRule()

    private val app = LaunchableApp("com.example", "Example.Main", "Example", isLeanback = true)

    private fun show(pinned: List<String>) = rule.setContent {
        val menu = tileMenu(TileItem(app), GameLists(), pinned)
        ChoiceModal(app.label, menu.groups, onChoose = {}, onDismiss = {}, submenus = menu.submenus)
    }

    @Test
    fun firstRowGetsFocus() {
        show(emptyList())
        rule.waitForIdle()
        rule.onNodeWithText("Launch").assertIsFocused()
        rule.onNodeWithText("Pin to Home").assertExists()
    }

    @Test
    fun moveRowsHiddenWhenTheyWouldDoNothing() {
        show(listOf(app.packageName, "other.app"))
        rule.onNodeWithText("Manage").performClick()
        rule.onNodeWithText("Move left").assertDoesNotExist()
        rule.onNodeWithText("Move right").assertExists()
    }
}
