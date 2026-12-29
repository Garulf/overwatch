package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest {
    private val profile = ProfileId("owner")

    @Before
    fun setUp() {
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun TestScope.viewModel(
        library: FakePlexLibrary,
        kind: PlexKind = PlexKind.MOVIE,
        profileName: Flow<String> = flowOf(""),
    ): LibraryViewModel {
        val viewModel = LibraryViewModel(kind, profile, library, UnconfinedTestDispatcher(testScheduler), profileName)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect {} }
        return viewModel
    }

    @Test
    fun signedOutState() = runTest {
        val library = FakePlexLibrary().apply { status.value = PlexStatus.SignedOut }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertNull(viewModel.state.value.items)
        assertEquals(PlexStatus.SignedOut, viewModel.state.value.status)
    }

    @Test
    fun notLinkedState() = runTest {
        val library = FakePlexLibrary().apply { status.value = PlexStatus.NotLinked }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        assertNull(viewModel.state.value.items)
        assertEquals(PlexStatus.NotLinked, viewModel.state.value.status)
    }

    @Test
    fun notLinkedStateNamesTheProfileFromTheFirstState() = runTest {
        val library = FakePlexLibrary().apply { status.value = PlexStatus.NotLinked }
        val viewModel = viewModel(library, profileName = flowOf("Test Kid"))
        val first = withTimeout(5_000) { viewModel.state.first { it.status == PlexStatus.NotLinked } }
        assertEquals("Test Kid", first.profileName)
    }

    @Test
    fun renamedProfileReachesAnOpenLibrary() = runTest {
        val library = FakePlexLibrary().apply { status.value = PlexStatus.NotLinked }
        val name = MutableStateFlow("Test Kid")
        val viewModel = viewModel(library, profileName = name)
        withTimeout(5_000) { viewModel.state.first { it.profileName == "Test Kid" } }
        name.value = "Test Teen"
        val renamed = withTimeout(5_000) { viewModel.state.first { it.profileName == "Test Teen" } }
        assertEquals(PlexStatus.NotLinked, renamed.status)
    }

    @Test
    fun unreachableKeepsItems() = runTest {
        val cached = plexItem(ratingKey = "1")
        val library = FakePlexLibrary().apply { libraryItems.value = listOf(cached) }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        library.status.value = PlexStatus.Unreachable
        advanceUntilIdle()
        assertEquals(listOf(cached), viewModel.state.value.items)
        assertEquals(PlexStatus.Unreachable, viewModel.state.value.status)
    }

    @Test
    fun openRefreshesWithFifteenMinutes() = runTest {
        val library = FakePlexLibrary()
        viewModel(library)
        advanceUntilIdle()
        assertEquals(listOf(900_000L), library.libraryRefreshAges)
    }

    @Test
    fun setSortReordersItems() = runTest {
        val library = FakePlexLibrary().apply {
            libraryItems.value = listOf(
                plexItem(ratingKey = "b").copy(title = "Bravo"),
                plexItem(ratingKey = "a").copy(title = "Alpha"),
            )
        }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.setSort(LibrarySort.A_TO_Z)
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), viewModel.state.value.items?.map { it.ratingKey })
    }

    @Test
    fun aNewSortIsNeverPublishedWithTheOldOrder() = runTest {
        val library = FakePlexLibrary().apply {
            libraryItems.value = listOf(
                plexItem(ratingKey = "b").copy(title = "Bravo"),
                plexItem(ratingKey = "a").copy(title = "Alpha"),
            )
        }
        val viewModel = LibraryViewModel(PlexKind.MOVIE, profile, library, StandardTestDispatcher(testScheduler))
        val seen = mutableListOf<LibraryUiState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.state.collect { seen += it } }
        advanceUntilIdle()
        viewModel.setSort(LibrarySort.A_TO_Z)
        advanceUntilIdle()
        val withNewSort = seen.filter { it.sort == LibrarySort.A_TO_Z }
        assertEquals(listOf(listOf("a", "b")), withNewSort.map { state -> state.items?.map { it.ratingKey } })
    }

    @Test
    fun continueItemsMatchKind() = runTest {
        val film = plexItem(ratingKey = "f")
        val episode = plexItem(ratingKey = "e", kind = PlexKind.EPISODE)
        val library = FakePlexLibrary().apply { continueItems.value = listOf(film, episode) }
        val viewModel = viewModel(library, PlexKind.SHOW)
        advanceUntilIdle()
        assertEquals(listOf(episode), viewModel.state.value.continueItems)
    }

    @Test
    fun totalCountIgnoresTheUnwatchedFilter() = runTest {
        val library = FakePlexLibrary().apply {
            libraryItems.value = listOf(plexItem(ratingKey = "a"), plexItem(ratingKey = "b", viewCount = 1))
        }
        val viewModel = viewModel(library)
        advanceUntilIdle()
        viewModel.setSort(LibrarySort.UNWATCHED)
        advanceUntilIdle()
        assertEquals(1, viewModel.state.value.items?.size)
        assertEquals(2, viewModel.state.value.total)
    }

    @Test
    fun totalIsNullWhileLoading() = runTest {
        val viewModel = viewModel(FakePlexLibrary())
        advanceUntilIdle()
        assertNull(viewModel.state.value.total)
    }

    @Test
    fun continueRefreshDoesNotWaitForLibraryPaging() = runTest {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val library = FakePlexLibrary().apply { onRefreshLibraries = { gate.await() } }
        viewModel(library)
        advanceUntilIdle()
        assertEquals(1, library.continueRefreshes.size)
        gate.complete(Unit)
    }

    @Test
    fun aTitlesDetailsAreFetchedOnce() = runTest {
        val item = plexItem("7")
        val detail = PlexDetail(item, partId = null, streams = emptyList(), versionCount = 1, onDeck = null)
        val library = FakePlexLibrary().apply { onRefreshItem = { ItemRefresh.Ok(detail) } }
        val viewModel = viewModel(library)
        assertNull(viewModel.knownDetail(item))
        assertEquals(detail, viewModel.detail(item))
        assertEquals(detail, viewModel.detail(item))
        assertEquals(listOf("7" to false), library.itemRefreshes)
        assertEquals(detail, viewModel.knownDetail(item))
    }

    @Test
    fun aFailedLookupIsTriedAgain() = runTest {
        val library = FakePlexLibrary()
        val viewModel = viewModel(library)
        assertNull(viewModel.detail(plexItem("7")))
        assertNull(viewModel.detail(plexItem("7")))
        assertEquals(2, library.itemRefreshes.size)
    }
}
