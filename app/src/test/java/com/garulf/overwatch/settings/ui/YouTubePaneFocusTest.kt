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
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryEntry
import com.garulf.overwatch.youtube.history.HistoryState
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
    fun localHistoryAndListingsCanBeTurnedOffWithoutAndroidAccess() {
        val video = YouTubeVideo("v0000000001", channelOne, "Channel", "Test", 1L)
        val enabled = MutableStateFlow(true)
        val watchNext = MutableStateFlow(true)
        val changes = mutableListOf<Boolean>()
        var cleared = 0
        val tv = YouTubeTvActions(
            recommendations = enabled,
            watchNext = watchNext,
            setWatchNext = { watchNext.value = it },
            setRecommendations = { enabled.value = it },
            history = MutableStateFlow(HistoryState(true, listOf(HistoryEntry(video, 8_000, 60_000, 10L)))),
            setHistory = { changes += it },
            setLookupEnabled = {},
            clearHistory = { cleared++ },
            notificationAccess = MutableStateFlow(false),
            openNotificationAccess = {},
            openSettings = {},
        )
        compose.setContent { OverwatchTheme { Column { YouTubeTvRows(tv) } } }
        compose.onNodeWithText("YouTube recommendations").performClick()
        compose.waitForIdle()
        assertEquals(false, enabled.value)
        assertEquals(true, watchNext.value)
        compose.onNodeWithText("YouTube app progress").performClick()
        assertEquals(false, watchNext.value)
        compose.onNodeWithText("Allow notification access").assertExists()
        compose.onNodeWithText("Clear YouTube history").performClick()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(0, cleared)
        compose.onNodeWithText("Clear YouTube history").performClick()
        compose.onNodeWithText("Clear").performClick()
        assertEquals(1, cleared)
        compose.onNodeWithText("YouTube history").performClick()
        assertEquals(emptyList<Boolean>(), changes)
        compose.onNodeWithText("Turn off and clear").performClick()
        assertEquals(listOf(false), changes)
    }

    @Test
    fun videoLookupRequiresHistoryAndItsOwnOptIn() {
        val history = MutableStateFlow(HistoryState())
        val tv = YouTubeTvActions(
            recommendations = flowOf(false),
            setRecommendations = {},
            history = history,
            setHistory = { history.value = HistoryState(enabled = it) },
            setLookupEnabled = { history.value = history.value.copy(lookupEnabled = it) },
            clearHistory = {},
            notificationAccess = MutableStateFlow(true),
            openNotificationAccess = {},
            openSettings = {},
        )
        compose.setContent { OverwatchTheme { Column { YouTubeTvRows(tv) } } }
        val lookup = compose.onNodeWithText("YouTube video lookup")
        val watchNext = compose.onNodeWithText("YouTube app progress")
        watchNext.assertDoesNotExist()
        lookup.assertDoesNotExist()
        compose.onNodeWithText("YouTube history").performClick()
        compose.onNodeWithText("send its title and channel to YouTube", substring = true).assertExists()
        compose.onNodeWithText("signing in to YouTube in Overwatch", substring = true).assertExists()
        watchNext.assertExists()
        assertEquals(false, history.value.lookupEnabled)
        lookup.performClick()
        assertEquals(true, history.value.lookupEnabled)
        lookup.performClick()
        assertEquals(false, history.value.lookupEnabled)
        compose.onNodeWithText("YouTube history").performClick()
        lookup.assertDoesNotExist()
        watchNext.assertDoesNotExist()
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
