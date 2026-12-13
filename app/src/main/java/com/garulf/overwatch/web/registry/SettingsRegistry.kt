package com.garulf.overwatch.web.registry

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement

data class RegistrySnapshot(val revision: Long, val values: Map<String, JsonElement>)

class SettingsRegistry(val entries: List<SettingEntry>) {
    private val byId = entries.associateBy { it.id }

    fun entry(id: String): SettingEntry? = byId[id]

    fun snapshot(ctx: (Scope) -> EntryContext): Flow<RegistrySnapshot> = flow {
        val contexts = Scope.entries.associateWith(ctx)
        val reads = entries.map { entry -> entry.read(contexts.getValue(entry.scope)).distinctUntilChanged() }
        var revision = 0L
        val values = if (reads.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(reads) { current -> entries.indices.associate { entries[it].id to current[it] } }
        }
        emitAll(values.distinctUntilChanged().map { RegistrySnapshot(++revision, it) })
    }
}
