package com.garulf.overwatch.ui.modal

import android.app.Application
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ChoiceModalTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val chosen = mutableListOf<String>()
    private var dismissed = 0
    private val seenByParent = mutableListOf<Int>()

    private fun render(checkedSecond: Boolean = true) {
        compose.setContent {
            Box(
                Modifier.onKeyEvent {
                    if (it.type == KeyEventType.KeyDown) seenByParent += it.nativeKeyCode()
                    false
                },
            ) {
                Box(Modifier.size(10.dp).focusable().testTag("outside"))
                ChoiceModal(
                    title = "Play from",
                    groups = listOf(
                        listOf(
                            ModalRow("steamlink", "Steam Link"),
                            ModalRow("moonlight", "Moonlight", tag = "12 MIN LEFT", checked = checkedSecond),
                        ),
                    ),
                    onChoose = { chosen += it },
                    onDismiss = { dismissed++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun androidx.compose.ui.input.key.KeyEvent.nativeKeyCode() = this.nativeKeyEvent.keyCode

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun titleAndCancelShown() {
        render()
        compose.onNodeWithText("Play from").assertExists()
        compose.onNodeWithText("Cancel").assertExists()
    }

    @Test
    fun focusStartsOnCheckedRow() {
        render()
        compose.onNodeWithText("Moonlight").assertIsFocused()
    }

    @Test
    fun focusStartsOnFirstRowWhenNoneChecked() {
        render(checkedSecond = false)
        compose.onNodeWithText("Steam Link").assertIsFocused()
    }

    @Test
    fun chooseCallsOnChooseOnce() {
        render()
        compose.onNodeWithText("Steam Link").performClick()
        compose.onNodeWithText("Steam Link").performClick()
        compose.waitForIdle()
        assertEquals(listOf("steamlink"), chosen)
    }

    @Test
    fun cancelDismisses() {
        render()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertEquals(1, dismissed)
        assertTrue(chosen.isEmpty())
    }

    @Test
    fun backDismisses() {
        render()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        assertEquals(1, dismissed)
    }

    private fun renderOptions(showExtraRow: () -> Boolean = { false }) {
        compose.setContent {
            ChoiceModal(
                title = "Game",
                groups = listOf(
                    buildList {
                        add(ModalRow("play", "Play", style = MenuActionStyle.PLAY))
                        add(ModalRow("manage", "Manage", style = MenuActionStyle.SUBMENU))
                        if (showExtraRow()) add(ModalRow("props", "Properties"))
                    },
                ),
                submenus = mapOf(
                    "manage" to listOf(ModalRow("art", "Change artwork"), ModalRow("hide", "Hide this game")),
                ),
                onChoose = { chosen += it },
                onDismiss = { dismissed++ },
            )
        }
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.onNodeWithText("Manage").assertIsFocused()
    }

    @Test
    fun rightOpensTheSubmenuAndLeftRestoresItsParent() {
        renderOptions()
        press(Key.DirectionRight)
        compose.onNodeWithText("Change artwork").assertIsFocused()
        compose.onNodeWithText("Game").assertDoesNotExist()
        compose.onAllNodesWithText("Cancel", useUnmergedTree = true).assertCountEquals(1)
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithText("Hide this game").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("Manage").assertIsFocused()
        compose.onNodeWithText("Game").assertExists()
        compose.onNodeWithText("Hide this game").assertDoesNotExist()
        assertTrue(chosen.isEmpty())
        assertEquals(0, dismissed)
    }

    @Test
    fun backClosesOneLevelAtATime() {
        renderOptions()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Change artwork").assertIsFocused()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.onNodeWithText("Manage").assertIsFocused()
        assertEquals(0, dismissed)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, dismissed)
        assertTrue(chosen.isEmpty())
    }

    @Test
    fun updatingTheMenuAfterReturningKeepsTheNewFocus() {
        val showProperties = mutableStateOf(false)
        renderOptions { showProperties.value }
        press(Key.DirectionRight)
        press(Key.DirectionLeft)
        compose.onNodeWithText("Manage").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Play").assertIsFocused()
        showProperties.value = true
        compose.onNodeWithText("Properties").assertExists()
        compose.onNodeWithText("Play").assertIsFocused()
    }

    @Test
    fun okChoosesOnlyTheSubmenuAction() {
        renderOptions()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("hide"), chosen)
        assertEquals(0, dismissed)
    }

    @Test
    fun focusStaysInside() {
        render()
        press(Key.DirectionUp)
        compose.onNodeWithText("Steam Link").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Steam Link").assertIsFocused()
        compose.onNodeWithTag("outside").assertIsNotFocused()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        compose.onNodeWithText("Cancel").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Cancel").assertIsFocused()
        compose.onNodeWithTag("outside").assertIsNotFocused()
    }

    @Test
    fun menuAndSearchConsumed() {
        render()
        press(Key.Menu)
        press(Key.Search)
        assertTrue("parent saw $seenByParent", seenByParent.none { it == AndroidKeyEvent.KEYCODE_MENU || it == AndroidKeyEvent.KEYCODE_SEARCH })
        press(Key.DirectionUp)
        assertTrue(seenByParent.any { it == AndroidKeyEvent.KEYCODE_DPAD_UP })
    }

    private fun renderGearModal() {
        compose.setContent {
            ChoiceModal(
                title = "Team Fortress 2",
                groups = listOf(listOf(ModalRow("a", "Wake PC only")), listOf(ModalRow("b", "Properties..."))),
                onChoose = {},
                onDismiss = {},
            )
        }
        compose.waitForIdle()
    }

    private fun bounds(text: String): DpRect = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot().let { DpRect(it.left, it.top, it.right, it.bottom) }

    @Test
    fun gearModalLabelsAlignWithCancel() {
        renderGearModal()
        assertEquals(bounds("Cancel").left, bounds("Wake PC only").left)
        assertEquals(bounds("Cancel").left, bounds("Properties...").left)
    }

    @Test
    fun checkedModalIndentsRowsButNotCancel() {
        render()
        val checkColumn = bounds("Moonlight").left - bounds("Cancel").left
        assertEquals(bounds("Steam Link").left, bounds("Moonlight").left)
        assertNotEquals(0f, checkColumn.value)
        assertEquals(19.5f, checkColumn.value, 0.5f)
    }

    @Test
    fun titleIsCenteredOverColumn() {
        render()
        val title = bounds("Play from")
        val column = compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val columnCenter = (column.left + column.right) / 2
        assertEquals(columnCenter.value, ((title.left + title.right) / 2).value, 1f)
    }

    private val wake = ModalRow("wake", "Wake PC only")
    private val open = ModalRow("open", "Open Moonlight")
    private val props = ModalRow("props", "Properties...")

    private fun renderChanging(groups: androidx.compose.runtime.MutableState<List<List<ModalRow<String>>>>) {
        compose.setContent { ChoiceModal("Game", groups.value, onChoose = { chosen += it }, onDismiss = { dismissed++ }) }
        compose.waitForIdle()
    }

    @Test
    fun focusFollowsItsRowWhenAnEarlierRowDisappears() {
        val groups = mutableStateOf(listOf(listOf(wake, open), listOf(props)))
        renderChanging(groups)
        press(Key.DirectionDown)
        compose.onNodeWithText("Open Moonlight").assertIsFocused()
        groups.value = listOf(listOf(open), listOf(props))
        compose.waitForIdle()
        compose.onNodeWithText("Open Moonlight").assertIsFocused()
    }

    @Test
    fun focusMovesToTheFirstRowWhenItsRowDisappears() {
        val groups = mutableStateOf(listOf(listOf(wake, open), listOf(props)))
        renderChanging(groups)
        compose.onNodeWithText("Wake PC only").assertIsFocused()
        groups.value = listOf(listOf(open), listOf(props))
        compose.waitForIdle()
        compose.onNodeWithText("Open Moonlight").assertIsFocused()
    }

    @Test
    fun focusSearchFromNothingNeverLandsOnTheScrim() {
        lateinit var focusManager: FocusManager
        compose.setContent {
            focusManager = LocalFocusManager.current
            ChoiceModal("Play from", listOf(listOf(ModalRow("a", "Steam Link"), ModalRow("b", "Moonlight"))), onChoose = {}, onDismiss = {})
        }
        compose.waitForIdle()
        compose.runOnUiThread { focusManager.clearFocus(force = true) }
        compose.waitForIdle()
        press(Key.DirectionDown)
        val focused = compose.onNode(isFocused(), useUnmergedTree = true).fetchSemanticsNode()
        val labels = mutableListOf<String>()
        fun collect(node: androidx.compose.ui.semantics.SemanticsNode) {
            node.config.getOrNull(SemanticsProperties.Text)?.let { labels += it.map { text -> text.text } }
            node.children.forEach(::collect)
        }
        collect(focused)
        assertFalse("focus landed on the scrim: $labels", "Steam Link" in labels && "Cancel" in labels)
    }
}
