package com.garulf.overwatch.cameras.ui

import android.app.Application
import android.net.Uri
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.CameraPageState
import com.garulf.overwatch.cameras.TileState
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class CameraPlayerScreenTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val cameras = listOf(Camera("porch", "Porch"), Camera("yard", "Yard"), Camera("shed", "Shed"))
    private var state by mutableStateOf(CameraPageState(cameras, fresh = true))
    private val viewed = mutableListOf<String>()
    private val asked = mutableSetOf<String>()
    private val views = mutableMapOf<String, View>()
    private var closed = 0

    private fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            OverwatchTheme {
                LiveCameraScreen(
                    state = state,
                    first = "porch",
                    look = { camera ->
                        asked += camera.id
                        val screen = remember { VideoScreen(views.getOrPut(camera.id) { View(compose.activity) }) }
                        TileLook(TileState(live = true), { 0L }) { screen.Picture(it) }
                    },
                    onViewed = { viewed += it },
                    onClose = { closed++ },
                )
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun leftAndRightWrapAroundAndTheLastCameraIsRemembered() {
        render()
        press(Key.DirectionLeft)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        assertEquals(listOf("porch", "shed", "porch", "yard"), viewed)
        compose.onNodeWithText("Yard").assertExists()
    }

    @Test
    fun theNextCameraPutsItsOwnVideoOnTheScreen() {
        render()
        assertTrue(views.getValue("porch").isAttachedToWindow)
        press(Key.DirectionRight)
        assertTrue(views.getValue("yard").isAttachedToWindow)
        assertFalse(views.getValue("porch").isAttachedToWindow)
    }

    @Test
    fun holdingAKeyMovesOneCamera() {
        render()
        compose.onRoot().performKeyInput {
            keyDown(Key.DirectionRight)
            advanceEventTime(1_500)
            keyUp(Key.DirectionRight)
        }
        compose.waitForIdle()
        assertEquals(listOf("porch", "yard"), viewed)
    }

    @Test
    fun theLabelLeavesAfterThreeSecondsAndReturnsOnAKey() {
        compose.mainClock.autoAdvance = false
        render()
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithTag(CAMERA_LABEL_TAG).assertExists()
        compose.mainClock.advanceTimeBy(3_000)
        compose.onNodeWithTag(CAMERA_LABEL_TAG).assertDoesNotExist()
        press(Key.DirectionCenter)
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag(CAMERA_LABEL_TAG).assertExists()
    }

    @Test
    fun aCameraSwitchedOffWhileWatchingLosesItsPicture() {
        render()
        assertEquals(setOf("porch"), asked)
        asked.clear()
        state = CameraPageState(listOf(cameras[0].copy(off = true)) + cameras.drop(1), fresh = true)
        compose.waitForIdle()
        compose.onNodeWithText(CAMERA_OFF).assertExists()
        assertEquals(emptySet<String>(), asked)
        assertEquals(0, closed)
    }

    @Test
    fun aCameraThatDisappearsClosesTheScreen() {
        render()
        state = CameraPageState(cameras.drop(1), fresh = true)
        compose.waitForIdle()
        assertEquals(1, closed)
    }

    @Test
    fun aMissingRecordingIsNamedAsSuch() {
        val spec = DataSpec(Uri.parse("https://frigate.test/vod"))
        val missing = HttpDataSource.InvalidResponseCodeException(404, null, null, emptyMap(), spec, ByteArray(0))
        val refused = HttpDataSource.InvalidResponseCodeException(403, null, null, emptyMap(), spec, ByteArray(0))
        assertEquals(CLIP_MISSING, clipProblem(IOException(missing)))
        assertEquals(CLIP_BROKEN, clipProblem(refused))
        assertEquals(CLIP_BROKEN, clipProblem(IOException("x")))
    }
}
