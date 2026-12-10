package com.garulf.overwatch.ui

import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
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
