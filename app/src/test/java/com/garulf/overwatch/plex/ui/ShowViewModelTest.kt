package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.profile.ProfileId
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ShowViewModelTest {
    private val profile = ProfileId("owner")
    private val defaults = FakePlayDefaults()
    private val started = mutableListOf<String>()
    private val recorded = mutableListOf<String>()
    private val builtInEnabled = MutableStateFlow(false)
    private val internalStarts = mutableListOf<Pair<String, PlayOption>>()
    private val shuffles = mutableListOf<List<Long>>()
    private var pendingSync: CompletableDeferred<Unit>? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val handoff = PlexHandoff(
        starter = { uri, _ -> started += uri; true },
        recorder = { _, key, _ -> recorded += key },
        machineId = { "0123456789abcdef0123456789abcdef01234567" },
        clock = { Instant.EPOCH },
        builtIn = builtInEnabled,
        startBuiltIn = { item, option, _, _ ->
            internalStarts += item.ratingKey to option
            true
        },
        awaitPlaybackSync = { pendingSync?.await() },
        startShuffle = { episodes, _, _ ->
            shuffles += episodes.toList()
            true
        },
    )

    private val seasons = listOf(seasonItem("11", 1), seasonItem("12", 2), seasonItem("13", 3))
    private val seasonOneEpisodes = listOf(
        episodeItem("21", 1, 1, viewCount = 1),
        episodeItem("22", 1, 2),
    )
    private val seasonThreeEpisodes = listOf(
        episodeItem("39", 3, 3, viewCount = 1),
        episodeItem("40", 3, 4, viewOffsetMs = 28 * 60_000L),
    )

    private fun library(onDeck: com.garulf.overwatch.plex.PlexItem? = seasonThreeEpisodes[1]) =
        FakePlexLibrary(showItem()).apply {
            childItems.value = mapOf("5" to seasons, "11" to seasonOneEpisodes, "13" to seasonThreeEpisodes)
            onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem()).copy(onDeck = onDeck)) }
        }

    private fun TestScope.viewModel(library: FakePlexLibrary): ShowViewModel {
        val viewModel = ShowViewModel("5", profile, library, defaults, handoff, FULL_CAPS)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        return viewModel
    }

    @Test
    fun initialSeasonIsNextUpsSeason() = runTest {
        val library = library()
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals("13", viewModel.state.value.currentSeason)
        assertEquals(seasons, viewModel.state.value.seasons)
        assertEquals(true, library.itemRefreshes.contains("5" to true))
        assertEquals(true, library.childRefreshes.contains("13" to CHILDREN_OPEN_MAX_AGE_MS))
    }

    @Test
    fun showsTheClearLogoOfTheShow() = runTest {
        val library = library().apply {
            onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem()).copy(clearLogo = "/library/metadata/5/clearLogo/1")) }
        }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals("/library/metadata/5/clearLogo/1", viewModel.state.value.clearLogo)
    }

    @Test
    fun withoutNextUpTheFirstSeasonIsShown() = runTest {
        val viewModel = viewModel(library(onDeck = null))
        advanceUntilIdle()
        assertEquals("11", viewModel.state.value.currentSeason)
        assertEquals("22", viewModel.state.value.nextUp?.ratingKey)
    }

    @Test
    fun noServerSuggestionRequestsOnlyTheUnfinishedSeasonEvenBeforeEpisodesAreCached() = runTest {
        val library = library(onDeck = null)
        val one = seasons[0].copy(leafCount = 2, viewedLeafCount = 2)
        val two = seasons[1].copy(leafCount = 3, viewedLeafCount = 1)
        library.childItems.value = mapOf("5" to listOf(one, two, seasons[2]))
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals(listOf("5", "12"), library.childRefreshes.map { it.first })
        assertEquals("12", viewModel.state.value.currentSeason)
        assertNull(viewModel.state.value.nextUp)

        val rewatch = episodeItem("32", 2, 2, viewCount = 1, viewOffsetMs = 20_000)
        val episodes = listOf(episodeItem("31", 2, 1), rewatch, episodeItem("33", 2, 3))
        library.childItems.value += "12" to episodes
        advanceUntilIdle()
        assertEquals(rewatch, viewModel.state.value.nextUp)
        assertEquals("Resume S2 E2", viewModel.state.value.model?.label)
    }

    @Test
    fun continueWatchingOverridesTheFallbackSeasonWithoutFetchingBoth() = runTest {
        val library = library(onDeck = null)
        val continuing = seasonThreeEpisodes.last()
        library.continueItems.value = listOf(continuing)
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals(listOf("5", "13"), library.childRefreshes.map { it.first })
        assertEquals("13", viewModel.state.value.currentSeason)
        assertEquals(continuing, viewModel.state.value.nextUp)
    }

    @Test
    fun finishingASeasonMovesThePlayButtonAndCurrentSeasonOn() = runTest {
        val library = library(onDeck = null)
        val viewModel = viewModel(library)
        advanceUntilIdle()
        library.childRefreshes.clear()

        val finished = seasons[0].copy(leafCount = 2, viewedLeafCount = 2)
        val next = episodeItem("31", 2, 1)
        library.childItems.value += mapOf("5" to listOf(finished, seasons[1], seasons[2]), "12" to listOf(next))
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(true, library.childRefreshes.map { it.first }.containsAll(listOf("5", "12")))
        assertEquals("12", viewModel.state.value.currentSeason)
        assertEquals(next, viewModel.state.value.nextUp)
    }

    @Test
    fun shuffleQueuesEveryRegularEpisodeInTheBuiltInPlayerAndRecordsTheShow() = runTest {
        builtInEnabled.value = true
        val library = library().apply {
            childItems.value += mapOf(
                "5" to listOf(seasonItem("10", 0)) + seasons,
                "10" to listOf(episodeItem("30", 0, 1, seasonKey = "10")),
                "12" to listOf(episodeItem("31", 2, 1)),
            )
        }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.shuffle()
        advanceUntilIdle()
        assertEquals(1, shuffles.size)
        assertEquals(setOf(21L, 22L, 31L, 39L, 40L), shuffles.single().toSet())
        assertEquals(5, shuffles.single().size)
        assertEquals(listOf("plex:5"), recorded)
        assertEquals(false, viewModel.state.value.shuffling)
    }

    @Test
    fun shuffleWithThePlexAppPlaysOneRandomEpisodeFromTheStart() = runTest {
        val viewModel = viewModel(library())
        advanceUntilIdle()
        viewModel.shuffle()
        advanceUntilIdle()
        assertEquals(emptyList<List<Long>>(), shuffles)
        assertEquals(1, started.size)
        assertEquals(true, recorded.first() in setOf("plex:21", "plex:22", "plex:39", "plex:40"))
    }

    @Test
    fun shuffleWithoutEpisodesSaysSo() = runTest {
        builtInEnabled.value = true
        val library = library().apply {
            childItems.value = mapOf("5" to seasons) + seasons.associate { it.ratingKey to emptyList() }
        }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.shuffle()
        runCurrent()
        assertEquals(emptyList<List<Long>>(), shuffles)
        assertEquals(NOTHING_TO_SHUFFLE_MESSAGE, viewModel.state.value.message)
    }

    @Test
    fun shuffleWhenNoSeasonsEpisodesLoadSaysPlexIsUnreachable() = runTest {
        builtInEnabled.value = true
        val library = library().apply { childItems.value = mapOf("5" to seasons) }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.shuffle()
        runCurrent()
        assertEquals(emptyList<List<Long>>(), shuffles)
        assertEquals(PLEX_UNREACHABLE_MESSAGE, viewModel.state.value.message)
    }

    @Test
    fun splitButtonActsOnNextUp() = runTest {
        val viewModel = viewModel(library())
        advanceUntilIdle()
        assertEquals("Resume S3 E4", viewModel.state.value.model?.label)
        viewModel.play()
        advanceUntilIdle()
        assertEquals(listOf("plex:40", "plex:5"), recorded)
    }

    @Test
    fun builtInPlaysNextUpAndWaitsForProgressBeforeChoosingTheFollowingEpisode() = runTest {
        builtInEnabled.value = true
        val library = library()
        val viewModel = viewModel(library)
        viewModel.onResume()
        advanceUntilIdle()
        assertEquals("Resume S3 E4", viewModel.state.value.model?.label)
        assertEquals("in Overwatch", viewModel.state.value.model?.how)
        viewModel.pick(PlayOption.PLEX_APP)
        advanceUntilIdle()
        assertEquals(1, started.size)
        assertEquals(0, defaults.stored.value.size)
        viewModel.play()
        advanceUntilIdle()
        assertEquals(listOf("40" to PlayOption.RESUME), internalStarts)

        val sync = CompletableDeferred<Unit>()
        pendingSync = sync
        val next = episodeItem("41", 3, 5)
        library.onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem()).copy(onDeck = next)) }
        viewModel.onResume()
        advanceUntilIdle()
        assertEquals(1, library.itemRefreshes.size)
        sync.complete(Unit)
        advanceUntilIdle()
        assertEquals("Play S3 E5", viewModel.state.value.model?.label)
        assertEquals(next, viewModel.state.value.nextUp)
        assertEquals(0L, library.continueRefreshes.last())
        assertEquals("13" to 0L, library.childRefreshes.last())
    }

    @Test
    fun pickStoresTheDefaultUnderTheShow() = runTest {
        val viewModel = viewModel(library())
        advanceUntilIdle()
        viewModel.pick(PlayOption.PLEX_APP)
        advanceUntilIdle()
        assertEquals(mapOf((profile.value to "plex:5") to PlayOption.PLEX_APP), defaults.stored.value)
    }

    @Test
    fun markWatchedActsOnTheNextUpEpisode() = runTest {
        val library = library()
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.runAction(PlayAction.MARK_WATCHED)
        advanceUntilIdle()
        assertEquals(listOf("40" to true), library.watchedCalls)
    }

    @Test
    fun missingShowHidesPlayAndKeepsTheMessage() = runTest {
        val library = library().apply { onRefreshItem = { ItemRefresh.NotFound } }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertNull(viewModel.state.value.model)
        assertEquals("This title is no longer on your Plex server.", viewModel.state.value.message)
    }

    @Test
    fun unreachableWithNothingCachedShowsAMessage() = runTest {
        val viewModel = viewModel(FakePlexLibrary())
        advanceUntilIdle()
        assertEquals("Couldn't reach your Plex server.", viewModel.state.value.message)
    }

    @Test
    fun refreshRunsAgainOnDemand() = runTest {
        val library = library()
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(2, library.itemRefreshes.count { it == "5" to true })
    }

    @Test
    fun specialsAreSkippedForTheFallbackNextUp() = runTest {
        val library = FakePlexLibrary(showItem()).apply {
            childItems.value = mapOf(
                "5" to listOf(seasonItem("10", 0)) + seasons,
                "10" to listOf(episodeItem("30", 0, 1, seasonKey = "10")),
                "11" to seasonOneEpisodes,
            )
            onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem())) }
        }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals("11", viewModel.state.value.currentSeason)
        assertEquals("22", viewModel.state.value.nextUp?.ratingKey)
    }

    @Test
    fun resumeRefreshesExceptTheFirst() = runTest {
        val library = library()
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.onResume()
        advanceUntilIdle()
        assertEquals(1, library.itemRefreshes.count { it == "5" to true })
        viewModel.onResume()
        advanceUntilIdle()
        assertEquals(2, library.itemRefreshes.count { it == "5" to true })
    }

    @Test
    fun anOlderInFlightRequestCannotReplaceNextUpAfterReturning() = runTest {
        val stale = CompletableDeferred<ItemRefresh>()
        val library = library().apply { onRefreshItem = { stale.await() } }
        val viewModel = viewModel(library)
        viewModel.onResume()
        advanceUntilIdle()

        val next = episodeItem("41", 3, 5)
        library.onRefreshItem = { ItemRefresh.Ok(plexDetail(showItem()).copy(onDeck = next)) }
        viewModel.onResume()
        advanceUntilIdle()
        stale.complete(ItemRefresh.Ok(plexDetail(showItem()).copy(onDeck = seasonThreeEpisodes.last())))
        advanceUntilIdle()
        assertEquals(next, viewModel.state.value.nextUp)
    }

    @Test
    fun missingShowIsFlagged() = runTest {
        val viewModel = viewModel(library().apply { onRefreshItem = { ItemRefresh.NotFound } })
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value.notFound)
    }
}
