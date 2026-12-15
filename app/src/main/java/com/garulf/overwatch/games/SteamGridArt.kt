package com.garulf.overwatch.games

import coil3.ImageLoader
import coil3.fetch.Fetcher
import coil3.key.Keyer
import coil3.request.Options
import com.garulf.overwatch.apps.ArtSize
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.ui.art.DecodeSized
import com.garulf.overwatch.ui.art.firstServed

internal enum class GridKind(val path: String, val size: ArtSize) {
    COVER("grids", ArtSize(600, 900)),
    HEADER("grids", ArtSize(920, 430)),
    HERO("heroes", ArtSize(1920, 620)),
    LOGO("logos", ArtSize(600, 240)),
}

internal data class SteamGridArt(val title: String, val kind: GridKind, val steamId: Int? = null) : DecodeSized {
    override val decodeSize get() = kind.size
}

internal fun GameEntry.gridArt(kind: GridKind): SteamGridArt? =
    if (gridEnabled && target is StreamTarget.PerGame && !isGenericTitle(title) && normalizeTitle(title).isNotEmpty()) {
        SteamGridArt(title, kind, artAppId)
    } else null

/** SteamGridDB art for an Android app, matched on its label the way its banner is. */
internal fun LaunchableApp.gridArt(kind: GridKind): SteamGridArt? =
    if (!isGenericTitle(label) && normalizeTitle(label).isNotEmpty()) SteamGridArt(label, kind) else null

internal fun NativeGame.gridArt(kind: GridKind): SteamGridArt? = app.gridArt(kind)

internal class SteamGridKeyer : Keyer<SteamGridArt> {
    override fun key(data: SteamGridArt, options: Options) =
        "steamgriddb:${data.kind}:${data.steamId}:${normalizeTitle(data.title)}"
}

internal class SteamGridFetcher(private val client: () -> SteamGridDb) : Fetcher.Factory<SteamGridArt> {
    override fun create(data: SteamGridArt, options: Options, imageLoader: ImageLoader) = Fetcher {
        val url = client().url(data) ?: throw NoSuchElementException("No matching artwork")
        val attempt = firstServed(listOf(url), options, imageLoader)
        attempt.result ?: throw attempt.notFound ?: NoSuchElementException("Artwork unavailable")
    }
}
