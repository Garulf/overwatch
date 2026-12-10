package com.garulf.overwatch.household

import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.steam.SteamPresence

data class LastLaunch(val title: String?, val at: Long)

sealed interface HouseholdActivity {
    data class Watching(val session: PlexSession) : HouseholdActivity
    data class Playing(val presence: SteamPresence) : HouseholdActivity
    data class LastHere(val launch: LastLaunch) : HouseholdActivity
}

data class HouseholdCard(val profile: Profile, val you: Boolean, val activity: HouseholdActivity?)

data class HouseholdState(val cards: List<HouseholdCard>, val partial: Boolean)

private const val SERVER_LOCAL_OWNER_ID = 1L

fun buildHousehold(
    profiles: List<Profile>,
    active: ProfileId,
    sessions: List<PlexSession>,
    adminUserId: Long?,
    presence: Map<String, SteamPresence>,
    steamIds: Map<String, String>,
    launches: Map<String, LastLaunch>,
): List<HouseholdCard> = profiles.map { profile ->
    val own = sessions.filter { it.userId != null && it.userId in plexIdsOf(profile, adminUserId) }
    val playing = own.firstOrNull { !it.paused }?.let { HouseholdActivity.Watching(it) }
    val game = steamIds[profile.id.value]?.let { presence[it] }?.takeIf { it.game != null }
        ?.let { HouseholdActivity.Playing(it) }
    val paused = own.firstOrNull { it.paused }?.let { HouseholdActivity.Watching(it) }
    val last = launches[profile.id.value]?.let { HouseholdActivity.LastHere(it) }
    HouseholdCard(profile, you = profile.id == active, activity = playing ?: game ?: paused ?: last)
}

private fun plexIdsOf(profile: Profile, adminUserId: Long?): Set<Long> = when {
    profile.plexUser != null -> setOf(profile.plexUser.id)
    profile.id.isOwner -> setOfNotNull(adminUserId, SERVER_LOCAL_OWNER_ID)
    else -> emptySet()
}
