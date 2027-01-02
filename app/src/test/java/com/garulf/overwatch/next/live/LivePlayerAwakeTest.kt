package com.garulf.overwatch.next.live

import android.app.Application
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.plex.live.FakeLiveSource
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.plex.live.player.ALL_CHANNELS
import com.garulf.overwatch.plex.live.player.LiveList
import com.garulf.overwatch.plex.live.player.LiveSession
import com.garulf.overwatch.plex.live.player.LiveTurn
import com.garulf.overwatch.power.PowerController
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/** The page is set before its window opens, as [com.garulf.overwatch.plex.live.player.LivePlayerActivity] does it. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34, 35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LivePlayerAwakeTest {
    @get:Rule val compose = createEmptyComposeRule()

    private val controller = Robolectric.buildActivity(ComponentActivity::class.java)
    private lateinit var session: LiveSession

    @Before
    fun open() {
        compose.mainClock.autoAdvance = false
        val activity = controller.create().get()
        val channel = liveChannel("a")
        val timer = SleepTimer(activity.lifecycleScope, MutableStateFlow(OWNER_PROFILE), PowerController({ true }, {}))
        session = LiveSession(
            activity, LiveTurn(OWNER_PROFILE, LiveList(ALL_CHANNELS, listOf(channel)), channel),
            LiveGuide(listOf(FakeLiveSource(lineup = listOf(channel)))), activity.lifecycleScope,
            LiveReleases(activity.lifecycleScope), timer, exit = {},
        ).also { it.start() }
        activity.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) { LivePlayerScreen(session, imageLoader = null, exit = {}) }
            }
        }
        controller.start().postCreate(null).resume().visible()
        settle()
    }

    @After
    fun close() {
        session.close()
        controller.close()
    }

    @Test
    fun theScreensaverStaysAwayFromTheStart() {
        assertTrue(session.playing)
        assertTrue(windowStaysOn())
    }

    @Test
    fun aPausedChannelLetsTheScreensaverStart() {
        session.toggle()
        settle()
        assertFalse(windowStaysOn())
        session.toggle()
        settle()
        assertTrue(windowStaysOn())
    }

    private fun settle() = repeat(4) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(50)
    }

    /** What Android was told about the window. The views alone can say something else. */
    private fun windowStaysOn(): Boolean {
        val root = controller.get().window.decorView.parent
        val sent = ReflectionHelpers.getField<WindowManager.LayoutParams>(root, "mWindowAttributes")
        return sent.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0
    }
}
