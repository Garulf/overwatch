package com.garulf.overwatch.steam

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.intercept.Interceptor
import coil3.key.Keyer
import coil3.network.HttpException
import coil3.request.ImageResult
import coil3.request.Options
import coil3.size.Size
import coil3.toUri
import com.garulf.overwatch.apps.ArtSize
import kotlinx.coroutines.flow.first

enum class SteamArtKind(val file: String, val decode: ArtSize?) {
    CAPSULE("library_600x900.jpg", ArtSize(240, 360)),
    HEADER("header.jpg", ArtSize(774, 362)),
    HERO("library_hero.jpg", ArtSize(1280, 413)),
    LOGO("logo.png", null),
}

data class SteamArt(val appId: Int, val kind: SteamArtKind)

private fun SteamAssets.urlFor(kind: SteamArtKind): String? = when (kind) {
    SteamArtKind.CAPSULE -> capsule
    SteamArtKind.HEADER -> header
    SteamArtKind.HERO -> hero
    SteamArtKind.LOGO -> logo
}

private fun fixedUrl(cdnBase: String, appId: Int, kind: SteamArtKind) = "${cdnBase}steam/apps/$appId/${kind.file}"

fun steamArtCandidates(art: SteamArt, assets: SteamAssets?, cdnBase: String = STEAM_CDN_BASE): List<String> {
    val ownKinds = listOf(art.kind) + if (art.kind == SteamArtKind.HERO) listOf(SteamArtKind.HEADER) else emptyList()
    val hashed = assets?.urlFor(art.kind)
    return (listOfNotNull(hashed) + ownKinds.map { fixedUrl(cdnBase, art.appId, it) }).distinct()
}

class SteamArtKeyer : Keyer<SteamArt> {
    override fun key(data: SteamArt, options: Options) = "steam-art:${data.appId}:${data.kind}"
}

class SteamArtDecodeSize : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val decode = (chain.request.data as? SteamArt)?.kind?.decode ?: return chain.proceed()
        return chain.withSize(Size(decode.width, decode.height)).proceed()
    }
}

class SteamArtFetcher(
    private val art: SteamArt,
    private val library: SteamLibrary,
    private val cdnBase: String,
    private val options: Options,
    private val imageLoader: ImageLoader,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val cached = library.assets(art.appId).first()
        var failure = firstServed(steamArtCandidates(art, cached, cdnBase))
        if (failure.result != null) return failure.result!!
        if (cached == null) {
            val fresh = library.assetsNow(art.appId)
            val retry = steamArtCandidates(art, fresh, cdnBase) - steamArtCandidates(art, null, cdnBase).toSet()
            failure = firstServed(retry)
            failure.result?.let { return it }
        }
        throw failure.error ?: NoSuchElementException("No ${art.kind} for ${art.appId}")
    }

    private class Attempt(val result: FetchResult?, val error: Throwable?)

    private suspend fun firstServed(urls: List<String>): Attempt {
        var last: Throwable? = null
        for (url in urls) {
            try {
                return Attempt(fetchUrl(url), null)
            } catch (e: HttpException) {
                if (e.response.code != NOT_FOUND) throw e
                last = e
            }
        }
        return Attempt(null, last)
    }

    private suspend fun fetchUrl(url: String): FetchResult {
        val uri = url.toUri()
        val (fetcher, _) = imageLoader.components.newFetcher(uri, options, imageLoader)
            ?: throw IllegalStateException("No network fetcher is registered")
        return fetcher.fetch() ?: throw NoSuchElementException("Empty fetch for ${art.appId}")
    }

    class Factory(
        private val library: () -> SteamLibrary,
        private val cdnBase: String = STEAM_CDN_BASE,
    ) : Fetcher.Factory<SteamArt> {
        override fun create(data: SteamArt, options: Options, imageLoader: ImageLoader): Fetcher =
            SteamArtFetcher(data, library(), cdnBase, options, imageLoader)
    }

    private companion object {
        const val NOT_FOUND = 404
    }
}
