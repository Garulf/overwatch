package com.garulf.overwatch.plex.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil3.ImageLoader
import com.garulf.overwatch.home.band.LocalHomeEditor
import com.garulf.overwatch.home.band.MovieView
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal enum class ClientOrder(val label: String) {
    TITLE("Title"), ADDED("Recently added"), RELEASED("Release year"), LAST_PLAYED("Last played"),
}

internal enum class PlayFilter(val label: String) {
    ALL("All titles"), UNWATCHED("Unwatched"), IN_PROGRESS("In progress"), WATCHED("Watched"),
}

internal fun filteredLibrary(
    items: List<PlexItem>,
    sectionKey: String?,
    filter: PlayFilter,
    order: ClientOrder,
    minutes: Int = 0,
): List<PlexItem> {
    val filtered = items.filter { item ->
        (minutes == 0 || (item.durationMs ?: 0L) in 1L until minutes * 60_000L) &&
            (sectionKey == null || sectionKey == item.sectionKey) && when (filter) {
            PlayFilter.ALL -> true
            PlayFilter.UNWATCHED -> !isWatched(item)
            PlayFilter.WATCHED -> isWatched(item)
            PlayFilter.IN_PROGRESS -> if (item.kind == PlexKind.SHOW) {
                (item.viewedLeafCount ?: 0) > 0 && !isWatched(item)
            } else item.viewOffsetMs > 0
        }
    }
    return when (order) {
        ClientOrder.TITLE -> sortLibrary(filtered, LibrarySort.A_TO_Z)
        ClientOrder.ADDED -> sortLibrary(filtered, LibrarySort.RECENTLY_ADDED)
        ClientOrder.RELEASED -> filtered.sortedByDescending { it.year }
        ClientOrder.LAST_PLAYED -> filtered.sortedByDescending { it.lastViewedAt }
    }
}

internal val RUNTIME_LIMITS = listOf(0, 60, 90, 120, 150)

internal fun runtimeLimitLabel(minutes: Int) = if (minutes == 0) "Any length" else "Under $minutes minutes"

/** Names offered for the Home row a filtered movie library is saved as. */
internal fun savedRowNames(minutes: Int, section: String?, filter: PlayFilter): List<String> = listOfNotNull(
    "Weeknight movies".takeIf { minutes in 1..90 },
    section,
    "${filter.label} movies".takeIf { filter != PlayFilter.ALL },
    "Family movie night",
    "Movie picks",
).distinct()

private enum class Picker { LIBRARY, WATCHED, ORDER, RUNTIME, SAVE }

@Composable
internal fun ClientLibrary(
    items: List<PlexItem>,
    sections: List<PlexSection>,
    imageLoader: ImageLoader,
    tabs: FocusRequester,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onOpenPage: (Page) -> Unit,
    modifier: Modifier = Modifier,
    movieLibrary: String? = null,
) {
    val editor = LocalHomeEditor.current
    var minutes by rememberSaveable { mutableStateOf(0) }
    var sectionKey by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(PlayFilter.ALL) }
    var order by rememberSaveable { mutableStateOf(ClientOrder.TITLE) }
    var picker by remember { mutableStateOf<Picker?>(null) }
    var restore by remember { mutableStateOf<Picker?>(null) }
    val controls = remember { Picker.entries.associateWith { FocusRequester() } }
    LaunchedEffect(restore) {
        restore?.let { controls.getValue(it).requestFocusIfAttached() }
        restore = null
    }
    val section = sections.firstOrNull { it.key == sectionKey }
    val filters = remember { FocusRequester() }
    val entry = remember { FocusRequester() }
    val titles by produceState<List<PlexItem>?>(null, items, section, filter, order, minutes) {
        value = withContext(Dispatchers.Default) { filteredLibrary(items, section?.key, filter, order, minutes) }
    }
    Box(modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = LIBRARY_EDGE - 12.dp, end = LIBRARY_EDGE - 12.dp, top = 12.dp)
                    .focusRequester(filters).focusRestorer().focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                val options = listOfNotNull(
                    Picker.LIBRARY.takeIf { sections.size > 1 }, Picker.WATCHED, Picker.ORDER,
                    Picker.RUNTIME.takeIf { movieLibrary != null }, Picker.SAVE.takeIf { movieLibrary != null && editor != null },
                )
                options.forEachIndexed { index, option ->
                    val label = when (option) {
                        Picker.LIBRARY -> section?.title ?: "All libraries"
                        Picker.RUNTIME -> if (minutes == 0) "Runtime" else "Under $minutes min"
                        Picker.SAVE -> "Save to Home"
                        Picker.WATCHED -> filter.label
                        Picker.ORDER -> "Sort by ${order.label}"
                    }
                    val width = if (option == Picker.LIBRARY) Modifier.weight(1f, fill = false) else Modifier
                    TabPill(
                        label = label,
                        selected = picker == option,
                        onClick = { picker = option },
                        modifier = width.focusRequester(controls.getValue(option)).focusProperties {
                            up = tabs
                            if (!titles.isNullOrEmpty()) down = entry
                        }.footerHints(FooterHint.ok("Change"))
                            .onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { index == 0 }) },
                    )
                }
            }
            val shown = titles
            if (shown == null) {
                BrowseMessage("Loading library…")
            } else key(sectionKey, filter, order, minutes) {
                ClientGrid(
                    shown, "${shown.size} ${if (shown.size == 1) "title" else "titles"}", false, imageLoader, filters,
                    overlayOpen || picker != null, onOpenMenu, onOpenPage, Modifier.focusRequester(entry), alphabetical = order == ClientOrder.TITLE,
                )
            }
        }
        val close = {
            restore = picker
            picker = null
        }
        when (picker) {
            Picker.LIBRARY -> ChoiceModal(
                "Library",
                listOf(listOf(ModalRow("", "All libraries", checked = section == null)) +
                    sections.map { ModalRow(it.key, it.title, checked = section == it) }),
                onChoose = { sectionKey = it.ifEmpty { null }; close() }, onDismiss = close, modifier = Modifier.zIndex(1f),
            )
            Picker.WATCHED -> ChoiceModal(
                "Show", listOf(PlayFilter.entries.map { ModalRow(it, it.label, checked = it == filter) }),
                onChoose = { filter = it; close() }, onDismiss = close, modifier = Modifier.zIndex(1f),
            )
            Picker.ORDER -> ChoiceModal(
                "Sort by", listOf(ClientOrder.entries.map { ModalRow(it, it.label, checked = it == order) }),
                onChoose = { order = it; close() }, onDismiss = close, modifier = Modifier.zIndex(1f),
            )
            Picker.RUNTIME -> ChoiceModal(
                "Runtime", listOf(RUNTIME_LIMITS.map {
                    ModalRow(it, runtimeLimitLabel(it), checked = minutes == it)
                }),
                onChoose = { minutes = it; close() }, onDismiss = close, modifier = Modifier.zIndex(1f),
            )
            Picker.SAVE -> {
                val names = savedRowNames(minutes, section?.title, filter)
                ChoiceModal(
                    if (editor?.layout?.movies == null) "Name your Home row" else "Replace saved movie row",
                    listOf(names.map { ModalRow(it, it) }),
                    onChoose = { name ->
                        if (movieLibrary != null) editor?.save(MovieView(movieLibrary, section?.key, filter.name, order.name, minutes, name))
                        close()
                    }, onDismiss = close, modifier = Modifier.zIndex(1f),
                )
            }
            null -> Unit
        }
    }
}
