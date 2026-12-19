package com.garulf.overwatch.watchlater

import com.garulf.overwatch.backup.dataStore
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WatchLaterStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val kid = ProfileId("p00000001")
    private val video = "youtube/01234_aBCde"
    private val viewer = PlexViewer(kid, "server", "viewer", false)
    private val movie = requireNotNull(plexItem("41").watchKey(viewer.libraryId()))

    @Test
    fun keysArePortableAcrossLinkedProfilesButSpecificToThePlexLibraryAndKind() {
        assertEquals(movie, plexItem("41").watchKey(viewer.copy(profile = OWNER_PROFILE).libraryId()))
        assertNotEquals(movie, plexItem("41").watchKey(viewer.copy(server = "other").libraryId()))
        assertNotEquals(movie, plexItem("41").watchKey(viewer.copy(user = "other").libraryId()))
        assertNotEquals(movie, plexItem("41", PlexKind.SHOW).watchKey(viewer.libraryId()))
        assertNull(plexItem("41", PlexKind.EPISODE).watchKey(viewer.libraryId()))
        assertNull(plexItem("41").watchKey(null))
        assertNull(plexItem("../41").watchKey(viewer.libraryId()))
        assertFalse(movie.contains("viewer") || movie.contains("server"))
    }

    @Test
    fun savesAreIdempotentPersistentAndErasedOnlyForTheirProfile() = runBlocking {
        val prefs = dataStore(folder.root, "library")
        val store = WatchLaterStore(prefs)
        store.set(kid, movie, "Movie", 1)
        store.set(kid, movie, "Already saved", 2)
        store.set(OWNER_PROFILE, video, "https://private/?X-Plex-Token=secret", 3)
        val reloaded = WatchLaterStore(prefs)
        assertEquals(mapOf(movie to SavedTitle("Movie", 1)), reloaded.observe(kid).first())
        reloaded.forget(kid)
        assertTrue(store.observe(kid).first().isEmpty())
        assertEquals(mapOf(video to SavedTitle("YouTube video", 3)), store.observe(OWNER_PROFILE).first())
    }

    @Test
    fun removingDuringSyncWinsWithoutDroppingUnrelatedChanges() = runBlocking {
        val store = WatchLaterStore(dataStore(folder.root, "library"))
        store.set(kid, movie, "Movie", 1)
        val before = store.observe(kid).first()
        store.set(kid, movie, null)
        store.applySync(kid, before, mapOf(movie to SavedTitle("Renamed", 2), video to SavedTitle("Video", 3)))
        assertEquals(mapOf(video to SavedTitle("Video", 3)), store.observe(kid).first())
    }
}
