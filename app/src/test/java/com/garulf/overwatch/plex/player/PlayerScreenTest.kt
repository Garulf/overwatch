package com.garulf.overwatch.plex.player

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.FlagSet
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import com.garulf.overwatch.plex.ItemDto
import com.garulf.overwatch.plex.MarkerDto
import com.garulf.overwatch.plex.MediaDto
import com.garulf.overwatch.plex.PartDto
import com.garulf.overwatch.plex.PlexHeaders
import com.garulf.overwatch.plex.PlexServerClient
import com.garulf.overwatch.plex.toPlayback
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.power.PowerController
import com.garulf.overwatch.power.SLEEP_SETUP_MESSAGE
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.plus
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PlayerScreenTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private fun session(
        kind: String = "movie",
        admin: Boolean = true,
        http: OkHttpClient = OkHttpClient(),
        playbackSync: PlaybackSync? = null,
        markers: List<MarkerDto> = emptyList(),
        exit: () -> Unit = {},
    ): PlayerSession {
        val base = "https://plex.example.org/".toHttpUrl()
        val api = PlexServerClient(http, base.toString(), "viewer", { PlexHeaders("id", "1", "14", "TV") })
        val version = MediaDto(parts = listOf(PartDto(2, "/library/parts/2/file.mp4")))
        val dto = ItemDto("7", kind, "Video", duration = 90000, media = listOf(version), markers = markers)
        val media = checkNotNull(dto.toPlayback(api, base, http, "session"))
        return compose.runOnIdle {
            val scope = compose.activity.lifecycleScope
            val timer = SleepTimer(scope, MutableStateFlow(OWNER_PROFILE), PowerController({ admin }, {}))
            PlayerSession(
                compose.activity, media, playbackSync ?: PlaybackSync(scope), scope, scope,
                BuiltInPlayer(), OWNER_PROFILE, sleepTimer = timer, exit = exit,
            )
        }
    }

    @Test
    fun dPadSeeksOpensPlaybackOptionsAndRestoresFocus() {
        val session = session()
        try {
            compose.setContent {
                OverwatchTheme { PlayerScreen(session, null, {}, {}, {}, {}) }
            }
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithText("0:10").assertExists()
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithText("0:30").assertExists()
            compose.runOnIdle { assertEquals(0L, session.position) }
            compose.mainClock.advanceTimeBy(400)
            compose.runOnIdle { assertEquals(30_000L, session.position) }
            compose.onNodeWithContentDescription("Speed").performClick()
            compose.onNodeWithText("Normal").assertIsFocused()
            compose.onNodeWithText("1.5×").performClick()
            compose.onNodeWithContentDescription("Speed").assertIsFocused()
            compose.runOnIdle { assertEquals(1.5f, session.player.playbackParameters.speed, 0.001f) }
        } finally {
            compose.runOnIdle { session.close() }
        }
    }

    @Test
    fun moviesOfferTheSleepTimerWithoutEpisodeControls() {
        val session = session()
        try {
            compose.setContent {
                OverwatchTheme { PlayerScreen(session, null, {}, {}, {}, {}) }
            }
            compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
            compose.onNodeWithContentDescription("Bedtime").performClick()
            compose.onNodeWithText("Stop after this episode").assertDoesNotExist()
            compose.onNodeWithText("Sleep in 15 minutes").assertIsFocused().performClick()
            compose.onNodeWithContentDescription("Bedtime").assertIsFocused()
            compose.onNodeWithText("Sleep in 15 min").assertExists()
            compose.onNodeWithContentDescription("Bedtime").performClick()
            compose.onNodeWithText("Cancel timer").performClick()
            compose.onNodeWithText("Sleep in 15 min").assertDoesNotExist()
        } finally {
            compose.runOnIdle { session.close() }
        }
    }

    @Test
    fun episodeStopIsReversibleWithoutSleepAdminOrLosingPosition() {
        val session = session("episode", admin = false)
        try {
            compose.setContent {
                OverwatchTheme { PlayerScreen(session, null, {}, {}, {}, {}) }
            }
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithText("0:10").assertExists()
            compose.runOnIdle { assertEquals(0L, session.position) }
            compose.mainClock.advanceTimeBy(400)
            compose.runOnIdle { assertEquals(10_000L, session.position) }
            compose.onNodeWithContentDescription("Bedtime").performClick()
            compose.onNodeWithText(SLEEP_SETUP_MESSAGE).assertExists()
            compose.onNodeWithText("Stop after this episode").assertIsFocused().performClick()
            compose.onNodeWithText("Stopping after this episode").assertExists()
            compose.runOnIdle {
                session.next = episodeItem("8", 1, 2)
                assertNull(session.autoNext)
                assertEquals(10_000L, session.position)
            }
            compose.onNodeWithContentDescription("Next episode").assertExists()
            compose.onNodeWithContentDescription("Bedtime").performClick()
            compose.onNodeWithText("Stop after this episode").assertIsSelected().performClick()
            compose.runOnIdle {
                assertEquals("8", session.autoNext?.ratingKey)
                assertEquals(10_000L, session.position)
            }
        } finally {
            compose.runOnIdle { session.close() }
        }
    }

    private fun recordingTimeline(stopped: AtomicReference<HttpUrl>) =
        OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            if (request.url.queryParameter("state") == "stopped") stopped.set(request.url)
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .code(200).message("OK").body("".toResponseBody()).build()
        }.build()

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test
    fun stoppingAfterAnEpisodeReportsCompletionAndNeverStartsTheNextCountdown() {
        val stopped = AtomicReference<HttpUrl>()
        val http = recordingTimeline(stopped)
        var exits = 0
        var next = 0
        val sync = PlaybackSync(compose.activity.lifecycleScope + Dispatchers.IO)
        val session = session("episode", http = http, playbackSync = sync) { exits++ }
        try {
            compose.setContent {
                OverwatchTheme { PlayerScreen(session, null, {}, { next++ }, {}, {}) }
            }
            compose.runOnIdle {
                session.next = episodeItem("8", 1, 2)
                session.toggleStopAfterEpisode()
                val events = Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYBACK_STATE_CHANGED).build())
                for (state in listOf(Player.STATE_READY, Player.STATE_ENDED)) {
                    session.onEvents(object : ForwardingPlayer(session.player) {
                        override fun getPlaybackState() = state
                    }, events)
                }
            }
            runBlocking { withTimeout(5_000) { sync.awaitStop() } }
            val completion = checkNotNull(stopped.get()) { "Missing stopped timeline update" }
            assertEquals("7", completion.queryParameter("ratingKey"))
            assertEquals("90000", completion.queryParameter("time"))
            compose.onNodeWithContentDescription("Play now").assertDoesNotExist()
            compose.mainClock.advanceTimeBy(11_000)
            assertEquals(1, exits)
            assertEquals(0, next)
        } finally {
            compose.runOnIdle { session.close() }
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    @Test
    fun advancingThroughFinalCreditsReportsTheEndToPlex() {
        val stopped = AtomicReference<HttpUrl>()
        val http = recordingTimeline(stopped)
        val sync = PlaybackSync(compose.activity.lifecycleScope + Dispatchers.IO)
        val session = session(
            "episode", http = http, playbackSync = sync, markers = listOf(MarkerDto("credits", 70_000, 90_000)),
        )
        compose.runOnIdle {
            session.seek(71_000)
            session.onEvents(object : ForwardingPlayer(session.player) {
                override fun getPlaybackState() = Player.STATE_READY
            }, Player.Events(FlagSet.Builder().add(Player.EVENT_PLAYBACK_STATE_CHANGED).build()))
            session.close(advancing = true)
        }
        runBlocking { withTimeout(5_000) { sync.awaitStop() } }
        assertEquals("90000", checkNotNull(stopped.get()).queryParameter("time"))
    }

    @Test
    fun watchCreditsKeepsPlayingAndDisablesAutoplay() {
        val session = session("episode", markers = listOf(MarkerDto("credits", 70_000, 90_000)))
        try {
            compose.runOnIdle {
                session.next = episodeItem("8", 1, 2).copy(title = "The Crossing")
                session.seek(71_000)
            }
            compose.setContent {
                OverwatchTheme { PlayerScreen(session, null, {}, { error("Advanced") }, {}, { error("Exited") }) }
            }
            compose.onNodeWithText("The Crossing").assertExists()
            compose.onNodeWithContentDescription("Play now").assertIsFocused()
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithContentDescription("Watch credits").assertIsFocused()
            compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
            compose.onNodeWithText("Up next").assertDoesNotExist()
            compose.onNodeWithText("Skip credits").assertDoesNotExist()
            compose.runOnIdle {
                assertNull(session.autoNext)
                assertEquals(71_000L, session.position)
            }
        } finally {
            compose.runOnIdle { session.close() }
        }
    }

    @Test
    fun countdownContinuesAcrossTheEndOfTheVideoAndAdvancesOnce() {
        var next = 0
        val ended = mutableStateOf(false)
        compose.setContent {
            OverwatchTheme {
                UpNext(
                    episodeItem("8", 1, 2), { next++ }, {},
                    watchCredits = if (ended.value) null else { -> Unit },
                )
            }
        }
        compose.onNodeWithContentDescription("Watch credits").assertExists()
        compose.mainClock.advanceTimeBy(6_000)
        compose.runOnIdle { ended.value = true }
        compose.onNodeWithContentDescription("Back to show").assertExists()
        assertEquals(0, next)
        compose.mainClock.advanceTimeBy(5_000)
        compose.runOnIdle { assertEquals(1, next) }
        compose.mainClock.advanceTimeBy(11_000)
        compose.runOnIdle { assertEquals(1, next) }
    }

    @Test
    fun playNowCancelsThePendingCountdown() {
        var next = 0
        compose.setContent {
            OverwatchTheme { UpNext(episodeItem("8", 1, 2), { next++ }, {}, watchCredits = {}) }
        }
        compose.onNodeWithContentDescription("Play now").performClick()
        compose.mainClock.advanceTimeBy(11_000)
        compose.runOnIdle { assertEquals(1, next) }
    }

    @Test
    fun movingToBackCancelsAutomaticPlayback() {
        var next = 0
        var exits = 0
        compose.setContent {
            OverwatchTheme { UpNext(episodeItem("8", 1, 2), { next++ }, { exits++ }) }
        }
        compose.onNodeWithContentDescription("Play now").assertIsFocused()
        compose.onNodeWithContentDescription("Back to show").requestFocus()
        compose.mainClock.advanceTimeBy(11_000)
        compose.onNodeWithText("Up next").assertExists()
        compose.onNodeWithContentDescription("Back to show").performClick()
        assertEquals(0, next)
        assertEquals(1, exits)
    }

    @Test
    fun aLoadErrorOffersRetryOrAnExplicitExternalHandoff() {
        var action = ""
        compose.setContent {
            OverwatchTheme {
                PlayerScreen(null, "Unavailable", { action = "retry" }, {}, { action = "plex" }, {})
            }
        }
        compose.onNodeWithContentDescription("Try again").assertIsFocused().performClick()
        assertEquals("retry", action)
        compose.onNodeWithContentDescription("Open in Plex app").performClick()
        assertEquals("plex", action)
    }
}
