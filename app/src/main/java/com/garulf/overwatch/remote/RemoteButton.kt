package com.garulf.overwatch.remote

import android.view.KeyEvent
import androidx.activity.ComponentActivity

/** Does what a remote's own [action] button would do in a player. Returns false for a button a player has no use for. */
internal fun ComponentActivity.pressInPlayer(action: RemoteAction): Boolean {
    val code = when (action) {
        RemoteAction.BACK -> {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        RemoteAction.VOLUME_DOWN, RemoteAction.VOLUME_UP, RemoteAction.MUTE -> return sendAudioCommand(action)
        RemoteAction.PLAY_PAUSE -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        RemoteAction.NEXT -> KeyEvent.KEYCODE_MEDIA_NEXT
        RemoteAction.PREVIOUS -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        else -> action.keyCode ?: return false
    }
    val down = KeyEvent(KeyEvent.ACTION_DOWN, code)
    dispatchKeyEvent(down)
    dispatchKeyEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
    return true
}
