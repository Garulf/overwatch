package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlayRow
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.plex.play.startedItem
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DetailsViewModelTest {
    private val profile = ProfileId("owner")
    private val machine = "0123456789abcdef0123456789abcdef01234567"
    private val defaults = FakePlayDefaults()
    private val started = mutableListOf<String>()
    private val builtInEnabled = MutableStateFlow(false)
    private val internalStarts = mutableListOf<Pair<String, PlayOption>>()
    private var pendingSync: CompletableDeferred<Unit>? = null
    private var plexInstalled = true

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private val handoff = PlexHandoff(
        starter = { uri, _ -> started += uri; plexInstalled },
        recorder = { _, _, _ -> },
        machineId = { machine },
        clock = { Instant.EPOCH },
        builtIn = builtInEnabled,
        startBuiltIn = { item, option, _, _ ->
            internalStarts += item.ratingKey to option
            true
        },
        awaitPlaybackSync = { pendingSync?.await() },
    )

    private fun TestScope.viewModel(library: FakePlexLibrary, ratingKey: String): DetailsViewModel {
        val viewModel = DetailsViewModel(ratingKey, profile, library, defaults, handoff, FULL_CAPS)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        return viewModel
    }

    private fun episode() = plexItem(ratingKey = "9", kind = PlexKind.EPISODE, grandparentRatingKey = "5")

    @Test
    fun cachedItemShownBeforeRefresh() = runTest {
        val cached = startedItem()
        val answer = CompletableDeferred<ItemRefresh>()
        val library = FakePlexLibrary(cached).apply { onRefreshItem = { answer.await() } }
        val viewModel = viewModel(library, cached.ratingKey)
        advanceUntilIdle()
        assertEquals(cached, viewModel.state.value.item)
        assertEquals("Resume", viewModel.state.value.model?.label)
        assertNull(viewModel.state.value.detail)
        answer.complete(ItemRefresh.Ok(plexDetail(cached)))
        advanceUntilIdle()
        assertEquals(plexDetail(cached), viewModel.state.value.detail)
    }

    @Test
    fun missingItemShowsMessage() = runTest {
        val library = FakePlexLibrary(plexItem()).apply { onRefreshItem = { ItemRefresh.NotFound } }
        val viewModel = viewModel(library, "7")
        runCurrent()
        assertTrue(viewModel.state.value.notFound)
        assertEquals("This title is no longer on your Plex server.", viewModel.state.value.message)
    }

    @Test
    fun pickPersistsDefault() = runTest {
        val library = FakePlexLibrary(episode())
        val viewModel = viewModel(library, "9")
        advanceUntilIdle()
        viewModel.pick(PlayOption.FROM_START)
        advanceUntilIdle()
        assertEquals(mapOf((profile.value to "plex:5") to PlayOption.FROM_START), defaults.stored.value)
        assertEquals(listOf("plex://libraries/$machine/unmatched/tv/%2Flibrary%2Fmetadata%2F5"), started)
    }

    @Test
    fun playUsesDefault() = runTest {
        defaults.set(profile.value, "plex:7", PlayOption.PLEX_APP)
        val viewModel = viewModel(FakePlexLibrary(startedItem()), "7")
        advanceUntilIdle()
        assertEquals(PlayOption.PLEX_APP, viewModel.state.value.model?.default)
        viewModel.play()
        advanceUntilIdle()
        assertEquals(1, started.size)
        assertEquals(mapOf((profile.value to "plex:7") to PlayOption.PLEX_APP), defaults.stored.value)
    }

    @Test
    fun switchingPlayersIsLiveAndBuiltInChoicesApplyToOnePlayOnly() = runTest {
        defaults.set(profile.value, "plex:7", PlayOption.PLEX_APP)
        val viewModel = viewModel(FakePlexLibrary(startedItem()), "7")
        runCurrent()
        assertEquals(PlayOption.PLEX_APP, viewModel.state.value.model?.default)

        builtInEnabled.value = true
        runCurrent()
        assertEquals("in Overwatch", viewModel.state.value.model?.how)
        viewModel.pick(PlayOption.FROM_START)
        runCurrent()
        viewModel.pick(PlayOption.PLEX_APP)
        runCurrent()
        viewModel.play()
        runCurrent()
        assertEquals(listOf("7" to PlayOption.FROM_START, "7" to PlayOption.RESUME), internalStarts)
        assertEquals(1, started.size)
        assertEquals(PlayOption.RESUME, viewModel.state.value.model?.default)

        builtInEnabled.value = false
        runCurrent()
        assertEquals(PlayOption.PLEX_APP, viewModel.state.value.model?.default)
        assertEquals("in the Plex app", viewModel.state.value.model?.how)
    }

    @Test
    fun returningWaitsForTheLastTimelineUpdateThenReloadsTheEpisodeAndItsSeason() = runTest {
        val ep = episode().copy(parentRatingKey = "11")
        val library = FakePlexLibrary(ep).apply { onRefreshItem = { ItemRefresh.Ok(plexDetail(ep)) } }
        val viewModel = viewModel(library, ep.ratingKey)
        viewModel.onResume()
        runCurrent()
        val sync = CompletableDeferred<Unit>()
        pendingSync = sync
        viewModel.onResume()
        runCurrent()
        assertEquals(1, library.itemRefreshes.size)
        assertTrue(library.continueRefreshes.isEmpty())
        assertEquals(listOf("11" to CHILDREN_OPEN_MAX_AGE_MS), library.childRefreshes)

        sync.complete(Unit)
        runCurrent()
        assertEquals(2, library.itemRefreshes.size)
        assertEquals(listOf(0L), library.continueRefreshes)
        assertEquals("11" to 0L, library.childRefreshes.last())
    }

    @Test
    fun plexMissingShowsMessage() = runTest {
        plexInstalled = false
        val viewModel = viewModel(FakePlexLibrary(plexItem()), "7")
        runCurrent()
        viewModel.play()
        runCurrent()
        assertEquals("Plex isn't installed on this TV.", viewModel.state.value.message)
    }

    @Test
    fun markWatchedFlipsRow() = runTest {
        val library = FakePlexLibrary(plexItem())
        val viewModel = viewModel(library, "7")
        advanceUntilIdle()
        fun actions() = viewModel.state.value.model!!.rows.filterIsInstance<PlayRow.Action>().map { it.action }
        assertEquals(listOf(PlayAction.MARK_WATCHED), actions())
        viewModel.runAction(PlayAction.MARK_WATCHED)
        advanceUntilIdle()
        assertEquals(listOf("7" to true), library.watchedCalls)
        assertEquals(listOf(PlayAction.MARK_UNWATCHED), actions())
    }

    @Test
    fun failedMarkWatchedLeavesRowAndSaysSo() = runTest {
        val library = FakePlexLibrary(plexItem()).apply { watchedAnswer = false }
        val viewModel = viewModel(library, "7")
        runCurrent()
        viewModel.runAction(PlayAction.MARK_WATCHED)
        runCurrent()
        assertFalse(viewModel.state.value.message == null)
    }

    @Test
    fun chooseStreamsSendsSelectionAndRefreshes() = runTest {
        val item = plexItem()
        var refreshes = 0
        val library = FakePlexLibrary(item).apply {
            onRefreshItem = { refreshes++; ItemRefresh.Ok(plexDetail(item)) }
        }
        val viewModel = viewModel(library, "7")
        advanceUntilIdle()
        viewModel.chooseStreams(audio = 11, subtitle = null)
        advanceUntilIdle()
        assertEquals(listOf(Triple(1L, 11L, null)), library.streamCalls)
        assertEquals(2, refreshes)
    }

    @Test
    fun notFoundHidesPlayAndKeepsTheMessage() = runTest {
        val library = FakePlexLibrary(plexItem()).apply { onRefreshItem = { ItemRefresh.NotFound } }
        val viewModel = viewModel(library, "7")
        advanceUntilIdle()
        assertNull(viewModel.state.value.model)
        assertEquals("This title is no longer on your Plex server.", viewModel.state.value.message)
    }

    @Test
    fun everyNewViewModelRefreshes() = runTest {
        var refreshes = 0
        val library = FakePlexLibrary(plexItem()).apply { onRefreshItem = { refreshes++; ItemRefresh.Failed } }
        viewModel(library, "7")
        viewModel(library, "7")
        advanceUntilIdle()
        assertEquals(2, refreshes)
    }

    @Test
    fun refreshCanBeRepeated() = runTest {
        var refreshes = 0
        val library = FakePlexLibrary(plexItem()).apply { onRefreshItem = { refreshes++; ItemRefresh.Failed } }
        val viewModel = viewModel(library, "7")
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(2, refreshes)
    }

    @Test
    fun failedRefreshOfUncachedItemShowsAMessage() = runTest {
        val viewModel = viewModel(FakePlexLibrary(), "7")
        advanceUntilIdle()
        assertEquals("Couldn't reach your Plex server.", viewModel.state.value.message)
    }

    @Test
    fun noServerShowsTheServerMessageNotTheInstallMessage() = runTest {
        val noServer = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { null }, { Instant.EPOCH })
        val viewModel = DetailsViewModel("7", profile, FakePlexLibrary(plexItem()), defaults, noServer, FULL_CAPS)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        advanceUntilIdle()
        viewModel.play()
        runCurrent()
        assertEquals("Couldn't reach your Plex server.", viewModel.state.value.message)
    }
    private val richDetail = com.garulf.overwatch.plex.PlexRichDetail(
        tagline = "Tag",
        cast = listOf(com.garulf.overwatch.plex.PlexPerson("1", "Amy Adams", "Louise", null)),
    )

    @Test
    fun cachedRichDetailsShowBeforeTheRefresh() = runTest {
        val answer = CompletableDeferred<ItemRefresh>()
        val library = FakePlexLibrary(plexItem()).apply {
            richDetails = mapOf("7" to richDetail)
            onRefreshItem = { answer.await() }
        }
        val viewModel = viewModel(library, "7")
        advanceUntilIdle()
        assertEquals(richDetail, viewModel.state.value.rich)
        assertEquals(listOf("Cast & crew"), viewModel.state.value.sections.map { it.title })
    }

    @Test
    fun relatedRowsLoadAfterTheDetailsLand() = runTest {
        val answer = CompletableDeferred<ItemRefresh>()
        val related = listOf(com.garulf.overwatch.plex.RelatedRow("More like this", listOf(plexItem("8"))))
        val library = FakePlexLibrary(plexItem()).apply {
            relatedRows = related
            onRefreshItem = { answer.await() }
        }
        val viewModel = viewModel(library, "7")
        advanceUntilIdle()
        assertTrue(library.relatedCalls.isEmpty())
        answer.complete(ItemRefresh.Ok(plexDetail(plexItem()).copy(rich = richDetail)))
        advanceUntilIdle()
        assertEquals(listOf("7"), library.relatedCalls)
        assertEquals(listOf("Cast & crew", "More like this"), viewModel.state.value.sections.map { it.title })
        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(listOf("7"), library.relatedCalls)
    }

    @Test
    fun episodesShowTheirSeasonAndSkipRelatedHubs() = runTest {
        val ep = episode().copy(parentRatingKey = "11", parentIndex = 2)
        val other = plexItem(ratingKey = "10", kind = PlexKind.EPISODE)
        val library = FakePlexLibrary(ep).apply {
            childItems.value = mapOf("11" to listOf(other, ep))
            richDetails = mapOf("5" to richDetail)
            onRefreshItem = { ItemRefresh.Ok(plexDetail(ep)) }
        }
        val viewModel = viewModel(library, "9")
        advanceUntilIdle()
        assertTrue(library.relatedCalls.isEmpty())
        assertEquals(listOf("More from Season 2", "Cast"), viewModel.state.value.sections.map { it.title })
        assertTrue(library.childRefreshes.any { it.first == "11" })
    }
}
