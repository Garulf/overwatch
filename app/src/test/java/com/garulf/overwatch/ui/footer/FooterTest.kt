package com.garulf.overwatch.ui.footer

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class FooterTest {
    @get:Rule val compose = createComposeRule()

    private val first = FocusRequester()
    private val second = FocusRequester()
    private val plain = FocusRequester()
    private var dialogOpen by mutableStateOf(false)

    private fun render() = compose.setContent {
        ProvideFooterHost {
            FooterScreenHints(listOf(FooterHint.search())) {
                Column {
                    Box(Modifier.size(10.dp).footerHints(FooterHint.ok("Launch")).focusRequester(first).focusable())
                    Box(Modifier.size(10.dp).footerHints(FooterHint.ok("Open")).focusRequester(second).focusable())
                    Box(Modifier.size(10.dp).focusRequester(plain).focusable())
                }
            }
            if (dialogOpen) FooterScreenHints(listOf(FooterHint.back("Cancel")), FooterLevel.Modal)
            Footer()
        }
    }

    private fun focus(requester: FocusRequester) {
        compose.runOnIdle { requester.requestFocus() }
        compose.waitForIdle()
    }

    private fun shows(vararg labels: String) = labels.forEach { compose.onNodeWithText(it).assertExists() }

    private fun hides(vararg labels: String) = labels.forEach { compose.onNodeWithText(it).assertDoesNotExist() }

    @Test
    fun theScreenLayerFillsInOverTheDefaults() {
        render()

        shows("SEARCH", "SELECT", "BACK")
        compose.onNodeWithTag(footerGlyphTag(FooterButton.Search)).assertExists()
        compose.onNodeWithTag(footerGlyphTag(FooterButton.Back)).assertExists()
    }

    @Test
    fun theFocusedElementsHintsFollowFocus() {
        render()

        focus(first)
        shows("LAUNCH")
        hides("SELECT")

        focus(second)
        shows("OPEN")
        hides("LAUNCH")

        focus(plain)
        shows("SELECT")
        hides("OPEN")
    }

    @Test
    fun aModalCoversTheScreenAndFocusHintsThenPopsBack() {
        render()
        focus(first)

        compose.runOnIdle { dialogOpen = true }
        compose.waitForIdle()
        shows("SELECT", "CANCEL")
        hides("SEARCH", "LAUNCH", "BACK")

        compose.runOnIdle { dialogOpen = false }
        compose.waitForIdle()
        shows("SEARCH", "LAUNCH", "BACK")
    }
}
