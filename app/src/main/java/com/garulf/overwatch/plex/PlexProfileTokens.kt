package com.garulf.overwatch.plex

import kotlinx.serialization.Serializable

@Serializable
data class PlexProfileTokens(val userUuid: String, val userToken: String, val serverToken: String? = null) {
    override fun toString(): String = "PlexProfileTokens(userUuid=$userUuid, userToken=***, serverToken=***)"
}

fun withDerivedServerToken(
    all: Map<String, PlexProfileTokens>,
    profile: String,
    userToken: String,
    serverToken: String,
): Map<String, PlexProfileTokens> =
    all[profile]?.takeIf { it.userToken == userToken }?.let { all + (profile to it.copy(serverToken = serverToken)) } ?: all
