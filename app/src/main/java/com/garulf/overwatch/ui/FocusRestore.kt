package com.garulf.overwatch.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type

/** The id of the item to focus again when a screen comes back from a page or the side menu. */
class RestorePoint(var id: String?) {
    companion object {
        val Saver = Saver<RestorePoint, String>(
            save = { it.id ?: "" },
            restore = { RestorePoint(it.ifEmpty { null }) },
        )
    }
}

/** Consumes Left when [onLeft] is set, calling it on key down: the first column hands Left to the side menu. */
fun consumeLeft(event: KeyEvent, onLeft: (() -> Unit)?): Boolean {
    if (onLeft == null || event.key != Key.DirectionLeft) return false
    if (event.type == KeyEventType.KeyDown) onLeft()
    return true
}

/** A lazy grid can restore its inner focus group without restoring the tile inside it. */
internal class LibraryGridFocus {
    val group = FocusRequester()
    var entry by mutableStateOf(group)
        private set

    @Composable
    fun firstRow(tab: FocusRequester): Modifier {
        val tile = remember { FocusRequester() }
        DisposableEffect(this, tile) {
            onDispose { if (entry === tile) entry = group }
        }
        return Modifier.focusRequester(tile)
            .onFocusChanged { if (it.isFocused) entry = tile }
            .focusProperties { up = tab }
    }
}

internal val LocalPageMenu = staticCompositionLocalOf<((FocusRequester) -> Unit)?> { null }

@Composable
internal fun Modifier.pageMenuEdge(first: Boolean = true): Modifier {
    if (!first) return this
    val open = LocalPageMenu.current ?: return this
    val opener = remember { FocusRequester() }
    return focusRequester(opener).onPreviewKeyEvent { event -> consumeLeft(event) { open(opener) } }
}
