package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.home.band.LocalLayout
import com.garulf.overwatch.home.band.PersonalLayout
import com.garulf.overwatch.home.band.MovieView
import com.garulf.overwatch.home.band.heading
import com.garulf.overwatch.watchlater.LocalWatchLater
import com.garulf.overwatch.home.band.canStart
import com.garulf.overwatch.home.band.required
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.HomeRows
import com.garulf.overwatch.home.band.RowSource
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

data class HomeRowsActions(
    val rows: Flow<HomeRows> = flowOf(HomeRows()),
    val update: ((HomeRows) -> HomeRows) -> Unit = {},
)

@Composable
internal fun HomeRowsPane(
    actions: HomeRowsActions,
    hiddenApps: List<HiddenApp>,
    imageLoader: ImageLoader,
    onUnhide: (HiddenApp) -> Unit,
) {
    val rows by actions.rows.collectAsStateWithLifecycle(initialValue = HomeRows())
    val requesters = remember { BandRowKind.entries.associateWith { FocusRequester() } }
    var editing by remember { mutableStateOf<BandRowKind?>(null) }
    var refocus by remember { mutableStateOf<BandRowKind?>(null) }
    LaunchedEffect(refocus) {
        val row = refocus ?: return@LaunchedEffect
        withFrameNanos {}
        requesters.getValue(row).requestFocusIfAttached()
        refocus = null
    }
    val unlisted = if (LocalLayout.current.liveTv) emptySet() else setOf(BandRowKind.LIVE)
    val listed = rows.order - unlisted
    SectionHeader("Below Recent", first = true)
    listed.forEach { row ->
        key(row) {
            SettingRow(
                title = rows.heading(row),
                subtitle = rows.description(row),
                value = if (row in rows.hidden) "Hidden" else "Shown",
                modifier = Modifier.focusRequester(requesters.getValue(row)),
            ) { editing = row }
        }
    }
    HiddenAppsList(hiddenApps, imageLoader, onUnhide, requesters.getValue(listed.last()))
    val library = LocalWatchLater.current?.libraryId
    val available = listOfNotNull(
        BandRowKind.SAVED_VIEW.takeIf { library != null }, BandRowKind.FINISH, BandRowKind.RELEASES, BandRowKind.REDISCOVER,
    ).filterNot { it in rows.order }
    if (available.isNotEmpty()) SectionHeader("Add a smart row")
    available.forEach { row ->
        val label = if (row == BandRowKind.SAVED_VIEW) "Weeknight movies" else row.heading
        SettingRow(label, subtitle = rows.description(row), value = "Add") {
            actions.update {
                val added = it.add(row)
                if (row == BandRowKind.SAVED_VIEW && library != null) {
                    val view = MovieView(library, null, "UNWATCHED", "ADDED", 90, label)
                    added.copy(layout = it.layout.copy(movies = view))
                } else added
            }
        }
    }
    if (library != null) ThemedMovieSettings(rows.layout) { change -> actions.update { it.copy(layout = change(it.layout)) } }
    val cameras = LocalLayout.current.cameras
    PersonalSettings(rows.layout.copy(cameras = cameras)) { change ->
        actions.update { it.copy(layout = change(it.layout.copy(cameras = cameras))) }
    }
    editing?.let { row ->
        HomeRowDialog(row, rows, unlisted, actions) {
            editing = null
            refocus = row
        }
    }
}

internal const val THEMED_ROWS_LABEL = "Built-in movie themes"
internal const val THEMED_COLLECTIONS_LABEL = "Plex collections as rows"

@Composable
internal fun ThemedMovieSettings(layout: PersonalLayout, update: ((PersonalLayout) -> PersonalLayout) -> Unit) {
    SectionHeader("Themed movies")
    ToggleRow(THEMED_ROWS_LABEL, "Rows like Family fun and 90s action classics. They change every hour.", on = layout.themes) { on ->
        update { it.copy(themes = on) }
    }
    ToggleRow(THEMED_COLLECTIONS_LABEL, "Movie collections with at least four titles.", on = layout.themedCollections) { on ->
        update { it.copy(themedCollections = on) }
    }
}

@Composable
private fun PersonalSettings(layout: PersonalLayout, update: ((PersonalLayout) -> PersonalLayout) -> Unit) {
    var editing by remember { mutableStateOf<MenuItem?>(null) }
    SectionHeader("Browsing")
    ToggleRow("Hide episode spoilers", "Use series artwork and hide plots until watched.", on = layout.hideSpoilers) { on ->
        update { it.copy(hideSpoilers = on) }
    }
    ToggleRow("Sidebar previews", "Show recent titles when you pause on a section.", on = layout.previews) { on ->
        update { it.copy(previews = on) }
    }
    SectionHeader("Sidebar and startup")
    layout.ordered.forEach { item ->
        key(item) {
            SettingRow("Sidebar · ${item.label}", value = when {
                item !in layout.visible -> "Hidden"
                layout.landing == item -> "Start here"
                else -> "Shown"
            }) { editing = item }
        }
    }
    editing?.let { item ->
        val first = remember { FocusRequester() }
        val close = { editing = null }
        SettingsDialogFrame(item.label, close, listOf(FooterHint.back("Done"))) {
            LaunchedEffect(Unit) { first.requestFocusIfAttached() }
            Column(Modifier.focusRequester(first)) {
                if (!item.required) ToggleRow("Show in sidebar", on = item in layout.visible) { show ->
                    update { it.copy(hidden = if (show) it.hidden - item.name else it.hidden + item.name) }
                }
                if (item.canStart && item in layout.visible) SettingRow("Start here after profile selection") {
                    update { it.copy(start = item.name) }
                    close()
                }
                for (delta in listOf(-1, 1)) {
                    val neighbor = layout.ordered.getOrNull(layout.ordered.indexOf(item) + delta) ?: continue
                    SettingRow(if (delta < 0) "Move above" else "Move below", value = neighbor.label) {
                        update { it.move(item, delta) }
                        close()
                    }
                }
            }
            Row(Modifier.fillMaxWidth()) { DialogButton("Done", close) }
        }
    }
}

private fun HomeRows.description(row: BandRowKind): String {
    when (row) {
        BandRowKind.LIVE -> return "Your favorite channels, then the ones you watched last"
        BandRowKind.SHORTCUTS -> return "Pinned apps, PC games, Plex shows and YouTube channels"
        BandRowKind.SAVED_VIEW -> return if (layout.movies == null) "Unwatched Plex movies under 90 minutes" else "Saved Plex movie filters"
        BandRowKind.FINISH -> return "Plex titles with less than 30 minutes left"
        BandRowKind.RELEASES -> return "Movies released this year or last year"
        BandRowKind.REDISCOVER -> return "Steam games last played at least 180 days ago"
        else -> Unit
    }
    if (row == BandRowKind.APPS) {
        return if (RowSource.UNPINNED_APPS in disabled) "Pinned apps and All apps" else "Pinned apps first, then most used"
    }
    if (row == BandRowKind.WATCH_LATER && RowSource.SAVED_YOUTUBE !in disabled && RowSource.SAVED_PLEX !in disabled) {
        return "YouTube videos, Plex movies and shows saved in Overwatch"
    }
    return RowSource.entries.filter { it.row == row && it !in disabled }
        .joinToString(" · ") { it.label }.ifEmpty { "No sources selected" }
}

@Composable
private fun HomeRowDialog(row: BandRowKind, rows: HomeRows, unlisted: Set<BandRowKind>, actions: HomeRowsActions, close: () -> Unit) {
    val first = remember { FocusRequester() }
    val listed = rows.order - unlisted
    val index = listed.indexOf(row)
    SettingsDialogFrame(rows.heading(row), close, listOf(FooterHint.back("Done"))) {
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
            ToggleRow("Show on Home", on = row !in rows.hidden, modifier = Modifier.focusRequester(first)) { on ->
                actions.update { it.show(row, on) }
            }
            listed.getOrNull(index - 1)?.let { neighbor ->
                SettingRow("Move up", value = "Above ${neighbor.heading}") {
                    actions.update { it.move(row, -1, unlisted) }
                    close()
                }
            }
            listed.getOrNull(index + 1)?.let { neighbor ->
                SettingRow("Move down", value = "Below ${neighbor.heading}") {
                    actions.update { it.move(row, 1, unlisted) }
                    close()
                }
            }
            if (row !in BandRowKind.standard) {
                SettingRow("Remove row") {
                    actions.update {
                        val layout = when (row) {
                            BandRowKind.SAVED_VIEW -> it.layout.copy(movies = null)
                            BandRowKind.SHORTCUTS -> it.layout.copy(shortcuts = emptyMap())
                            else -> it.layout
                        }
                        it.copy(layout = layout, order = it.order - row, hidden = it.hidden - row)
                    }
                    close()
                }
            }
            val sources = RowSource.entries.filter { it.row == row }
            if (sources.isNotEmpty()) SectionHeader("Content")
            sources.forEach { source ->
                val detail = if (source == RowSource.UNPINNED_APPS) "Pinned apps and All apps always appear." else null
                ToggleRow(source.label, detail, on = source !in rows.disabled) { on ->
                    actions.update { it.enable(source, on) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) { DialogButton("Done", close) }
    }
}
