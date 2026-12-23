package com.garulf.overwatch.sync

import com.garulf.overwatch.sync.data.Field
import com.garulf.overwatch.sync.data.LAUNCH
import com.garulf.overwatch.sync.data.MAX_SYNCED_LAUNCHES
import com.garulf.overwatch.sync.data.Reconciliation
import com.garulf.overwatch.sync.data.grantId
import com.garulf.overwatch.sync.data.isGrant
import com.garulf.overwatch.sync.data.reconcile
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
        reconciliation: Reconciliation,
    ) {
        val all = load()
        val held = all[person].orEmpty().toMutableMap()
        for ((key, field) in incoming) {
            val current = held[key]
            // If a separate user returns with a different sign-in, present their real copy to
            // the peer for review. The held copy is only a cache while they are away.
            val merged = if (from == null && current != null) {
                reconcile(key, field, current.field) ?: field
            } else reconciliation.merge(key, current?.field, field)
            held[key] = HeldField(merged, source(key, current, merged, from))
        }
        store(all + (person to held.withoutOldLaunches()))
    }

    private fun Map<String, HeldField>.withoutOldLaunches(): Map<String, HeldField> {
        val launches = filterKeys { it.startsWith(LAUNCH) }
        val oldestFirst = compareBy<Map.Entry<String, HeldField>> { it.value.field.value?.toLongOrNull() ?: 0L }
            .thenByDescending { it.key }
        val excess = (launches.size - MAX_SYNCED_LAUNCHES).coerceAtLeast(0)
        return this - launches.entries.sortedWith(oldestFirst).take(excess).map { it.key }.toSet()
    }

    private fun source(key: String, current: HeldField?, merged: Field, from: String?): String? = when {
        !isGrant(key) -> null
        current != null && grantId(key, current.field.value) == grantId(key, merged.value) -> current.from
        else -> from
    }

    @Synchronized fun forget(peer: String) = store(load().mapValues { (_, fields) ->
        fields.mapValues { (_, item) -> if (item.from == peer) item.copy(from = "") else item }
    })

    @Synchronized fun retain(people: Set<String>) = store(load().filterKeys { it in people })

    @Synchronized fun forgetPerson(person: String) = store(load() - person)
}
