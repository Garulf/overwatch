package com.garulf.overwatch.next.live

import android.app.Application
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.next.player.INFO_SHEET_TAG
import com.garulf.overwatch.next.ui.nextCardTag
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.live.FakeLiveSource
import com.garulf.overwatch.plex.live.LIVE_HOUR
import com.garulf.overwatch.plex.live.LiveCategory
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFailure
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.plex.live.guideStart
import com.garulf.overwatch.plex.live.liveChannel
import com.garulf.overwatch.plex.live.player.ALL_CHANNELS
import com.garulf.overwatch.plex.live.player.FAVORITE_CHANNELS
import com.garulf.overwatch.plex.live.player.LiveList
import com.garulf.overwatch.plex.live.player.LiveSession
import com.garulf.overwatch.plex.live.player.LiveTurn
import com.garulf.overwatch.plex.live.programme
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.power.PowerController
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
class LivePlayerScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val start = guideStart(System.currentTimeMillis())
    private val channels = listOf("a", "b", "c").map { liveChannel(it) }
    private val source = FakeLiveSource(
        lineup = channels,
        schedule = mapOf(channels[0].id to listOf(programme("Morning", start, start + LIVE_HOUR), programme("Later", start + LIVE_HOUR, start + 2 * LIVE_HOUR))),
    )
    private var session: LiveSession? = null
    private var favorites = emptySet<String>()
    private var left = 0
    private var now = start

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun close() = compose.runOnIdle { session?.close() ?: Unit }

    @Test
    fun theStripSaysWhatIsOnAndHides() {
        show()
        compose.onNodeWithText("Morning").assertExists()
        compose.onNodeWithText("Channel a").assertExists()
        compose.mainClock.advanceTimeBy(4_500)
        settle()
        compose.onNodeWithText("Morning").assertDoesNotExist()
    }

    @Test
    fun theListOpensOnTheChannelThatIsOnAndOnlyOkChangesIt() {
        show()
        press(Key.DirectionDown)
        listIsOpen(true)
        press(Key.DirectionDown)
        compose.mainClock.advanceTimeBy(2_000)
        assertOn(channels[0])
        press(Key.DirectionCenter)
        listIsOpen(false)
        assertOn(channels[1])
        compose.onNodeWithText("Channel b").assertExists()
    }

    @Test
    fun theListSaysWhatTheSelectedProgrammeIsAbout() {
        show()
        compose.onNodeWithText("About Morning").assertDoesNotExist()
        press(Key.DirectionDown)
        listIsOpen(true)
        compose.onNodeWithText("About Morning").assertExists()
        press(Key.DirectionDown)
        listIsOpen(true)
        compose.onNodeWithText("About Morning").assertDoesNotExist()
    }

    @Test
    fun upGoesBackwardsAndRoundTheEnd() {
        show()
        repeat(2) { press(Key.DirectionUp) }
        press(Key.DirectionCenter)
        assertOn(channels[2])
    }

    @Test
    fun backClosesTheListAndLeavesTheChannelAlone() {
        show()
        repeat(2) { press(Key.DirectionDown) }
        back()
        listIsOpen(false)
        assertOn(channels[0])
        assertEquals(0, left)
    }

    @Test
    fun aListLeftAloneCloses() {
        show()
        repeat(2) { press(Key.DirectionDown) }
        compose.mainClock.advanceTimeBy(8_500)
        listIsOpen(false)
        assertOn(channels[0])
    }

    @Test
    fun withTheOptionOnTheChannelChangesWhereTheListStops() {
        show(changeOnRest = true)
        press(Key.DirectionDown)
        compose.mainClock.advanceTimeBy(1_000)
        assertOn(channels[0])
        repeat(2) { press(Key.DirectionDown) }
        assertOn(channels[0])
        compose.mainClock.advanceTimeBy(1_000)
        listIsOpen(true)
        assertOn(channels[2])
    }

    @Test
    fun favoritesAreOneListAwayAndLookingAtThemChangesNothing() {
        favorites = setOf(channels[2].id)
        show(changeOnRest = true)
        repeat(2) { press(Key.DirectionDown) }
        press(Key.DirectionRight)
        compose.onNodeWithText(FAVORITE_CHANNELS).assertExists()
        compose.mainClock.advanceTimeBy(1_000)
        assertOn(channels[0])
        press(Key.DirectionCenter)
        assertOn(channels[2])
        compose.runOnIdle { assertEquals(listOf(channels[2]), session!!.dial.channels) }
    }

    @Test
    fun everyCategoryIsAListAfterTheFavorites() {
        favorites = setOf(channels[1].id)
        source.genres = listOf("News", "Movies").map { LiveCategory(it, it) }
        source.channelsIn = { if (it.id == "Movies") listOf(channels[2]) else listOf(channels[0]) }
        show()
        press(Key.DirectionDown)
        listIsOpen(true)
        listOf(FAVORITE_CHANNELS, "News", "Movies").forEach { compose.onNodeWithText(it).assertExists() }
        repeat(3) { press(Key.DirectionRight) }
        assertOn(channels[0])
        press(Key.DirectionCenter)
        assertOn(channels[2])
        compose.runOnIdle { assertEquals(listOf(channels[2]), session!!.dial.channels) }
    }

    @Test
    fun aCategoryWithoutChannelsIsLeftOut() {
        source.genres = listOf("Empty", "Broken", "Movies").map { LiveCategory(it, it) }
        source.channelsIn = {
            when (it.id) {
                "Empty" -> emptyList()
                "Broken" -> throw LiveFailure("Could not reach it.")
                else -> listOf(channels[2])
            }
        }
        show()
        press(Key.DirectionDown)
        listIsOpen(true)
        compose.onNodeWithText("Movies").assertExists()
        compose.onNodeWithText("Empty").assertDoesNotExist()
        compose.onNodeWithText("Broken").assertDoesNotExist()
    }

    @Test
    fun theTitleOfAListFarAlongScrollsIntoView() {
        source.genres = (1..20).map { LiveCategory("$it", "Category $it") }
        show()
        press(Key.DirectionDown)
        listIsOpen(true)
        repeat(20) { press(Key.DirectionRight) }
        repeat(6) { settle() }
        compose.onNodeWithText("Category 20").assertIsDisplayed()
    }

    @Test
    fun holdingOkOnAChannelDoesNotOpenTheControls() {
        show()
        repeat(2) { press(Key.DirectionDown) }
        compose.runOnUiThread {
            repeat(3) { compose.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, it)) }
        }
        settle()
        assertOn(channels[1])
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
    }

    @Test
    fun aChannelKeyClosesTheList() {
        show()
        press(Key.DirectionDown)
        compose.runOnUiThread { session!!.dial.step(1) }
        settle()
        listIsOpen(false)
        assertOn(channels[1])
    }

    @Test
    fun aChannelThatBreaksWhileLookingAroundDoesNotCoverTheList() {
        show()
        repeat(2) { press(Key.DirectionDown) }
        compose.runOnUiThread { session!!.dial.failed("It broke.") }
        settle()
        compose.onNodeWithText("Try again").assertDoesNotExist()
        press(Key.DirectionUp)
        compose.onNodeWithText("It broke.").assertExists()
        back()
        compose.onNodeWithText("Try again").assertIsFocused()
    }

    @Test
    fun okOpensTheControlsAndBackClosesThemBeforeLeaving() {
        show()
        press(Key.DirectionCenter)
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
        back()
        compose.onNodeWithContentDescription("Pause").assertDoesNotExist()
        assertEquals(0, left)
        back()
        assertEquals(1, left)
    }

    @Test
    fun downFromTheControlsTellsAboutTheProgrammeAndWhatElseIsOn() {
        val morning = programme("Morning", start, start + LIVE_HOUR).copy(
            kind = PlexKind.EPISODE,
            rich = PlexRichDetail(contentRating = "TV-G", releaseDate = "2019-05-03", cast = listOf(PlexPerson("1", "Ada Vale", "Host", null))),
        )
        source.schedule = mapOf(channels[0].id to listOf(morning), channels[2].id to listOf(programme("Harbor", start, start + LIVE_HOUR)))
        show()
        openInfo()
        listOf("About Morning", "Aired 3 May 2019", "Rated TV-G").forEach { compose.onNodeWithText(it).assertExists() }
        compose.onNodeWithTag(nextCardTag("cast", "cast:0")).assertIsFocused()
        compose.mainClock.advanceTimeBy(9_000)
        press(Key.DirectionDown)
        compose.onNodeWithTag(nextCardTag("others", channels[1].id)).assertDoesNotExist()
        compose.onNodeWithTag(nextCardTag("others", channels[2].id)).assertIsFocused()
        press(Key.DirectionCenter)
        assertOn(channels[2])
        compose.onNodeWithTag(INFO_SHEET_TAG).assertDoesNotExist()
    }

    @Test
    fun theInfoOfAChannelWithoutAScheduleClosesBackToTheControls() {
        source.schedule = emptyMap()
        show()
        openInfo()
        compose.onNodeWithText(NO_SCHEDULE).assertExists()
        press(Key.DirectionUp)
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
        press(Key.DirectionDown)
        back()
        compose.onNodeWithTag(INFO_SHEET_TAG).assertDoesNotExist()
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
        assertEquals(0, left)
    }

    @Test
    fun aChannelKeyKeepsTheInfoOpenOnTheNewChannel() {
        source.schedule += channels[1].id to listOf(programme("Harbor", start, start + LIVE_HOUR))
        show()
        openInfo()
        compose.onNodeWithText("About Morning").assertExists()
        compose.runOnUiThread { session!!.dial.step(1) }
        repeat(6) { settle() }
        compose.onNodeWithText("About Harbor").assertExists()
        compose.onNodeWithTag(nextCardTag("others", channels[0].id)).assertIsFocused()
    }

    @Test
    fun theNearestChannelsComeAfterTheOneThatIsOn() {
        assertEquals(listOf(channels[2], channels[0]), nearby(channels, channels[1]))
        assertEquals(channels.take(2), nearby(channels.take(2), channels[2]))
    }

    @Test
    fun stopLeaves() {
        show()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Stop").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, left)
    }

    @Test
    fun aChannelThatWillNotPlayOffersAnotherTryAndTheNextChannel() {
        source.problem = "Could not reach it."
        show()
        compose.onNodeWithText("Could not reach it.").assertExists()
        compose.onNodeWithText("Try again").assertIsFocused()
        press(Key.DirectionRight)
        source.problem = null
        press(Key.DirectionCenter)
        compose.onNodeWithText("Could not reach it.").assertDoesNotExist()
        compose.runOnIdle { assertEquals(channels[1], session!!.dial.channel) }
    }

    @Test
    fun aBrokenChannelSaysItIsReconnectingInsteadOfAsking() {
        show()
        compose.onNodeWithText("Reconnecting").assertDoesNotExist()
        compose.runOnUiThread {
            session!!.dial.played()
            session!!.dial.recover("It broke.")
        }
        settle()
        compose.runOnIdle { assertTrue(session!!.reconnecting) }
        compose.onNodeWithText("Reconnecting").assertExists()
        compose.onNodeWithText("Try again").assertDoesNotExist()
    }

    @Test
    fun aChannelTunedBehindSomethingElseWaits() {
        show()
        compose.runOnUiThread {
            session!!.cover()
            session!!.play(channels[1], LiveStream("https://example.test/b", OkHttpClient()))
            assertFalse(session!!.player.playWhenReady)
            session!!.uncover()
            session!!.play(channels[1], LiveStream("https://example.test/b", OkHttpClient()))
            assertTrue(session!!.player.playWhenReady)
        }
    }

    @Test
    fun theNextProgrammeIsAnnouncedInTheLastMinuteUntilItStarts() {
        now = start + LIVE_HOUR - 90_000
        show()
        afterTheStrip()
        upNextIsShown(false)
        pass(30_000)
        upNextIsShown(true)
        compose.onNodeWithText("Later").assertExists()
        compose.onNodeWithText("Starts in 60s").assertExists()
        pass(20_000)
        compose.onNodeWithText("Starts in 40s").assertExists()
        pass(40_000)
        upNextIsShown(false)
    }

    @Test
    fun backHidesTheAnnouncementBeforeLeaving() {
        now = start + LIVE_HOUR - 30_000
        show()
        afterTheStrip()
        upNextIsShown(true)
        back()
        pass(5_000)
        upNextIsShown(false)
        assertEquals(0, left)
        back()
        assertEquals(1, left)
    }

    @Test
    fun theAnnouncementLeavesTheRemoteAloneAndMakesRoomForPanels() {
        now = start + LIVE_HOUR - 30_000
        show()
        afterTheStrip()
        press(Key.DirectionDown)
        listIsOpen(true)
        upNextIsShown(false)
        back()
        upNextIsShown(true)
        press(Key.DirectionCenter)
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
        upNextIsShown(false)
    }

    @Test
    fun nothingIsAnnouncedOnAPausedChannel() {
        now = start + LIVE_HOUR - 30_000
        show()
        afterTheStrip()
        upNextIsShown(true)
        compose.runOnUiThread { session!!.toggle() }
        upNextIsShown(false)
    }

    @Test
    fun aChannelWithoutAScheduleAnnouncesNothing() {
        now = start + LIVE_HOUR - 30_000
        show()
        compose.runOnUiThread { session!!.dial.step(1) }
        afterTheStrip()
        assertOn(channels[1])
        upNextIsShown(false)
    }

    private fun openInfo() {
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        repeat(4) { settle() }
        compose.onNodeWithTag(INFO_SHEET_TAG).assertExists()
    }

    private fun afterTheStrip() {
        compose.mainClock.advanceTimeBy(5_000)
        settle()
    }

    /** Moves the time of day on and lets the page notice. */
    private fun pass(ms: Long) {
        now += ms
        compose.mainClock.advanceTimeBy(60_000)
        settle()
    }

    private fun upNextIsShown(shown: Boolean) {
        repeat(3) { settle() }
        val title = compose.onNodeWithText("Up next")
        if (shown) title.assertExists() else title.assertDoesNotExist()
    }

    private fun show(changeOnRest: Boolean = false) {
        compose.runOnUiThread {
            val activity = compose.activity
            val timer = SleepTimer(activity.lifecycleScope, MutableStateFlow(OWNER_PROFILE), PowerController({ true }, {}))
            session = LiveSession(
                activity, LiveTurn(OWNER_PROFILE, LiveList(ALL_CHANNELS, channels), channels[0]), LiveGuide(listOf(source)),
                activity.lifecycleScope, LiveReleases(activity.lifecycleScope), timer, favorites = favorites, exit = { left++ },
            ).also { it.start() }
        }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) { LivePlayerScreen(session!!, imageLoader = null, changeOnRest, exit = { left++ }, clock = { now }) }
            }
        }
        settle()
    }

    private fun assertOn(channel: LiveChannel) = compose.runOnIdle { assertEquals(channel, session!!.dial.channel) }

    private fun listIsOpen(open: Boolean) {
        repeat(3) { settle() }
        val title = compose.onNodeWithText(ALL_CHANNELS)
        if (open) title.assertExists() else title.assertDoesNotExist()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun back() {
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        settle()
    }

    private fun settle() = repeat(4) {
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(50)
    }
}
