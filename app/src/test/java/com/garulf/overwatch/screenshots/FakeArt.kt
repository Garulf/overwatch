package com.garulf.overwatch.screenshots

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.garulf.overwatch.apps.AppArtKey
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.plex.PlexArt
import kotlinx.coroutines.Dispatchers

/** Art drawn in code: a solid block with a darker band and a caption, so renders need no network. */
data class FakeArt(val color: Int, val caption: String)

class FakeArtBook(
    val banners: Map<String, FakeArt> = emptyMap(),
    val icons: Map<String, FakeArt> = emptyMap(),
    val plex: Map<String, FakeArt> = emptyMap(),
)

fun fakeImageLoader(context: Context, book: FakeArtBook): ImageLoader =
    ImageLoader.Builder(context)
        .coroutineContext(Dispatchers.Unconfined)
        .components {
            add(AppArtFetcherFactory(book), AppArtKey::class)
            add(PlexArtFetcherFactory(book), PlexArt::class)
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

private fun result(bitmap: Bitmap): FetchResult =
    ImageFetchResult(bitmap.asImage(), isSampled = false, dataSource = DataSource.MEMORY)

private fun draw(art: FakeArt, width: Int, height: Int): Bitmap {
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(art.color)
    val band = Paint().apply { color = 0x55000000 }
    canvas.drawRect(0f, height * 0.62f, width.toFloat(), height * 0.82f, band)
    val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        typeface = Typeface.DEFAULT_BOLD
        textSize = minOf(width, height) * 0.14f
        textAlign = Paint.Align.CENTER
    }
    canvas.drawText(art.caption, width / 2f, height * 0.76f, text)
    return bitmap
}
