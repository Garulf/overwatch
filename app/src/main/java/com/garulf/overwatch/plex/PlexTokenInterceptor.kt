package com.garulf.overwatch.plex

import okhttp3.HttpUrl
import java.util.concurrent.TimeUnit
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response

class PlexTokenInterceptor(
    private val current: () -> Pair<HttpUrl, String>?,
    private val identity: () -> Map<String, String> = { emptyMap() },
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val (server, token) = current() ?: return chain.proceed(request)
        if (!request.url.sameOrigin(server)) return chain.proceed(request)
        val builder = request.newBuilder()
        identity().forEach { (name, value) -> builder.header(name, value) }
        return chain.proceed(builder.header("X-Plex-Token", token).build())
    }

    private fun HttpUrl.sameOrigin(other: HttpUrl) =
        scheme == other.scheme && host == other.host && port == other.port
}

fun OkHttpClient.Builder.plexApiDefaults(): OkHttpClient.Builder = connectTimeout(3, TimeUnit.SECONDS)
    .readTimeout(15, TimeUnit.SECONDS)
    .followRedirects(false)
    .followSslRedirects(false)

fun plexImageClient(
    current: () -> Pair<HttpUrl, String>?,
    identity: () -> Map<String, String>,
): OkHttpClient = OkHttpClient.Builder()
    .plexApiDefaults()
    .followRedirects(true)
    .addNetworkInterceptor(PlexTokenInterceptor(current, identity))
    .build()
