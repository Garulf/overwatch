package com.garulf.overwatch.ui.modal

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf

/** Counts the dialogs, PIN pads and text entries on screen, so a prompt that would interrupt them can wait. */
class ModalTracker {
    private var open by mutableIntStateOf(0)

    val anyOpen: Boolean get() = open > 0

    internal fun opened() {
        open++
    }

    internal fun closed() {
        open--
    }
}

val LocalModalTracker = staticCompositionLocalOf { ModalTracker() }

@Composable
fun RegisterModal() {
    val tracker = LocalModalTracker.current
    DisposableEffect(tracker) {
        tracker.opened()
        onDispose { tracker.closed() }
    }
}
