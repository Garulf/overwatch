package com.garulf.overwatch.remote

import android.content.SharedPreferences
import android.view.KeyEvent
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val LAYOUT_KEY = "layout"
private const val PROFILES_KEY = "profile_layouts"
private const val PAUSE_HOLD_MS = 3_000L
internal const val PAUSED_MESSAGE = "Remote bindings paused. Turn them back on in Settings > Device."

internal class RemoteControls(
    private val preferences: SharedPreferences,
    internal val apps: StateFlow<List<LaunchableApp>?>,
    private val active: StateFlow<ProfileId?>,
    private val secondary: Boolean = false,
) : RemoteBindingStore {
    private var saved = load()
    private var confirmed = !secondary
    private val current = MutableStateFlow(saved.editor(active.value, secondary, confirmed))
    internal val editor: StateFlow<RemoteEditorState> = current
    internal val layout: RemoteLayout get() = current.value.layout
    internal val systemActions = MutableStateFlow<Set<Int>>(emptySet())
    internal var launcher: LauncherRemote? = null
    internal var listening: ((RemoteKey) -> Unit)? = null

    private fun load(): RemotePreferences {
        val values = preferences.all
        val defaults = RemotePreferences()
        return try {
            (values[PROFILES_KEY] as? String)?.let { return Json.decodeFromString<RemotePreferences>(it) }
            val old = Json.decodeFromString<RemoteLayout>(values[LAYOUT_KEY] as? String ?: return defaults)
            val id = if (secondary) MANAGED else OWNER_SEED.id.value
            defaults.copy(models = mapOf(id to old.model)).withEnabled(id, old.enabled).withLayer(id, old.bindings)
        } catch (_: IllegalArgumentException) {
            defaults
        }
    }

    @Synchronized fun refresh() {
        current.value = saved.editor(active.value, secondary, confirmed)
    }

    private fun store(next: RemotePreferences) {
        if (next == saved) return
        preferences.edit().putString(PROFILES_KEY, Json.encodeToString(next)).remove(LAYOUT_KEY).apply()
        saved = next
        refresh()
    }

    private fun isCurrent(state: RemoteEditorState) =
        state.profile != null && active.value == state.profile && current.value == state

    private fun layer(state: RemoteEditorState) = if (secondary) MANAGED else requireNotNull(state.profile).value

    @Synchronized fun setAllowOverrides(state: RemoteEditorState, enabled: Boolean) {
        if (!isCurrent(state) || !state.owner) return
        store(saved.copy(bindings = saved.bindings.copy(allowOverrides = enabled)))
    }

    @Synchronized fun setModel(state: RemoteEditorState, model: RemoteModel) {
        if (!isCurrent(state) || !state.canEdit) return
        store(saved.copy(models = saved.models + (layer(state) to model)))
    }

    @Synchronized fun setEnabled(state: RemoteEditorState, enabled: Boolean) {
        if (!isCurrent(state) || !state.canEdit && !enabled) return
        store(saved.withEnabled(layer(state), enabled))
    }

    @Synchronized private fun edit(
        state: RemoteEditorState,
        localOnly: Boolean = false,
        update: (RemoteLayout) -> RemoteLayout,
    ) {
        if (!isCurrent(state) || !state.canEdit) return
        val id = layer(state)
        fun changed(bindings: List<Binding>) = update(state.layout.copy(bindings = bindings)).bindings
        // A scene shadows the synced action on this TV. Removing it reveals the latest shared action.
        val scenes = changed(saved.localScenes[id].orEmpty()).filter { it.action == RemoteAction.SCENE }
        val next = if (localOnly) saved else saved.withLayer(id, changed(saved.portableLayer(id)))
        store(next.withScenes(id, scenes))
    }

    fun assign(state: RemoteEditorState, original: Binding?, binding: Binding) =
        edit(state, localOnly = binding.action == RemoteAction.SCENE) {
            (if (original == null) it else it.clear(original)).assign(binding)
        }

    fun clear(state: RemoteEditorState, original: Binding) =
        edit(state, localOnly = original.action == RemoteAction.SCENE) { it.clear(original) }

    fun reset(state: RemoteEditorState) = edit(state) { it.reset() }

    @Synchronized fun forget(profile: ProfileId) {
        require(!profile.isOwner)
        val id = profile.value
        store(saved.withLayer(id, emptyList()).withScenes(id, emptyList()).withEnabled(id, true).copy(models = saved.models - id))
    }

    @Synchronized override fun snapshot() = if (secondary) RemoteBindings() else saved.bindings

    @Synchronized override fun applySync(before: RemoteBindings, after: RemoteBindings) {
        if (secondary) return
        val now = saved.bindings
        var next = now.copy(
            owner = if (now.owner == before.owner) after.owner else now.owner,
            allowOverrides = if (now.allowOverrides == before.allowOverrides) after.allowOverrides else now.allowOverrides,
        )
        for (id in before.overrides.keys + after.overrides.keys) {
            if (before.overrides[id] == now.overrides[id]) next = next.withPersonal(id, after.overrides[id].orEmpty())
        }
        store(saved.withBindings(next))
    }

    @Synchronized fun forManaged(profile: ProfileId, edit: PersonalEdit?): ManagedRemote {
        require(!secondary && !profile.isOwner)
        val id = profile.value
        val now = saved.bindings
        if (edit != null && now.allowOverrides && now.overrides[id].orEmpty() == edit.before) {
            validateBindings(edit.after)
            require(edit.after.all { it.key.descriptor.isEmpty() })
            store(saved.withBindings(now.withPersonal(id, edit.after)))
        }
        return ManagedRemote(saved.defaults(), now.allowOverrides, saved.bindings.overrides[id].orEmpty())
    }

    @Synchronized fun pendingEdit() = saved.pending.takeIf { confirmed && saved.bindings.allowOverrides }

    @Synchronized fun disconnectManaged() {
        if (!secondary || !confirmed) return
        confirmed = false
        refresh()
    }

    @Synchronized fun receiveManaged(view: ManagedRemote, sent: PersonalEdit?) {
        check(secondary)
        val pending = saved.pending
        val remaining = when {
            pending == null || pending == sent -> null
            sent != null && view.personal == sent.after -> pending.copy(before = view.personal)
            else -> pending
        }
        val next = RemoteBindings(view.owner, view.allowOverrides).withPersonal(MANAGED, remaining?.after ?: view.personal)
        val wasConfirmed = confirmed
        confirmed = true
        if (saved.bindings != next || saved.pending != remaining) store(saved.withBindings(next).copy(pending = remaining))
        else if (!wasConfirmed) refresh()
    }

    internal fun capture(key: RemoteKey): KeyHandler? {
        val listener = listening ?: return null
        val state = current.value
        if (!state.canEdit || !isCurrent(state)) return null
        return onRelease { if (listening === listener && isCurrent(state)) listener(key) }
    }

    @Synchronized internal fun pauseOnBack(event: KeyEvent, notify: () -> Unit): Boolean {
        val state = current.value
        if (event.keyCode != KeyEvent.KEYCODE_BACK || event.action != KeyEvent.ACTION_UP || event.isCanceled ||
            event.eventTime - event.downTime < PAUSE_HOLD_MS || !state.layout.enabled || state.layout.bindings.isEmpty() ||
            !isCurrent(state)
        ) return false
        store(saved.withEnabled(layer(state), false))
        notify()
        return true
    }

    internal fun overApp(key: RemoteKey, onPauseBindings: () -> Unit, run: (Binding) -> Unit): KeyHandler? {
        val state = current.value
        val binding = state.layout.resolve(key) ?: return null
        val target = binding.action.globalAction
        if (target != null && target !in systemActions.value) return null
        return binding.trigger {
            if (stillActive(state) && !pauseOnBack(it, onPauseBindings) && launcher == null && layout.resolve(key) == binding) {
                run(binding)
            }
        }
    }

    fun stillActive(state: RemoteEditorState) =
        state.profile == active.value && (state.owner || state.allowOverrides == editor.value.allowOverrides)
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
        val state = controls.editor.value
        val layout = state.layout
        if (!layout.enabled || layout.bindings.isEmpty() || !active()) return null
        fun allowed() = active() && controls.stillActive(state)
        val binding = layout.resolve(key) ?: return null
        if (key.code == KeyEvent.KEYCODE_BACK) {
            return onRelease { event ->
                if (!allowed()) return@onRelease
                if (!controls.pauseOnBack(event, onPauseBindings)) tap(binding, event)
            }
        }
        val target = binding.action.keyCode
        if (target == null || key.code == KeyEvent.KEYCODE_HOME) {
            return binding.trigger { if (allowed()) tap(binding, it) }
        }
        return { event ->
            if (allowed()) sendKey(event.withCode(target))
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
