package com.garulf.overwatch.screenshots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.Typeface
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.garulf.overwatch.apps.AppArtKey
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.games.SteamGridArt
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.youtube.YouTubeThumb
import kotlinx.coroutines.Dispatchers

/** Art drawn in code: a solid block with a darker band and a caption, so renders need no network. */
data class FakeArt(val color: Int, val caption: String, val colorBottom: Int? = null, val ink: Int = 0xFFFFFFFF.toInt())

class FakeArtBook(
    val banners: Map<String, FakeArt> = emptyMap(),
    val icons: Map<String, FakeArt> = emptyMap(),
    val plex: Map<String, FakeArt> = emptyMap(),
    val steam: Map<SteamArt, FakeArt> = emptyMap(),
    val youtube: Map<String, FakeArt> = emptyMap(),
    val host: Map<String, FakeArt> = emptyMap(),
    val grid: Map<String, FakeArt> = emptyMap(),
    val covers: Map<String, FakeArt> = emptyMap(),
)

fun fakeImageLoader(context: Context, book: FakeArtBook): ImageLoader =
    ImageLoader.Builder(context)
        .coroutineContext(Dispatchers.Unconfined)
        .components {
            add(AppArtFetcherFactory(book), AppArtKey::class)
            add(PlexArtFetcherFactory(book), PlexArt::class)
            add(SteamArtFetcherFactory(book), SteamArt::class)
            add(YouTubeThumbFetcherFactory(book), YouTubeThumb::class)
            add(HostArtFetcherFactory(book), HostAppArt::class)
            add(GridArtFetcherFactory(book), SteamGridArt::class)
            add(CoverFetcherFactory(book), Uri::class)
        }
        .build()

private class AppArtFetcherFactory(private val book: FakeArtBook) : Fetcher.Factory<AppArtKey> {
    override fun create(data: AppArtKey, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
        val (art, width, height) = when (data.kind) {
            ArtKind.BANNER -> Triple(book.banners[data.packageName], 320, 180)
            ArtKind.ICON -> Triple(book.icons[data.packageName], 160, 160)
        }
        art ?: throw NoSuchElementException("No ${data.kind} for ${data.packageName}")
        result(draw(art, width, height))
    }
}

private class PlexArtFetcherFactory(private val book: FakeArtBook) : Fetcher.Factory<PlexArt> {
    override fun create(data: PlexArt, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
        val art = book.plex[data.path] ?: throw NoSuchElementException("No art for ${data.path}")
        result(draw(art, data.size.width, data.size.height))
    }
}

private class SteamArtFetcherFactory(private val book: FakeArtBook) : Fetcher.Factory<SteamArt> {
    override fun create(data: SteamArt, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
        val art = book.steam[data] ?: throw NoSuchElementException("No art for $data")
        val (width, height) = when (data.kind) {
            SteamArtKind.LOGO -> 600 to 240
            SteamArtKind.CAPSULE -> 240 to 360
            SteamArtKind.HEADER, SteamArtKind.TILE_HERO -> 920 to 430
            SteamArtKind.CAPSULE_WIDE -> 616 to 353
            else -> 1280 to 413
        }
        result(draw(art, width, height))
    }
}

private class GridArtFetcherFactory(private val book: FakeArtBook) : Fetcher.Factory<SteamGridArt> {
    override fun create(data: SteamGridArt, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
        val art = book.grid[data.kind.path] ?: throw NoSuchElementException("No grid art for $data")
        result(draw(art, data.decodeSize.width, data.decodeSize.height))
    }
}

private class HostArtFetcherFactory(private val book: FakeArtBook) : Fetcher.Factory<HostAppArt> {
    override fun create(data: HostAppArt, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
        val art = book.host[data.appId] ?: throw NoSuchElementException("No host art for ${data.appId}")
        result(draw(art, 628, 888))
    }
}

private class YouTubeThumbFetcherFactory(private val book: FakeArtBook) : Fetcher.Factory<YouTubeThumb> {
    override fun create(data: YouTubeThumb, options: Options, imageLoader: ImageLoader): Fetcher = Fetcher {
        val art = book.youtube[data.videoId] ?: throw NoSuchElementException("No art for ${data.videoId}")
        result(draw(art, data.kind.decode.width, data.kind.decode.height))
    }
}

private class CoverFetcherFactory(private val book: FakeArtBook) : Fetcher.Factory<Uri> {
    override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? =
        book.covers[data.toString()]?.let { art -> Fetcher { result(draw(art, 512, 512)) } }
}

private fun result(bitmap: Bitmap): FetchResult =
    ImageFetchResult(bitmap.asImage(), isSampled = false, dataSource = DataSource.MEMORY)

private fun draw(art: FakeArt, width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    if (art.colorBottom != null) {
        val sky = Paint().apply { shader = LinearGradient(0f, 0f, 0f, height.toFloat(), art.color, art.colorBottom, Shader.TileMode.CLAMP) }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), sky)
    } else {
        canvas.drawColor(art.color)
    }
    val transparent = art.color ushr 24 == 0
    if (!transparent && art.colorBottom == null) {
        val band = Paint().apply { color = 0x55000000 }
        canvas.drawRect(0f, height * 0.62f, width.toFloat(), height * 0.82f, band)
    }
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = art.ink
        typeface = Typeface.DEFAULT_BOLD
        textSize = if (transparent) height * 0.45f else minOf(width, height) * 0.14f
        textAlign = if (art.color ushr 24 == 0) Paint.Align.LEFT else Paint.Align.CENTER
    }
    if (transparent && text.measureText(art.caption) > width) {
        text.textSize *= width / text.measureText(art.caption)
    }
    val baseline = if (transparent) height * 0.65f else height * 0.76f
    canvas.drawText(art.caption, if (transparent) 0f else width / 2f, baseline, text)
    return bitmap
}
