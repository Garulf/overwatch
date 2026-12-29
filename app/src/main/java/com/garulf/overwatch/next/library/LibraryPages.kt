package com.garulf.overwatch.next.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexShelf
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.ui.HOLIDAY_CHANNEL
import com.garulf.overwatch.plex.ui.LibraryUiState
import com.garulf.overwatch.plex.ui.PLEX_UNREACHABLE_MESSAGE
import com.garulf.overwatch.plex.ui.ChannelGuide
import com.garulf.overwatch.plex.ui.filteredLibrary
import com.garulf.overwatch.ui.formatStatDate
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

private class Loaded<T>(val value: T?)

@Composable
internal fun rememberTitlesPage(state: LibraryUiState, query: LibraryQuery, worker: CoroutineDispatcher): LibraryPage {
    val items = state.items
    val found by produceState<LibraryPage?>(null, items, query, worker) {
        value = items?.let { LibraryPage(query, withContext(worker) { titles(it, query) }, noTitles(it)) }
    }
    val waiting = if (state.status == PlexStatus.Unreachable) PLEX_UNREACHABLE_MESSAGE else "Loading library…"
    return found?.takeIf { it.query == query } ?: LibraryPage(query, null, waiting)
}

private fun titles(items: List<PlexItem>, query: LibraryQuery): List<LibraryEntry> =
    filteredLibrary(items, query.section, query.filter, query.order, query.minutes).map { LibraryEntry.Title(it) }

private fun noTitles(library: List<PlexItem>) =
    if (library.isEmpty()) "No titles in this library." else "Nothing matches this filter."

@Composable
internal fun rememberShelfPage(shelves: List<PlexShelf>, loading: Boolean, query: LibraryQuery): LibraryPage {
    val shelf = shelves.firstOrNull { it.id == query.view.id }
    return remember(shelf, loading, query) {
        val entries = shelf?.items?.distinctBy { it.ratingKey }?.map { LibraryEntry.Title(it) }
        LibraryPage(query, entries, if (loading) "Loading…" else "Nothing here right now.")
    }
}

@Composable
internal fun rememberRecentPage(browser: PlexBrowser, query: LibraryQuery): LibraryPage {
    val played by browser.history.collectAsStateWithLifecycle(initialValue = null)
    var refreshed by remember(browser) { mutableStateOf(false) }
    LaunchedEffect(browser) {
        browser.refreshHistory()
        refreshed = true
    }
    return remember(played, refreshed, query) {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val entries = played?.distinctBy { it.ratingKey }?.map { item ->
            LibraryEntry.Title(item, date = item.lastViewedAt?.let { formatStatDate(it, now, zone) })
        }
        val message = when {
            entries != null -> "No titles played yet."
            refreshed -> "Couldn’t load recently played titles."
            else -> "Loading recently played titles…"
        }
        LibraryPage(query, entries, message)
    }
}

@Composable
internal fun rememberCollectionsPage(browser: PlexBrowser, viewer: PlexViewer, query: LibraryQuery): LibraryPage {
    val loaded by produceState<Loaded<List<PlexCollection>>?>(null, browser, viewer) { value = Loaded(browser.collections(viewer)) }
    return remember(loaded, query) {
        val message = loadMessage(loaded, loading = "Loading collections…", failed = "Couldn’t load collections.", empty = "No collections in this library.")
        LibraryPage(query, loaded?.value?.map { LibraryEntry.Group(it) }, message)
    }
}

@Composable
internal fun rememberCollectionPage(browser: PlexBrowser, viewer: PlexViewer, query: LibraryQuery): LibraryPage {
    val key = query.view.id
    val loaded by produceState<Loaded<List<PlexItem>>?>(null, browser, viewer, key) {
        value = null
        value = Loaded(browser.contents(viewer, key))
    }
    return remember(loaded, query) {
        val message = loadMessage(loaded, loading = "Loading collection…", failed = "Couldn’t load this collection.", empty = "No titles in this collection.")
        LibraryPage(query, loaded?.value?.map { LibraryEntry.Title(it) }, message)
    }
}

private fun loadMessage(loaded: Loaded<*>?, loading: String, failed: String, empty: String) = when {
    loaded == null -> loading
    loaded.value == null -> failed
    else -> empty
}

@Composable
internal fun rememberChannelsPage(guide: ChannelGuide, library: List<PlexItem>, query: LibraryQuery): LibraryPage =
    remember(guide, library, query, guide.channels, guide.holidays, guide.spots, guide.adsOn) {
        LibraryPage(query, channelEntries(guide, library), message = "")
    }

private fun channelEntries(guide: ChannelGuide, library: List<PlexItem>): List<LibraryEntry> = buildList {
    val shuffle = if (guide.movies) "Movie shuffle" else "Episode shuffle"
    val from = if (guide.movies) "Every movie in the library, in shuffled order." else "A random episode from each show, one after another."
    add(LibraryEntry.Channel("shuffle", shuffle, from) { guide.shuffle(library) })
    if (guide.movies) {
        val holidays = if (guide.holidays == null) "Create a Plex movie collection named Hallmark Holiday to fill this channel." else "The Hallmark Holiday collection, in shuffled order."
        add(LibraryEntry.Channel("holiday", HOLIDAY_CHANNEL, holidays, onClick = guide::tuneHolidays))
        add(commercials(guide))
    }
    guide.channels.forEach { add(LibraryEntry.Channel(it.key, it.title, "This collection in ${it.section}, in shuffled order.") { guide.tune(it) }) }
}

private fun commercials(guide: ChannelGuide): LibraryEntry {
    val about = if (guide.spots == null) "Add clips to a Plex movie collection named Commercials to use this." else "Plays one clip between movies."
    return LibraryEntry.Channel("commercials", "Commercial breaks", about, value = if (guide.adsOn) "On" else "Off") {
        if (guide.spots != null) guide.playCommercials(!guide.adsOn)
    }
}
