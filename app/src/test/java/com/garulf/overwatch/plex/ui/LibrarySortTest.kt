package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.plexItem
import org.junit.Assert.assertEquals
import org.junit.Test

class LibrarySortTest {
    private fun movie(key: String, title: String = key, titleSort: String? = null, addedAt: Long? = null, viewCount: Int = 0) =
        plexItem(ratingKey = key).copy(title = title, titleSort = titleSort, addedAt = addedAt, viewCount = viewCount)

    private fun show(key: String, leaf: Int?, viewed: Int?, addedAt: Long? = null, seasons: Int? = null) =
        plexItem(ratingKey = key, kind = PlexKind.SHOW)
            .copy(leafCount = leaf, viewedLeafCount = viewed, addedAt = addedAt, childCount = seasons)

    private fun keys(items: List<PlexItem>) = items.map { it.ratingKey }

    @Test
    fun recentlyAddedNewestFirstNullsLast() {
        val items = listOf(movie("old", addedAt = 1), movie("none"), movie("new", addedAt = 9))
        assertEquals(listOf("new", "old", "none"), keys(sortLibrary(items, LibrarySort.RECENTLY_ADDED)))
    }

    @Test
    fun aToZUsesTitleSort() {
        val items = listOf(movie("n", title = "Nope"), movie("m", title = "The Matrix", titleSort = "Matrix"))
        assertEquals(listOf("m", "n"), keys(sortLibrary(items, LibrarySort.A_TO_Z)))
    }

    @Test
    fun unwatchedMovies() {
        val items = listOf(
            movie("seen", addedAt = 5, viewCount = 2),
            movie("a", addedAt = 1),
            movie("b", addedAt = 3),
        )
        assertEquals(listOf("b", "a"), keys(sortLibrary(items, LibrarySort.UNWATCHED)))
    }

    @Test
    fun unwatchedShowsByLeafCount() {
        val items = listOf(
            show("done", leaf = 10, viewed = 10, addedAt = 9),
            show("part", leaf = 10, viewed = 4, addedAt = 1),
            show("fresh", leaf = 8, viewed = null, addedAt = 2),
        )
        assertEquals(listOf("fresh", "part"), keys(sortLibrary(items, LibrarySort.UNWATCHED)))
    }

    @Test
    fun posterInfoVariants() {
        assertEquals("PLEX · WATCHED", posterInfo(movie("a", viewCount = 1)))
        assertEquals("PLEX · UNWATCHED", posterInfo(movie("a")))
        assertEquals("PLEX · 18 MIN LEFT", posterInfo(com.garulf.overwatch.plex.play.startedItem(18)))
        assertEquals("PLEX · 3 SEASONS", posterInfo(show("s", leaf = 30, viewed = 3, seasons = 3)))
        assertEquals("PLEX · 1 SEASON", posterInfo(show("s", leaf = 10, viewed = 0, seasons = 1)))
        assertEquals("PLEX · WATCHED", posterInfo(show("s", leaf = 10, viewed = 10, seasons = 2)))
    }

    @Test
    fun continueForSplitsKinds() {
        val film = plexItem(ratingKey = "f")
        val episode = plexItem(ratingKey = "e", kind = PlexKind.EPISODE)
        val items = listOf(film, episode)
        assertEquals(listOf(film), continueFor(PlexKind.MOVIE, items))
        assertEquals(listOf(episode), continueFor(PlexKind.SHOW, items))
    }

    @Test
    fun unwatchedShowsWithoutLeafCountsFollowThePinnedRule() {
        val items = listOf(
            show("none", leaf = null, viewed = null, addedAt = 3),
            show("zero", leaf = 0, viewed = 0, addedAt = 2),
            show("unseen", leaf = 4, viewed = 0, addedAt = 1),
        )
        assertEquals(listOf("unseen"), keys(sortLibrary(items, LibrarySort.UNWATCHED)))
    }

    @Test
    fun libraryCountLabels() {
        assertEquals(null, libraryCountLabel(PlexKind.MOVIE, null))
        assertEquals("1 film from Plex", libraryCountLabel(PlexKind.MOVIE, 1))
        assertEquals("2 films from Plex", libraryCountLabel(PlexKind.MOVIE, 2))
        assertEquals("1 show from Plex", libraryCountLabel(PlexKind.SHOW, 1))
        assertEquals("0 shows from Plex", libraryCountLabel(PlexKind.SHOW, 0))
    }

    @Test
    fun unreachableNoteNeedsACache() {
        assertEquals(null, noteFor(com.garulf.overwatch.plex.PlexStatus.Unreachable, hasCache = false))
        assertEquals(UNREACHABLE_NOTE, noteFor(com.garulf.overwatch.plex.PlexStatus.Unreachable, hasCache = true))
        assertEquals(NEEDS_SIGN_IN_NOTE, noteFor(com.garulf.overwatch.plex.PlexStatus.NeedsSignIn, hasCache = false))
    }
}
