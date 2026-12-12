package com.garulf.overwatch.youtube.oauth

import kotlinx.serialization.Serializable

@Serializable
data class GoogleOAuthClient(val clientId: String, val clientSecret: String) {
    override fun toString(): String = "GoogleOAuthClient(clientId=***, clientSecret=***)"
}

@Serializable
data class YouTubeAccount(
    val refreshToken: String? = null,
    val accountTitle: String? = null,
    val grantedAt: Long = 0,
    val lastSyncAt: Long? = null,
) {
    val needsSignIn: Boolean get() = refreshToken == null

    override fun toString(): String =
        "YouTubeAccount(refreshToken=${if (refreshToken == null) "null" else "***"}, accountTitle=$accountTitle, " +
            "grantedAt=$grantedAt, lastSyncAt=$lastSyncAt)"
}
