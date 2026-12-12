package com.garulf.overwatch.plex.ui

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.requestFocus
import com.garulf.overwatch.plex.PlexStream
import com.garulf.overwatch.plex.StreamKind
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AudioSubtitlePickerScrollTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val audio = listOf(
        PlexStream(1, StreamKind.AUDIO, "English", false),
        PlexStream(2, StreamKind.AUDIO, "French", true),
    )
    private val subtitles = (10L..29L).map { PlexStream(it, StreamKind.SUBTITLE, "Track $it", false) }

    private fun show() {
        compose.setContent {
            OverwatchTheme { AudioSubtitlePicker(streams = audio + subtitles, onChoose = { _, _ -> }, onClose = {}) }
        }
        compose.waitForIdle()
    }

    @Test
    fun theLastOfTwentySubtitleRowsScrollsIntoView() {
        show()
        compose.onNodeWithTag("subtitles-row-29").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithTag("subtitles-row-29").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun opensOnTheCheckedAudioRow() {
        show()
        compose.onNodeWithTag("audio-row-2").assertIsFocused()
    }
}
