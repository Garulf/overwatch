package com.garulf.overwatch.ui.split

import com.garulf.overwatch.ui.footer.footerGlyphTag
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.footer.FooterButton
import androidx.compose.ui.test.requestFocus
import android.view.View
import android.app.Application
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun ui(enabled: Boolean) = SplitButtonUi<String, String>(
    label = "Waking testhost...",
    tone = SplitTone.NEUTRAL,
    default = "a",
    rows = listOf(SplitRow.Pick("a", "Stream via Moonlight"), SplitRow.Pick("b", "Stream via Steam Link"), SplitRow.Divider, SplitRow.Action("props", "Properties...")),
    enabled = enabled,
)

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SplitButtonDisabledTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var plays = 0
    private val picks = mutableListOf<String>()
    private val actions = mutableListOf<String>()
    private var parentBacks = 0

    private fun render(enabled: Boolean) = compose.setContent {
        BackHandler { parentBacks++ }
        val modals = rememberSplitModalState()
        val ui = ui(enabled)
        Box {
            SplitButton(ui, onPlay = { plays++ }, modals = modals)
            SplitModals(ui, "Play from", "Item", modals, onPick = { picks += it }, onAction = { actions += it })
        }
    }

    @Test
    fun disabledMainSegmentDoesNothing() {
        render(enabled = false)
        compose.onNodeWithTag(SPLIT_MAIN_TAG).performClick()
        assertEquals(0, plays)
    }

    @Test
    fun enabledMainSegmentPlays() {
        render(enabled = true)
        compose.onNodeWithTag(SPLIT_MAIN_TAG).performClick()
        assertEquals(1, plays)
    }

    @Test
    fun disabledChevronStillOpensTheModalAndPicksStillFire() {
        render(enabled = false)
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).performClick()
        compose.onNodeWithText("Play from").assertExists()
        compose.onNodeWithText("Stream via Moonlight").performClick()
        assertEquals(listOf("a"), picks)
        compose.onNodeWithText("Stream via Moonlight").assertDoesNotExist()
    }

    @Test
    fun backClosesTheOpenModalBeforeAParentHandler() {
        render(enabled = true)
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).performClick()
        compose.onNodeWithText("Play from").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Play from").assertDoesNotExist()
        assertEquals(0, parentBacks)
    }

    private fun renderWithFooter(enabled: Boolean) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            WithFooter { SplitButton(ui(enabled), onPlay = { plays++ }, modals = rememberSplitModalState()) }
        }
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        compose.waitForIdle()
    }

    @Test
    fun theFocusedPlayButtonNamesItsActionInTheFooter() {
        renderWithFooter(enabled = true)
        compose.onNodeWithText("WAKING TESTHOST...").assertExists()
        compose.onNodeWithText("SELECT").assertDoesNotExist()
    }

    @Test
    fun aDisabledPlayButtonOffersNoOkHint() {
        renderWithFooter(enabled = false)
        compose.onNodeWithTag(footerGlyphTag(FooterButton.Ok)).assertDoesNotExist()
        compose.onNodeWithText("BACK").assertExists()
    }
}
