package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.settings.ui.SettingRow
import com.garulf.overwatch.settings.ui.ToggleRow
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.consumeLeft

@Composable
internal fun Channels(
    browser: PlexBrowser,
    viewer: PlexViewer,
    library: List<PlexItem>,
    tabs: FocusRequester,
    onOpenMenu: () -> Unit,
) {
    val guide = rememberChannelGuide(browser, viewer)
    Column(Modifier.padding(horizontal = LIBRARY_EDGE, vertical = 12.dp)) {
        LibraryNote(guide.note ?: "Play continuously in shuffled order. Add more channels with Plex collections.")
        LazyColumn(Modifier.onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }) {
            item {
                SettingRow(
                    if (guide.movies) "Movie shuffle" else "Episode shuffle",
                    if (guide.movies) "All movies" else "A random episode from each series",
                    modifier = Modifier.focusProperties { up = tabs },
                ) { guide.shuffle(library) }
            }
            if (guide.movies) {
                item {
                    SettingRow(
                        HOLIDAY_CHANNEL,
                        guide.holidays?.section ?: "Create a Plex movie collection named Hallmark Holiday",
                        onClick = guide::tuneHolidays,
                    )
                }
                item {
                    ToggleRow(
                        "Commercial breaks",
                        if (guide.spots == null) "Add clips to a Plex movie collection named Commercials" else "One clip between movies",
                        on = guide.adsOn, enabled = guide.spots != null, onToggle = guide::playCommercials,
                    )
                }
            }
            items(guide.channels, key = { it.key }) { channel ->
                SettingRow(channel.title, channel.section) { guide.tune(channel) }
            }
        }
    }
}
