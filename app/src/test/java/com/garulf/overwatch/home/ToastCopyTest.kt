package com.garulf.overwatch.home

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import com.garulf.overwatch.games.ui.GAME_GONE_MESSAGE
import com.garulf.overwatch.games.ui.GAME_NOT_SET_UP_MESSAGE
import com.garulf.overwatch.games.ui.LAUNCH_FAILED_MESSAGE
import com.garulf.overwatch.games.ui.STEAM_KEY_REJECTED_MESSAGE
import com.garulf.overwatch.games.ui.STEAM_PRIVATE_MESSAGE
import com.garulf.overwatch.games.ui.wakeFailedMessage
import com.garulf.overwatch.plex.ui.PLEX_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.plex.ui.PLEX_UNREACHABLE_MESSAGE
import com.garulf.overwatch.plex.ui.TITLE_GONE_MESSAGE
import com.garulf.overwatch.profile.switchedMessage
import com.garulf.overwatch.quick.SETTINGS_UNAVAILABLE_MESSAGE
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.youtube.ui.YOUTUBE_OPEN_FAILED_MESSAGE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val TWELVE_LETTERS = "Abcdefghijkl"

private val fixedToasts = listOf(
    APP_NOT_INSTALLED_MESSAGE,
    GAME_GONE_MESSAGE,
    GAME_NOT_SET_UP_MESSAGE,
    LAUNCH_FAILED_MESSAGE,
    STEAM_KEY_REJECTED_MESSAGE,
    STEAM_PRIVATE_MESSAGE,
    PLEX_NOT_INSTALLED_MESSAGE,
    PLEX_UNREACHABLE_MESSAGE,
    TITLE_GONE_MESSAGE,
    YOUTUBE_NOT_INSTALLED_MESSAGE,
    YOUTUBE_OPEN_FAILED_MESSAGE,
    SETTINGS_UNAVAILABLE_MESSAGE,
    switchedMessage(TWELVE_LETTERS),
    wakeFailedMessage(TWELVE_LETTERS),
)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ToastCopyTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test
    fun everyFixedToastFitsTwoLines() {
        val clipped = overflowing(fixedToasts)
        assertTrue("toasts cut off by the two-line clamp: $clipped", clipped.isEmpty())
    }

    @Test
    fun everyFixedToastFitsTwoLinesInNext() {
        val clipped = overflowing(fixedToasts, InterfaceStyle.NEXT)
        assertTrue("notices cut off by the two-line clamp: $clipped", clipped.isEmpty())
    }

    @Test
    fun aToastTooLongForTwoLinesIsReportedAsOverflowing() {
        val long = "word ".repeat(40).trim()
        assertEquals(listOf(long), overflowing(listOf(long, "Short.")))
    }

    private fun overflowing(messages: List<String>, style: InterfaceStyle = InterfaceStyle.BIG_PICTURE): List<String> {
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(DisplaySettings(interfaceStyle = style)) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { messages.forEach { ToastBar(it, Modifier) } }
                }
            }
        }
        compose.waitForIdle()
        return messages.filter { message ->
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(message).fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!(layouts)
            layouts.single().hasVisualOverflow
        }
    }
}
