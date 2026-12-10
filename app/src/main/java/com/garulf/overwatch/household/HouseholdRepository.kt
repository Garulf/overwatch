package com.garulf.overwatch.household

import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamPresence
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

const val HOUSEHOLD_POLL_MS = 30_000L
const val HOUSEHOLD_SOURCE_TIMEOUT_MS = 20_000L

@OptIn(ExperimentalCoroutinesApi::class)
class HouseholdRepository(
    private val profiles: Flow<List<Profile>>,
    private val active: Flow<ProfileId>,
    private val steamIds: Flow<Map<String, String>>,
    private val plexSessions: suspend () -> List<PlexSession>?,
    private val plexConfigured: Flow<Boolean>,
    private val adminUserId: suspend () -> Long?,
    private val presence: suspend (List<String>) -> Map<String, SteamPresence>?,
    private val steamConfigured: Flow<Boolean>,
    private val lastLaunch: suspend (ProfileId) -> LastLaunch?,
    private val io: CoroutineDispatcher,
    private val pollMs: Long = HOUSEHOLD_POLL_MS,
    private val sourceTimeoutMs: Long = HOUSEHOLD_SOURCE_TIMEOUT_MS,
) {
    private data class Inputs(
        val profiles: List<Profile>,
        val active: ProfileId,
        val steamIds: Map<String, String>,
        val plexConfigured: Boolean,
        val steamConfigured: Boolean,
    )

    private data class Sessions(val list: List<PlexSession>, val failed: Boolean)

    private data class Presence(val byId: Map<String, SteamPresence>, val failed: Boolean)

    private data class Remote(
        val sessions: Sessions = Sessions(emptyList(), failed = false),
        val admin: Long? = null,
        val presence: Presence = Presence(emptyMap(), failed = false),
    )

    private class Memory {
        @Volatile var remote = Remote()
        @Volatile var admin: Long? = null
    }

    fun state(): Flow<HouseholdState> = flow {
        val memory = Memory()
        emitAll(inputs().flatMapLatest { inputs -> ticks().flatMapConcat { poll(inputs, memory) } })
    }

    private fun inputs(): Flow<Inputs> =
        combine(profiles, active, steamIds, plexConfigured, steamConfigured, ::Inputs)

    private fun ticks(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(pollMs)
        }
    }

    /** Emits the local cards at once, then a merged state each time a network source answers. */
    private fun poll(inputs: Inputs, memory: Memory): Flow<HouseholdState> = flow {
        val launches = inputs.profiles.mapNotNull { profile -> lastLaunch(profile.id)?.let { profile.id.value to it } }.toMap()
        var remote = memory.remote.withoutUnconfigured(inputs)
        memory.remote = remote
        emit(stateOf(inputs, remote, launches))
        emitAll(
            updates(inputs, memory).map { update ->
                remote = update(remote)
                memory.remote = remote
                stateOf(inputs, remote, launches)
            },
        )
    }.flowOn(io)

    private fun Remote.withoutUnconfigured(inputs: Inputs): Remote = copy(
        sessions = if (inputs.plexConfigured) sessions else Sessions(emptyList(), failed = false),
        admin = if (inputs.plexConfigured) admin else null,
        presence = if (presenceIds(inputs).isNotEmpty() && inputs.steamConfigured) presence else Presence(emptyMap(), failed = false),
    )

    private fun stateOf(inputs: Inputs, remote: Remote, launches: Map<String, LastLaunch>): HouseholdState {
        val cards = buildHousehold(
            inputs.profiles, inputs.active, remote.sessions.list, remote.admin, remote.presence.byId, inputs.steamIds, launches,
        )
        return HouseholdState(cards, partial = remote.sessions.failed || remote.presence.failed)
    }

    private fun updates(inputs: Inputs, memory: Memory): Flow<(Remote) -> Remote> = channelFlow {
        if (inputs.plexConfigured) {
            launch {
                val list = withTimeoutOrNull(sourceTimeoutMs) { plexSessions() }
                val sessions = if (list == null) Sessions(emptyList(), failed = true) else Sessions(list, failed = false)
                send { it.copy(sessions = sessions) }
            }
            launch {
                val admin = memory.admin ?: withTimeoutOrNull(sourceTimeoutMs) { adminUserId() }
                if (admin != null) memory.admin = admin
                send { it.copy(admin = admin ?: it.admin) }
            }
        }
        val ids = presenceIds(inputs)
        if (inputs.steamConfigured && ids.isNotEmpty()) {
            launch {
                val byId = withTimeoutOrNull(sourceTimeoutMs) { presence(ids) }
                val result = if (byId == null) Presence(emptyMap(), failed = true) else Presence(byId, failed = false)
                send { it.copy(presence = result) }
            }
        }
    }

    private fun presenceIds(inputs: Inputs): List<String> =
        inputs.profiles.mapNotNull { inputs.steamIds[it.id.value] }.distinct()
}
