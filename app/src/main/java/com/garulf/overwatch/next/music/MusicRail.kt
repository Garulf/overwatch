package com.garulf.overwatch.next.music

import com.garulf.overwatch.music.MusicOrder
import com.garulf.overwatch.music.MusicPlayer
import com.garulf.overwatch.music.MusicShelf
import com.garulf.overwatch.music.MusicUiState
import com.garulf.overwatch.music.MusicView
import com.garulf.overwatch.next.section.RailLinks
import com.garulf.overwatch.next.section.moreRow
import com.garulf.overwatch.next.section.searchRow
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.ui.RailOption
import com.garulf.overwatch.next.ui.RailRow

internal const val PLAYER_ROW = "player"
internal const val OPEN_APP_LABEL = "Then open Music Assistant TV"

internal class MusicRailActions(
    val links: RailLinks,
    val show: (MusicView) -> Unit,
    val playAll: (shuffle: Boolean) -> Unit,
    val choosePlayer: (MusicPlayer) -> Unit,
    val setOpenApp: ((Boolean) -> Unit)?,
)

internal fun musicRows(state: MusicUiState, actions: MusicRailActions): List<RailRow> {
    val view = state.view
    val shelf = view as? MusicView.Shelf
    return listOfNotNull(
        searchRow(actions.links),
        RailRow(
            "browse", NextGlyph.BROWSE, "Browse",
            value = shelf?.shelf?.title,
            options = MusicShelf.entries.map { option ->
                RailOption(option.title, checked = option == shelf?.shelf) { actions.show(shelf.on(option)) }
            },
        ),
        shelf?.takeIf { it.shelf.orders.isNotEmpty() }?.let { sortRow(it, actions) },
        shelf?.takeIf { it.shelf != MusicShelf.RECENT }?.let { filterRow(it, actions) },
        RailRow("play", NextGlyph.PLAY, "Play all") { actions.playAll(false) }.takeIf { shelf == null },
        RailRow("shuffle", NextGlyph.SHUFFLE, "Shuffle") { actions.playAll(true) }.takeIf { shelf == null },
        playerRow(state, actions),
        moreRow(emptyList(), actions.links),
    )
}

/** Keeps the order and filter when moving to another shelf that has them too. */
private fun MusicView.Shelf?.on(shelf: MusicShelf) = MusicView.Shelf(
    shelf,
    order = this?.order?.takeIf { it in shelf.orders } ?: MusicOrder.NAME,
    favorites = this?.favorites == true && shelf != MusicShelf.RECENT,
)

private fun sortRow(view: MusicView.Shelf, actions: MusicRailActions) = RailRow(
    "sort", NextGlyph.SORT, "Sort by",
    value = view.order.label,
    options = view.shelf.orders.map { order ->
        RailOption(order.label, checked = order == view.order) { actions.show(view.copy(order = order)) }
    },
)

private fun filterRow(view: MusicView.Shelf, actions: MusicRailActions) = RailRow(
    "filter", NextGlyph.FILTER, "Filter",
    value = if (view.favorites) "Favorites" else "All",
    options = listOf(false to "All", true to "Favorites").map { (favorites, label) ->
        RailOption(label, checked = favorites == view.favorites) { actions.show(view.copy(favorites = favorites)) }
    },
)

private fun playerRow(state: MusicUiState, actions: MusicRailActions): RailRow {
    val players = state.players.map { player ->
        RailOption(if (player.available) player.name else "${player.name} (offline)", checked = player.id == state.player) {
            actions.choosePlayer(player)
        }
    }
    val app = actions.setOpenApp?.let { set -> RailOption(OPEN_APP_LABEL, checked = state.openApp) { set(!state.openApp) } }
    return RailRow(
        PLAYER_ROW, NextGlyph.SPEAKER, "Play on",
        value = state.players.firstOrNull { it.id == state.player }?.name,
        options = players + listOfNotNull(app),
    )
}
