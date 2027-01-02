package com.garulf.overwatch.home.band

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.home.band.BandRowKind.APPS
import com.garulf.overwatch.home.band.BandRowKind.LIVE
import com.garulf.overwatch.home.band.BandRowKind.RECOMMENDED
import com.garulf.overwatch.home.band.BandRowKind.WATCH_LATER
import com.garulf.overwatch.home.band.BandRowKind.WHATS_NEW
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class HomeRowsStoreTest {
    @get:Rule val folder = TemporaryFolder()
    private val data by lazy { PreferenceDataStoreFactory.create { File(folder.root, "library.preferences_pb") } }
    private val kid = ProfileId("kid")

    @Test
    fun settingsSurviveReopeningAndAreErasedOnlyForTheRemovedProfile() = runBlocking {
        val store = HomeRowsStore(data)
        assertEquals(HomeRows(), store.observe(kid).first())
        store.update(kid) { it.move(APPS, -1).enable(RowSource.SAVED_PLEX, false) }
        store.update(kid) { it.show(WHATS_NEW, false).enable(RowSource.NEW_PLEX, false) }
        store.update(OWNER_PROFILE) { it.show(RECOMMENDED, false) }

        val reopened = HomeRowsStore(data)
        val rows = HomeRows(
            listOf(LIVE, WHATS_NEW, RECOMMENDED, APPS, WATCH_LATER),
            setOf(WHATS_NEW),
            setOf(RowSource.NEW_PLEX, RowSource.SAVED_PLEX),
        )
        assertEquals(rows, reopened.observe(kid).first())
        reopened.update(kid) { it.show(WHATS_NEW, true) }
        assertEquals(rows.copy(hidden = emptySet()), store.observe(kid).first())
        reopened.forget(kid)
        assertEquals(HomeRows(), store.observe(kid).first())
        assertTrue(data.data.first().asMap().keys.none { it.name.endsWith(":kid") })
        assertEquals(HomeRows(hidden = setOf(RECOMMENDED)), store.observe(OWNER_PROFILE).first())
    }

    @Test
    fun optionalRowsAndSidebarSurviveReopening() = runBlocking {
        val layout = PersonalLayout(start = "GAMES", hideSpoilers = true, shortcuts = mapOf("app:tv" to "TV"),
            movies = MovieView("server", null, "ALL", "TITLE", 60, "Picks"))
        val custom = HomeRows(layout = layout).add(BandRowKind.SAVED_VIEW).add(BandRowKind.SHORTCUTS)
        val store = HomeRowsStore(data)
        store.update(kid) { custom }
        assertEquals(custom, HomeRowsStore(data).observe(kid).first())
        assertEquals(HomeRows(), store.observe(OWNER_PROFILE).first())
        store.forget(kid)
        assertEquals(HomeRows(), store.observe(kid).first())
    }

    @Test
    fun previousDefaultPlacesWatchLaterBeforeAppsAndCustomOrdersKeepTheirPositions() = runBlocking {
        val key = stringPreferencesKey("home_rows:kid")
        val store = HomeRowsStore(data)
        data.edit { it[key] = "WHATS_NEW,RECOMMENDED,APPS" }
        assertEquals(listOf(LIVE, WHATS_NEW, RECOMMENDED, WATCH_LATER, APPS), store.observe(kid).first().order)
        data.edit { it[key] = "APPS,RECOMMENDED,WHATS_NEW" }
        assertEquals(listOf(LIVE, APPS, RECOMMENDED, WHATS_NEW, WATCH_LATER), store.observe(kid).first().order)
    }

    @Test
    fun olderOrdersAppendMissingRowsAndIgnoreUnknownOrRepeatedNames() = runBlocking {
        data.edit { it[stringPreferencesKey("home_rows:kid")] = "RECOMMENDED,UNKNOWN,RECOMMENDED,WHATS_NEW" }
        val rows = HomeRowsStore(data).observe(kid).first()
        assertEquals(listOf(LIVE, RECOMMENDED, WHATS_NEW, WATCH_LATER, APPS), rows.order)
        assertEquals(rows, rows.move(LIVE, -1))
        assertEquals(rows, rows.move(APPS, 1))
    }

    @Test
    fun aMovedLiveRowStaysWhereItWasPut() = runBlocking {
        val store = HomeRowsStore(data)
        store.update(kid) { it.move(LIVE, 2) }
        assertEquals(listOf(WHATS_NEW, RECOMMENDED, LIVE, WATCH_LATER, APPS), HomeRowsStore(data).observe(kid).first().order)
    }

    @Test
    fun movingSkipsTheRowsThatAreNotListed() {
        val rows = HomeRows(listOf(WHATS_NEW, LIVE, RECOMMENDED))
        val unlisted = setOf(LIVE)
        assertEquals(listOf(RECOMMENDED, WHATS_NEW, LIVE), rows.move(RECOMMENDED, -1, unlisted).order)
        assertEquals(listOf(LIVE, RECOMMENDED, WHATS_NEW), rows.move(WHATS_NEW, 1, unlisted).order)
        assertEquals(rows, rows.move(WHATS_NEW, -1, unlisted))
        assertEquals(rows, rows.move(LIVE, 1, unlisted))
    }
}
