package com.garulf.overwatch.shell

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Rule
import org.junit.Test

class SideMenuFocusTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun downWalksItemsInOrder() {
        rule.setContent { SideMenu(current = MenuItem.HOME, onChoose = {}, onClose = {}) }
        rule.waitForIdle()
        rule.onNodeWithText(MenuItem.HOME.label).assertIsFocused()

        MenuItem.entries.drop(1).forEach { item ->
            rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            rule.waitForIdle()
            rule.onNodeWithText(item.label).assertIsFocused()
        }
    }
}
