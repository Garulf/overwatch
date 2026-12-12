package com.garulf.overwatch.plex

import coil3.intercept.Interceptor
import coil3.map.Mapper
import coil3.request.ImageResult
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import coil3.request.Options
import com.garulf.overwatch.apps.ArtSize
import okhttp3.HttpUrl.Companion.toHttpUrl

data class PlexArt(val path: String, val size: ArtSize)

object PlexArtSizes {
    val POSTER = ArtSize(240, 360)
    val WIDE = ArtSize(774, 362)
    val EPISODE = ArtSize(384, 216)
    val HERO = ArtSize(1280, 720)
    val LOGO = ArtSize(600, 240)
    val PERSON = ArtSize(144, 144)
}

fun transcodeUrl(baseUri: String, art: PlexArt): String {
    val url = baseUri.trimEnd('/').toHttpUrl().newBuilder()
        .addPathSegments("photo/:/transcode")
        .addQueryParameter("width", art.size.width.toString())
        .addQueryParameter("height", art.size.height.toString())
        .addQueryParameter("minSize", "1")
        .addQueryParameter("upscale", "1")
        .addQueryParameter("url", art.path)
        .build()
    return url.toString()
}

class PlexArtMapper(private val baseUri: () -> String?) : Mapper<PlexArt, String> {
    override fun map(data: PlexArt, options: Options): String? = urlFor(data)

    fun urlFor(art: PlexArt): String? = baseUri()?.let { transcodeUrl(it, art) }
}

fun posterPath(item: PlexItem): String? = when (item.kind) {
    PlexKind.EPISODE -> item.grandparentThumb ?: item.thumb
    PlexKind.SEASON -> item.thumb ?: item.grandparentThumb
    else -> item.thumb
}

fun widePath(item: PlexItem): String? = when (item.kind) {
    PlexKind.EPISODE -> item.grandparentArt ?: item.art ?: item.thumb
    else -> item.art ?: item.thumb
}

fun episodePath(item: PlexItem): String? = item.thumb ?: item.art

suspend fun awaitServerUri(
    serverUri: StateFlow<String?>,
    status: StateFlow<PlexStatus>,
    timeoutMs: Long,
): String? {
    serverUri.value?.let { return it }
    if (status.value == PlexStatus.SignedOut) return null
    return withTimeoutOrNull(timeoutMs) { serverUri.filterNotNull().first() }
}

class PlexArtGate(
    private val library: () -> PlexLibrary,
    private val warmIdentity: suspend () -> Unit,
    private val timeoutMs: Long = 10_000,
) : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        if (chain.request.data is PlexArt) {
            library().let { awaitServerUri(it.serverUri, it.status, timeoutMs) }
            runCatching { warmIdentity() }
        }
        return chain.proceed()
    }
}
