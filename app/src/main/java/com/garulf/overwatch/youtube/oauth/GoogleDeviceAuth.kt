package com.garulf.overwatch.youtube.oauth

import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

const val YOUTUBE_READONLY_SCOPE = "https://www.googleapis.com/auth/youtube.readonly"
const val GOOGLE_OAUTH_BASE = "https://oauth2.googleapis.com/"

private const val DEVICE_GRANT = "urn:ietf:params:oauth:grant-type:device_code"
private const val DEFAULT_INTERVAL_SECONDS = 5L
private const val MAX_BODY_BYTES = 65_536L

data class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Long,
) {
    override fun toString(): String =
        "DeviceCode(deviceCode=***, userCode=$userCode, verificationUrl=$verificationUrl, " +
            "expiresInSeconds=$expiresInSeconds, intervalSeconds=$intervalSeconds)"
}

data class AccessGrant(val accessToken: String, val expiresInSeconds: Long, val refreshToken: String?) {
    override fun toString(): String =
        "AccessGrant(accessToken=***, expiresInSeconds=$expiresInSeconds, refreshToken=${if (refreshToken == null) "null" else "***"})"
}

sealed interface DevicePoll {
    data object Pending : DevicePoll
    data object SlowDown : DevicePoll
    data object Denied : DevicePoll
    data object Expired : DevicePoll
    data class Granted(val grant: AccessGrant) : DevicePoll
}

sealed interface TokenRefresh {
    data class Ok(val grant: AccessGrant) : TokenRefresh
    data object Revoked : TokenRefresh
}

class GoogleClientRejectedException : IOException("Google rejected the OAuth client")

interface GoogleAuthApi {
    suspend fun requestCode(client: GoogleOAuthClient): DeviceCode
    suspend fun poll(client: GoogleOAuthClient, deviceCode: String): DevicePoll
    suspend fun refresh(client: GoogleOAuthClient, refreshToken: String): TokenRefresh
    suspend fun revoke(token: String)
}

@Serializable
private data class CodeDto(
    @SerialName("device_code") val deviceCode: String,
    @SerialName("user_code") val userCode: String,
    @SerialName("verification_url") val verificationUrl: String,
    @SerialName("expires_in") val expiresIn: Long,
    val interval: Long = DEFAULT_INTERVAL_SECONDS,
)

@Serializable
private data class TokenDto(
    @SerialName("access_token") val accessToken: String,
    @SerialName("expires_in") val expiresIn: Long,
    @SerialName("refresh_token") val refreshToken: String? = null,
)

@Serializable
private data class ErrorDto(val error: String? = null)

private class Reply(val code: Int, val body: String) {
    val ok: Boolean get() = code in 200..299
}

class GoogleDeviceAuth(
    private val http: () -> OkHttpClient,
    private val base: HttpUrl = GOOGLE_OAUTH_BASE.toHttpUrl(),
) : GoogleAuthApi {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun requestCode(client: GoogleOAuthClient): DeviceCode {
        val reply = post("device/code", FormBody.Builder().add("client_id", client.clientId).add("scope", YOUTUBE_READONLY_SCOPE))
        if (!reply.ok) throw failureOf(reply)
        val dto = decode(CodeDto.serializer(), reply.body)
        return DeviceCode(dto.deviceCode, dto.userCode, dto.verificationUrl, dto.expiresIn, dto.interval)
    }

    override suspend fun poll(client: GoogleOAuthClient, deviceCode: String): DevicePoll {
        val reply = post("token", client.form().add("device_code", deviceCode).add("grant_type", DEVICE_GRANT))
        if (reply.ok) return DevicePoll.Granted(grantOf(reply))
        return when (errorOf(reply)) {
            "authorization_pending" -> DevicePoll.Pending
            "slow_down" -> DevicePoll.SlowDown
            "access_denied" -> DevicePoll.Denied
            "expired_token", "invalid_grant" -> DevicePoll.Expired
            else -> throw failureOf(reply)
        }
    }

    override suspend fun refresh(client: GoogleOAuthClient, refreshToken: String): TokenRefresh {
        val reply = post("token", client.form().add("refresh_token", refreshToken).add("grant_type", "refresh_token"))
        if (reply.ok) return TokenRefresh.Ok(grantOf(reply))
        if (errorOf(reply) == "invalid_grant") return TokenRefresh.Revoked
        throw failureOf(reply)
    }

    override suspend fun revoke(token: String) {
        revokeSharedGrant(token)
    }

    suspend fun revokeSharedGrant(token: String): Boolean {
        val reply = post("revoke", FormBody.Builder().add("token", token))
        if (reply.ok) return true
        if (reply.code == 400 && errorOf(reply) == "invalid_token") return false
        throw IOException("Google revoke failed (HTTP ${reply.code})")
    }

    private fun GoogleOAuthClient.form() = FormBody.Builder().add("client_id", clientId).add("client_secret", clientSecret)

    private suspend fun post(path: String, form: FormBody.Builder): Reply = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegments(path).build()
        http().newCall(Request.Builder().url(url).post(form.build()).build()).execute().use { response ->
            val source = response.body.source()
            source.request(MAX_BODY_BYTES + 1)
            if (source.buffer.size > MAX_BODY_BYTES) throw IOException("Google sent too much")
            Reply(response.code, source.readUtf8())
        }
    }

    private fun grantOf(reply: Reply): AccessGrant {
        val dto = decode(TokenDto.serializer(), reply.body)
        return AccessGrant(dto.accessToken, dto.expiresIn, dto.refreshToken)
    }

    private fun errorOf(reply: Reply): String? =
        runCatching { json.decodeFromString(ErrorDto.serializer(), reply.body).error }.getOrNull()

    private fun failureOf(reply: Reply): IOException = when (errorOf(reply)) {
        "invalid_client", "unauthorized_client" -> GoogleClientRejectedException()
        else -> IOException("Google sign-in failed (HTTP ${reply.code})")
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, body: String): T =
        try {
            json.decodeFromString(serializer, body)
        } catch (e: IllegalArgumentException) {
            throw IOException("Google sent an unreadable response")
        }
}
