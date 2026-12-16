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
import com.garulf.overwatch.youtube.YouTubeRecommendations
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.history.HistoryEntry
import com.garulf.overwatch.youtube.history.HistoryState
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.youtube.play.VideoStart
import com.garulf.overwatch.youtube.play.YOUTUBE_NOT_INSTALLED_MESSAGE
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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
        history: StateFlow<HistoryState> = MutableStateFlow(HistoryState()),
        recommendations: suspend () -> YouTubeRecommendations = { YouTubeRecommendations() },
        hasPlaybackAccess: () -> Boolean = { true },
        shelves: Flow<YouTubeRecommendations> = flow { emit(recommendations()) },
        watchNext: Flow<List<HistoryEntry>> = flowOf(emptyList()),
    ): YouTubeViewModel {
        val launcher = VideoLauncher({ url -> startFailure?.let { throw it }; plays += url; start }, { _, _, _ -> }, { now })
        val viewModel = YouTubeViewModel(
            profile, library, launcher, clock, { ZoneOffset.UTC }, Dispatchers.Unconfined,
            history, shelves, hasPlaybackAccess, watchNext,
        )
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

    @Test
    fun appSubscriptionsArriveWithoutALibraryAndLeaveOnPauseOrRevocation() = runTest {
        val shelves = MutableStateFlow(YouTubeRecommendations())
        val vm = viewModel(FakeYouTube(null, YouTubeStatus.NotSetUp, 0), shelves = shelves)
        assertTrue(vm.state.value.needsSetup)
        shelves.value = YouTubeRecommendations(videos = listOf(older), subscriptions = listOf(yesterday, today, today))
        assertEquals(VideoFilter.APP, vm.state.value.filter)
        assertEquals(listOf(VideoFilter.APP), vm.state.value.filters)
        assertEquals(listOf(yesterday, today), vm.state.value.cards?.map { it.video })
        assertTrue(vm.state.value.cards.orEmpty().all { it.dateLabel.isEmpty() })
        assertNull(youtubeEmptyText(vm.state.value))
        vm.onPause()
        assertTrue(vm.state.value.cards.isNullOrEmpty())
        vm.onResume()
        assertEquals(2, vm.state.value.cards?.size)
        shelves.value = YouTubeRecommendations(note = "Access revoked")
        assertTrue(vm.state.value.needsSetup)
        assertTrue(vm.state.value.cards.isNullOrEmpty())
    }

    @Test
    fun subscriptionsKeepUploadsAndTheirDatesSeparateFromTheApp() = runTest {
        val shelves = MutableStateFlow(YouTubeRecommendations(
            videos = listOf(older),
            subscriptions = listOf(today.copy(channelTitle = null, publishedAt = 0)),
        ))
        val library = FakeYouTube(listOf(today, yesterday, older), YouTubeStatus.Unreachable)
        val vm = viewModel(library, shelves = shelves)
        assertEquals(VideoFilter.APP, vm.state.value.filter)
        assertEquals(today.channelTitle, vm.state.value.cards?.single()?.video?.channelTitle)
        assertNull(vm.state.value.note)
        assertEquals(mapOf(VideoFilter.APP to 1, VideoFilter.ALL to 3, VideoFilter.WEEK to 2), vm.state.value.counts)
        vm.setFilter(VideoFilter.WEEK)
        assertEquals(listOf(today, yesterday), vm.state.value.cards?.map { it.video })
        vm.setSection(YouTubeSection.RECOMMENDED)
        assertEquals(listOf(older), vm.state.value.cards?.map { it.video })
        vm.setSection(YouTubeSection.SUBSCRIPTIONS)
        assertEquals(VideoFilter.WEEK, vm.state.value.filter)
        vm.setFilter(VideoFilter.APP)
        shelves.value = YouTubeRecommendations()
        assertEquals(VideoFilter.ALL, vm.state.value.filter)
        assertEquals(3, vm.state.value.cards?.size)
    }

    @Test
    fun recommendationsAreIndependentOfSubscriptionsAndRefreshOnResume() = runTest {
        var calls = 0
        val vm = viewModel(
            FakeYouTube(null, YouTubeStatus.NotSetUp, channelCount = 0),
            recommendations = {
                calls++
                if (calls <= 2) YouTubeRecommendations(note = "TV listings access required")
                else YouTubeRecommendations(videos = listOf(today, today, yesterday))
            },
        )
        assertEquals(YouTubeSection.SUBSCRIPTIONS, vm.state.value.section)
        assertEquals(1, calls)
        vm.setSection(YouTubeSection.RECOMMENDED)
        assertTrue(vm.state.value.needsSetup)
        assertEquals("TV listings access required", youtubeEmptyText(vm.state.value))
        vm.onResume()
        assertEquals(3, calls)
        assertEquals(listOf(today, yesterday), vm.state.value.cards?.map { it.video })
        assertTrue(vm.state.value.cards.orEmpty().all { it.dateLabel.isEmpty() })
        assertNull(youtubeEmptyText(vm.state.value))
    }

    @Test
    fun leavingTheScreenDropsRecommendationsUntilAccessIsCheckedAgain() = runTest {
        var allowed = true
        val vm = viewModel(FakeYouTube(emptyList()), recommendations = {
            if (allowed) YouTubeRecommendations(videos = listOf(today))
            else YouTubeRecommendations(note = "TV listings access required")
        })
        vm.setSection(YouTubeSection.RECOMMENDED)
        assertEquals(listOf(today), vm.state.value.cards?.map { it.video })
        vm.onPause()
        assertNull(vm.state.value.cards)
        allowed = false
        vm.onResume()
        assertTrue(vm.state.value.needsSetup)
        assertTrue(vm.state.value.cards.orEmpty().isEmpty())
    }

    @Test
    fun channelNamesOnRecommendationsComeOnlyFromMatchingProfileUploads() = runTest {
        val preview = today.copy(channelId = ChannelId(""), channelTitle = null, durationMs = 90_000)
        val other = preview.copy(videoId = "v0000000009")
        val library = FakeYouTube(listOf(today))
        val vm = viewModel(library, recommendations = { YouTubeRecommendations(listOf(preview, other)) })
        vm.setSection(YouTubeSection.RECOMMENDED)
        val cards = checkNotNull(vm.state.value.cards)
        assertEquals(today.channelTitle, cards.first().video.channelTitle)
        assertEquals(today.channelId, cards.first().video.channelId)
        assertEquals(90_000L, cards.first().video.durationMs)
        assertNull(cards.last().video.channelTitle)
        library.videoList.value = emptyList()
        assertNull(vm.state.value.cards?.first()?.video?.channelTitle)
    }

    @Test
    fun providerFailureLeavesTheSelectedUploadFilterIntact() = runTest {
        val vm = viewModel(FakeYouTube(listOf(today, older)), recommendations = { throw SecurityException() })
        vm.setFilter(VideoFilter.WEEK)
        vm.setSection(YouTubeSection.RECOMMENDED)
        assertTrue(vm.state.value.needsSetup)
        vm.setSection(YouTubeSection.SUBSCRIPTIONS)
        assertEquals(VideoFilter.WEEK, vm.state.value.filter)
        assertEquals(listOf(today), vm.state.value.cards?.map { it.video })
        assertNull(vm.state.value.note)
    }

    @Test
    fun historyShowsWatchDateAndContinueOnlyIncludesResumableVideos() = runTest {
        val started = HistoryEntry(older, 75_000, 300_000, now.toEpochMilli())
        val finished = HistoryEntry(today, 300_000, 300_000, yesterday.publishedAt)
        val saved = MutableStateFlow(HistoryState(enabled = true, entries = listOf(started, finished)))
        val vm = viewModel(FakeYouTube(null, YouTubeStatus.Unreachable), history = saved)
        vm.setSection(YouTubeSection.HISTORY)
        assertEquals(listOf("Today", "Yesterday"), vm.state.value.cards?.map { it.dateLabel })
        assertTrue(vm.state.value.cards.orEmpty().all { it.resumeAtMs == 0L && it.progress == 0f })
        vm.setSection(YouTubeSection.CONTINUE)
        val card = checkNotNull(vm.state.value.cards).single()
        assertEquals(older, card.video)
        assertEquals("Resume at 1:15", card.dateLabel)
        assertEquals(75_000L, card.resumeAtMs)
        assertEquals(0.25f, card.progress, 0.001f)
        saved.value = HistoryState(enabled = true)
        assertEquals(emptyList<VideoCardUi>(), vm.state.value.cards)
        assertTrue(youtubeEmptyText(vm.state.value).orEmpty().contains("unfinished"))
    }

    @Test
    fun newestProgressWinsBeforeFilteringFinishedVideosAndNeverOverwritesLocalHistory() = runTest {
        val finished = HistoryEntry(today, 60_000, 60_000, now.toEpochMilli())
        val local = HistoryEntry(older, 10_000, 60_000, yesterday.publishedAt)
        val saved = MutableStateFlow(HistoryState(true, listOf(finished, local)))
        val shared = MutableStateFlow(listOf(
            finished.copy(positionMs = 15_000, watchedAt = yesterday.publishedAt),
            local.copy(positionMs = 30_000, watchedAt = today.publishedAt),
        ))
        val vm = viewModel(FakeYouTube(null), history = saved, watchNext = shared)
        vm.setSection(YouTubeSection.HISTORY)
        assertEquals(listOf(today, older), vm.state.value.cards?.map { it.video })
        assertEquals(listOf("Today", "YouTube app · Today"), vm.state.value.cards?.map { it.dateLabel })
        vm.setSection(YouTubeSection.CONTINUE)
        val card = checkNotNull(vm.state.value.cards).single()
        assertEquals(older, card.video)
        assertEquals("YouTube app · Resume at 0:30", card.dateLabel)
        assertEquals(30_000L, card.resumeAtMs)
        assertEquals(0.5f, card.progress, 0.001f)
        shared.value = emptyList()
        assertEquals(10_000L, vm.state.value.cards?.single()?.resumeAtMs)
        assertEquals(listOf(finished, local), saved.value.entries)
    }

    @Test
    fun sharedProgressOnlyObservedOnVisibleHistorySectionsWithHistoryEnabled() = runTest {
        val saved = MutableStateFlow(HistoryState())
        val shared = MutableStateFlow(listOf(HistoryEntry(older, 30_000, 60_000, yesterday.publishedAt)))
        val vm = viewModel(FakeYouTube(null), history = saved, watchNext = shared)
        vm.setSection(YouTubeSection.HISTORY)
        assertEquals(0, shared.subscriptionCount.value)
        saved.value = HistoryState(enabled = true)
        assertEquals(1, shared.subscriptionCount.value)
        assertEquals(older, vm.state.value.cards?.single()?.video)
        vm.onPause()
        assertEquals(0, shared.subscriptionCount.value)
        assertTrue(vm.state.value.cards.orEmpty().isEmpty())
        vm.onResume()
        assertEquals(1, shared.subscriptionCount.value)
        vm.setSection(YouTubeSection.SUBSCRIPTIONS)
        assertEquals(0, shared.subscriptionCount.value)
        vm.setSection(YouTubeSection.CONTINUE)
        assertEquals(1, shared.subscriptionCount.value)
        saved.value = HistoryState()
        assertEquals(0, shared.subscriptionCount.value)
        assertTrue(vm.state.value.cards.orEmpty().isEmpty())
    }

    @Test
    fun historyExplainsOptInAndMissingNotificationAccess() = runTest {
        val saved = MutableStateFlow(HistoryState())
        var access = false
        val vm = viewModel(FakeYouTube(listOf(today)), history = saved, hasPlaybackAccess = { access })
        vm.setSection(YouTubeSection.HISTORY)
        assertTrue(vm.state.value.needsSetup)
        assertTrue(youtubeEmptyText(vm.state.value).orEmpty().contains("profile"))
        saved.value = HistoryState(enabled = true)
        assertTrue(youtubeEmptyText(vm.state.value).orEmpty().contains("notification access"))
        access = true
        vm.onResume()
        assertNull(vm.state.value.note)
        assertTrue(youtubeEmptyText(vm.state.value).orEmpty().contains("Overwatch"))
    }
}
