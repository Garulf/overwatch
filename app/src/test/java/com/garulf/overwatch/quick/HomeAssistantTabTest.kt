package com.garulf.overwatch.quick

import android.app.Application
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaPanelState
import com.garulf.overwatch.ha.homePanel
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HomeAssistantTabTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val lamp = HaEntity("light.floor", "Floor lamp", "Lounge", HaKind.LIGHT, on = true, level = 65)
    private val fan = HaEntity("fan.ceiling", "Ceiling fan", "Bedroom", HaKind.FAN)
    private val scene = HaEntity("scene.movie", "Movie night", "Lounge", HaKind.SCENE)
    private val shade = HaEntity("cover.patio", "Shades", "Patio", HaKind.COVER, on = true, level = 100)
    private var panel by mutableStateOf(homePanel(listOf(lamp, fan, scene, shade), listOf(lamp.id, fan.id, scene.id)))
    private val sent = mutableListOf<Pair<String, Int?>>()
    private var back: (() -> Unit)? = null
    private var rail = 0
    private var retries = 0

    private fun show() {
        val decor = compose.activity.window.decorView
        val info = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        info.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(info, false)
        compose.setContent {
            OverwatchTheme {
                Box(Modifier.size(225.dp, 462.dp)) {
                    HomeAssistantTab(
                        state = panel,
                        onCommand = { entity, level -> sent += entity.id to level },
                        onRetry = { retries++ },
                        onBackHandler = { back = it },
                        onExitToRail = { rail++ },
                    )
                }
            }
        }
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun hold() {
        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()
    }

    @Test
    fun favoritesShareOneGridWithScenesAboveTheRemainingRooms() {
        show()
        compose.onNodeWithText("Shades").assertDoesNotExist()
        compose.onNodeWithText("Floor lamp").requestFocus()
        press(Key.DirectionRight)
        compose.onNodeWithText("Ceiling fan").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionLeft)
        compose.onNodeWithText("Floor lamp").assertIsFocused()
        assertEquals(0, rail)
        press(Key.DirectionLeft)
        assertEquals(1, rail)
        compose.onNodeWithText("Movie night").performClick()
        assertEquals(listOf(fan.id to null, scene.id to null), sent)
    }

    @Test
    fun backCommitsOneAdjustmentThenCollapsesTheRoomAndRestoresItsHeader() {
        show()
        compose.onNodeWithText("Patio").requestFocus()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Shades").assertIsFocused()
        hold()
        compose.onNodeWithContentDescription("Position").assertIsFocused()
        repeat(2) { press(Key.DirectionLeft) }
        assertTrue(sent.isEmpty())
        assertEquals(0, rail)
        compose.runOnIdle { checkNotNull(back).invoke() }
        compose.onNodeWithText("Shades").assertIsFocused()
        assertEquals(listOf(shade.id to 90), sent)
        compose.runOnIdle { checkNotNull(back).invoke() }
        compose.onNodeWithText("Patio").assertIsFocused()
        compose.onNodeWithText("Shades").assertDoesNotExist()
        compose.runOnIdle { assertNull(back) }
    }

    @Test
    fun holdingAFavoriteDoesNotToggleOnReleaseAndOkRestoresFocus() {
        show()
        compose.onNodeWithText("Floor lamp").requestFocus()
        hold()
        compose.onNodeWithContentDescription("Brightness").assertIsFocused()
        press(Key.DirectionRight)
        assertTrue(sent.isEmpty())
        press(Key.DirectionCenter)
        assertEquals(listOf(lamp.id to 70), sent)
        compose.onNodeWithText("Floor lamp").assertIsFocused()
        assertNull(back)
    }

    @Test
    fun unavailableAndBusyControlsCannotSendCommandsAndFailuresCanBeRetried() {
        panel = panel.copy(favorites = listOf(lamp.copy(available = false), fan))
        show()
        compose.onNodeWithText("Floor lamp").requestFocus()
        press(Key.DirectionCenter)
        compose.runOnIdle { panel = panel.copy(pending = fan.id) }
        compose.onNodeWithText("Ceiling fan").requestFocus()
        press(Key.DirectionCenter)
        assertTrue(sent.isEmpty())
        compose.runOnIdle { panel = HaPanelState(error = "Unable to connect") }
        compose.onNodeWithText("Unable to connect").assertExists()
        compose.onNodeWithText("Retry").performClick()
        assertEquals(1, retries)
    }
}
