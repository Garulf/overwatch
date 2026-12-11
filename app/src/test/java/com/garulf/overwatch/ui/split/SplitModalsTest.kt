package com.garulf.overwatch.ui.split

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.requestFocus
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private fun ui(picks: Boolean = true, pickCount: Int = 2) = SplitButtonUi<String, String>(
    label = "Play",
    tone = SplitTone.PLAY,
    default = if (picks) "moonlight" else null,
    rows = buildList {
        if (picks) {
            if (pickCount >= 2) add(SplitRow.Pick("steamlink", "Stream via Steam Link"))
            add(SplitRow.Pick("moonlight", "Stream via Moonlight"))
            add(SplitRow.Divider)
        }
        add(SplitRow.Action("open", "Open Moonlight"))
        add(SplitRow.Divider)
        add(SplitRow.Action("props", "Properties..."))
    },
)

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SplitModalsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val picks = mutableListOf<String>()
    private val actions = mutableListOf<String>()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun render(ui: SplitButtonUi<String, String> = ui()) {
        compose.setContent {
            val modals = rememberSplitModalState()
            Box {
                SplitButton(ui, onPlay = {}, modals = modals)
                GearButton(modals)
                SplitModals(ui, "Play from", "Team Fortress 2", modals, onPick = { picks += it }, onAction = { actions += it })
            }
        }
        compose.waitForIdle()
    }

    private fun openWithKeys(tag: String) {
        compose.onNodeWithTag(tag).requestFocus()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
    }

    @Test
    fun modalReopenedInTheSameFrameAsAPickStillTakesTheNextPick() {
        compose.setContent {
            val modals = rememberSplitModalState()
            Box {
                SplitButton(ui(), onPlay = {}, modals = modals)
                SplitModals(ui(), "Play from", "Team Fortress 2", modals, onPick = {
                    picks += it
                    if (picks.size == 1) modals.open(SplitModal.CHOICES)
                }, onAction = {})
            }
        }
        compose.waitForIdle()
        openWithKeys(SPLIT_CHEVRON_TAG)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf("moonlight", "moonlight"), picks)
    }

    @Test
    fun chevronOpensPlayFrom() {
        render()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Play from").assertExists()
        compose.onNodeWithText("Stream via Steam Link").assertExists()
        compose.onNodeWithText("Stream via Moonlight").assertIsFocused()
    }

    @Test
    fun pickClosesThenPlays() {
        render()
        openWithKeys(SPLIT_CHEVRON_TAG)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf("steamlink"), picks)
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertIsFocused()
    }

    @Test
    fun backFocusesChevron() {
        render()
        openWithKeys(SPLIT_CHEVRON_TAG)
        back()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertIsFocused()
    }

    @Test
    fun gearOpensActionsTitledWithItem() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Team Fortress 2").assertExists()
        compose.onNodeWithText("Properties...").assertExists()
        back()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertIsFocused()
    }

    @Test
    fun actionClosesThenRuns() {
        render()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Properties...").performClick()
        compose.waitForIdle()
        assertEquals(listOf("props"), actions)
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    private fun renderRow(ui: SplitButtonUi<String, String>) {
        compose.setContent {
            val modals = rememberSplitModalState()
            Box {
                Row(Modifier.width(400.dp)) {
                    SplitButton(ui, onPlay = {}, modals = modals)
                    SplitGear(ui, modals)
                }
                SplitModals(ui, "Play from", "Team Fortress 2", modals, onPick = {}, onAction = {})
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun chevronHiddenWithOnePick() {
        renderRow(ui(pickCount = 1))
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).requestFocus()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).assertIsFocused()
    }

    @Test
    fun chevronHiddenWithNoPicks() {
        renderRow(ui(picks = false))
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertExists()
    }

    @Test
    fun chevronShownWithTwoPicks() {
        renderRow(ui())
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertExists()
    }

    @Test
    fun picksDroppingToOneWhileOpenClosesModalAndFocusesPlay() {
        var current by mutableStateOf(ui())
        compose.setContent {
            val modals = rememberSplitModalState()
            Box {
                SplitButton(current, onPlay = {}, modals = modals)
                SplitModals(current, "Play from", "Team Fortress 2", modals, onPick = {}, onAction = {})
            }
        }
        compose.waitForIdle()
        openWithKeys(SPLIT_CHEVRON_TAG)
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        current = ui(pickCount = 1)
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
    }

    @Test
    fun chevronVanishingWhileFocusedMovesFocusToPlay() {
        var current by mutableStateOf(ui())
        compose.setContent {
            val modals = rememberSplitModalState()
            Box {
                Row(Modifier.width(400.dp)) {
                    SplitButton(current, onPlay = {}, modals = modals)
                    SplitGear(current, modals)
                }
                SplitModals(current, "Play from", "Team Fortress 2", modals, onPick = {}, onAction = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).requestFocus()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertIsFocused()
        current = ui(pickCount = 1)
        compose.waitForIdle()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).assertDoesNotExist()
        compose.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
    }

    @Test
    fun noDialogWindow() {
        render()
        compose.onNodeWithTag(SPLIT_CHEVRON_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        assertEquals(1, compose.onAllNodes(isRoot()).fetchSemanticsNodes().size)
    }

    @Test
    fun modalDoesNotReopenWhenItsHostLeavesAndReturns() {
        var present by mutableStateOf(true)
        compose.setContent {
            val modals = rememberSplitModalState()
            Box {
                GearButton(modals)
                if (present) SplitModals(ui(), "Play from", "Team Fortress 2", modals, onPick = {}, onAction = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(SPLIT_GEAR_TAG).performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        present = false
        compose.waitForIdle()
        present = true
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }
}
