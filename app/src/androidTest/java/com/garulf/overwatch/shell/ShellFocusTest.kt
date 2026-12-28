package com.garulf.overwatch.shell

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.flowOf
import com.garulf.overwatch.home.band.PersonalLayout
import org.junit.Rule
import org.junit.Test

class ShellFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private val viewModel = ShellViewModel(flowOf(false))

    @Composable
    private fun Focusable(label: String) = Column(Modifier.fillMaxSize()) {
        Text(label, Modifier.focusable())
    }

    private fun setShell() = rule.setContent {
        ShellScreen(
            viewModel = viewModel,
            home = { Focusable("home-content") },
            apps = { Focusable("apps-content") },
            settings = { Focusable("settings-content") },
            quickAccess = { Focusable("quick-content") },
            search = { Focusable("search-content") },
            power = { Focusable("power-content") },
        )
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @Test
    fun upFromFirstMenuRowStaysInMenu() {
        setShell()
        rule.runOnIdle { viewModel.dispatch(ShellEvent.OpenMenu) }
        rule.waitForIdle()
        rule.onNodeWithText(MenuItem.HOME.label).assertIsFocused()

        press(Key.DirectionUp)
        rule.onNodeWithText(MenuItem.HOME.label).assertIsFocused()
    }

    @Test
    fun downFromPowerStaysInMenu() {
        setShell()
        rule.runOnIdle { viewModel.dispatch(ShellEvent.OpenMenu) }
        rule.waitForIdle()
        repeat(PersonalLayout().visible.size - 1) { press(Key.DirectionDown) }
        rule.onNodeWithText(MenuItem.POWER.label).assertIsFocused()

        press(Key.DirectionDown)
        rule.onNodeWithText(MenuItem.POWER.label).assertIsFocused()
    }

    @Test
    fun openingSearchMovesFocusIntoTheOverlay() {
        setShell()
        rule.runOnIdle { viewModel.dispatch(ShellEvent.OpenSearch) }
        rule.waitForIdle()
        rule.onNodeWithText("search-content").assertIsFocused()
    }

    @Test
    fun closingTheMenuReturnsFocusToContent() {
        setShell()
        rule.runOnIdle { viewModel.dispatch(ShellEvent.OpenMenu) }
        rule.waitForIdle()
        press(Key.DirectionRight)
        rule.onNodeWithText("home-content").assertIsFocused()
    }
}
