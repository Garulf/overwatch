package com.garulf.overwatch.plex

import okhttp3.Request

data class PlexHeaders(
    val clientId: String,
    val version: String,
    val platformVersion: String,
    val device: String,
) {
    fun applyTo(builder: Request.Builder, token: String? = null): Request.Builder = builder.apply {
        header("Accept", "application/json")
        header("X-Plex-Client-Identifier", clientId)
        header("X-Plex-Product", "Overwatch")
        header("X-Plex-Version", version)
        header("X-Plex-Platform", "Android")
        header("X-Plex-Platform-Version", platformVersion)
        header("X-Plex-Device", device)
        header("X-Plex-Device-Name", "Overwatch ($device)")
        if (token != null) header("X-Plex-Token", token)
    }
}
