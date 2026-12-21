package com.garulf.overwatch.youtube.ui

import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.ui.footer.WithFooter
import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.VideoFilter
import com.garulf.overwatch.youtube.YouTubeRecommendations
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryEntry
import com.garulf.overwatch.youtube.history.HistoryState
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.VideoStart
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class YouTubeScreenFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val now = Instant.parse("2026-12-09T18:00:00Z")
    private val channel = ChannelId("UC0000000000000000000001")
    private val videos = (1..6).map {
        YouTubeVideo("v000000000$it", channel, "Test Channel One", "Title $it", now.toEpochMilli() - it * 3_600_000L)
    }
    private val started = mutableListOf<String>()
    private val shelves = MutableStateFlow(YouTubeRecommendations())
    private var menuOpens = 0
    private var addChannelTaps = 0

    private lateinit var viewModel: YouTubeViewModel

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
    }

    private fun render(
        library: FakeYouTube,
        history: HistoryState = HistoryState(),
        recommendations: YouTubeRecommendations = YouTubeRecommendations(),
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val launcher = VideoLauncher({ url -> started += url; VideoStart.APP }, { _, _, _ -> }, { now })
        shelves.value = recommendations
        viewModel = YouTubeViewModel(
            ProfileId("owner"), library, launcher, { now }, { ZoneOffset.UTC }, Dispatchers.Unconfined,
            history = MutableStateFlow(history), recommendations = shelves,
        )
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                WithFooter { YouTubeScreen(viewModel, loader, overlayOpen = false, onOpenMenu = { menuOpens++ }, onAddChannels = { addChannelTaps++ }) }
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun downFromPillsEntersGrid() {
        render(FakeYouTube(videos))
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithTag(videoTag("v0000000001")).assertIsFocused()
    }

    @Test
    fun okStepsThroughTheFiltersWithoutStartingPlayback() {
        render(FakeYouTube(videos))
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).requestFocus()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(videoTag("v0000000001")).assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithTag(videoTag("v0000000002")).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(videoTag("v0000000002")).assertIsFocused()
        assertEquals(emptyList<String>(), started)
    }

    @Test
    fun upFromTheFirstRowReturnsToPills() {
        render(FakeYouTube(videos))
        compose.runOnUiThread { viewModel.setFilter(VideoFilter.WEEK) }
        compose.waitForIdle()
        compose.onNodeWithTag(videoTag("v0000000001")).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).assertIsFocused()
    }

    @Test
    fun leftOnFirstColumnOpensMenu() {
        render(FakeYouTube(videos))
        compose.onNodeWithTag(videoTag("v0000000001")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
        compose.onNodeWithTag(videoTag("v0000000002")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
    }

    @Test
    fun okPlaysVideo() {
        render(FakeYouTube(videos))
        compose.onNodeWithTag(videoTag("v0000000002")).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(listOf("https://www.youtube.com/watch?v=v0000000002"), started)
    }

    @Test
    fun emptyGridKeepsFocusOnThePills() {
        render(FakeYouTube(emptyList(), YouTubeStatus.Ready(0)))
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).assertIsFocused()
    }

    @Test
    fun addChannelsButtonOpensSettings() {
        render(FakeYouTube(emptyList(), YouTubeStatus.NotSetUp, channelCount = 0))
        compose.onNodeWithTag(ADD_CHANNELS_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, addChannelTaps)
    }

    @Test
    fun firstOpenWaitsForTheListingAndLandsOnTheNewestVideo() {
        val library = FakeYouTube(null, YouTubeStatus.Loading)
        render(library)
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).assertIsFocused()
        library.videoList.value = videos
        library.status.value = YouTubeStatus.Ready(0)
        compose.waitForIdle()
        compose.onNodeWithTag(videoTag("v0000000001")).assertIsFocused()
    }

    @Test
    fun firstOpenWhileLoadingFocusesThePill() {
        render(FakeYouTube(null, YouTubeStatus.Loading))
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).assertIsFocused()
    }

    @Test
    fun userWhoMovedKeepsFocusWhenCardsArrive() {
        val library = FakeYouTube(null, YouTubeStatus.Loading)
        render(library)
        press(Key.DirectionRight)
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).assertIsFocused()
        library.videoList.value = videos
        library.status.value = YouTubeStatus.Ready(0)
        compose.waitForIdle()
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).assertIsFocused()
        compose.onNodeWithTag(videoTag("v0000000001")).assertIsNotFocused()
    }

    @Test
    fun focusingAPillSelectsItsFilter() {
        render(FakeYouTube(videos))
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).requestFocus()
        compose.waitForIdle()
        assertEquals(VideoFilter.WEEK, viewModel.state.value.filter)
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).assertIsSelected()
        press(Key.DirectionLeft)
        assertEquals(VideoFilter.ALL, viewModel.state.value.filter)
    }

    @Test
    fun youtubeOffersSearchAndPlaysAFocusedVideo() {
        render(FakeYouTube(videos))
        compose.onNodeWithText("SEARCH").assertExists()
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithText("PLAY").assertExists()
        compose.onNodeWithText("OPTIONS").assertDoesNotExist()
    }

    @Test
    fun thisWeekKeepsFocusWhenTheAppFilterAppearsAndDisappears() {
        render(FakeYouTube(videos))
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).requestFocus()
        press(Key.DirectionRight)
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).assertIsFocused()

        compose.runOnUiThread { shelves.value = YouTubeRecommendations(subscriptions = listOf(videos.last())) }
        compose.onNodeWithTag(pillTag(VideoFilter.APP)).assertExists()
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).assertIsFocused().assertIsSelected()

        compose.runOnUiThread { shelves.value = YouTubeRecommendations() }
        compose.onNodeWithTag(pillTag(VideoFilter.APP)).assertDoesNotExist()
        compose.onNodeWithTag(pillTag(VideoFilter.WEEK)).assertIsFocused().assertIsSelected()
    }

    @Test
    fun appSubscriptionsPlayWithoutAddingChannels() {
        render(
            FakeYouTube(null, YouTubeStatus.NotSetUp, 0),
            recommendations = YouTubeRecommendations(subscriptions = listOf(videos.first())),
        )
        compose.onNodeWithTag(videoTag(videos.first().videoId)).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(pillTag(VideoFilter.APP)).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(listOf("https://www.youtube.com/watch?v=v0000000001"), started)
    }

    @Test
    fun appSubscriptionsAndSavedUploadsAreSeparatePills() {
        render(FakeYouTube(videos), recommendations = YouTubeRecommendations(subscriptions = listOf(videos.last())))
        compose.onNodeWithTag(pillTag(VideoFilter.APP)).requestFocus()
        press(Key.DirectionRight)
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).assertIsSelected()
        press(Key.DirectionDown)
        compose.onNodeWithTag(videoTag(videos.first().videoId)).assertIsFocused()
    }

    @Test
    fun tabsRemainReachableBeforeAddingChannels() {
        render(
            FakeYouTube(emptyList(), YouTubeStatus.NotSetUp, channelCount = 0),
            recommendations = YouTubeRecommendations(videos = listOf(videos.first())),
        )
        press(Key.DirectionUp)
        compose.onNodeWithTag(sectionTag(YouTubeSection.SUBSCRIPTIONS)).assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithTag(sectionTag(YouTubeSection.RECOMMENDED)).assertIsSelected()
        press(Key.DirectionDown)
        compose.onNodeWithTag(videoTag(videos.first().videoId)).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(sectionTag(YouTubeSection.RECOMMENDED)).assertIsFocused()
    }

    @Test
    fun returningToRecommendationsFindsTheLaunchedVideoOutsideTheFirstViewport() {
        val feed = (1..60).map { videos.first().copy(videoId = it.toString().padStart(11, '0')) }.toMutableList()
        val launched = feed.first()
        render(FakeYouTube(videos), recommendations = YouTubeRecommendations(videos = feed))
        compose.onNodeWithTag(sectionTag(YouTubeSection.RECOMMENDED)).requestFocus()
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.onNodeWithTag(videoTag(launched.videoId)).assertIsFocused()
        press(Key.DirectionCenter)
        compose.runOnUiThread { viewModel.onPause() }
        compose.waitForIdle()
        compose.onNodeWithTag(videoTag(launched.videoId)).assertDoesNotExist()
        feed.add(feed.removeAt(0))
        compose.runOnUiThread { viewModel.onResume() }
        compose.waitForIdle()
        compose.onNodeWithTag(videoTag(launched.videoId)).assertIsFocused()

        press(Key.DirectionCenter)
        compose.runOnUiThread { viewModel.onPause() }
        compose.waitForIdle()
        feed.remove(launched)
        compose.runOnUiThread { viewModel.onResume() }
        compose.waitForIdle()
        compose.onNodeWithTag(videoTag(feed.first().videoId)).assertIsFocused()
    }

    @Test
    fun historySettingsAreAccessibleFromTheUploadFilters() {
        render(FakeYouTube(videos))
        compose.onNodeWithTag(pillTag(VideoFilter.ALL)).requestFocus()
        press(Key.DirectionUp)
        press(Key.DirectionRight)
        compose.onNodeWithTag(sectionTag(YouTubeSection.HISTORY)).assertIsSelected()
        press(Key.DirectionDown)
        compose.onNodeWithTag(YOUTUBE_SETTINGS_TAG).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, addChannelTaps)
        press(Key.DirectionUp)
        compose.onNodeWithTag(sectionTag(YouTubeSection.HISTORY)).assertIsFocused()
    }

    @Test
    fun onlyContinueWatchingAddsTheSavedPosition() {
        val entry = HistoryEntry(videos.first(), 75_000, 300_000, now.toEpochMilli())
        render(FakeYouTube(videos), HistoryState(enabled = true, entries = listOf(entry)))
        compose.onNodeWithTag(sectionTag(YouTubeSection.CONTINUE)).requestFocus()
        compose.waitForIdle()
        press(Key.DirectionDown)
        compose.onNodeWithText("RESUME").assertExists()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(sectionTag(YouTubeSection.HISTORY)).requestFocus()
        compose.waitForIdle()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        val url = "https://www.youtube.com/watch?v=v0000000001"
        assertEquals(listOf("$url&t=75s", url), started)
    }
}
