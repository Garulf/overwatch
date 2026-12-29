package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.profile.ProfileId
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeasonViewModelTest {
    private val profile = ProfileId("owner")
    private val builtInEnabled = MutableStateFlow(true)
    private val internalStarts = mutableListOf<Pair<String, PlayOption>>()

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val handoff = PlexHandoff(
        starter = { _, _ -> true },
        recorder = { _, _, _ -> },
        machineId = { "machine" },
        clock = { Instant.EPOCH },
        builtIn = builtInEnabled,
        startBuiltIn = { item, option, _, _ ->
            internalStarts += item.ratingKey to option
            true
        },
    )

    private val season = seasonItem("12", 2).copy(parentTitle = "Severance")
    private val episodes = listOf(
        episodeItem("31", 2, 1, viewCount = 1),
        episodeItem("32", 2, 2),
        episodeItem("33", 2, 3),
    )

    private fun library() = FakePlexLibrary(season, showItem()).apply {
        childItems.value = mapOf("12" to episodes)
        onRefreshItem = { key ->
            when (key) {
                "12" -> ItemRefresh.Ok(plexDetail(season))
                "5" -> ItemRefresh.Ok(plexDetail(showItem()).copy(clearLogo = "/logo/5"))
                else -> ItemRefresh.NotFound
            }
        }
    }

    private fun TestScope.viewModel(library: FakePlexLibrary): SeasonViewModel {
        val viewModel = SeasonViewModel("12", profile, library, FakePlayDefaults(), handoff, FULL_CAPS)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        return viewModel
    }

    @Test
    fun opensWithTheSeasonsEpisodesAndTheShowsLogo() = runTest {
        val library = library()
        val viewModel = viewModel(library)
        advanceUntilIdle()
        val state = viewModel.state.value
        assertEquals(season, state.season)
        assertEquals(episodes, state.episodes)
        assertEquals("/logo/5", state.clearLogo)
        assertEquals(true, library.childRefreshes.contains("12" to CHILDREN_OPEN_MAX_AGE_MS))
    }

    @Test
    fun playStartsTheFirstUnwatchedEpisodeOfTheSeason() = runTest {
        val viewModel = viewModel(library())
        advanceUntilIdle()
        assertEquals("32", viewModel.state.value.nextUp?.ratingKey)
        assertEquals("Play S2 E2", viewModel.state.value.model?.label)
        viewModel.play()
        advanceUntilIdle()
        assertEquals(listOf("32" to PlayOption.RESUME), internalStarts)
    }

    @Test
    fun anEpisodeBeingWatchedInThisSeasonComesFirst() = runTest {
        val library = library().apply {
            continueItems.value = listOf(
                episodeItem("41", 3, 1, viewOffsetMs = 60_000),
                episodeItem("33", 2, 3, viewOffsetMs = 60_000),
            )
        }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals("33", viewModel.state.value.nextUp?.ratingKey)
    }

    @Test
    fun episodesThatNeverLoadSayPlexIsUnreachable() = runTest {
        val library = library().apply { childItems.value = emptyMap() }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals(season, viewModel.state.value.season)
        assertEquals(null, viewModel.state.value.episodes)
        assertEquals(PLEX_UNREACHABLE_MESSAGE, viewModel.state.value.message)
    }

    @Test
    fun anEmptySeasonShowsNoError() = runTest {
        val library = library().apply { childItems.value = mapOf("12" to emptyList()) }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals(emptyList<PlexItem>(), viewModel.state.value.episodes)
        assertEquals(null, viewModel.state.value.message)
    }

    @Test
    fun aMissingSeasonSaysSo() = runTest {
        val library = library().apply { onRefreshItem = { ItemRefresh.NotFound } }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertEquals(true, viewModel.state.value.notFound)
        assertEquals(TITLE_GONE_MESSAGE, viewModel.state.value.message)
        assertEquals(null, viewModel.state.value.model)
    }
}
