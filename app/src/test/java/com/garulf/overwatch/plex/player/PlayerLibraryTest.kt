package com.garulf.overwatch.plex.player

import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.MORE_LIKE_THIS
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.RelatedRow
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.plex.ui.seasonItem
import com.garulf.overwatch.plex.ui.showItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlayerLibraryTest {
    private val library = FakePlexLibrary()
    private val about = PlexRichDetail(contentRating = "TV-14")
    private val similar = listOf(RelatedRow(MORE_LIKE_THIS, listOf(plexItem("20"))))

    @Test
    fun anEpisodeBorrowsFromItsShowBeforeTheRelatedTitlesArrive() = runTest {
        library.richDetails = mapOf("5" to about)
        library.relatedRows = similar
        val found = library.extrasFor(episodeItem("7", 1, 3), OWNER_PROFILE).toList()
        assertEquals(listOf(TitleExtras(about), TitleExtras(about, similar)), found)
        assertEquals(listOf("5"), library.relatedCalls)
    }

    @Test
    fun aMovieOnlyNeedsItsRelatedTitles() = runTest {
        library.relatedRows = similar
        val found = library.extrasFor(plexItem("8"), OWNER_PROFILE).toList()
        assertEquals(TitleExtras(related = similar), found.last())
        assertEquals(listOf("8"), library.relatedCalls)
        assertEquals(emptyList<Pair<String, Boolean>>(), library.itemRefreshes)
    }

    @Test
    fun anEpisodeWithoutAShowHasNothingMore() = runTest {
        val loose = episodeItem("7", 1, 3).copy(grandparentRatingKey = null)
        assertEquals(emptyList<TitleExtras>(), library.extrasFor(loose, OWNER_PROFILE).toList())
    }

    @Test
    fun aShowPlaysTheEpisodePlexHasReady() = runTest {
        val ready = episodeItem("9", 2, 1)
        library.onRefreshItem = { ItemRefresh.Ok(detail(showItem(), ready)) }
        assertEquals(ready, library.playable(showItem(), OWNER_PROFILE))
    }

    @Test
    fun aShowWithNothingReadyPlaysItsFirstUnwatchedEpisode() = runTest {
        val second = episodeItem("72", 1, 2)
        library.childItems.value = mapOf(
            "5" to listOf(seasonItem("11", 1)),
            "11" to listOf(episodeItem("71", 1, 1, viewCount = 1), second),
        )
        assertEquals(second, library.playable(showItem(), OWNER_PROFILE))
    }

    @Test
    fun anEmptyShowPlaysNothing() = runTest {
        assertNull(library.playable(showItem(), OWNER_PROFILE))
    }

    private fun detail(item: PlexItem, onDeck: PlexItem) = PlexDetail(item, partId = null, streams = emptyList(), versionCount = 1, onDeck = onDeck)
}
