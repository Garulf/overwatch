package com.garulf.overwatch.youtube.ui

import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.AddResult
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.ChannelSeed
import com.garulf.overwatch.youtube.VideoFilter
import com.garulf.overwatch.youtube.YOUTUBE_MAX_AGE_MS
import com.garulf.overwatch.youtube.YouTubeLibrary
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.VideoStart
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

internal class FakeYouTube(
    initial: List<YouTubeVideo>?,
    initialStatus: YouTubeStatus = YouTubeStatus.Ready(0),
    channelCount: Int = 3,
) : YouTubeLibrary {
    val videoList = MutableStateFlow(initial)
    val status = MutableStateFlow(initialStatus)
    override fun status(profile: ProfileId): Flow<YouTubeStatus> = status
    val channelList = MutableStateFlow(List(channelCount) { ChannelInfo(ChannelId("UC000000000000000000000$it"), "Test Channel $it", null, null, false) })
    val refreshes = mutableListOf<Long>()
    var refreshFailure: Exception? = null

    override fun videos(profile: ProfileId): Flow<List<YouTubeVideo>?> = videoList
    override fun channels(profile: ProfileId): Flow<List<ChannelInfo>> = channelList
    override suspend fun refresh(profile: ProfileId, maxAgeMs: Long): YouTubeStatus {
        refreshes += maxAgeMs
        refreshFailure?.let { throw it }
        return status.value
    }
    override suspend fun refreshAll(maxAgeMs: Long): YouTubeStatus = error("unused")
    override suspend fun addChannels(profile: ProfileId, seeds: List<ChannelSeed>): AddResult = error("unused")
    override suspend fun removeChannel(profile: ProfileId, id: ChannelId) = error("unused")
    override suspend fun pruneUnlisted() = error("unused")
}

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeViewModelTest {
    private val profile = ProfileId("owner")
    private val now = Instant.parse("2026-12-09T18:00:00Z")
    private val channel = ChannelId("UC0000000000000000000001")
    private val created = mutableListOf<YouTubeViewModel>()

    private fun video(id: String, iso: String) =
        YouTubeVideo(id, channel, "Test Channel One", "Title $id", Instant.parse(iso).toEpochMilli())

    private val today = video("v0000000001", "2026-12-09T15:00:00Z")
    private val yesterday = video("v0000000002", "2026-12-08T10:30:00Z")
    private val older = video("v0000000003", "2026-12-01T08:00:00Z")

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @After
    fun tearDown() {
        runBlocking { created.forEach { it.viewModelScope.coroutineContext.job.cancelAndJoin() } }
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(
        library: FakeYouTube,
        start: VideoStart = VideoStart.APP,
        plays: MutableList<String> = mutableListOf(),
        clock: () -> Instant = { now },
        startFailure: Exception? = null,
    ): YouTubeViewModel {
        val launcher = VideoLauncher({ url -> startFailure?.let { throw it }; plays += url; start }, { _, _, _ -> }, { now })
        val viewModel = YouTubeViewModel(profile, library, launcher, clock, { ZoneOffset.UTC }, Dispatchers.Unconfined)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        created += viewModel
        return viewModel
    }

    @Test
    fun cardsCarryDateLabels() = runTest {
        val vm = viewModel(FakeYouTube(listOf(today, yesterday, older)))
        assertEquals(listOf("Today", "Yesterday", "Dec 1"), vm.state.value.cards?.map { it.dateLabel })
    }

    @Test
    fun filterChangesCards() = runTest {
        val vm = viewModel(FakeYouTube(listOf(today, yesterday, older)))
        assertEquals(3, vm.state.value.cards?.size)
        vm.setFilter(VideoFilter.WEEK)
        assertEquals(VideoFilter.WEEK, vm.state.value.filter)
        assertEquals(listOf(today, yesterday), vm.state.value.cards?.map { it.video })
        assertEquals(mapOf(VideoFilter.ALL to 3, VideoFilter.WEEK to 2), vm.state.value.counts)
    }

    @Test
    fun cardsNullWhileNeverSynced() = runTest {
        val vm = viewModel(FakeYouTube(null, YouTubeStatus.Loading))
        assertNull(vm.state.value.cards)
        assertEquals("Getting new uploads...", youtubeEmptyText(vm.state.value))
    }

    @Test
    fun failedFirstSyncSaysWhy() = runTest {
        val library = FakeYouTube(null, YouTubeStatus.Unreachable)
        val vm = viewModel(library)
        assertEquals("Couldn't reach YouTube.", youtubeEmptyText(vm.state.value))
        library.status.value = YouTubeStatus.Ready(2)
        assertEquals("Couldn't reach YouTube.", youtubeEmptyText(vm.state.value))
    }

    @Test
    fun emptyTextForOtherStates() = runTest {
        val library = FakeYouTube(emptyList(), YouTubeStatus.Ready(0))
        val vm = viewModel(library)
        assertEquals("No uploads from your channels yet.", youtubeEmptyText(vm.state.value))
        library.videoList.value = listOf(today)
        assertNull(youtubeEmptyText(vm.state.value))
    }

    @Test
    fun filteredEmptyWithSavedUploadsShowsNoMessage() = runTest {
        val vm = viewModel(FakeYouTube(listOf(older)))
        vm.setFilter(VideoFilter.WEEK)
        assertEquals(emptyList<VideoCardUi>(), vm.state.value.cards)
        assertNull(youtubeEmptyText(vm.state.value))
    }

    @Test
    fun resumeRecomputesDateLabels() = runTest {
        var clock = now
        val vm = viewModel(FakeYouTube(listOf(today)), clock = { clock })
        assertEquals("Today", vm.state.value.cards?.single()?.dateLabel)
        clock = now.plusSeconds(24 * 3600)
        vm.onResume()
        assertEquals("Yesterday", vm.state.value.cards?.single()?.dateLabel)
    }

    @Test
    fun unexpectedLaunchFailureSaysCouldntOpen() = runTest {
        val vm = viewModel(FakeYouTube(listOf(today)), startFailure = IllegalStateException("boom"))
        vm.play(today)
        assertEquals("Couldn't open this video.", vm.state.value.message)
    }

    @Test
    fun resumeRefreshesWithThirtyMinutes() = runTest {
        val library = FakeYouTube(listOf(today))
        val vm = viewModel(library)
        vm.onResume()
        assertEquals(listOf(YOUTUBE_MAX_AGE_MS), library.refreshes)
    }

    @Test
    fun playStartsLauncher() = runTest {
        val plays = mutableListOf<String>()
        val vm = viewModel(FakeYouTube(listOf(today)), plays = plays)
        vm.play(today)
        assertEquals(listOf("https://www.youtube.com/watch?v=v0000000001"), plays)
        assertNull(vm.state.value.message)
    }

    @Test
    fun notInstalledShowsMessage() = runTest {
        val vm = viewModel(FakeYouTube(listOf(today)), start = VideoStart.NONE)
        vm.play(today)
        assertEquals(YOUTUBE_NOT_INSTALLED_MESSAGE, vm.state.value.message)
    }

    @Test
    fun refreshFailureIsContained() = runTest {
        val library = FakeYouTube(listOf(today)).apply { refreshFailure = IllegalStateException("boom") }
        val vm = viewModel(library)
        vm.onResume()
        assertEquals(1, library.refreshes.size)
        assertTrue(vm.state.value.cards?.isNotEmpty() == true)
    }

    @Test
    fun youtubeNoteCopy() {
        assertEquals("Couldn't reach YouTube. Showing what was saved.", youtubeNote(YouTubeStatus.Unreachable, hasCache = true))
        assertNull(youtubeNote(YouTubeStatus.Unreachable, hasCache = false))
        assertEquals("2 channels couldn't be updated.", youtubeNote(YouTubeStatus.Ready(2), hasCache = true))
        assertEquals("1 channel couldn't be updated.", youtubeNote(YouTubeStatus.Ready(1), hasCache = true))
        assertNull(youtubeNote(YouTubeStatus.Ready(0), hasCache = true))
        assertNull(youtubeNote(YouTubeStatus.Loading, hasCache = true))
    }

    @Test
    fun channelCountFollowsLibrary() = runTest {
        val vm = viewModel(FakeYouTube(listOf(today), channelCount = 4))
        assertEquals(4, vm.state.value.channelCount)
    }
}
