package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.PlexSecrets
import kotlinx.serialization.Serializable

@Serializable
data class PlexServerConfig(
    val machineId: String,
    val name: String,
    val connections: List<String>,
    val preferredUri: String?,
)

data class PlexAccount(val server: PlexServerConfig, val secrets: PlexSecrets) {
    @Suppress("UNUSED_PARAMETER")
    fun tokenFor(profile: ProfileId): String = secrets.serverToken

    override fun toString(): String = "PlexAccount(server=$server, secrets=$secrets)"
}
