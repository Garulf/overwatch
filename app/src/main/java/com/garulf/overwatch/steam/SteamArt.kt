package com.garulf.overwatch.steam

import coil3.ImageLoader
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.key.Keyer
import coil3.request.Options
import com.garulf.overwatch.apps.ArtSize
import com.garulf.overwatch.ui.art.DecodeSized
import com.garulf.overwatch.ui.art.firstServed
import kotlinx.coroutines.flow.first

enum class SteamArtKind(val file: String, val decode: ArtSize?) {
    CAPSULE("library_600x900.jpg", ArtSize(240, 360)),
    HEADER("header.jpg", ArtSize(774, 362)),
    HERO("library_hero.jpg", ArtSize(1280, 413)),
    TILE_HERO("library_hero.jpg", ArtSize(920, 430)),
    BACKDROP("library_hero_2x.jpg", ArtSize(2560, 827)),
    CAPSULE_WIDE("capsule_616x353.jpg", ArtSize(616, 353)),
    LOGO("logo.png", ArtSize(600, 240)),
}

data class SteamArt(val appId: Int, val kind: SteamArtKind) : DecodeSized {
    override val decodeSize: ArtSize? get() = kind.decode
}

private fun SteamAssets.urlFor(kind: SteamArtKind): String? = when (kind) {
    SteamArtKind.CAPSULE -> capsule
    SteamArtKind.HEADER -> header
    SteamArtKind.HERO, SteamArtKind.TILE_HERO -> hero
    SteamArtKind.BACKDROP -> hero?.replace("/${SteamArtKind.HERO.file}", "/${SteamArtKind.BACKDROP.file}")
    SteamArtKind.CAPSULE_WIDE -> null
    SteamArtKind.LOGO -> logo
}

private fun fixedUrl(cdnBase: String, appId: Int, kind: SteamArtKind) = "${cdnBase}steam/apps/$appId/${kind.file}"

fun steamArtCandidates(art: SteamArt, assets: SteamAssets?, cdnBase: String = STEAM_CDN_BASE): List<String> {
    val ownKinds = listOf(art.kind) + if (art.kind == SteamArtKind.HERO) listOf(SteamArtKind.HEADER) else emptyList()
    val hashed = assets?.urlFor(art.kind)
    val own = listOfNotNull(hashed) + ownKinds.map { fixedUrl(cdnBase, art.appId, it) }
    val smaller = if (art.kind == SteamArtKind.BACKDROP) steamArtCandidates(art.copy(kind = SteamArtKind.TILE_HERO), assets, cdnBase) else emptyList()
    return (own + smaller).distinct()
}

class SteamArtKeyer : Keyer<SteamArt> {
    override fun key(data: SteamArt, options: Options) = "steam-art:${data.appId}:${data.kind}"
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
        var failure = firstServed(steamArtCandidates(art, cached, cdnBase), options, imageLoader)
        if (failure.result != null) return failure.result!!
        if (cached == null) {
            val fresh = library.assetsNow(art.appId)
            val retry = steamArtCandidates(art, fresh, cdnBase) - steamArtCandidates(art, null, cdnBase).toSet()
            failure = firstServed(retry, options, imageLoader)
            failure.result?.let { return it }
        }
        throw failure.notFound ?: NoSuchElementException("No ${art.kind} for ${art.appId}")
    }

    class Factory(
        private val library: () -> SteamLibrary,
        private val cdnBase: String = STEAM_CDN_BASE,
    ) : Fetcher.Factory<SteamArt> {
        override fun create(data: SteamArt, options: Options, imageLoader: ImageLoader): Fetcher =
            SteamArtFetcher(data, library(), cdnBase, options, imageLoader)
    }
}
