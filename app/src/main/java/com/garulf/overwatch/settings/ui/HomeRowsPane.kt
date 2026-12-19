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
    editing?.let { row ->
        HomeRowDialog(row, rows, actions) {
            editing = null
            refocus = row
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
