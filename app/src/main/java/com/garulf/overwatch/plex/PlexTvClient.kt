package com.garulf.overwatch.plex

import android.util.Log
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

interface PlexTvApi {
    suspend fun createPin(): PlexPin
    suspend fun pollPin(id: Long): PlexPin
    suspend fun resources(accountToken: String): List<PlexResource>
}

/** Defers building the client (and its OkHttp stack) until the first Plex.tv call. */
class LazyPlexTv(create: () -> PlexTvApi) : PlexTvApi {
    private val delegate by lazy(create)

    override suspend fun createPin() = delegate.createPin()
    override suspend fun pollPin(id: Long) = delegate.pollPin(id)
    override suspend fun resources(accountToken: String) = delegate.resources(accountToken)
}

private const val DEFAULT_PIN_LIFETIME_MS = 15 * 60 * 1000L

class PlexTvClient(
    private val http: OkHttpClient,
    private val headers: suspend () -> PlexHeaders,
    private val base: HttpUrl = "https://plex.tv/".toHttpUrl(),
    private val clock: () -> Long,
) : PlexTvApi {
    private val json = Json { ignoreUnknownKeys = true }

    override suspend fun createPin(): PlexPin {
        val url = base.newBuilder().addPathSegments("api/v2/pins").build()
        val dto = send(headers().applyTo(Request.Builder().url(url).post(EMPTY_BODY)), PinDto.serializer())
        return dto.toPin()
    }

    override suspend fun pollPin(id: Long): PlexPin {
        val url = base.newBuilder().addPathSegments("api/v2/pins/$id").build()
        return send(headers().applyTo(Request.Builder().url(url)), PinDto.serializer()).toPin()
    }

    override suspend fun resources(accountToken: String): List<PlexResource> {
        val url = base.newBuilder()
            .addPathSegments("api/v2/resources")
            .addQueryParameter("includeHttps", "1")
            .addQueryParameter("includeRelay", "1")
            .addQueryParameter("includeIPv6", "0")
            .build()
        return send(headers().applyTo(Request.Builder().url(url), accountToken), ListSerializer(PlexResource.serializer()))
    }

    private suspend fun <T> send(builder: Request.Builder, serializer: KSerializer<T>): T =
        withContext(Dispatchers.IO) {
            val request = builder.build()
            Log.d("PlexTv", "${request.method} ${request.url.encodedPath}")
            http.newCall(request).execute().use { response ->
                when {
                    response.code == 401 -> throw PlexUnauthorizedException()
                    !response.isSuccessful -> throw IOException("plex.tv returned ${response.code}")
                }
                try {
                    json.decodeFromString(serializer, response.body.string())
                } catch (e: SerializationException) {
                    throw IOException("plex.tv sent an unreadable response")
                }
            }
        }

    private fun PinDto.toPin(): PlexPin {
        val now = clock()
        val expiry = expiresAt?.let(::parseInstant)
            ?: expiresIn?.let { now + it * 1000 }
            ?: ((createdAt?.let(::parseInstant) ?: now) + DEFAULT_PIN_LIFETIME_MS)
        return PlexPin(id, code, authToken, expiry)
    }

    private fun parseInstant(text: String): Long? = runCatching { Instant.parse(text).toEpochMilli() }.getOrNull()

    private companion object {
        val EMPTY_BODY = okhttp3.RequestBody.Companion.EMPTY
    }
}
