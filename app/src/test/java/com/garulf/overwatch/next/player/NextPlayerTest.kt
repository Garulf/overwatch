package com.garulf.overwatch.next.player

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.plex.ItemDto
import com.garulf.overwatch.plex.player.PlayerScreen
import com.garulf.overwatch.plex.player.PlayerSession
import com.garulf.overwatch.plex.player.answeringHttp
import com.garulf.overwatch.plex.player.playerSession
import com.garulf.overwatch.plex.player.reportReady
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextPlayerTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private var session: PlayerSession? = null

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun close() {
        compose.runOnIdle { session?.close() }
    }

    @Test
    fun theSeekBarHasFocusFirstAndScrubs() {
        val session = show(testMovie)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("00:00:10").assertExists()
        compose.onNodeWithText("+0:10").assertExists()
        compose.onNodeWithContentDescription("Seek, left or right. OK to play or pause.").assertIsFocused()
        compose.mainClock.advanceTimeBy(400)
        compose.runOnIdle { assertEquals(10_000L, session.position) }
    }

    @Test
    fun downFromTheTimelineGoesToPlaybackThenStopExits() {
        var stopped = false
        show(testMovie) { stopped = true }
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        compose.onNodeWithContentDescription("Pause").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Stop").assertIsFocused()
        press(Key.DirectionCenter)
        compose.runOnIdle { assertEquals(true, stopped) }
    }

    @Test
    fun detailsPauseTheVideoAndBackRestoresPlaybackAndFocus() {
        val session = show(testMovie)
        compose.runOnIdle { session.reportReady(playing = true, positionMs = 8 * MINUTE) }
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        compose.onNodeWithText("Details").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Back to video").assertIsFocused()
        compose.mainClock.advanceTimeBy(8_000)
        compose.onNodeWithText("Back to video").assertIsFocused()
        compose.runOnIdle { assertEquals(false, session.player.playWhenReady) }
        compose.onNodeWithText("Media details").performClick()
        compose.onNodeWithText("Audio").assertExists()
        back()
        compose.onNodeWithText("Audio").assertDoesNotExist()
        back()
        compose.onNodeWithText("Details").assertIsFocused()
        compose.runOnIdle {
            assertEquals(true, session.player.playWhenReady)
            assertEquals(8 * MINUTE, session.position)
        }
    }

    @Test
    fun detailsLeaveAPausedVideoPaused() {
        val session = show(testMovie)
        compose.runOnIdle { session.reportReady(playing = false, positionMs = MINUTE) }
        compose.onNodeWithText("Details").performClick()
        compose.onNodeWithText("Back to video").performClick()
        compose.runOnIdle { assertEquals(false, session.player.playWhenReady) }
    }

    @Test
    fun theCreditsNameTheShowAndEpisodeUpNextUntilTheViewerStays() {
        val session = show(testEpisode)
        compose.runOnIdle {
            session.next = episodeItem("8", 1, 4).copy(title = "The Crossing", grandparentTitle = "Northern Lights")
            session.reportReady(playing = true, positionMs = 45 * MINUTE)
        }
        compose.onNodeWithText("Northern Lights").assertExists()
        compose.onNodeWithText("S1 E4 · The Crossing", substring = true).assertExists()
        compose.onNodeWithText("Play now").assertIsFocused()
        compose.onNodeWithText("Playing in", substring = true).assertExists()
        press(Key.DirectionRight)
        compose.onNodeWithText("Watch credits").assertIsFocused()
        compose.onNodeWithText("Playing in", substring = true).assertDoesNotExist()
    }

    @Test
    fun tracksShareOnePanelAndReturnToTheCaptionsButton() {
        show(testMovie)
        press(Key.DirectionUp)
        val button = compose.onNodeWithContentDescription("Audio and subtitles")
        button.performClick()
        compose.onNodeWithText("English (AAC 5.1)").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithText("Off").assertIsFocused()
        back()
        button.assertIsFocused()
    }

    @Test
    fun chapterButtonsSeekToTheAdjacentBoundary() {
        val session = show(testEpisode)
        press(Key.DirectionUp)
        compose.onNodeWithContentDescription("Next chapter").performClick()
        compose.runOnIdle { assertEquals(9 * MINUTE, session.position) }
        compose.onNodeWithContentDescription("Previous chapter").performClick()
        compose.runOnIdle { assertEquals(0L, session.position) }
        compose.runOnIdle { session.seek(34 * MINUTE) }
        compose.onNodeWithContentDescription("Next chapter").assertDoesNotExist()
    }

    @Test
    fun choicesBehindMoreReturnFocusToIt() {
        val session = show(testMovie)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithContentDescription("Speed").assertDoesNotExist()
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Quality").assertIsFocused()
        compose.onNodeWithText("Speed").performClick()
        compose.onNodeWithText("Normal").assertIsFocused()
        compose.onNodeWithText("1.5×").performClick()
        compose.onNodeWithContentDescription("More").assertIsFocused()
        compose.runOnIdle { assertEquals(1.5f, session.speed, 0.001f) }
    }

    @Test
    fun backClosesTheMoreMenuBeforeTheControls() {
        show(testMovie)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithContentDescription("More").performClick()
        back()
        compose.onNodeWithText("Speed").assertDoesNotExist()
        compose.onNodeWithContentDescription("More").assertIsFocused()
        back()
        compose.onNodeWithContentDescription("More").assertDoesNotExist()
    }

    @Test
    fun theControlsStayWhileTheMoreMenuIsOpen() {
        show(testMovie)
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithContentDescription("More").performClick()
        compose.onNodeWithText("Quality").assertIsFocused()
        compose.mainClock.advanceTimeBy(8_000)
        compose.onNodeWithText("Speed").assertExists()
        back()
        compose.onNodeWithContentDescription("More").assertIsFocused()
        compose.mainClock.advanceTimeBy(8_000)
        compose.onNodeWithContentDescription("More").assertDoesNotExist()
    }

    @Test
    fun aPausedEpisodeTellsItsPlot() {
        val session = show(testEpisode)
        compose.runOnIdle { session.reportReady(playing = true, positionMs = 5 * MINUTE) }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithText("Northern Lights").assertExists()
        compose.onNodeWithText("S1 E3 · The Long Watch").assertExists()
        compose.onNodeWithText(checkNotNull(testEpisode.summary)).assertDoesNotExist()
        compose.runOnIdle { session.reportReady(playing = false, positionMs = 5 * MINUTE) }
        compose.onNodeWithText(checkNotNull(testEpisode.summary)).assertExists()
    }

    @Test
    fun aLoadErrorOffersEveryWayOut() {
        var action = ""
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) {
                    PlayerScreen(null, "Unavailable", { action = "retry" }, {}, { action = "plex" }, { action = "back" })
                }
            }
        }
        compose.onNodeWithText("Try again").assertIsFocused().performClick()
        assertEquals("retry", action)
        compose.onNodeWithText("Open in Plex app").performClick()
        assertEquals("plex", action)
        compose.onNodeWithText("Back").performClick()
        assertEquals("back", action)
    }

    private fun show(dto: ItemDto, exit: () -> Unit = {}): PlayerSession {
        val opened = compose.runOnIdle { compose.activity.playerSession(dto, http = answeringHttp()) }
        session = opened
        compose.setContent {
            OverwatchTheme {
                WithInterfaceStyle(InterfaceStyle.NEXT) { PlayerScreen(opened, null, {}, {}, {}, exit) }
            }
        }
        compose.onNode(isFocused()).assertExists()
        return opened
    }

    private fun press(key: Key) = compose.onRoot().performKeyInput { pressKey(key) }

    private fun back() = compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
}
