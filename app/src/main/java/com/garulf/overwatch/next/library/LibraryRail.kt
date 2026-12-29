package com.garulf.overwatch.next.library

import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.ui.RailOption
import com.garulf.overwatch.next.ui.RailRow
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.plex.ui.ClientOrder
import com.garulf.overwatch.plex.ui.PlayFilter
import com.garulf.overwatch.plex.ui.RUNTIME_LIMITS
import com.garulf.overwatch.plex.ui.runtimeLimitLabel
import com.garulf.overwatch.plex.ui.savedRowNames

/** What the rail can offer for a library: [views] to browse, and the filters that apply to it. */
internal class RailChoices(
    val query: LibraryQuery,
    val views: List<LibraryView>,
    val sections: List<PlexSection>,
    val asList: Boolean,
    val byRuntime: Boolean,
)

internal class RailActions(
    val search: () -> Unit,
    val show: (LibraryQuery) -> Unit,
    val arrange: (asList: Boolean) -> Unit,
    val save: ((name: String) -> Unit)?,
    val settings: () -> Unit,
    val power: () -> Unit,
)

internal fun searchRow(actions: RailActions) = RailRow("search", NextGlyph.SEARCH, "Search", onClick = actions.search)

internal fun libraryRows(choices: RailChoices, actions: RailActions): List<RailRow> {
    val query = choices.query
    val titles = query.view == LibraryView.Titles
    return listOfNotNull(
        searchRow(actions),
        RailRow(
            "browse", NextGlyph.BROWSE, "Browse",
            value = query.view.title,
            options = choices.views.map { view ->
                RailOption(view.title, checked = view.key == query.view.key) { actions.show(query.copy(view = view)) }
            },
        ),
        RailRow(
            "sort", NextGlyph.SORT, "Sort by",
            value = query.order.label,
            options = ClientOrder.entries.map { order ->
                RailOption(order.label, checked = order == query.order) { actions.show(query.copy(order = order)) }
            },
        ).takeIf { titles },
        RailRow(
            "filter", NextGlyph.FILTER, "Filter",
            value = query.filter.label,
            options = PlayFilter.entries.map { filter ->
                RailOption(filter.label, checked = filter == query.filter) { actions.show(query.copy(filter = filter)) }
            },
        ).takeIf { titles },
        RailRow(
            "layout", if (choices.asList) NextGlyph.LIST else NextGlyph.APPS, "View",
            value = if (choices.asList) "List" else "Grid",
            options = listOf(
                RailOption("Grid", checked = !choices.asList) { actions.arrange(false) },
                RailOption("List", checked = choices.asList) { actions.arrange(true) },
            ),
        ).takeIf { query.view.type != ViewType.CHANNELS },
        moreRow(if (titles) narrowingOptions(choices, actions) else emptyList(), actions),
    )
}

internal fun moreRow(options: List<RailOption>, actions: RailActions) = RailRow(
    "more", NextGlyph.MORE, "More",
    options = options + RailOption("Settings", onChoose = actions.settings) + RailOption("Power", onChoose = actions.power),
)

private fun narrowingOptions(choices: RailChoices, actions: RailActions): List<RailOption> {
    val query = choices.query
    val libraries = listOf(RailOption("All libraries", checked = query.section == null) { actions.show(query.copy(section = null)) }) +
        choices.sections.map { section ->
            RailOption(section.title, checked = section.key == query.section) { actions.show(query.copy(section = section.key)) }
        }
    val runtimes = RUNTIME_LIMITS.map { minutes ->
        RailOption(runtimeLimitLabel(minutes), checked = minutes == query.minutes) { actions.show(query.copy(minutes = minutes)) }
    }
    val section = choices.sections.firstOrNull { it.key == query.section }?.title
    return listOfNotNull(
        RailOption("Library", options = libraries).takeIf { choices.sections.size > 1 },
        RailOption("Runtime", options = runtimes).takeIf { choices.byRuntime },
        actions.save?.let { save ->
            RailOption("Save to Home", options = savedRowNames(query.minutes, section, query.filter).map { name -> RailOption(name) { save(name) } })
        },
    )
}
