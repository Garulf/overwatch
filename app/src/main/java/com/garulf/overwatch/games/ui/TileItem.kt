package com.garulf.overwatch.games.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.LibraryGame
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.isNativeGame
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints

internal data class TileItem(
    val key: String,
    val title: String,
    val app: LaunchableApp? = null,
    val removeRecent: (() -> Unit)? = null,
) {
    constructor(app: LaunchableApp) : this(app.itemKey, app.label, app)
    constructor(game: LibraryGame) : this(game.key, game.title, (game as? NativeGame)?.app)

    val isGame get() = app == null || app.isNativeGame()
    val kinds get() = if (isGame) GridKind.entries else listOf(GridKind.HEADER, GridKind.COVER)
}

internal class TileOptions {
    var item by mutableStateOf<TileItem?>(null)
        private set
    var action by mutableStateOf<TileAction?>(null)
        private set
    val editing get() = action == TileAction.ARTWORK

    fun open(target: TileItem, artwork: Boolean = false) {
        item = target
        action = TileAction.ARTWORK.takeIf { artwork }
    }

    fun play(game: TileItem) {
        item = game
        action = TileAction.PLAY
    }

    fun close() {
        item = null
        action = null
    }
}

internal val LocalTileOptions = staticCompositionLocalOf { TileOptions() }

private val optionsHint = FooterHint(FooterButton.HoldOk, "Options")

@Composable
internal fun Modifier.tileClick(
    item: TileItem?,
    onClick: () -> Unit,
    okLabel: String = "Open",
    onOptions: (() -> Unit)? = null,
): Modifier {
    if (item == null && onOptions == null) return clickable(interactionSource = null, indication = null, onClick = onClick)
    val options = LocalTileOptions.current
    return footerHints(FooterHint.ok(okLabel), optionsHint)
        .combinedClickable(
            interactionSource = null,
            indication = null,
            onClick = onClick,
            onLongClickLabel = "Options",
            onLongClick = onOptions ?: { options.open(requireNotNull(item)) },
        )
}
