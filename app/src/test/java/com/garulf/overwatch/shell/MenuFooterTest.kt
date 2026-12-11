package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.garulf.overwatch.ui.FOOTER_TAG
import com.garulf.overwatch.ui.FooterHint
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
        ShellScreen(viewModel = shell, home = {}, apps = {}, settings = {}, quickAccess = {}, search = {}, power = {})
    }

    private fun dispatch(event: ShellEvent) {
        compose.runOnIdle { shell.dispatch(event) }
        compose.waitForIdle()
    }

    private fun footerShown(shown: Boolean) {
        val footer = compose.onNodeWithTag(FOOTER_TAG)
        if (shown) footer.assertExists() else footer.assertDoesNotExist()
    }

    @Test
    fun footerShowsOnlyWhileAMenuOrPanelIsOpen() {
        show()
        footerShown(false)

        dispatch(ShellEvent.OpenMenu)
        footerShown(true)

        dispatch(ShellEvent.Choose(MenuItem.POWER))
        footerShown(true)

        dispatch(ShellEvent.Back)
        footerShown(false)

        dispatch(ShellEvent.OpenQuickAccess(QuickTab.WEATHER))
        footerShown(true)

        dispatch(ShellEvent.Back)
        dispatch(ShellEvent.OpenSearch)
        footerShown(false)
    }

    @Test
    fun menuKeepsItsHintsAndPanelsShowSelectAndBack() {
        val select = FooterHint("OK", "Select")
        val back = FooterHint("BACK", "Back")
        assertEquals(listOf(select, FooterHint("BACK", null)), Overlay.Menu.footerHints())
        assertEquals(listOf(select, back), Overlay.PowerMenu.footerHints())
        assertEquals(listOf(select, back), Overlay.QuickAccess(QuickTab.NOTIFICATIONS).footerHints())
        assertEquals(emptyList<FooterHint>(), Overlay.Search.footerHints())
        assertEquals(emptyList<FooterHint>(), (null as Overlay?).footerHints())
    }
}
