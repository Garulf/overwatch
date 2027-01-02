package com.garulf.overwatch.next.live

import android.app.Application
import android.content.Context
import android.view.ViewConfiguration
import androidx.activity.ComponentActivity
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.viewModelScope
import androidx.media3.common.PlaybackException
import coil3.ImageLoader
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.sectionCardTag
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextRailTag
import com.garulf.overwatch.plex.live.FakeLiveSource
import com.garulf.overwatch.plex.live.HALF_HOUR_MS
import com.garulf.overwatch.plex.live.LIVE_HOUR
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFavorites
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveViewModel
import com.garulf.overwatch.plex.live.guideStart
import com.garulf.overwatch.plex.live.holdsScreenOn
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.plex.live.player.LivePreview
import com.garulf.overwatch.plex.live.player.PREVIEW_WAIT_MS
import com.garulf.overwatch.plex.live.programme
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextLiveScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val start = guideStart(System.currentTimeMillis())
    private val a = liveChannel("a")
    private val b = liveChannel("b")
    private val c = liveChannel("c")
    private val source = FakeLiveSource(
        lineup = listOf(a, b, c),
        schedule = mapOf(
            a.id to listOf(programme("Morning", start, start + LIVE_HOUR), programme("Later", start + LIVE_HOUR, start + 2 * LIVE_HOUR)),
            b.id to listOf(
                programme("Short", start, start + LIVE_HOUR),
                programme("Match", start + LIVE_HOUR, start + 2 * LIVE_HOUR + HALF_HOUR_MS),
            ),
        ),
    )
    private val watched = mutableListOf<Pair<LiveChannel, List<LiveChannel>>>()
    private var left: String? = null
    private var model: LiveViewModel? = null
    private var preview: LivePreview? = null

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun clear() = compose.runOnUiThread { model?.viewModelScope?.cancel() ?: Unit }

    @Test
    fun onNowShowsWhatIsOnAndPlaysIt() {
        show()
        openOnNow()
        row(a).assertIsFocused()
        assertTrue(compose.onAllNodesWithText("Morning").fetchSemanticsNodes().isNotEmpty())
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertEquals(listOf(b to listOf(a, b, c)), watched)
    }

    @Test
    fun theGuideOpensFirstAndKeepsTheTimeOfDayBetweenChannels() {
        show()
        row(a).assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("About Later").assertExists()
        press(Key.DirectionDown)
        row(b).assertIsFocused()
        compose.onNodeWithText("About Match").assertExists()
        press(Key.DirectionUp)
        compose.onNodeWithText("About Later").assertExists()
    }

    @Test
    fun onlyWhatIsOnNowPlaysFromTheGuide() {
        show()
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        assertTrue(watched.isEmpty())
        compose.onNodeWithText("Later starts at", substring = true).assertExists()
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(a, watched.single().first)
    }

    @Test
    fun aChannelWithoutAScheduleStillPlays() {
        show()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        row(c).assertIsFocused()
        assertTrue(compose.onAllNodesWithText(NO_SCHEDULE).fetchSemanticsNodes().isNotEmpty())
        press(Key.DirectionCenter)
        assertEquals(c, watched.single().first)
    }

    @Test
    fun leftFromTheFirstProgrammeReachesTheRail() {
        show()
        press(Key.DirectionLeft)
        rail("LIVE_TV").assertIsFocused()
        press(Key.DirectionRight)
        row(a).assertIsFocused()
    }

    @Test
    fun holdingOkKeepsAFavoriteAndDoesNotPlay() {
        show()
        press(Key.DirectionDown)
        compose.onNode(isFocused()).performKeyInput {
            keyDown(Key.DirectionCenter)
            advanceEventTime(ViewConfiguration.getLongPressTimeout() + 200L)
            keyUp(Key.DirectionCenter)
        }
        settle()
        assertEquals(setOf(b.id), model!!.state.value.favorites)
        assertTrue(watched.isEmpty())
        choose("browse", steps = 2)
        row(b).assertIsFocused()
        row(a).assertDoesNotExist()
    }

    @Test
    fun comingBackFromThePlayerLandsOnTheLastChannel() {
        show()
        press(Key.DirectionCenter)
        left = c.id
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        settle()
        row(c).assertIsFocused()
    }

    @Test
    fun theHighlightedChannelPlaysOnceTheGuideRestsOnIt() {
        show()
        waitForPreview()
        assertEquals(listOf("tune a"), tunes())
        press(Key.DirectionDown)
        waitForPreview()
        assertEquals(listOf("tune a", "tune b"), tunes())
    }

    @Test
    fun aLaterProgrammeOnlyShowsItsArtwork() {
        show()
        press(Key.DirectionRight)
        press(Key.DirectionDown)
        waitForPreview()
        assertFalse("tune b" in tunes())
        press(Key.DirectionLeft)
        waitForPreview()
        assertEquals("tune b", tunes().last())
    }

    @Test
    fun thePreviewStopsBeforeSomethingElseIsInFrontAndReturnsAfterwards() {
        show()
        waitForPreview()
        compose.runOnUiThread {
            preview!!.onRenderedFirstFrame()
            assertEquals(a, preview!!.visible)
        }
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        assertNull(preview!!.visible)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        waitForPreview()
        assertEquals(listOf("tune a", "tune a"), tunes())
    }

    @Test
    fun theScreensaverStaysAwayOnlyWhileThePreviewPlays() {
        show()
        waitForPreview()
        assertTrue(holdsScreenOn())
        press(Key.DirectionRight)
        assertFalse(holdsScreenOn())
        press(Key.DirectionLeft)
        waitForPreview()
        assertTrue(holdsScreenOn())
        compose.runOnUiThread { preview!!.onPlayerError(PlaybackException(null, null, PlaybackException.ERROR_CODE_DECODING_FAILED)) }
        settle()
        assertFalse(holdsScreenOn())
    }

    @Test
    fun aFailureLeavesTheRailInReach() {
        source.problem = "Could not reach it."
        show()
        compose.onNodeWithText("Could not reach it.").assertExists()
        press(Key.DirectionLeft)
        rail("LIVE_TV").assertIsFocused()
    }

    private fun show() {
        val images = ImageLoader.Builder(compose.activity).build()
        val scenes = NextSceneLoader(compose.activity, images, worker = Dispatchers.Unconfined)
        val store = compose.activity.getSharedPreferences("live_screen_test", Context.MODE_PRIVATE)
        store.edit().clear().commit()
        val live = LiveViewModel(LiveGuide(listOf(source)), LiveFavorites(store, ProfileId("owner")), MutableStateFlow(true))
        model = live
        compose.setContent {
            val scope = rememberCoroutineScope()
            val player = remember { LivePreview(compose.activity, ProfileId("owner"), scope, LiveReleases(scope), source::tune).also { preview = it } }
            OverwatchTheme {
                NextLiveScreen(
                    live, images, SectionShell(overlayOpen = false, onEvent = {}, scenes),
                    onWatch = { channel, list -> watched += channel to list.channels },
                    lastWatched = { left.also { left = null } },
                    preview = player,
                )
            }
        }
        settle()
    }

    private fun holdsScreenOn() = compose.runOnIdle { compose.activity.holdsScreenOn() }

    private fun tunes() = source.calls.filter { it.startsWith("tune") }

    private fun waitForPreview() {
        compose.mainClock.advanceTimeBy(PREVIEW_WAIT_MS)
        settle()
    }

    private fun row(channel: LiveChannel) = compose.onNodeWithTag(sectionCardTag(channel.id))

    private fun rail(key: String) = compose.onNodeWithTag(nextRailTag(key))

    private fun openOnNow() = choose("browse", steps = 1)

    private fun choose(row: String, steps: Int) {
        rail(row).requestFocus()
        settle()
        press(Key.DirectionCenter)
        repeat(steps) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
