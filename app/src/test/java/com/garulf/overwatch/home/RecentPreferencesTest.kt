package com.garulf.overwatch.home

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class RecentPreferencesTest {
    @get:Rule val folder = TemporaryFolder()
    private val data by lazy { PreferenceDataStoreFactory.create { File(folder.root, "library.preferences_pb") } }
    private val other = ProfileId("other")

    @Test
    fun removalIsPerProfileAndEndsOnNewActivity() = runBlocking {
        val store = RecentStore(data)
        val entry = ShelfEntry(LaunchableApp("a.b", "Main", "Player", true), null, pinned = true)
        val episode = MediaShelfEntry(plexItem("15", PlexKind.EPISODE), 12, null)
        store.dismiss(other, entry)
        store.dismiss(other, episode)
        store.setResume(other, false)
        val prefs = RecentStore(data).observe(other).first()
        assertFalse(prefs.resumePlex)
        assertFalse(prefs.visible(entry))
        assertFalse(prefs.visible(episode))
        assertFalse(prefs.visible(episode.copy(lastUsedAt = 11)))
        assertTrue(prefs.visible(episode.copy(lastUsedAt = 13)))
        assertTrue(prefs.visible(entry.copy(lastLaunchedAt = 20)))
        assertEquals(RecentPreferences(), store.observe(OWNER_PROFILE).first())
        store.restore(other)
        assertEquals(RecentPreferences(resumePlex = false), store.observe(other).first())
        store.forget(other)
        assertEquals(RecentPreferences(), store.observe(other).first())
    }

    @Test
    fun mediaMenuOffersResumeOnlyForUnfinishedTitles() {
        val item = plexItem("9", viewOffsetMs = 1_000).copy(durationMs = 9_000)
        fun actions(offset: Long) = recentActions(MediaShelfEntry(item.copy(viewOffsetMs = offset), 1, null)).map { it.value }
        val standard = listOf(RecentAction.DETAILS, RecentAction.REMOVE)
        assertEquals(standard, actions(0))
        assertEquals(standard, actions(9_000))
        assertEquals(listOf(RecentAction.RESUME) + standard, actions(1_000))
    }
}
