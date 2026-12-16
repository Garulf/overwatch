package com.garulf.overwatch.remote

import android.content.SharedPreferences
import android.view.KeyEvent
import com.garulf.overwatch.apps.LaunchableApp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val LAYOUT_KEY = "layout"
private const val PAUSE_HOLD_MS = 3_000L
internal const val PAUSED_MESSAGE = "Remote bindings paused. Turn them back on in Settings > Device > Remote buttons."

internal class RemoteControls(
    private val preferences: SharedPreferences,
    internal val apps: StateFlow<List<LaunchableApp>?>,
) {
    private val current = MutableStateFlow(
        (preferences.all[LAYOUT_KEY] as? String)?.let {
            try {
                Json.decodeFromString<RemoteLayout>(it)
            } catch (_: IllegalArgumentException) {
                null
            }
        } ?: RemoteLayout(),
    )
    internal val layout: StateFlow<RemoteLayout> = current
    internal val systemActions = MutableStateFlow<Set<Int>>(emptySet())
    internal var launcher: LauncherRemote? = null
    internal var listening: ((RemoteKey) -> Unit)? = null

    internal fun save(next: RemoteLayout) {
        preferences.edit().putString(LAYOUT_KEY, Json.encodeToString(next)).apply()
        current.value = next
    }

    internal fun capture(key: RemoteKey): KeyHandler? {
        val listener = listening ?: return null
        return onRelease { if (listening === listener) listener(key) }
    }

    internal fun pauseOnBack(event: KeyEvent, notify: () -> Unit): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK || event.action != KeyEvent.ACTION_UP || event.isCanceled ||
            event.eventTime - event.downTime < PAUSE_HOLD_MS || !current.value.enabled || current.value.bindings.isEmpty()
        ) return false
        save(current.value.copy(enabled = false))
        notify()
        return true
    }

    internal fun overApp(key: RemoteKey, onPauseBindings: () -> Unit, run: (Binding) -> Unit): KeyHandler? {
        val binding = current.value.resolve(key) ?: return null
        val target = binding.action.globalAction
        if (target != null && target !in systemActions.value) return null
        return binding.trigger {
            if (!pauseOnBack(it, onPauseBindings) && launcher == null && current.value.resolve(key) == binding) run(binding)
        }
    }
}

internal typealias KeyHandler = (KeyEvent) -> Unit

/** Keep both halves of an intercepted press together even when the first one changes focus. */
internal class KeyPresses {
    private data class Source(val device: Int, val code: Int, val scan: Int)
    private val pending = mutableMapOf<Source, KeyHandler>()

    fun dispatch(event: KeyEvent, choose: () -> KeyHandler?): Boolean {
        val source = Source(event.deviceId, event.keyCode, event.scanCode)
        val handler = when {
            event.action == KeyEvent.ACTION_UP -> pending.remove(source)
            event.action != KeyEvent.ACTION_DOWN -> null
            event.repeatCount > 0 -> pending[source]
            else -> {
                pending.remove(source)
                choose()?.also { pending[source] = it }
            }
        } ?: return false
        handler(event)
        return true
    }

    fun clear() = pending.clear()
}

internal fun onRelease(action: KeyHandler): KeyHandler = { event ->
    if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) action(event)
}

private fun Binding.trigger(run: KeyHandler): KeyHandler {
    if (key.code == KeyEvent.KEYCODE_HOME || key.code == KeyEvent.KEYCODE_BACK) return onRelease(run)
    return when (action) {
        RemoteAction.VOLUME_UP, RemoteAction.VOLUME_DOWN,
        RemoteAction.UP, RemoteAction.DOWN, RemoteAction.LEFT, RemoteAction.RIGHT ->
            { event -> if (event.action == KeyEvent.ACTION_DOWN) run(event) }
        else -> onRelease(run)
    }
}

internal class LauncherRemote(
    private val controls: RemoteControls,
    private val allowed: () -> Boolean,
    private val sendKey: KeyHandler,
    private val runAction: (Binding) -> Unit,
    private val onPauseBindings: () -> Unit,
) {
    private fun active() = controls.launcher === this && allowed()

    fun watchBack(event: KeyEvent) {
        if (event.keyCode == KeyEvent.KEYCODE_BACK && active()) controls.pauseOnBack(event, onPauseBindings)
    }

    fun handler(key: RemoteKey): KeyHandler? {
        val layout = controls.layout.value
        if (!layout.enabled || layout.bindings.isEmpty() || !active()) return null
        val binding = layout.resolve(key) ?: return null
        if (key.code == KeyEvent.KEYCODE_BACK) {
            return onRelease { event ->
                if (!active()) return@onRelease
                if (!controls.pauseOnBack(event, onPauseBindings)) tap(binding, event)
            }
        }
        val target = binding.action.keyCode
        if (target == null || key.code == KeyEvent.KEYCODE_HOME) {
            return binding.trigger { if (active()) tap(binding, it) }
        }
        return { event ->
            if (active()) sendKey(event.withCode(target))
        }
    }

    private fun tap(binding: Binding, event: KeyEvent) {
        val target = binding.action.keyCode
        if (target == null) runAction(binding) else tapKey(event, target)
    }

    private fun tapKey(event: KeyEvent, target: Int) {
        val up = event.withCode(target)
        sendKey(KeyEvent.changeAction(up, KeyEvent.ACTION_DOWN))
        sendKey(up)
    }
}

private fun KeyEvent.withCode(target: Int) = KeyEvent(
    downTime, eventTime, action, target, repeatCount, metaState, deviceId, 0, flags, source,
)
