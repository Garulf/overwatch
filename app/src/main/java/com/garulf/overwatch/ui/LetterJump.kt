package com.garulf.overwatch.ui

import android.view.KeyEvent
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent

internal fun letterStarts(labels: List<String>): List<Int> {
    var previous: Char? = null
    return labels.indices.filter { index ->
        val letter = labels[index].trimStart().firstOrNull()?.uppercaseChar()?.takeIf(Char::isLetter) ?: '#'
        (letter != previous).also { previous = letter }
    }
}

internal class LetterJump(private val starts: List<Int>) {
    var pending by mutableStateOf<Int?>(null)
    val requester = FocusRequester()

    fun tile(index: Int): Modifier {
        if (starts.size < 2) return Modifier
        return (if (pending == index) Modifier.focusRequester(requester) else Modifier).onPreviewKeyEvent {
            val event = it.nativeKeyEvent
            val forward = when (event.keyCode) {
                KeyEvent.KEYCODE_DPAD_DOWN -> true
                KeyEvent.KEYCODE_DPAD_UP -> false
                else -> return@onPreviewKeyEvent false
            }
            if (event.action != KeyEvent.ACTION_DOWN || event.repeatCount < 1) return@onPreviewKeyEvent false
            if (event.repeatCount % 5 == 1 && pending == null) {
                pending = if (forward) starts.firstOrNull { start -> start > index }
                    else starts.lastOrNull { start -> start < index }
            }
            true
        }
    }
}

@Composable
internal fun rememberLetterJump(state: LazyGridState, labels: List<String>, offset: Int = 0): LetterJump {
    val jump = remember(labels) { LetterJump(letterStarts(labels)) }
    val target = jump.pending
    LaunchedEffect(jump, target, offset) {
        if (target == null) return@LaunchedEffect
        state.scrollToItem(target + offset)
        repeat(12) {
            withFrameNanos {}
            if (jump.requester.requestFocusIfAttached()) {
                jump.pending = null
                return@LaunchedEffect
            }
        }
        jump.pending = null
    }
    return jump
}
