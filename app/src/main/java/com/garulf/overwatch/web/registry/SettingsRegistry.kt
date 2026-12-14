package com.garulf.overwatch.web.registry

import android.util.Log
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull

data class RegistrySnapshot(val revision: Long, val values: Map<String, JsonElement>)

class SettingsRegistry(val entries: List<SettingEntry>) {
    private val revision = AtomicLong()
    private val byId = entries.associateBy { it.id }

    fun entry(id: String): SettingEntry? = byId[id]

    fun nextRevision(): Long = revision.incrementAndGet()

    fun snapshot(ctx: (Scope) -> EntryContext): Flow<RegistrySnapshot> = flow {
        val contexts = Scope.entries.associateWith(ctx)
        val reads = entries.map { entry -> entry.read(contexts.getValue(entry.scope)).distinctUntilChanged().safely(entry.id) }
        val values = if (reads.isEmpty()) {
            flowOf(emptyMap())
        } else {
            combine(reads) { current -> entries.indices.associate { entries[it].id to current[it] } }
        }
        emitAll(values.distinctUntilChanged().map { RegistrySnapshot(revision.incrementAndGet(), it) })
    }
}

private fun Flow<JsonElement>.safely(id: String): Flow<JsonElement> = catch { error ->
    Log.w("SettingsRegistry", "Reading $id failed", error)
    emit(JsonNull)
}
