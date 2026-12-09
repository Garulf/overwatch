package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.settings.GeoLocation
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaceSearchTest {
    private val chicago = GeoLocation("Chicago", "Illinois", "United States", 41.88, -87.63)
    private val states = mutableListOf<PlaceSearchState>()
    private val searched = mutableListOf<String>()

    private suspend fun run(query: String, search: suspend (String) -> List<GeoLocation>) =
        searchPlacesAfterDebounce(query, search) { states += it }

    private val okSearch: suspend (String) -> List<GeoLocation> = { searched += it; listOf(chicago) }

    @Test
    fun searchesAfterTheDebounceAndTrimsTheQuery() = runTest {
        val job = launch { run("  Chi ", okSearch) }
        runCurrent()
        assertEquals(listOf<PlaceSearchState>(PlaceSearchState.Searching), states)
        advanceTimeBy(500)
        job.join()
        assertEquals(PlaceSearchState.Found(listOf(chicago)), states.last())
        assertEquals(listOf("Chi"), searched)
    }

    @Test
    fun staleQueryIsCancelledBeforeItSearches() = runTest {
        val stale = launch { run("Chi", okSearch) }
        advanceTimeBy(200)
        stale.cancel()
        val fresh = launch { run("Chic", okSearch) }
        advanceTimeBy(1_000)
        fresh.join()
        assertEquals(listOf("Chic"), searched)
    }

    @Test
    fun ioFailureShowsFailed() = runTest {
        run("Chicago") { throw IOException("offline") }
        assertEquals(PlaceSearchState.Failed, states.last())
    }

    @Test
    fun noResultsShowsAnEmptyFoundState() = runTest {
        run("Zzzz") { emptyList() }
        assertEquals(PlaceSearchState.Found(emptyList()), states.last())
    }

    @Test
    fun blankAndSingleCharacterQueriesStayIdleWithoutSearching() = runTest {
        run("", okSearch)
        run(" ", okSearch)
        run("C", okSearch)
        run(" C ", okSearch)
        assertEquals(List(4) { PlaceSearchState.Idle }, states)
        assertEquals(emptyList<String>(), searched)
    }

    @Test
    fun submitWaitsForResultsOnlyWhileSomethingCanBeFocused() {
        assertEquals(true, PlaceSearchState.Searching.leadsToResults())
        assertEquals(true, PlaceSearchState.Found(listOf(chicago)).leadsToResults())
        assertEquals(false, PlaceSearchState.Found(emptyList()).leadsToResults())
        assertEquals(false, PlaceSearchState.Failed.leadsToResults())
        assertEquals(false, PlaceSearchState.Idle.leadsToResults())
    }
}
