package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.ui.footer.FOOTER_TAG
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterScreenHints
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class MenuFooterTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shell = ShellViewModel(flowOf(false))

    private fun show() = compose.setContent {
        ShellScreen(
            viewModel = shell,
            home = { FooterScreenHints(listOf(FooterHint.search())) },
            apps = {},
            settings = {},
            quickAccess = {},
            search = {},
            power = {},
        )
    }

    private fun dispatch(event: ShellEvent) {
        compose.runOnIdle { shell.dispatch(event) }
        compose.waitForIdle()
    }

    private fun shows(vararg labels: String) = labels.forEach { compose.onNodeWithText(it).assertExists() }

    private fun hides(vararg labels: String) = labels.forEach { compose.onNodeWithText(it).assertDoesNotExist() }

    @Test
    fun theFooterStaysOnWithOrWithoutAnOverlay() {
        show()
        compose.onNodeWithTag(FOOTER_TAG).assertExists()
        shows("SEARCH", "SELECT")

        dispatch(ShellEvent.OpenMenu)
        compose.onNodeWithTag(FOOTER_TAG).assertExists()
        shows("SELECT", "CLOSE")
        hides("SEARCH")

        dispatch(ShellEvent.Choose(MenuItem.POWER))
        shows("SELECT", "CANCEL")

        dispatch(ShellEvent.Back)
        shows("SEARCH", "SELECT")

        dispatch(ShellEvent.OpenSearch)
        shows("SELECT", "BACK")
        hides("SEARCH")

        dispatch(ShellEvent.Back)
        dispatch(ShellEvent.OpenQuickAccess(QuickTab.WEATHER))
        shows("SELECT", "BACK")
        hides("SEARCH")
    }

    @Test
    fun overlaysNameWhatBackDoes() {
        assertEquals(listOf(FooterHint.back("Close")), Overlay.Menu.footerHints())
        assertEquals(listOf(FooterHint.back("Cancel")), Overlay.PowerMenu.footerHints())
        assertEquals(emptyList<FooterHint>(), Overlay.QuickAccess(QuickTab.NOTIFICATIONS).footerHints())
        assertEquals(emptyList<FooterHint>(), Overlay.Search.footerHints())
    }
}
