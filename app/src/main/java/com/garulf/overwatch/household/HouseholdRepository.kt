package com.garulf.overwatch.household

import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamPresence
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

const val HOUSEHOLD_POLL_MS = 30_000L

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
) {
    private data class Inputs(
        val profiles: List<Profile>,
        val active: ProfileId,
        val steamIds: Map<String, String>,
        val plexConfigured: Boolean,
        val steamConfigured: Boolean,
    )

    private class Sessions(val list: List<PlexSession>, val failed: Boolean)

    private class Presence(val byId: Map<String, SteamPresence>, val failed: Boolean)

    fun state(): Flow<HouseholdState> = flow {
        var admin: Long? = null
        var adminAsked = false
        val askAdmin: suspend () -> Long? = {
            if (!adminAsked) {
                admin = adminUserId()
                adminAsked = true
            }
            admin
        }
        emitAll(inputs().flatMapLatest { inputs -> ticks().map { withContext(io) { load(inputs, askAdmin) } } })
    }

    private fun inputs(): Flow<Inputs> =
        combine(profiles, active, steamIds, plexConfigured, steamConfigured, ::Inputs)

    private fun ticks(): Flow<Unit> = flow {
        while (true) {
            emit(Unit)
            delay(pollMs)
        }
    }

    private suspend fun load(inputs: Inputs, askAdmin: suspend () -> Long?): HouseholdState {
        val sessions = loadSessions(inputs)
        val admin = if (sessions.failed || !inputs.plexConfigured) null else askAdmin()
        val presence = loadPresence(inputs)
        val launches = inputs.profiles.mapNotNull { profile -> lastLaunch(profile.id)?.let { profile.id.value to it } }.toMap()
        val cards = buildHousehold(inputs.profiles, inputs.active, sessions.list, admin, presence.byId, inputs.steamIds, launches)
        return HouseholdState(cards, partial = sessions.failed || presence.failed)
    }

    private suspend fun loadSessions(inputs: Inputs): Sessions {
        if (!inputs.plexConfigured) return Sessions(emptyList(), failed = false)
        val list = plexSessions() ?: return Sessions(emptyList(), failed = true)
        return Sessions(list, failed = false)
    }

    private suspend fun loadPresence(inputs: Inputs): Presence {
        val ids = inputs.profiles.mapNotNull { inputs.steamIds[it.id.value] }.distinct()
        if (!inputs.steamConfigured || ids.isEmpty()) return Presence(emptyMap(), failed = false)
        val byId = presence(ids) ?: return Presence(emptyMap(), failed = true)
        return Presence(byId, failed = false)
    }
}
