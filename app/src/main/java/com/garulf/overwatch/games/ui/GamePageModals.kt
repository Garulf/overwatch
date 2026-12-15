package com.garulf.overwatch.games.ui

import androidx.compose.runtime.Composable
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.play.GAME_CHOICES_TITLE
import com.garulf.overwatch.ui.split.SplitButtonUi
import com.garulf.overwatch.ui.split.SplitModalLayer
import com.garulf.overwatch.ui.split.SplitModalState
import com.garulf.overwatch.ui.split.SplitRow

private sealed interface PageAction<out A> {
    data object Artwork : PageAction<Nothing>
    data class Game<A>(val action: A) : PageAction<A>
}

@Composable
internal fun <P, A> GamePageModals(
    ui: SplitButtonUi<P, A>?,
    game: LibraryGame?,
    modals: SplitModalState,
    onPick: (P) -> Unit,
    onAction: (A) -> Unit,
) {
    if (ui == null || game == null) return
    val options = LocalTileOptions.current
    val rows = buildList<SplitRow<P, PageAction<A>>> {
        add(SplitRow.Action(PageAction.Artwork, CHANGE_ARTWORK))
        add(SplitRow.Divider)
        for (row in ui.rows) {
            when (row) {
                is SplitRow.Pick -> add(row)
                is SplitRow.Action -> add(SplitRow.Action(PageAction.Game(row.action), row.label, row.tag))
                SplitRow.Divider -> add(SplitRow.Divider)
            }
        }
    }
    val menu = SplitButtonUi(ui.label, ui.tone, ui.default, rows, ui.enabled, ui.stoppable)
    SplitModalLayer(menu, GAME_CHOICES_TITLE, game.title, modals, onPick) { action ->
        when (action) {
            PageAction.Artwork -> options.open(TileItem(game), artwork = true)
            is PageAction.Game -> onAction(action.action)
        }
    }
}
