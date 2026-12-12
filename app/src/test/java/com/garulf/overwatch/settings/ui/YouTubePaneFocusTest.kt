package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.YouTubeStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class YouTubePaneFocusTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val removed = mutableListOf<ChannelId>()
    private val channelOne = ChannelId("UC0000000000000000000001")

    private val actions = YouTubeActions(
        status = MutableStateFlow(YouTubeStatus.Ready(0)),
        channels = flowOf(listOf(ChannelInfo(channelOne, "Test Channel One", 1796828400000L, 1796828400000L, false))),
        addChannel = { text -> (checkChannelEntry(text) as? ChannelEntryCheck.Invalid)?.message },
        removeChannel = { removed += it },
        refresh = {},
        youtubeInstalled = { true },
    )

    private fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent { OverwatchTheme { Column { YouTubeIntegration(actions) } } }
        compose.onNodeWithText("YouTube").performClick()
        compose.waitForIdle()
    }

    @Test
    fun invalidEntryShowsHint() {
        render()
        compose.onNodeWithText("Add channel").performClick()
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performTextInput("hello")
        compose.onNodeWithText("Save").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("That isn't a channel ID or a youtube.com/channel/ link.").assertExists()
        compose.onNodeWithText("Channel ID or link").assertExists()
    }

    @Test
    fun removeAsksFirst() {
        render()
        compose.onNodeWithText("Test Channel One").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Test Channel One is taken off the channel list for this profile.").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertEquals(emptyList<ChannelId>(), removed)
        compose.onNodeWithText("Test Channel One").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Remove").performClick()
        compose.waitForIdle()
        assertEquals(listOf(channelOne), removed)
    }

    @Test
    fun backClosesEntryAndRefocusesRow() {
        render()
        compose.onNodeWithText("Add channel").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Save").assertExists()
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onNodeWithText("Save").assertDoesNotExist()
        compose.onNodeWithText("Add channel").assertIsFocused()
    }
}
