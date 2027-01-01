package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.PlexSecrets
import kotlinx.serialization.Serializable

@Serializable
data class PlexServerConfig(
    val machineId: String,
    val name: String,
    val connections: List<String>,
    val preferredUri: String?,
)

data class PlexAccount(
    val server: PlexServerConfig,
    val secrets: PlexSecrets,
    val links: Map<String, PlexUserLink> = emptyMap(),
    val profileTokens: Map<String, PlexProfileTokens> = emptyMap(),
    val managedSecondary: Boolean = false,
) {
    private fun storedTokens(profile: ProfileId): PlexProfileTokens? {
        val link = links[profile.value] ?: return null
        return profileTokens[profile.value]?.takeIf { it.userUuid == link.uuid }
    }

    fun isLinked(profile: ProfileId): Boolean = profile.value in links || (profile.isOwner && !managedSecondary)

    fun userTokenFor(profile: ProfileId): String? =
        if (links[profile.value]?.admin == false) storedTokens(profile)?.userToken else null

    /** The plex.tv token this person signs in with, for services that are not on the server. */
    fun accountTokenFor(profile: ProfileId): String? = when {
        !isLinked(profile) -> null
        links[profile.value]?.admin == false -> userTokenFor(profile)
        else -> secrets.accountToken
    }

    fun tokenFor(profile: ProfileId): String? {
        if (!isLinked(profile)) return null
        return if (links[profile.value]?.admin == false) storedTokens(profile)?.serverToken else secrets.serverToken
    }

    fun usesProfileToken(profile: ProfileId): Boolean =
        links[profile.value]?.admin == false && storedTokens(profile)?.serverToken != null

    override fun toString(): String =
        "PlexAccount(server=$server, secrets=$secrets, links=$links, profileTokens=$profileTokens)"
}
