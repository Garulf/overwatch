package com.garulf.overwatch.games.ui

import com.garulf.overwatch.apps.canMovePinned
import com.garulf.overwatch.games.GameLists
import com.garulf.overwatch.games.play.GameAction
import com.garulf.overwatch.games.play.GameButtonModel
import com.garulf.overwatch.ui.modal.MenuActionStyle
import com.garulf.overwatch.ui.modal.ModalRow
import com.garulf.overwatch.ui.split.actionGroups

internal const val CHANGE_ARTWORK = "Change SteamGridDB Artwork"

internal enum class TileAction {
    SHORTCUT, PLAY, STOP, ARTWORK, FAVORITE, MANAGE, PIN, LEFT, RIGHT, HIDE, REMOVE_RECENT, WAKE, MOONLIGHT, PROPERTIES,
}

internal data class TileMenu(
    val groups: List<List<ModalRow<TileAction>>>,
    val submenus: Map<TileAction, List<ModalRow<TileAction>>>,
)

internal fun tileMenu(
    item: TileItem,
    lists: GameLists,
    pinned: List<String>,
    game: GameButtonModel? = null,
    shortcut: String? = null,
): TileMenu {
    val primary = when {
        item.app != null -> ModalRow(TileAction.PLAY, if (item.isGame) "Play" else "Launch", style = MenuActionStyle.PLAY)
        game?.ui?.stoppable == true -> ModalRow(TileAction.STOP, "Stop", style = MenuActionStyle.STOP)
        game?.ui?.enabled == true -> ModalRow(TileAction.PLAY, game.ui.label, style = MenuActionStyle.PLAY)
        else -> null
    }
    val manage = buildList {
        val app = item.app
        if (app != null) {
            if (canMovePinned(pinned, app.packageName, -1)) add(ModalRow(TileAction.LEFT, "Move left"))
            if (canMovePinned(pinned, app.packageName, 1)) add(ModalRow(TileAction.RIGHT, "Move right"))
            add(ModalRow(TileAction.HIDE, if (item.isGame) "Hide this game" else "Hide"))
        } else {
            game?.ui?.actionGroups()?.flatten()?.forEach { row ->
                when (row.value) {
                    GameAction.WAKE_PC -> add(ModalRow(TileAction.WAKE, row.label))
                    GameAction.OPEN_MOONLIGHT -> add(ModalRow(TileAction.MOONLIGHT, row.label))
                    GameAction.PROPERTIES, GameAction.STREAM_VIA_MOONLIGHT_APP -> Unit
                }
            }
            add(ModalRow(TileAction.HIDE, if (item.key in lists.hidden) "Remove from Hidden" else "Hide this game"))
        }
    }
    val options = buildList {
        add(ModalRow(TileAction.ARTWORK, CHANGE_ARTWORK))
        if (item.isGame) {
            add(ModalRow(TileAction.FAVORITE, if (item.key in lists.favorites) "Remove from Favorites" else "Add to Favorites"))
        }
        item.app?.let { add(ModalRow(TileAction.PIN, if (it.packageName in pinned) "Unpin" else "Pin to Home")) }
        if (shortcut != null) add(ModalRow(TileAction.SHORTCUT, shortcut))
        if (item.removeRecent != null) add(ModalRow(TileAction.REMOVE_RECENT, "Remove from Recent"))
        add(ModalRow(TileAction.MANAGE, "Manage", style = MenuActionStyle.SUBMENU))
    }
    val properties = listOf(ModalRow(TileAction.PROPERTIES, "Properties..."))
    return TileMenu(listOf(listOfNotNull(primary), options, properties), mapOf(TileAction.MANAGE to manage))
}
