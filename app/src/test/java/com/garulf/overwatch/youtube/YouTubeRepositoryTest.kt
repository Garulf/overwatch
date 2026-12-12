package com.garulf.overwatch.youtube

import com.garulf.overwatch.data.YouTubeChannelEntity
import com.garulf.overwatch.data.YouTubeVideoEntity
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlin.coroutines.ContinuationInterceptor
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MINUTE = 60_000L

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeRepositoryTest {
    private val profile = OWNER_PROFILE
    private val c1 = "UC0000000000000000000001"
    private val c2 = "UC0000000000000000000002"
    private val c3 = "UC0000000000000000000003"
    private val start = 1_796_828_400_000L

    private fun video(id: String, channel: String, at: Long = start) = YouTubeVideoEntity(id, channel, "Title $id", at)

    private fun channelRow(id: String, attempt: Long?, success: Long? = attempt, title: String? = null, failing: Boolean = false) =
        YouTubeChannelEntity(id, title, attempt, success, failing)

    private class FakeApi : YouTubeFeedApi {
        val feeds = HashMap<String, ChannelFeed>()
        val failing = HashSet<String>()
        val calls = HashMap<String, Int>()
        var delayMs = 0L
        var gate: CompletableDeferred<Unit>? = null
        var inFlight = 0
        var maxInFlight = 0
        var dispatcher: ContinuationInterceptor? = null

        fun callsFor(id: String) = calls[id] ?: 0

        val totalCalls get() = calls.values.sum()

        override suspend fun uploads(channel: ChannelId): ChannelFeed {
            calls[channel.value] = callsFor(channel.value) + 1
            dispatcher = currentCoroutineContext()[ContinuationInterceptor]
            inFlight++
            maxInFlight = maxOf(maxInFlight, inFlight)
            try {
                gate?.await()
                if (delayMs > 0) delay(delayMs)
                if (channel.value in failing) throw IOException("down")
                return feeds[channel.value] ?: ChannelFeed(channel, null, emptyList())
            } finally {
                inFlight--
            }
        }
    }

    private class Harness(
        val api: FakeApi,
        val dao: InMemoryYouTubeDao,
        val lists: MutableStateFlow<Map<String, List<String>>>,
        val accountLists: MutableStateFlow<Map<String, List<String>>>,
        val repository: YouTubeRepository,
        val clock: () -> Long,
        val setNow: (Long) -> Unit,
    )

    private fun TestScope.harness(
        initial: Map<String, List<String>> = mapOf(profile.value to listOf(c1, c2)),
        dao: InMemoryYouTubeDao = InMemoryYouTubeDao(),
        api: FakeApi = FakeApi(),
        io: CoroutineDispatcher = StandardTestDispatcher(testScheduler),
        account: Map<String, List<String>> = emptyMap(),
    ): Harness {
        var now = start
        val lists = MutableStateFlow(initial)
        val accountLists = MutableStateFlow(account)
        val repository = YouTubeRepository(
            channels = lists,
            updateChannels = { id, transform ->
                lists.update { all ->
                    val updated = transform(all[id.value].orEmpty())
                    if (updated.isEmpty()) all - id.value else all + (id.value to updated)
                }
            },
            api = api,
            dao = dao,
            clock = { now },
            scope = backgroundScope,
            io = io,
            accountChannels = accountLists,
            setAccountChannels = { id, ids ->
                accountLists.update { all -> if (ids.isEmpty()) all - id.value else all + (id.value to ids) }
            },
        )
        runCurrent()
        return Harness(api, dao, lists, accountLists, repository, { now }, { now = it })
    }

    private val second = ProfileId("p00000001")

    @Test
    fun statusIsPerProfile() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1), second.value to listOf(c2)))
        h.api.failing += c2
        h.repository.refreshAll(0)
        assertEquals(YouTubeStatus.Ready(0), h.repository.status(profile).first())
        assertEquals(YouTubeStatus.Unreachable, h.repository.status(second).first())
    }

    @Test
    fun refreshAllCoversUnion() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1, c2), second.value to listOf(c2, c3)))
        h.repository.refreshAll(0)
        assertEquals(1, h.api.callsFor(c1))
        assertEquals(1, h.api.callsFor(c2))
        assertEquals(1, h.api.callsFor(c3))
    }

    @Test
    fun sharedChannelCachedOnce() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1), second.value to listOf(c1)))
        h.api.feeds[c1] = ChannelFeed(ChannelId(c1), "Test Channel One", listOf(FeedVideo("v0000000001", "One", start)))
        h.repository.refreshAll(0)
        assertEquals(1, h.api.callsFor(c1))
        assertEquals(listOf("v0000000001"), h.repository.videos(profile).first()?.map { it.videoId })
        assertEquals(listOf("v0000000001"), h.repository.videos(second).first()?.map { it.videoId })
    }

    @Test
    fun refreshReturnsStatus() = runTest {
        val h = harness()
        assertEquals(YouTubeStatus.Ready(0), h.repository.refresh(profile, 0))
        h.api.failing += c1
        assertEquals(YouTubeStatus.Ready(1), h.repository.refresh(profile, 0))
        h.api.failing += c2
        assertEquals(YouTubeStatus.Unreachable, h.repository.refresh(profile, 0))
        assertEquals(YouTubeStatus.Unreachable, h.repository.refreshAll(0))
    }

    @Test
    fun youtubeStatusOfCases() {
        val fine = channelRow(c1, start)
        val failing = channelRow(c2, start, failing = true)
        val unattempted = channelRow(c3, null, success = null)
        assertEquals(YouTubeStatus.NotSetUp, youtubeStatusOf(emptyList(), listOf(fine)))
        assertEquals(YouTubeStatus.Loading, youtubeStatusOf(listOf(c1), emptyList()))
        assertEquals(YouTubeStatus.Loading, youtubeStatusOf(listOf(c3), listOf(unattempted)))
        assertEquals(YouTubeStatus.Unreachable, youtubeStatusOf(listOf(c2), listOf(failing)))
        assertEquals(YouTubeStatus.Ready(1), youtubeStatusOf(listOf(c1, c2), listOf(fine, failing)))
        assertEquals(YouTubeStatus.Ready(0), youtubeStatusOf(listOf(c1, c3), listOf(fine, unattempted)))
    }

    @Test
    fun statusDoesNotReEmitDuringRefresh() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start - 60 * MINUTE))
            seedChannel(channelRow(c2, start - 60 * MINUTE))
        }
        val h = harness(dao = dao)
        val seen = mutableListOf<YouTubeStatus>()
        backgroundScope.launch { h.repository.status(profile).collect { seen += it } }
        runCurrent()
        assertEquals(listOf<YouTubeStatus>(YouTubeStatus.Ready(0)), seen)
        h.repository.refresh(profile, 0)
        runCurrent()
        assertEquals(listOf<YouTubeStatus>(YouTubeStatus.Ready(0)), seen)
    }

    @Test
    fun constructionAndObservingDoNotFetch() = runTest {
        val h = harness()
        backgroundScope.launch { h.repository.videos(profile).collect {} }
        backgroundScope.launch { h.repository.channels(profile).collect {} }
        backgroundScope.launch { h.repository.status(profile).collect {} }
        runCurrent()
        assertEquals(0, h.api.totalCalls)
    }

    @Test
    fun notSetUpWithoutChannels() = runTest {
        val h = harness(initial = emptyMap())
        assertEquals(YouTubeStatus.NotSetUp, h.repository.status(profile).first())
    }

    @Test
    fun statusReturnsToLoadingWhenAListGainsAChannel() = runTest {
        val h = harness(initial = emptyMap())
        h.lists.value = mapOf(profile.value to listOf(c1))
        runCurrent()
        assertEquals(YouTubeStatus.Loading, h.repository.status(profile).first())
    }

    @Test
    fun refreshWithoutChannelsPrunesTheCache() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start))
            seedVideo(video("v0000000001", c1))
        }
        val h = harness(initial = emptyMap(), dao = dao)
        h.repository.refresh(profile)
        assertEquals(YouTubeStatus.NotSetUp, h.repository.status(profile).first())
        assertTrue(dao.storedChannelIds().isEmpty())
        assertTrue(dao.storedVideoIds().isEmpty())
    }

    @Test
    fun refreshFetchesStaleChannelsOnly() = runTest {
        val dao = InMemoryYouTubeDao().apply { seedChannel(channelRow(c1, start - 10 * MINUTE)) }
        val h = harness(dao = dao)
        h.repository.refresh(profile)
        assertEquals(0, h.api.callsFor(c1))
        assertEquals(1, h.api.callsFor(c2))
    }

    @Test
    fun maxAgeZeroFetchesAll() = runTest {
        val dao = InMemoryYouTubeDao().apply { seedChannel(channelRow(c1, start)) }
        val h = harness(dao = dao)
        h.repository.refresh(profile, 0)
        assertEquals(1, h.api.callsFor(c1))
        assertEquals(1, h.api.callsFor(c2))
    }

    @Test
    fun successReplacesChannelVideos() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start - 60 * MINUTE))
            seedVideo(video("v0000000003", c1))
            seedVideo(video("v0000000001", c1))
        }
        val h = harness(dao = dao)
        h.api.feeds[c1] = ChannelFeed(ChannelId(c1), "Test Channel One", listOf(FeedVideo("v0000000001", "One", start)))
        h.repository.refresh(profile)
        assertEquals(setOf("v0000000001"), dao.storedVideoIds(c1))
        assertEquals("Test Channel One", dao.storedChannel(c1)?.title)
    }

    @Test
    fun failureKeepsCacheAndMarksFailing() = runTest {
        val old = start - 60 * MINUTE
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, old, title = "Test Channel One"))
            seedVideo(video("v0000000001", c1))
        }
        val h = harness(dao = dao)
        h.api.failing += c1
        h.repository.refresh(profile)
        assertEquals(setOf("v0000000001"), dao.storedVideoIds(c1))
        assertEquals(channelRow(c1, start, success = old, title = "Test Channel One", failing = true), dao.storedChannel(c1))
    }

    @Test
    fun allFailIsUnreachable() = runTest {
        val h = harness()
        h.api.failing += listOf(c1, c2)
        h.repository.refresh(profile)
        assertEquals(YouTubeStatus.Unreachable, h.repository.status(profile).first())
    }

    @Test
    fun someFailIsReadyWithCount() = runTest {
        val h = harness()
        h.api.failing += c2
        h.repository.refresh(profile)
        assertEquals(YouTubeStatus.Ready(1), h.repository.status(profile).first())
    }

    @Test
    fun allSucceedIsReadyWithNoFailures() = runTest {
        val h = harness()
        h.repository.refresh(profile)
        assertEquals(YouTubeStatus.Ready(0), h.repository.status(profile).first())
    }

    @Test
    fun unreachableSurvivesSkippedRefresh() = runTest {
        val h = harness()
        h.api.failing += listOf(c1, c2)
        h.repository.refresh(profile)
        h.setNow(start + 10 * MINUTE)
        h.repository.refresh(profile)
        assertEquals(1, h.api.callsFor(c1))
        assertEquals(1, h.api.callsFor(c2))
        assertEquals(YouTubeStatus.Unreachable, h.repository.status(profile).first())
    }

    @Test
    fun failingChannelNotRetriedWithinMaxAge() = runTest {
        val h = harness()
        h.api.failing += c1
        h.repository.refresh(profile)
        h.setNow(start + 10 * MINUTE)
        h.repository.refresh(profile)
        assertEquals(1, h.api.callsFor(c1))
        h.setNow(start + 30 * MINUTE)
        h.repository.refresh(profile)
        assertEquals(2, h.api.callsFor(c1))
    }

    @Test
    fun atMostFourInFlight() = runTest {
        val ids = (1..10).map { "UC" + it.toString().padStart(22, '0') }
        val h = harness(initial = mapOf(profile.value to ids))
        h.api.delayMs = 100
        launch { h.repository.refresh(profile) }
        advanceUntilIdle()
        assertEquals(10, h.api.totalCalls)
        assertEquals(4, h.api.maxInFlight)
    }

    @Test
    fun concurrentRefreshesFetchOnce() = runTest {
        val h = harness()
        h.api.gate = CompletableDeferred()
        launch { h.repository.refresh(profile) }
        launch { h.repository.refresh(profile) }
        runCurrent()
        h.api.gate?.complete(Unit)
        advanceUntilIdle()
        assertEquals(1, h.api.callsFor(c1))
        assertEquals(1, h.api.callsFor(c2))
    }

    @Test
    fun videosNullUntilFirstSuccess() = runTest {
        val h = harness()
        val seen = mutableListOf<List<YouTubeVideo>?>()
        backgroundScope.launch { h.repository.videos(profile).collect { seen += it } }
        runCurrent()
        assertNull(seen.last())
        h.api.failing += listOf(c1, c2)
        h.repository.refresh(profile, 0)
        runCurrent()
        assertNull(seen.last())
        h.api.failing.clear()
        h.api.feeds[c1] = ChannelFeed(ChannelId(c1), "Test Channel One", listOf(FeedVideo("v0000000001", "One", start)))
        h.repository.refresh(profile, 0)
        runCurrent()
        assertEquals(listOf("v0000000001"), seen.last()?.map { it.videoId })
    }

    @Test
    fun videosOnlyFromProfileChannels() = runTest {
        val other = ProfileId("guest")
        val dao = InMemoryYouTubeDao().apply {
            listOf(c1, c2, c3).forEach { seedChannel(channelRow(it, start, title = "T $it")) }
            seedVideo(video("v0000000001", c1))
            seedVideo(video("v0000000002", c2))
            seedVideo(video("v0000000003", c3))
        }
        val h = harness(initial = mapOf(profile.value to listOf(c1), other.value to listOf(c2)), dao = dao)
        val mine = mutableListOf<List<YouTubeVideo>?>()
        val theirs = mutableListOf<List<YouTubeVideo>?>()
        backgroundScope.launch { h.repository.videos(profile).collect { mine += it } }
        backgroundScope.launch { h.repository.videos(other).collect { theirs += it } }
        runCurrent()
        assertEquals(listOf("v0000000001"), mine.last()?.map { it.videoId })
        assertEquals(listOf("v0000000002"), theirs.last()?.map { it.videoId })
        assertEquals("T $c1", mine.last()?.single()?.channelTitle)
        assertEquals(ChannelId(c1), mine.last()?.single()?.channelId)
    }

    @Test
    fun videosNewestFirst() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start))
            seedChannel(channelRow(c2, start))
            seedVideo(video("v0000000002", c1, at = 100))
            seedVideo(video("v0000000001", c2, at = 100))
            seedVideo(video("v0000000003", c2, at = 300))
        }
        val h = harness(dao = dao)
        val seen = mutableListOf<List<YouTubeVideo>?>()
        backgroundScope.launch { h.repository.videos(profile).collect { seen += it } }
        runCurrent()
        assertEquals(listOf("v0000000003", "v0000000001", "v0000000002"), seen.last()?.map { it.videoId })
    }

    @Test
    fun emptyListEmitsEmptyVideos() = runTest {
        val h = harness(initial = emptyMap())
        val seen = mutableListOf<List<YouTubeVideo>?>()
        backgroundScope.launch { h.repository.videos(profile).collect { seen += it } }
        runCurrent()
        assertEquals(emptyList<YouTubeVideo>(), seen.last())
    }

    @Test
    fun addChannelsSkipsDuplicatesAndCapsAt200() = runTest {
        val present = (1..199).map { "UC" + it.toString().padStart(22, '0') }
        val h = harness(initial = mapOf(profile.value to present))
        val fresh = "UC" + "9".repeat(22)
        val extra = "UC" + "8".repeat(22)
        val result = h.repository.addChannels(
            profile,
            listOf(ChannelSeed(ChannelId(fresh), null), ChannelSeed(ChannelId(present[0]), null), ChannelSeed(ChannelId(extra), null)),
        )
        assertEquals(AddResult(1, 1, 1), result)
        assertEquals(present + fresh, h.lists.value[profile.value])
    }

    @Test
    fun addChannelsSeedsTitlesWithoutOverwriting() = runTest {
        val dao = InMemoryYouTubeDao().apply { seedChannel(channelRow(c3, null, title = "Kept")) }
        val h = harness(dao = dao)
        h.repository.addChannels(
            profile,
            listOf(ChannelSeed(ChannelId(c3), "Replaced"), ChannelSeed(ChannelId("UC" + "7".repeat(22)), "Fresh")),
        )
        assertEquals("Fresh", dao.storedChannel("UC" + "7".repeat(22))?.title)
        assertNotNull(dao.storedChannel("UC" + "7".repeat(22)))
        val titles = h.repository.addChannels(profile, listOf(ChannelSeed(ChannelId(c3), "Replaced")))
        assertEquals(AddResult(0, 0, 0).copy(alreadyThere = 1), titles)
        assertEquals("Kept", dao.storedChannel(c3)?.title)
    }

    @Test
    fun addedChannelIsFetched() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1)))
        h.repository.addChannels(profile, listOf(ChannelSeed(ChannelId(c2), "Test Channel Two")))
        runCurrent()
        assertEquals(1, h.api.callsFor(c2))
    }

    @Test
    fun removeChannelPrunesItsVideos() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start))
            seedChannel(channelRow(c2, start))
            seedVideo(video("v0000000001", c1))
            seedVideo(video("v0000000002", c2))
        }
        val h = harness(dao = dao)
        h.repository.removeChannel(profile, ChannelId(c1))
        assertEquals(listOf(c2), h.lists.value[profile.value])
        assertEquals(setOf("v0000000002"), dao.storedVideoIds())
        assertEquals(setOf(c2), dao.storedChannelIds())
    }

    @Test
    fun channelsMissingFromEveryListArePruned() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start))
            seedChannel(channelRow(c2, start))
            seedVideo(video("v0000000001", c1))
            seedVideo(video("v0000000002", c2))
        }
        val h = harness(dao = dao)
        h.lists.value = mapOf(profile.value to listOf(c2))
        h.repository.refresh(profile)
        assertEquals(setOf(c2), dao.storedChannelIds())
        assertEquals(setOf("v0000000002"), dao.storedVideoIds())
    }

    @Test
    fun channelInfoInListOrder() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, 10, success = 5, title = "One", failing = true))
            seedChannel(channelRow(c2, 20, title = "Two"))
        }
        val h = harness(initial = mapOf(profile.value to listOf(c2, c1, c3)), dao = dao)
        val seen = mutableListOf<List<ChannelInfo>>()
        backgroundScope.launch { h.repository.channels(profile).collect { seen += it } }
        runCurrent()
        assertEquals(
            listOf(
                ChannelInfo(ChannelId(c2), "Two", 20, 20, false),
                ChannelInfo(ChannelId(c1), "One", 10, 5, true),
                ChannelInfo(ChannelId(c3), null, null, null, false),
            ),
            seen.last(),
        )
    }

    @Test
    fun refreshRunsOnTheIoDispatcher() = runTest {
        val io = StandardTestDispatcher(testScheduler)
        val h = harness(io = io)
        h.repository.refresh(profile)
        assertEquals(io, h.api.dispatcher)
    }

    @Test
    fun removingTheLastChannelMidRefreshEndsNotSetUp() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1)))
        val gate = CompletableDeferred<Unit>()
        h.api.gate = gate
        val refresh = launch { h.repository.refresh(profile) }
        runCurrent()
        h.lists.value = emptyMap()
        runCurrent()
        gate.complete(Unit)
        refresh.join()
        assertEquals(YouTubeStatus.NotSetUp, h.repository.status(profile).first())
    }

    @Test
    fun removingAChannelMidRefreshWhileTheRestFailEndsUnreachable() = runTest {
        val h = harness()
        h.api.failing += listOf(c1, c2)
        val gate = CompletableDeferred<Unit>()
        h.api.gate = gate
        val refresh = launch { h.repository.refresh(profile) }
        runCurrent()
        h.lists.value = mapOf(profile.value to listOf(c1))
        runCurrent()
        gate.complete(Unit)
        refresh.join()
        assertEquals(YouTubeStatus.Unreachable, h.repository.status(profile).first())
    }

    @Test
    fun unrelatedDaoChangesDoNotReEmitVideos() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start))
            seedVideo(video("v0000000001", c1))
        }
        val h = harness(initial = mapOf(profile.value to listOf(c1)), dao = dao)
        var emissions = 0
        backgroundScope.launch { h.repository.videos(profile).collect { emissions++ } }
        runCurrent()
        val before = emissions
        dao.seedChannel(channelRow(c3, start))
        dao.seedVideo(video("v0000000009", c3))
        runCurrent()
        assertEquals(before, emissions)
    }

    @Test
    fun unrelatedDaoChangesDoNotReEmitChannels() = runTest {
        val dao = InMemoryYouTubeDao().apply { seedChannel(channelRow(c1, start)) }
        val h = harness(initial = mapOf(profile.value to listOf(c1)), dao = dao)
        var emissions = 0
        backgroundScope.launch { h.repository.channels(profile).collect { emissions++ } }
        runCurrent()
        val before = emissions
        dao.seedChannel(channelRow(c3, start))
        runCurrent()
        assertEquals(before, emissions)
    }

    @Test
    fun removingTheOnlyFailingChannelRederivesStatus() = runTest {
        val h = harness()
        h.api.failing += c1
        h.repository.refresh(profile)
        assertEquals(YouTubeStatus.Ready(1), h.repository.status(profile).first())
        h.repository.removeChannel(profile, ChannelId(c1))
        assertEquals(YouTubeStatus.Ready(0), h.repository.status(profile).first())
    }

    @Test
    fun removingTheLastChannelIsNotSetUp() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1)))
        h.repository.refresh(profile)
        h.repository.removeChannel(profile, ChannelId(c1))
        runCurrent()
        assertEquals(YouTubeStatus.NotSetUp, h.repository.status(profile).first())
    }

    @Test
    fun importedChannelsWithoutRowsReturnToLoading() = runTest {
        val h = harness()
        h.api.failing += listOf(c1, c2)
        h.repository.refresh(profile)
        assertEquals(YouTubeStatus.Unreachable, h.repository.status(profile).first())
        h.lists.value = mapOf(profile.value to listOf(c3))
        runCurrent()
        assertEquals(YouTubeStatus.Loading, h.repository.status(profile).first())
    }

    private fun numbered(n: Int) = "UC" + n.toString().padStart(22, '0')

    @Test
    fun accountChannelsJoinTheManualOnesWithoutDuplicates() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1, c2)), account = mapOf(profile.value to listOf(c2, c3)))
        val seen = mutableListOf<List<ChannelInfo>>()
        backgroundScope.launch { h.repository.channels(profile).collect { seen += it } }
        runCurrent()
        assertEquals(listOf(c1, c2, c3), seen.last().map { it.id.value })
        assertEquals(listOf(false, false, true), seen.last().map { it.synced })
        h.repository.refresh(profile, 0)
        assertEquals(1, h.api.callsFor(c3))
    }

    @Test
    fun accountChannelsArePerProfile() = runTest {
        val h = harness(initial = emptyMap(), account = mapOf(second.value to listOf(c3)))
        assertEquals(YouTubeStatus.NotSetUp, h.repository.status(profile).first())
        h.repository.refresh(second, 0)
        assertEquals(1, h.api.callsFor(c3))
        assertEquals(YouTubeStatus.Ready(0), h.repository.status(second).first())
    }

    @Test
    fun mergedListKeepsEveryManualChannelWithinTheCap() = runTest {
        val manual = listOf(c1, c2)
        val synced = (100..399).map(::numbered)
        val h = harness(initial = mapOf(profile.value to manual), account = mapOf(profile.value to synced))
        val ids = h.repository.channels(profile).first().map { it.id.value }
        assertEquals(MAX_CHANNELS, ids.size)
        assertEquals(manual + synced.take(MAX_CHANNELS - 2), ids)
    }

    @Test
    fun replacingAccountChannelsDropsUnsubscribedOnesButKeepsManualOnes() = runTest {
        val dao = InMemoryYouTubeDao().apply {
            seedChannel(channelRow(c1, start))
            seedChannel(channelRow(c3, start))
            seedVideo(video("v0000000001", c1))
            seedVideo(video("v0000000003", c3))
        }
        val h = harness(initial = mapOf(profile.value to listOf(c1)), dao = dao, account = mapOf(profile.value to listOf(c1, c3)))
        h.repository.replaceAccountChannels(profile, listOf(ChannelSeed(ChannelId(c2), "Two")))
        runCurrent()
        assertEquals(listOf(c2), h.accountLists.value[profile.value])
        assertEquals(listOf(c1), h.lists.value[profile.value])
        assertEquals(listOf(c1, c2), h.repository.channels(profile).first().map { it.id.value })
        assertEquals(setOf("v0000000001"), dao.storedVideoIds())
        assertEquals("Two", dao.storedChannel(c2)?.title)
        assertEquals(1, h.api.callsFor(c2))
    }

    @Test
    fun replacingAccountChannelsCapsAt200() = runTest {
        val h = harness(initial = emptyMap())
        h.repository.replaceAccountChannels(profile, (1..250).map { ChannelSeed(ChannelId(numbered(it)), null) })
        assertEquals(MAX_CHANNELS, h.accountLists.value[profile.value]?.size)
    }

    @Test
    fun removingAManualChannelThatIsAlsoSyncedKeepsIt() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1)), account = mapOf(profile.value to listOf(c1)))
        h.repository.removeChannel(profile, ChannelId(c1))
        val info = h.repository.channels(profile).first().single()
        assertEquals(c1, info.id.value)
        assertTrue(info.synced)
    }

    @Test
    fun emptyAccountListLeavesOnlyManualChannels() = runTest {
        val h = harness(initial = mapOf(profile.value to listOf(c1)), account = mapOf(profile.value to listOf(c2)))
        h.repository.replaceAccountChannels(profile, emptyList())
        assertEquals(listOf(c1), h.repository.channels(profile).first().map { it.id.value })
        assertNull(h.accountLists.value[profile.value])
    }

    @Test
    fun syncedListKeepsOnlyWhatFitsBesideTheManualChannels() = runTest {
        val manual = (1..50).map(::numbered)
        val h = harness(initial = mapOf(profile.value to manual))
        val seeds = (41..300).map { ChannelSeed(ChannelId(numbered(it)), null) }
        h.repository.replaceAccountChannels(profile, seeds)
        val synced = h.accountLists.value.getValue(profile.value)
        assertEquals((41..200).map(::numbered), synced)
        val shown = h.repository.channels(profile).first().map { it.id.value }.toSet()
        assertTrue(shown.containsAll(synced))
    }
}
