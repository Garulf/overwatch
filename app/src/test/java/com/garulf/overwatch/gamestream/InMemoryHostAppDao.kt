package com.garulf.overwatch.gamestream

import com.garulf.overwatch.data.GameSync
import com.garulf.overwatch.data.HostAppDao
import com.garulf.overwatch.data.HostAppEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class InMemoryHostAppDao : HostAppDao {
    private data class State(
        val apps: List<HostAppEntity> = emptyList(),
        val sync: Map<Pair<String, String>, Long> = emptyMap(),
    )

    private val state = MutableStateFlow(State())

    override fun observe(hostId: String): Flow<List<HostAppEntity>> =
        state.map { s -> s.apps.filter { it.hostId == hostId }.sortedBy { it.position } }

    override suspend fun fetchedAt(scope: String, listKey: String): Long? = state.value.sync[scope to listKey]

    override suspend fun deleteApps(hostId: String) = state.update { s -> s.copy(apps = s.apps.filter { it.hostId != hostId }) }

    override suspend fun insertApps(apps: List<HostAppEntity>) = state.update { s ->
        val keys = apps.map { it.hostId to it.appId }.toSet()
        s.copy(apps = s.apps.filter { (it.hostId to it.appId) !in keys } + apps)
    }

    override suspend fun upsertSync(sync: GameSync) = state.update { s ->
        s.copy(sync = s.sync + ((sync.scope to sync.listKey) to sync.fetchedAt))
    }

    override suspend fun deleteSync(hostId: String) = state.update { s ->
        s.copy(sync = s.sync.filterKeys { it.first != hostId })
    }
}
