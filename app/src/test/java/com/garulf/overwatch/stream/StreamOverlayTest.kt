package com.garulf.overwatch.stream

import android.app.Application
import android.view.SurfaceView
import android.view.View
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val EVERY_STAT = """
    3840x2160 at 60.00 fps, HEVC 10 bit HDR
    Picture: 100.0 Mbps of 150.0 Mbps received
    Decoder: c2.amlogic.hevc.decoder
    Received: 60.00 fps · shown: 60.00 fps
    Frames lost on the network: 0.00%
    Network latency: 12 ms (variance 10 ms)
    PC encode min/max/avg: 10.1/20.2/15.1 ms
    Decode time: 10.00 ms
    Decode p50/p95/p99: 10/20/30 ms
    Wait for decoder p50/p95/p99: 10/20/30 ms
    Wait for display p50/p95/p99: 10/20/30 ms
    Decoded to screen p50/p95/p99: 100/200/300 ms
    Decoded frames discarded: 100
    Wait for the TV: 10.0 ms, varies by 10.0 ms, PC follows the TV
    Bitrate: 100 Mbps, automatic up to 150
    Sent for repairs: 20% on top of the video
    TV packet drops: socket 100000 · queue 100000 · repaired 100000
    Packet wait p95/p99: 10.00 / 20.00 ms
    Loss recovery: full picture
    Input reaches Overwatch after p50/p95: 10.0 / 20.0 ms
    Audio underruns: 10000 · short writes: 10000 · errors: 10000
    First picture in 10.0 s
""".trimIndent()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StreamOverlayTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var menuOpen by mutableStateOf(false)
    private var stats by mutableStateOf<String?>(null)
    private var poorConnection by mutableStateOf(false)
    private lateinit var surface: SurfaceView
    private lateinit var overlayView: ComposeView

    @Test
    fun compatibilityRetryIsOfferedOnlyAfterDecoderFailures() {
        var failure by mutableStateOf(StreamPhase.Failed("Stream ended"))
        var retry: Boolean? = null
        compose.setContent { Screen(failure) { retry = it } }
        compose.onNodeWithText("Resume in compatibility mode").assertDoesNotExist()
        compose.runOnUiThread { failure = StreamPhase.Failed("Decoder failed", offerCompatibility = true) }
        compose.onNodeWithText("Resume in compatibility mode").performClick()
        compose.runOnIdle { assertEquals(true, retry) }
    }

    @Test
    fun onlyTheVideoShowsWhileNothingElseIsNeeded() {
        assertFalse(overlayNeeded(StreamPhase.Streaming, menuOpen = false, showStats = false, poorConnection = false))
        assertTrue(overlayNeeded(StreamPhase.Streaming, menuOpen = true, showStats = false, poorConnection = false))
        assertTrue(overlayNeeded(StreamPhase.Streaming, menuOpen = false, showStats = true, poorConnection = false))
        assertTrue(overlayNeeded(StreamPhase.Streaming, menuOpen = false, showStats = false, poorConnection = true))
        listOf(StreamPhase.Connecting("Connecting"), StreamPhase.Waking("testhost"), StreamPhase.Failed("Lost")).forEach {
            assertTrue(overlayNeeded(it, menuOpen = false, showStats = false, poorConnection = false))
        }
    }

    @Test
    fun stateReportsAChangeAfterMakingIt() {
        val counter = object {
            val seen = mutableListOf<Int>()
            var count: Int by ReportedState(0) { report() }

            private fun report() {
                seen += count
            }
        }
        counter.count = 5
        assertEquals(listOf(5), counter.seen)
    }

    @Test
    fun theMenuTakesFocusFromTheVideoAndGivesItBack() {
        showHiddenOverlay()
        compose.runOnIdle { assertTrue(surface.isFocused) }

        openMenu()
        compose.onNodeWithText("Resume").assertIsFocused()
        compose.runOnIdle { assertFalse(surface.isFocused) }

        compose.runOnUiThread {
            menuOpen = false
            overlayView.showOverlay(false)
        }
        compose.runOnIdle { assertTrue(surface.isFocused) }
    }

    @Test
    fun whatChangedWhileHiddenShowsOnReturn() {
        showHiddenOverlay()
        compose.runOnUiThread { stats = "Decoder: test" }
        compose.waitForIdle()
        compose.runOnUiThread { overlayView.showOverlay(true) }
        compose.onNodeWithText("Decoder: test").assertExists()
    }

    @Test
    fun aPoorConnectionShowsASpinnerInTheTopRightCornerUntilItRecovers() {
        compose.setContent { Screen() }
        val spinner = compose.onNodeWithContentDescription("Poor connection")
        spinner.assertDoesNotExist()

        compose.runOnUiThread { poorConnection = true }
        val bounds = spinner.assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val screen = compose.onRoot().fetchSemanticsNode().size
        assertTrue(bounds.left > screen.width * 0.9f)
        assertTrue(bounds.bottom < screen.height * 0.2f)
        compose.onNodeWithText("Poor connection").assertDoesNotExist()

        compose.runOnUiThread { poorConnection = false }
        spinner.assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun everyStatFitsOnScreenBesideThePoorConnectionSpinner() {
        stats = EVERY_STAT
        poorConnection = true
        compose.setContent { Screen() }

        val text = compose.onNodeWithText(EVERY_STAT).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        compose.runOnIdle { text.config[SemanticsActions.GetTextLayoutResult].action!!(layouts) }
        val layout = layouts.single()
        assertEquals(EVERY_STAT.lines().size, layout.lineCount)
        assertTrue(layout.getLineBottom(layout.lineCount - 1) <= layout.size.height)
        val spinner = compose.onNodeWithContentDescription("Poor connection").fetchSemanticsNode()
        assertTrue(text.boundsInRoot.right < spinner.boundsInRoot.left)
    }

    private fun openMenu() {
        compose.runOnUiThread {
            menuOpen = true
            overlayView.showOverlay(true)
        }
        compose.waitForIdle()
    }

    private fun showHiddenOverlay() {
        compose.runOnUiThread {
            leaveTouchMode()
            surface = streamSurfaceView(compose.activity)
            overlayView = ComposeView(compose.activity).apply { setContent { Screen() } }
            compose.activity.setContentView(
                FrameLayout(compose.activity).apply {
                    addView(surface)
                    addView(overlayView)
                },
            )
            overlayView.showOverlay(false)
            surface.requestFocus()
        }
        compose.waitForIdle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    @Composable
    private fun Screen(phase: StreamPhase = StreamPhase.Streaming, retry: (Boolean) -> Unit = {}) = OverwatchTheme {
        StreamScreen(
            phase = phase,
            title = "Hades",
            art = null,
            backdrops = emptyList(),
            imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build(),
            menuOpen = menuOpen,
            stats = stats,
            poorConnection = poorConnection,
            onAnswer = {},
            onRetry = retry,
            onMenu = {},
            onLeave = {},
        )
    }
}
