package com.garulf.overwatch.cameras.ui

import android.app.Application
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.CameraPageState
import com.garulf.overwatch.cameras.Clip
import com.garulf.overwatch.cameras.TileState
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class CamerasScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val cameras = listOf("porch", "yard", "hall", "shed", "attic").map { Camera(it, it.uppercase()) }
    private val clips = listOf(
        Clip("new", "porch", 100.0, 120.0, true, null, listOf("person")),
        Clip("old", "yard", 50.0, 60.0, false, null, emptyList()),
    )
    private var state by mutableStateOf(CameraPageState(cameras, clips, fresh = true))
    private var returnTo by mutableStateOf<String?>(null)
    private val opened = mutableListOf<String>()
    private val asked = mutableSetOf<String>()
    private var menuOpens = 0

    private fun render() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                WithFooter {
                    CamerasScreen(
                        state = state,
                        overlayOpen = false,
                        returnTo = returnTo,
                        clipAge = { "1h ago" },
                        thumb = { _, _ -> },
                        tile = { asked += it.id; TileLook(TileState(live = true), { 0L }) },
                        onOpenMenu = { menuOpens++ },
                        onOpenCamera = { opened += it.id },
                        onOpenClip = { opened += "clip ${it.id}" },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun assertOnCamera(id: String) = compose.onNodeWithTag(cameraTileTag(id)).assertIsFocused()
    private fun assertOnClip(id: String) = compose.onNodeWithTag(clipTag(id)).assertIsFocused()

    @Test
    fun startsOnTheFirstCameraAndOkOpensIt() {
        render()
        assertOnCamera("porch")
        press(Key.DirectionCenter)
        assertEquals(listOf("porch"), opened)
    }

    @Test
    fun upReachesTheClipsAndOkPlaysOne() {
        render()
        press(Key.DirectionUp)
        assertOnClip("new")
        press(Key.DirectionRight)
        assertOnClip("old")
        press(Key.DirectionCenter)
        assertEquals(listOf("clip old"), opened)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertFalse(opened.last().startsWith("clip"))
        press(Key.DirectionUp)
        assertOnClip("old")
    }

    @Test
    fun leftOpensTheMenuOnlyFromTheFirstColumn() {
        render()
        press(Key.DirectionRight)
        assertOnCamera("yard")
        press(Key.DirectionLeft)
        assertOnCamera("porch")
        assertEquals(0, menuOpens)
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
        press(Key.DirectionDown)
        assertOnCamera("hall")
        press(Key.DirectionLeft)
        assertEquals(2, menuOpens)
    }

    @Test
    fun anEmptyClipRowTakesNoFocus() {
        state = CameraPageState(cameras, emptyList(), fresh = true)
        render()
        compose.onNodeWithText(CLIPS_NONE).assertExists()
        press(Key.DirectionUp)
        assertOnCamera("porch")
    }

    @Test
    fun alertsCarryAMark() {
        render()
        compose.onNodeWithContentDescription("Alert").assertExists()
    }

    @Test
    fun aSwitchedOffCameraAsksForNoPictureAndDoesNotOpen() {
        state = CameraPageState(listOf(cameras[0].copy(off = true), cameras[1]), clips, fresh = true)
        render()
        compose.onNodeWithText(CAMERA_OFF).assertExists()
        assertEquals(setOf("yard"), asked)
        assertOnCamera("porch")
        press(Key.DirectionCenter)
        assertEquals(emptyList<String>(), opened)
        assertEquals(1, compose.onAllNodesWithText(CAMERA_LIVE).fetchSemanticsNodes().size)
    }

    @Test
    fun focusMovesToTheCameraLastWatched() {
        render()
        returnTo = "attic"
        compose.waitForIdle()
        assertOnCamera("attic")
    }

    @Test
    fun theFirstCameraTakesFocusWhenItArrives() {
        state = CameraPageState()
        render()
        compose.onNodeWithText(CAMERAS_LOADING).assertExists()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
        state = CameraPageState(cameras, null, fresh = true)
        compose.waitForIdle()
        assertOnCamera("porch")
    }

    @Test
    fun focusSurvivesAClipThatLeavesTheRow() {
        render()
        press(Key.DirectionUp)
        state = state.copy(clips = emptyList())
        compose.waitForIdle()
        assertOnCamera("porch")
    }

    @Test
    fun problemsReplaceTheEmptyPage() {
        state = CameraPageState(error = "Could not reach Frigate.")
        render()
        compose.onNodeWithText("Could not reach Frigate.").assertExists()
    }
}
