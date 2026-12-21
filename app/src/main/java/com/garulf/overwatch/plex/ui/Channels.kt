package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.plex.*
import com.garulf.overwatch.plex.player.*
import com.garulf.overwatch.settings.ui.SettingRow
import com.garulf.overwatch.settings.ui.ToggleRow
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.consumeLeft
import kotlinx.coroutines.launch

private const val HOLIDAY = "Hallmark Holiday"
private const val ADS = "Commercials"

@Composable
internal fun Channels(
    browser: PlexBrowser,
    viewer: PlexViewer,
    library: List<PlexItem>,
    tabs: FocusRequester,
    onOpenMenu: () -> Unit,
) {
    val context = LocalContext.current
    val preferences = context.playbackPreferences()
    val scope = rememberCoroutineScope()
    val movies = browser.kind == PlexKind.MOVIE
    var collections by remember(viewer) { mutableStateOf<List<PlexCollection>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var tuning by remember { mutableStateOf(false) }
    var ads by remember { mutableStateOf(preferences.getBoolean(COMMERCIALS, false)) }
    LaunchedEffect(viewer, browser) {
        collections = browser.collections(viewer)
        if (collections == null) message = "Couldn’t load channels. Reopen Channels to retry."
    }
    val channels = collections.orEmpty()
    val spots = channels.firstOrNull { it.title.equals(ADS, true) && movies }
    val holidays = channels.firstOrNull { it.title.equals(HOLIDAY, true) && movies }

    fun tune(channel: PlexCollection?) {
        if (tuning || collections == null) return
        tuning = true
        scope.launch {
            try {
                val titles = if (channel == null) library else browser.contents(viewer, channel.key).orEmpty()
                val breaks = spots?.let { browser.contents(viewer, it.key) }
                if (spots != null && breaks == null) {
                    message = "Couldn’t load the Commercials collection."
                    return@launch
                }
                val clips = breaks.orEmpty().map { it.ratingKey }.toSet()
                val ids = titles.filter { it.kind == browser.kind && it.ratingKey !in clips }
                    .mapNotNull { it.ratingKey.toLongOrNull() }.shuffled().take(10000)
                if (ids.isEmpty()) {
                    message = "No playable titles here. Check this collection in Plex."
                    return@launch
                }
                message = null
                context.startActivity(
                    context.plexPlayerIntent(ids.first().toString(), true, viewer.profile, viewer.server)
                        .putExtra(PROGRAMS, ids.toLongArray())
                        .putExtra(SERIES, !movies)
                        .putExtra(SPOTS, if (ads) clips.mapNotNull { it.toLongOrNull() }.take(1000).toLongArray() else longArrayOf()),
                )
            } finally {
                tuning = false
            }
        }
    }

    Column(Modifier.padding(horizontal = LIBRARY_EDGE, vertical = 12.dp)) {
        LibraryNote(when {
            tuning -> "Tuning in…"
            message != null -> message.orEmpty()
            collections == null -> "Loading channels…"
            else -> "Play continuously in shuffled order. Add more channels with Plex collections."
        })
        LazyColumn(Modifier.onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }) {
            item {
                SettingRow(
                    if (movies) "Movie shuffle" else "Episode shuffle",
                    if (movies) "All movies" else "A random episode from each series",
                    modifier = Modifier.focusProperties { up = tabs },
                ) { tune(null) }
            }
            if (movies) {
                item {
                    SettingRow(HOLIDAY, holidays?.section ?: "Create a Plex movie collection named Hallmark Holiday") {
                        if (holidays != null) tune(holidays)
                        else message = "Add your holiday movies to Hallmark Holiday in Plex, then reopen Channels."
                    }
                }
                item {
                    ToggleRow(
                        "Commercial breaks",
                        if (spots == null) "Add clips to a Plex movie collection named Commercials" else "One clip between movies",
                        on = ads && spots != null, enabled = spots != null,
                    ) {
                        ads = it
                        preferences.edit().putBoolean(COMMERCIALS, it).apply()
                    }
                }
            }
            items(channels.filter { it != spots && it != holidays }, key = { it.key }) { channel ->
                SettingRow(channel.title, channel.section) { tune(channel) }
            }
        }
    }
}
