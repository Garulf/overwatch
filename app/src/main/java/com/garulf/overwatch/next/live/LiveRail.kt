package com.garulf.overwatch.next.live

import com.garulf.overwatch.next.section.RailLinks
import com.garulf.overwatch.next.section.moreRow
import com.garulf.overwatch.next.section.searchRow
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.ui.RailOption
import com.garulf.overwatch.next.ui.RailRow
import com.garulf.overwatch.plex.live.LiveUiState
import com.garulf.overwatch.plex.live.LiveView

internal fun liveRows(state: LiveUiState, links: RailLinks, show: (LiveView) -> Unit): List<RailRow> {
    fun option(view: LiveView) = RailOption(view.title, checked = view == state.view) { show(view) }
    val views = listOf(LiveView.Guide, LiveView.OnNow, LiveView.Favorites)
    val categories = state.categories.map(LiveView::InCategory)
    return listOfNotNull(
        searchRow(links),
        RailRow("browse", NextGlyph.BROWSE, "Browse", value = state.view.takeIf { it in views }?.title, options = views.map(::option)),
        RailRow(
            "category", NextGlyph.FILTER, "Category",
            value = (state.view as? LiveView.InCategory)?.title,
            options = categories.map(::option),
        ).takeIf { categories.isNotEmpty() },
        moreRow(emptyList(), links),
    )
}
