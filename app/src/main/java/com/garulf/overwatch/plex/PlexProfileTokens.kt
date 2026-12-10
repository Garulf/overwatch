package com.garulf.overwatch.plex

import kotlinx.serialization.Serializable

@Serializable
data class PlexProfileTokens(val userUuid: String, val userToken: String, val serverToken: String? = null) {
    override fun toString(): String = "PlexProfileTokens(userUuid=$userUuid, userToken=***, serverToken=***)"
}
