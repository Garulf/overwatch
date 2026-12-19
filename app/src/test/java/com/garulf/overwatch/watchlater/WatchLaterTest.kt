package com.garulf.overwatch.watchlater

import com.garulf.overwatch.backup.dataStore
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.home.band.BandArt
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.SavedItem
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.PlexDetail
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.plex.ui.FakePlexLibrary
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WatchLaterTest {
    @get:Rule val folder = TemporaryFolder()
    private val viewer = PlexViewer(OWNER_PROFILE, "server", "user", false)
    private val current = MutableStateFlow<PlexViewer?>(viewer)
    private val prefs = MutableStateFlow<List<AppPref>>(emptyList())
    private val library = FakePlexLibrary()
    private val store by lazy { WatchLaterStore(dataStore(folder.root, "library")) }
    private val list by lazy { WatchLater(OWNER_PROFILE, store, library, current, prefs) }
    private val movie = plexItem("31").copy(art = "/art/31", title = "New title")
    private val show = plexItem("28", PlexKind.SHOW)
    private val movieKey = requireNotNull(movie.watchKey(viewer.libraryId()))
    private val showKey = requireNotNull(show.watchKey(viewer.libraryId()))
    private val videoKey = "youtube/abcdef_1234"

    @Test
    fun homeMixesSavesNewestFirstAndUsesLocalArtAndMetadata() {
        val titles = mapOf(
            movieKey to SavedTitle("Old title", 1),
            showKey to SavedTitle("Show", 3),
            videoKey to SavedTitle("No longer in uploads", 2),
        )
        val cards = watchLaterCards(titles, listOf(movie), listOf(show))
        assertEquals(listOf(showKey, videoKey, movieKey), cards.map { it.key })
        assertEquals(BandTarget.Open(Page.Show("28")), cards[0].target)
        val play = cards[1].target as BandTarget.Play
        assertEquals("abcdef_1234", play.video.videoId)
        assertEquals("No longer in uploads", play.video.title)
        assertFalse(play.recommendation)
        assertEquals("New title", cards[2].title)
        assertEquals(BandArt.Plex("/art/31"), cards[2].art)
        assertEquals(BandTarget.Open(Page.Details("31")), cards[2].target)
    }

    @Test
    fun hiddenUnlinkedAndDifferentLibrariesDoNotExposeOrDeleteSaves() = runBlocking {
        fun hidden(pkg: String) = AppPref(OWNER_PROFILE.value, pkg, pinned = false, hidden = true, pinOrder = 0)
        assertTrue(list.set(movieKey, "Movie"))
        assertTrue(list.set(videoKey, "Video"))
        val saved = SavedItem(movieKey)
        prefs.value = listOf(hidden(PLEX_PACKAGE), hidden(YOUTUBE_TV_PACKAGE))
        assertFalse(list.canOpen(saved))
        assertFalse(list.canOpen(SavedItem(videoKey)))
        assertFalse(list.set(movieKey, "Other"))
        prefs.value = emptyList()
        for (other in listOf(null, viewer.copy(server = "other"), viewer.copy(user = "other"))) {
            current.value = other
            assertFalse(list.canOpen(saved))
            assertEquals(listOf(videoKey), list.cards.first { it.isNotEmpty() }.map { it.key })
        }
        current.value = viewer
        library.status.value = PlexStatus.NeedsSignIn
        assertFalse(list.canOpen(saved))
        library.status.value = PlexStatus.Unreachable
        library.libraryItems.value = listOf(movie)
        val cached = list.cards.first { cards -> cards.any { it.title == movie.title } }
        assertEquals(2, cached.size)
        assertTrue(list.canOpen(saved))
        assertTrue(library.itemRefreshes.isEmpty())
    }

    @Test
    fun missingTitlesStayRemovableAndOnlyOpenAfterAValidLookup() = runBlocking {
        assertTrue(list.set(showKey, "Saved show"))
        val card = watchLaterCards(store.observe(OWNER_PROFILE).first(), null, emptyList()).single()
        val saved = requireNotNull(card.saved)
        assertEquals("Saved show", card.title)
        assertTrue(saved.needsLookup)
        library.onRefreshItem = { ItemRefresh.NotFound }
        assertFalse(list.canOpen(saved))
        library.onRefreshItem = { ItemRefresh.Ok(PlexDetail(show, null, emptyList(), 1, null)) }
        assertTrue(list.canOpen(saved))
        library.onRefreshItem = {
            current.value = viewer.copy(user = "someone else")
            ItemRefresh.Ok(PlexDetail(show, null, emptyList(), 1, null))
        }
        assertFalse(list.canOpen(saved))
        current.value = viewer
        assertTrue(list.set(showKey, null))
        assertFalse(list.canOpen(saved))
        assertTrue(store.observe(OWNER_PROFILE).first().isEmpty())
    }
}
