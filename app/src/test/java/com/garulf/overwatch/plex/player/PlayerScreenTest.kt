package com.garulf.overwatch.plex.player

import android.app.Application
import androidx.activity.ComponentActivity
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
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.plex.ItemDto
import com.garulf.overwatch.plex.MediaDto
import com.garulf.overwatch.plex.PartDto
import com.garulf.overwatch.plex.PlexHeaders
import com.garulf.overwatch.plex.PlexServerClient
import com.garulf.overwatch.plex.toPlayback
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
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

    @Test
    fun dPadSeeksOpensPlaybackOptionsAndRestoresFocus() {
        val http = OkHttpClient()
        val base = "https://plex.example.org/".toHttpUrl()
        val api = PlexServerClient(http, base.toString(), "viewer", { PlexHeaders("id", "1", "14", "TV") })
        val version = MediaDto(parts = listOf(PartDto(2, "/library/parts/2/file.mp4")))
        val dto = ItemDto("7", "movie", "Movie", duration = 90000, media = listOf(version))
        val media = checkNotNull(dto.toPlayback(api, base, http, "session"))
        val session = compose.runOnIdle {
            val scope = compose.activity.lifecycleScope
            PlayerSession(compose.activity, media, PlaybackSync(scope), scope, scope, BuiltInPlayer(), ProfileId("owner")) {}
        }
        try {
            compose.setContent {
                OverwatchTheme { PlayerScreen(session, null, {}, {}, {}, {}) }
            }
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithText("0:10").assertExists()
            compose.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            compose.onNodeWithText("0:20").assertExists()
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
