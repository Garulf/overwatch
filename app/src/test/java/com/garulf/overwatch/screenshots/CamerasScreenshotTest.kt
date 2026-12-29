package com.garulf.overwatch.screenshots

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.view.View
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import coil3.ImageLoader
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.CameraPageState
import com.garulf.overwatch.cameras.Clip
import com.garulf.overwatch.cameras.TileState
import com.garulf.overwatch.cameras.ui.CamerasScreen
import com.garulf.overwatch.cameras.ui.LiveCameraScreen
import com.garulf.overwatch.cameras.ui.TileLook
import com.garulf.overwatch.next.section.RailPage
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders the Cameras page at 1920x1080 with drawn pictures; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
internal class CamerasScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val names = listOf("Test Porch", "Test Garden", "Test Hall", "Test Garage", "Test Shed", "Test Attic", "Test Gate", "Test Roof")
    private val cameras = names.mapIndexed { index, name -> Camera("camera_$index", name, detecting = index != 1) }
    private val objects = listOf("person", "car", "dog", "package", "", "person", "car", "cat")
    private val clips = objects.mapIndexed { index, seen ->
        Clip("clip_$index", "camera_${index % 5}", 0.0, 1.0, alert = index % 3 == 0, thumb = null, objects = listOf(seen))
    }

    @Test fun oneCamera() = page("cameras-1", 1, emptyList())
    @Test fun twoCameras() = page("cameras-2", 2, clips.take(3))
    @Test fun fiveCameras() = page("cameras-5", 5, clips)
    @Test fun eightCameras() = page("cameras-8", 8, clips)

    @Test
    fun mixedPictures() {
        val mixed = cameras.take(5).mapIndexed { index, camera -> if (index == 4) camera.copy(off = true) else camera }
        page("cameras-mixed", mixed, clips) { camera ->
            when (mixed.indexOf(camera)) {
                1 -> TileState(picture = picture(1), pictureAt = 7_000)
                2 -> TileState(picture = picture(2), pictureAt = 0, stale = true)
                3 -> TileState(offline = true, stale = true)
                else -> TileState(live = true)
            }
        }
    }

    @Test fun fullScreen() = fullScreen("cameras-full-screen", InterfaceStyle.BIG_PICTURE)
    @Test fun nextFullScreen() = fullScreen("next-cameras-full-screen", InterfaceStyle.NEXT)

    @Test
    fun nextPage() {
        leaveTouchMode()
        val scenes = NextSceneLoader(compose.activity, ImageLoader.Builder(compose.activity).build(), Dispatchers.Unconfined)
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) {
                    modes.Page {
                        RailPage(MenuItem.CAMERAS, SectionShell(overlayOpen = false, onEvent = {}, scenes)) {
                            Page(cameras.take(5), clips, modifier) { TileState(live = true) }
                        }
                    }
                }
            }
        }
        modes.capture("next-cameras")
    }

    private fun fullScreen(name: String, style: InterfaceStyle) {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(style) {
                    LiveCameraScreen(CameraPageState(cameras, fresh = true), "camera_0", { look(it, TileState(live = true)) }, {}, {})
                }
            }
        }
        capture(name)
    }

    private fun page(name: String, count: Int, clips: List<Clip>) = page(name, cameras.take(count), clips) { TileState(live = true) }

    private fun page(name: String, cameras: List<Camera>, clips: List<Clip>, state: (Camera) -> TileState<ImageBitmap>) {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                WithFooter {
                    Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) { Page(cameras, clips, Modifier, state) }
                }
            }
        }
        capture(name)
    }

    @Composable
    private fun Page(cameras: List<Camera>, clips: List<Clip>, modifier: Modifier, state: (Camera) -> TileState<ImageBitmap>) = CamerasScreen(
        state = CameraPageState(cameras, clips, fresh = true),
        overlayOpen = false,
        returnTo = null,
        clipAge = { "1h ago" },
        thumb = { clip, place -> Image(picture(clip.id.last().digitToInt()), null, place, contentScale = ContentScale.Crop) },
        tile = { look(it, state(it)) },
        onOpenMenu = {},
        onOpenCamera = {},
        onOpenClip = {},
        modifier = modifier,
    )

    private fun look(camera: Camera, state: TileState<ImageBitmap>) = TileLook(state, { 10_000 }) { modifier ->
        Image(picture(camera.id.last().digitToInt()), null, modifier, contentScale = ContentScale.Fit)
    }

    private fun picture(seed: Int): ImageBitmap {
        val bitmap = Bitmap.createBitmap(640, 360, Bitmap.Config.ARGB_8888)
        val top = android.graphics.Color.HSVToColor(floatArrayOf(seed * 47f % 360, 0.45f, 0.75f))
        val bottom = android.graphics.Color.HSVToColor(floatArrayOf(seed * 47f % 360, 0.55f, 0.3f))
        val paint = Paint().apply { shader = LinearGradient(0f, 0f, 0f, 360f, top, bottom, Shader.TileMode.CLAMP) }
        Canvas(bitmap).apply {
            drawRect(0f, 0f, 640f, 360f, paint)
            drawCircle(480f, 90f, 36f, Paint().apply { color = 0x66FFFFFF })
        }
        return bitmap.asImageBitmap()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private val modes = BothModes(settle = {}, ::capture)

    private fun capture(name: String) {
        repeat(4) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }
}
