package com.garulf.overwatch.ui.sound

import android.app.Application
import android.view.KeyEvent as NativeKeyEvent
import android.view.View
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.home.RecentShelfRow
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class, ExperimentalComposeUiApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SoundKeysFocusRulesTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val played = mutableListOf<UiSound>()
    private val frames = ManualFrames()
    private val sounds = UiSounds(player = { played += it }, settings = { SoundSettings() }, afterFrames = frames::schedule)

    private fun render(content: @Composable () -> Unit) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalUiSounds provides sounds) {
                    Box(Modifier.fillMaxSize().uiSoundKeys()) { content() }
                }
            }
        }
        settle()
    }

    private fun settle(): List<UiSound> {
        compose.waitForIdle()
        frames.pass()
        return played.toList().also { played.clear() }
    }

    private fun focus(tag: String) {
        compose.onNodeWithTag(tag).requestFocus()
        settle()
    }

    private fun press(key: Key): List<UiSound> {
        compose.onRoot().performKeyInput { pressKey(key) }
        return settle()
    }

    @Composable
    private fun Item(tag: String, modifier: Modifier = Modifier) {
        Box(modifier.size(80.dp).testTag(tag).focusable())
    }

    @Test
    fun aCancelledEdgePlaysFailedNavAndKeepsFocus() {
        render {
            Row {
                Item("a")
                Item("b", Modifier.focusProperties { right = FocusRequester.Cancel })
                Item("c")
            }
        }
        focus("b")
        assertEquals(listOf(UiSound.FAILED_NAV), press(Key.DirectionRight))
        compose.onNodeWithTag("b").assertIsFocused()
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionLeft))
        compose.onNodeWithTag("a").assertIsFocused()
    }

    @Test
    fun aGroupThatCancelsItsExitPlaysFailedNav() {
        render {
            Row {
                Row(Modifier.focusProperties { exit = { FocusRequester.Cancel } }.focusGroup()) {
                    Item("x")
                    Item("y")
                }
                Item("z")
            }
        }
        focus("y")
        assertEquals(listOf(UiSound.FAILED_NAV), press(Key.DirectionRight))
        compose.onNodeWithTag("y").assertIsFocused()
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionLeft))
        compose.onNodeWithTag("x").assertIsFocused()
    }

    @Test
    fun theChoiceModalKeepsFocusInsideAndBumpsAtItsEnds() {
        render { ChoiceModal("Play from", listOf(listOf(ModalRow(1, "Start"))), onChoose = {}, onDismiss = {}) }
        compose.onNode(hasText("Start") and isFocused()).assertExists()
        assertEquals(listOf(UiSound.FAILED_NAV), press(Key.DirectionUp))
        compose.onNode(hasText("Start") and isFocused()).assertExists()
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionDown))
        compose.onNode(hasText("Cancel") and isFocused()).assertExists()
        assertEquals(listOf(UiSound.FAILED_NAV), press(Key.DirectionDown))
        compose.onNode(hasText("Cancel") and isFocused()).assertExists()
    }

    @Test
    fun aLongLazyRowScrollsToEachItemWithOneSoundPerPress() {
        val state = LazyListState()
        render {
            LazyRow(state = state) {
                items(50) { index -> Item("item-$index") }
            }
        }
        focus("item-0")
        repeat(20) { step ->
            assertEquals("press ${step + 1}", listOf(UiSound.BASIC_NAV), press(Key.DirectionRight))
            compose.onNodeWithTag("item-${step + 1}").assertIsFocused()
        }
        assertTrue(state.firstVisibleItemIndex > 0)
    }

    @Test
    fun aRestoredGroupGetsItsLastFocusBack() {
        render {
            Column {
                Row(Modifier.focusRestorer().focusGroup()) {
                    Item("a0")
                    Item("a1")
                    Item("a2")
                }
                Row {
                    Item("b0")
                }
            }
        }
        focus("a2")
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionDown))
        compose.onNodeWithTag("b0").assertIsFocused()
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionUp))
        compose.onNodeWithTag("a2").assertIsFocused()
    }

    private fun sendRight(downTime: Long, at: Long, repeat: Int) {
        compose.runOnUiThread {
            compose.activity.window.decorView.dispatchKeyEvent(
                NativeKeyEvent(downTime, at, NativeKeyEvent.ACTION_DOWN, NativeKeyEvent.KEYCODE_DPAD_RIGHT, repeat),
            )
        }
        compose.waitForIdle()
    }

    @Test
    fun aHeldKeyMovesEveryRepeatButThrottlesTheSound() {
        render {
            Row { (0 until 4).forEach { Item("h$it") } }
        }
        focus("h0")
        val times = listOf(1_000L, 1_500L, 1_550L, 1_600L, 1_650L, 1_700L)
        times.forEachIndexed { index, at -> sendRight(downTime = 1_000L, at = at, repeat = index) }
        compose.onNodeWithTag("h3").assertIsFocused()
        assertEquals(
            listOf(UiSound.BASIC_NAV, UiSound.BASIC_NAV, UiSound.FAILED_NAV),
            settle(),
        )
    }

    @Test
    fun aTextFieldKeepsLeftAndRightForItsCursor() {
        var value by mutableStateOf(TextFieldValue("abc", selection = TextRange(3)))
        render {
            Row {
                BasicTextField(value, { value = it }, singleLine = true, modifier = Modifier.size(200.dp, 40.dp).testTag("field"))
                Item("after")
            }
        }
        focus("field")
        assertEquals(emptyList<UiSound>(), press(Key.DirectionLeft))
        compose.onNodeWithTag("field").assertIsFocused()
        assertEquals(TextRange(2), value.selection)
        assertEquals(emptyList<UiSound>(), press(Key.DirectionRight))
        assertEquals(TextRange(3), value.selection)
    }

    @Test
    fun theHomeShelfMovesAcrossOffScreenCapsulesAndHandsLeftToTheMenu() {
        val apps = (0 until 12).map { LaunchableApp("pkg.app$it", "Main", "App $it", isLeanback = true) }
        var menuOpened = 0
        val selectedFocus = FocusRequester()
        render {
            var selected by remember { mutableIntStateOf(0) }
            val up = remember { FocusRequester() }
            val down = remember { FocusRequester() }
            Column {
                Item("above", Modifier.focusRequester(up))
                RecentShelfRow(
                    shelf = apps.map { ShelfEntry(it, lastLaunchedAt = null, pinned = false) },
                    selectedIndex = selected,
                    onSelect = { selected = it },
                    selectedFocus = selectedFocus,
                    upFocus = up,
                    downFocus = { down },
                    tint = Color.Gray,
                    imageLoader = remember { ImageLoader.Builder(compose.activity).build() },
                    hostId = null,
                    onLaunch = {},
                    onOpenMenu = { menuOpened++ },
                    onOpenApps = {},
                    modifier = Modifier.testTag("shelf"),
                )
                Item("below", Modifier.focusRequester(down))
            }
        }
        compose.runOnUiThread { selectedFocus.requestFocus() }
        settle()
        repeat(11) { assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionRight)) }
        assertEquals(listOf(UiSound.FAILED_NAV), press(Key.DirectionRight))
        repeat(11) { press(Key.DirectionLeft) }
        assertEquals(emptyList<UiSound>(), press(Key.DirectionLeft))
        assertEquals(1, menuOpened)
        assertEquals(listOf(UiSound.BASIC_NAV), press(Key.DirectionDown))
        compose.onNodeWithTag("below").assertIsFocused()
    }
}
