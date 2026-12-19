package com.garulf.overwatch.sync

import com.garulf.overwatch.sync.data.Field
import com.garulf.overwatch.sync.data.SyncPreference
import com.garulf.overwatch.sync.data.grantId
import com.garulf.overwatch.sync.data.isGrant
import com.garulf.overwatch.sync.data.meet
import com.garulf.overwatch.sync.data.resolve
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class HeldField(val field: Field, val from: String? = null) {
    override fun toString() = "HeldField(***)"
}

internal class HeldPeople(private val read: () -> String?, private val write: (String) -> Unit) {
    constructor(file: ProtectedFile) : this(file::read, file::write)

    private var cache: Map<String, Map<String, HeldField>>? = null

    private fun load(): Map<String, Map<String, HeldField>> =
        cache ?: (read()?.let { Json.decodeFromString<Map<String, Map<String, HeldField>>>(it) } ?: emptyMap())
            .also { cache = it }

    private fun store(next: Map<String, Map<String, HeldField>>) {
        if (next == load()) return
        write(Json.encodeToString(next))
        cache = next
    }

    @Synchronized fun fields(person: String): Map<String, HeldField> = load()[person].orEmpty()

    @Synchronized fun merge(
        person: String,
        incoming: Map<String, Field>,
        from: String?,
        preference: SyncPreference,
        origin: String,
        winner: SyncPreference? = null,
    ): List<String> {
        val all = load()
        val held = all[person].orEmpty().toMutableMap()
        val conflicts = mutableListOf<String>()
        for ((key, field) in incoming) {
            val current = held[key]
            val merged = when {
                current == null -> field
                winner != null -> meet(key, current.field, field, winner, origin)
                else -> resolve(key, current.field, field, preference, origin)
            }
            if (merged == null) {
                conflicts += key
                continue
            }
            held[key] = HeldField(merged, source(key, current, merged, from))
        }
        store(all + (person to held))
        return conflicts
    }

    private fun source(key: String, current: HeldField?, merged: Field, from: String?): String? = when {
        !isGrant(key) -> null
        current != null && grantId(key, current.field.value) == grantId(key, merged.value) -> current.from
        else -> from
    }

    @Synchronized fun retain(people: Set<String>) = store(load().filterKeys { it in people })

    @Synchronized fun forgetPerson(person: String) = store(load() - person)
}
