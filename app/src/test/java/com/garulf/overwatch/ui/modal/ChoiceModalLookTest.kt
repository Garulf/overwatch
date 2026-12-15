package com.garulf.overwatch.ui.modal

import android.app.Application
import android.view.View
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Width follows real text measurement and the check colour needs real pixels. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ChoiceModalLookTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun render(vararg labels: String, checked: String? = null) {
        leaveTouchMode()
        val rows = labels.map { ModalRow(it, it, checked = it == checked) }
        compose.setContent { ChoiceModal("Play from", listOf(rows), onChoose = {}, onDismiss = {}) }
        compose.waitForIdle()
    }

    /** A remote never puts the TV in touch mode, and Compose only focuses clickables outside it. */
    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun menuWidth(): Float = compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true)
        .getUnclippedBoundsInRoot().let { (it.right - it.left).value }

    @Test
    fun shortLabelsKeepTheMinimumWidth() {
        render("Steam Link", "Moonlight")
        assertEquals(210f, menuWidth(), 0.5f)
    }

    @Test
    fun aLongLabelWidensTheMenuToFitIt() {
        val long = "Stream from: Gaming PC via Moonlight in the living room"
        render("Steam Link", long)
        val width = menuWidth()
        val label = compose.onNodeWithText(long, useUnmergedTree = true).getUnclippedBoundsInRoot()
        val menu = compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("width $width", width > 210f && width < 672f)
        assertEquals("label ends one padding inside the menu", 10.5f, (menu.right - label.right).value, 1f)
    }

    @Test
    fun theMenuStopsAtSeventyPercentOfTheScreen() {
        render("Steam Link", "Stream from: Gaming PC via Moonlight ".repeat(8))
        assertEquals(960f * 0.7f, menuWidth(), 1f)
    }

    @Test
    fun primaryActionsHaveTheirOwnFocusColorsAndAnIconSlot() {
        leaveTouchMode()
        val rows = listOf(
            ModalRow("play", "Play", style = MenuActionStyle.PLAY),
            ModalRow("stop", "Stop", style = MenuActionStyle.STOP),
        )
        compose.setContent { ChoiceModal("Game", listOf(rows), onChoose = {}, onDismiss = {}) }
        compose.onNodeWithText("Play").assertIsFocused()
        assertTrue(compose.onNodeWithText("Play").captureToImage().toPixelMap()[2, 2].near(Color(0xFF59BF40)))
        val play = compose.onNodeWithText("Play", useUnmergedTree = true).getUnclippedBoundsInRoot()
        val cancel = compose.onNodeWithText("Cancel", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertEquals(18f, (play.left - cancel.left).value, 0.5f)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText("Stop").assertIsFocused()
        assertTrue(compose.onNodeWithText("Stop").captureToImage().toPixelMap()[2, 2].near(Color(0xFFDE3618)))
    }

    @Test
    fun checkmarkIsSteamBlueOnTheFocusedRow() {
        render("Steam Link", "Moonlight", checked = "Moonlight")
        compose.onNodeWithText("Moonlight").assertIsFocused()
        assertCheckIsSteamBlue()
    }

    @Test
    fun checkmarkIsSteamBlueOnAPlainRow() {
        render("Steam Link", "Moonlight", checked = "Moonlight")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.waitForIdle()
        compose.onNodeWithText("Steam Link").assertIsFocused()
        assertCheckIsSteamBlue()
    }

    private fun assertCheckIsSteamBlue() {
        val pixels = compose.onNodeWithTag(MENU_CHECK_TAG, useUnmergedTree = true).captureToImage().toPixelMap()
        val blue = Color(0xFF1A9FFF)
        val hits = (0 until pixels.width).sumOf { x -> (0 until pixels.height).count { y -> pixels[x, y].near(blue) } }
        assertTrue("no #1A9FFF pixels in the check", hits > 0)
    }

    private fun Color.near(other: Color) =
        abs(red - other.red) < 0.02f && abs(green - other.green) < 0.02f && abs(blue - other.blue) < 0.02f
}
