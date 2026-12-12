package com.garulf.overwatch.ui.sound

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager

private val confirmKeys = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)
private val backKeys = setOf(Key.Back, Key.ButtonB, Key.Escape)
private val directions = mapOf(
    Key.DirectionLeft to FocusDirection.Left,
    Key.DirectionRight to FocusDirection.Right,
    Key.DirectionUp to FocusDirection.Up,
    Key.DirectionDown to FocusDirection.Down,
)

/** Must sit at the root of every window: the activity and each Dialog have their own key dispatch. */
@Composable
fun Modifier.uiSoundKeys(): Modifier {
    val sounds = LocalUiSounds.current
    val focusManager = LocalFocusManager.current
    val keys = remember(sounds, focusManager) { SoundKeys(sounds, focusManager) }
    return onPreviewKeyEvent(keys::before).onKeyEvent(keys::unhandled)
}

private class SoundKeys(private val sounds: UiSounds, private val focusManager: FocusManager) {
    private var confirmHeld = false

    fun before(event: KeyEvent): Boolean {
        val native = event.nativeKeyEvent
        val confirm = event.key in confirmKeys
        when (event.type) {
            KeyEventType.KeyDown -> {
                if (confirm) confirmHeld = native.repeatCount > 0
                sounds.beginAction()
            }
            KeyEventType.KeyUp -> when {
                confirm -> {
                    sounds.beginAction()
                    if (!confirmHeld) sounds.play(UiSound.DEFAULT_OK)
                }
                event.key in backKeys -> sounds.beginAction()
            }
        }
        return false
    }

    fun unhandled(event: KeyEvent): Boolean {
        if (event.key in confirmKeys) {
            if (event.type == KeyEventType.KeyUp) sounds.withdraw(UiSound.DEFAULT_OK)
            return false
        }
        val direction = directions[event.key] ?: return false
        if (event.type != KeyEventType.KeyDown || !sounds.navigationAudible) return false
        val native = event.nativeKeyEvent
        val moved = focusManager.moveFocus(direction)
        sounds.navigated(moved, repeat = native.repeatCount > 0, atMs = native.eventTime)
        // A failed move falls through to Compose's own handler, as every D-pad key did before this hook.
        return moved
    }
}
