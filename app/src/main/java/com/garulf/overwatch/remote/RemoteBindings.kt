package com.garulf.overwatch.remote

import android.view.KeyEvent
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import kotlinx.serialization.Serializable

@Serializable
internal data class RemoteBindings(
    val owner: List<Binding> = emptyList(),
    val allowOverrides: Boolean = false,
    val overrides: Map<String, List<Binding>> = emptyMap(),
) {
    fun withPersonal(id: String, personal: List<Binding>) = copy(
        overrides = if (personal.isEmpty()) overrides - id else overrides + (id to personal),
    )
}

internal interface RemoteBindingStore {
    fun snapshot(): RemoteBindings
    fun applySync(before: RemoteBindings, after: RemoteBindings)
}

private val packageId = Regex("[a-zA-Z0-9_]+(\\.[a-zA-Z0-9_]+)*")

internal fun validateBindings(bindings: List<Binding>) {
    require(bindings.size <= 128)
    var layout = RemoteLayout()
    for (binding in bindings) {
        require(binding.action != RemoteAction.SCENE && binding.sceneKey == null)
        val key = binding.key
        require(key.code >= 0 && key.scan >= 0 && (key.code != KeyEvent.KEYCODE_UNKNOWN || key.scan != 0))
        binding.packageName?.let { require(it.length <= 255 && packageId.matches(it)) }
        layout = layout.assign(binding)
    }
    require(layout.bindings == bindings)
}

internal data class RemoteEditorState(
    val profile: ProfileId?,
    val owner: Boolean,
    val allowOverrides: Boolean,
    val layout: RemoteLayout,
    val editable: List<Binding>,
) {
    val canEdit get() = profile != null && (owner || allowOverrides)
}

// The owner process identifies the caller through Android, never from the edit.
@Serializable
internal data class PersonalEdit(val before: List<Binding>, val after: List<Binding>)

@Serializable
internal data class ManagedRemote(
    val owner: List<Binding>,
    val allowOverrides: Boolean,
    val personal: List<Binding>,
)

private val ownerId = OWNER_SEED.id.value
internal const val MANAGED = "managed"

private val Binding.slot: String
    get() = if (button == RemoteButton.EXTRA) "$model/$button/${key.code}/${key.scan}" else "$model/$button"

@Serializable
internal data class RemotePreferences(
    val bindings: RemoteBindings = RemoteBindings(),
    val learned: Map<String, Map<String, RemoteKey>> = emptyMap(),
    val models: Map<String, RemoteModel> = emptyMap(),
    val paused: Set<String> = emptySet(),
    val pending: PersonalEdit? = null,
    val localScenes: Map<String, List<Binding>> = emptyMap(),
) {
    init {
        for (scenes in localScenes.values) {
            require(scenes.all { it.action == RemoteAction.SCENE })
            scenes.fold(RemoteLayout(), RemoteLayout::assign)
        }
    }

    fun defaults() = bindings.owner.map { it.copy(key = learned[ownerId]?.get(it.slot) ?: it.key) }

    fun portableLayer(id: String): List<Binding> {
        if (id == ownerId) return defaults()
        val inherited = defaults().associate { it.slot to it.key }
        return bindings.overrides[id].orEmpty().map {
            it.copy(key = learned[id]?.get(it.slot) ?: inherited[it.slot] ?: it.key)
        }
    }

    private fun layer(id: String): List<Binding> {
        val layout = RemoteLayout(bindings = portableLayer(id))
        return localScenes[id].orEmpty().fold(layout, RemoteLayout::assign).bindings
    }

    fun withScenes(id: String, scenes: List<Binding>) = copy(
        localScenes = if (scenes.isEmpty()) localScenes - id else localScenes + (id to scenes),
    )

    fun editor(profile: ProfileId?, secondary: Boolean, confirmed: Boolean): RemoteEditorState {
        val owner = !secondary && profile?.isOwner == true
        val id = if (secondary) MANAGED else profile?.value
        val allowed = confirmed && bindings.allowOverrides
        val base = layer(ownerId)
        val personal = if (id == null || owner || !allowed) emptyList() else layer(id)
        val model = models[id] ?: models[ownerId] ?: RemoteModel.ONN
        val layout = RemoteLayout(model, base, id !in paused)
        return RemoteEditorState(
            profile, owner, allowed, personal.fold(layout, RemoteLayout::assign),
            if (owner) base else personal,
        )
    }

    fun withLayer(id: String, local: List<Binding>): RemotePreferences {
        require(local.none { it.action == RemoteAction.SCENE || it.sceneKey != null })
        val inherited = if (id == ownerId) emptyMap() else defaults().associate { it.slot to it.key }
        val keys = local.filter { it.key.descriptor.isNotEmpty() && it.key != inherited[it.slot] }
            .associate { it.slot to it.key }
        val previous = if (id == ownerId) bindings.owner else bindings.overrides[id].orEmpty()
        val portable = local.map { it.copy(key = it.key.copy(descriptor = "")) }
        return copy(
            bindings = if (id == ownerId) bindings.copy(owner = portable) else bindings.withPersonal(id, portable),
            learned = if (keys.isEmpty()) learned - id else learned + (id to keys),
            pending = if (id == MANAGED) PersonalEdit(pending?.before ?: previous, portable) else pending,
        )
    }

    fun withEnabled(id: String, enabled: Boolean) = copy(paused = if (enabled) paused - id else paused + id)

    fun withBindings(next: RemoteBindings): RemotePreferences {
        val retained = learned.mapValues { (id, keys) ->
            val layer = if (id == ownerId) next.owner else next.overrides[id].orEmpty()
            keys.filterKeys { slot -> layer.any { it.slot == slot } }
        }.filterValues { it.isNotEmpty() }
        return copy(bindings = next, learned = retained)
    }
}
