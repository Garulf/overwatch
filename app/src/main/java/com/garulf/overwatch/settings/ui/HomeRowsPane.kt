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
import com.garulf.overwatch.home.band.PersonalLayout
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
    SectionHeader("Below Recent", first = true)
    rows.order.forEach { row ->
        key(row) {
            SettingRow(
                title = row.heading,
                subtitle = rows.description(row),
                value = if (row in rows.hidden) "Hidden" else "Shown",
                modifier = Modifier.focusRequester(requesters.getValue(row)),
            ) { editing = row }
        }
    }
    HiddenAppsList(hiddenApps, imageLoader, onUnhide, requesters.getValue(rows.order.last()))
    PersonalSettings(rows.layout) { change -> actions.update { it.copy(layout = change(it.layout)) } }
    editing?.let { row ->
        HomeRowDialog(row, rows, actions) {
            editing = null
            refocus = row
        }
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
            SettingRow(item.label, value = when {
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
private fun HomeRowDialog(row: BandRowKind, rows: HomeRows, actions: HomeRowsActions, close: () -> Unit) {
    val first = remember { FocusRequester() }
    val index = rows.order.indexOf(row)
    SettingsDialogFrame(row.heading, close, listOf(FooterHint.back("Done"))) {
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        Column(Modifier.weight(1f, fill = false).fillMaxWidth().verticalScroll(rememberScrollState())) {
            ToggleRow("Show on Home", on = row !in rows.hidden, modifier = Modifier.focusRequester(first)) { on ->
                actions.update { it.show(row, on) }
            }
            rows.order.getOrNull(index - 1)?.let { neighbor ->
                SettingRow("Move up", value = "Above ${neighbor.heading}") {
                    actions.update { it.move(row, -1) }
                    close()
                }
            }
            rows.order.getOrNull(index + 1)?.let { neighbor ->
                SettingRow("Move down", value = "Below ${neighbor.heading}") {
                    actions.update { it.move(row, 1) }
                    close()
                }
            }
            SectionHeader("Content")
            RowSource.entries.filter { it.row == row }.forEach { source ->
                val detail = if (source == RowSource.UNPINNED_APPS) "Pinned apps and All apps always appear." else null
                ToggleRow(source.label, detail, on = source !in rows.disabled) { on ->
                    actions.update { it.enable(source, on) }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) { DialogButton("Done", close) }
    }
}
