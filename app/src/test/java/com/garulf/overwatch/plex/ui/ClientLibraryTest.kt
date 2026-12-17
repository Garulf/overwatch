package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexShelf
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.play.plexItem
import org.junit.Assert.assertEquals
import org.junit.Test

class ClientLibraryTest {
    private val started = plexItem("1", title = "Two", viewOffsetMs = 100).copy(sectionKey = "7", year = 2000, addedAt = 300)
    private val watched = plexItem("2", title = "One", viewCount = 1).copy(sectionKey = "7", year = 2010, lastViewedAt = 1000)
    private val other = plexItem("3", title = "Three").copy(sectionKey = "8", year = 2020)
    private val movies = listOf(started, watched, other)

    @Test
    fun sortCombinesWithSectionAndWatchFilters() {
        assertEquals(listOf(watched, started), filteredLibrary(movies, "7", PlayFilter.ALL, ClientOrder.TITLE))
        assertEquals(listOf(started), filteredLibrary(movies, "7", PlayFilter.IN_PROGRESS, ClientOrder.ADDED))
        assertEquals(listOf(other, started), filteredLibrary(movies, null, PlayFilter.UNWATCHED, ClientOrder.RELEASED))
        assertEquals(listOf(watched), filteredLibrary(movies, null, PlayFilter.WATCHED, ClientOrder.LAST_PLAYED))
    }

    @Test
    fun inProgressShowsNeedAtLeastOneWatchedAndOneRemainingEpisode() {
        val partial = showItem("5").copy(leafCount = 8, viewedLeafCount = 3)
        val shows = listOf(partial, showItem("6"), showItem("7").copy(leafCount = 8, viewedLeafCount = 8))
        assertEquals(listOf(partial), filteredLibrary(shows, null, PlayFilter.IN_PROGRESS, ClientOrder.TITLE))
    }

    @Test
    fun homeKeepsContinueFirstThenServerHubsAndUsesCachedTitlesWhenOffline() {
        val state = LibraryUiState(movies, listOf(started), LibrarySort.RECENTLY_ADDED, PlexStatus.Ready)
        val server = PlexShelf("server", "For you", listOf(other))
        assertEquals(listOf("Continue Watching", "For you"), recommendedShelves(state, listOf(server)).map { it.title })
        assertEquals(
            listOf("Continue Watching", "Recently Added", "Unwatched"),
            recommendedShelves(state, emptyList()).map { it.title },
        )
    }
}
