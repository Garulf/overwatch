package com.garulf.overwatch.plex

import kotlinx.serialization.Serializable

data class PlexPin(val id: Long, val code: String, val authToken: String?, val expiresAt: Long) {
    override fun toString(): String =
        "PlexPin(id=$id, code=$code, authToken=${if (authToken == null) "null" else "***"}, expiresAt=$expiresAt)"
}

@Serializable
data class PlexConnection(
    val protocol: String = "",
    val address: String = "",
    val port: Int = 32400,
    val uri: String = "",
    val local: Boolean = false,
    val relay: Boolean = false,
)

@Serializable
data class PlexResource(
    val name: String = "",
    val provides: String = "",
    val owned: Boolean = false,
    val accessToken: String? = null,
    val clientIdentifier: String = "",
    val connections: List<PlexConnection> = emptyList(),
) {
    override fun toString(): String =
        "PlexResource(name=$name, provides=$provides, owned=$owned, accessToken=***, " +
            "clientIdentifier=$clientIdentifier, connections=$connections)"
}

@Serializable
internal data class PinDto(
    val id: Long,
    val code: String,
    val authToken: String? = null,
    val expiresIn: Long? = null,
    val createdAt: String? = null,
    val expiresAt: String? = null,
) {
    override fun toString(): String =
        "PinDto(id=$id, code=$code, authToken=${if (authToken == null) "null" else "***"})"
}

@Serializable
data class PlexHomeUser(
    val id: Long,
    val uuid: String,
    val title: String,
    val admin: Boolean = false,
    val restricted: Boolean = false,
    val protected: Boolean = false,
)

@Serializable
internal data class SwitchDto(val authToken: String? = null, val authenticationToken: String? = null) {
    override fun toString(): String = "SwitchDto(***)"
}
