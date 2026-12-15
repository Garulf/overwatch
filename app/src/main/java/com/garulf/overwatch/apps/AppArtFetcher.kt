package com.garulf.overwatch.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import coil3.ImageLoader
import coil3.Image
import coil3.asImage
import coil3.size.Dimension
import coil3.size.Scale
import kotlin.math.roundToInt
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.garulf.overwatch.ui.art.firstServed
import kotlin.coroutines.cancellation.CancellationException

enum class ArtKind { BANNER, ICON }

data class ArtSize(val width: Int, val height: Int)

private val ICON_CAP = ArtSize(160, 160)
private val BANNER_CAP = ArtSize(774, 362)

private fun ArtKind.cap() = if (this == ArtKind.ICON) ICON_CAP else BANNER_CAP

/** With [cover] the raster fills [requested] in both directions, so a cropped tile is not upscaled; [kind]'s cap still bounds it. */
fun artRasterSize(
    kind: ArtKind,
    intrinsicWidth: Int,
    intrinsicHeight: Int,
    requested: ArtSize?,
    cover: Boolean = false,
): ArtSize {
    val cap = kind.cap()
    if (intrinsicWidth <= 0 || intrinsicHeight <= 0) {
        return ArtSize(minOf(cap.width, requested?.width ?: cap.width), minOf(cap.height, requested?.height ?: cap.height))
    }
    val capScale = minOf(cap.width.toFloat() / intrinsicWidth, cap.height.toFloat() / intrinsicHeight)
    val widthScale = (requested?.width ?: cap.width).toFloat() / intrinsicWidth
    val heightScale = (requested?.height ?: cap.height).toFloat() / intrinsicHeight
    val wanted = if (cover) maxOf(widthScale, heightScale) else minOf(widthScale, heightScale)
    val scale = minOf(wanted, capScale)
    return ArtSize(
        (intrinsicWidth * scale).roundToInt().coerceAtLeast(1),
        (intrinsicHeight * scale).roundToInt().coerceAtLeast(1),
    )
}

data class AppArtKey(val packageName: String, val kind: ArtKind, val lastUpdateTime: Long, val label: String = "") {
    val cacheKey: String get() = "appart:$kind:$packageName:$lastUpdateTime"
}

class AppArtKeyer : Keyer<AppArtKey> {
    override fun key(data: AppArtKey, options: Options) = data.cacheKey
}

class AppArtFetcher(
    private val key: AppArtKey,
    private val context: Context,
    private val options: Options,
    private val imageLoader: ImageLoader,
    private val gridBannerUrl: suspend (title: String) -> String?,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        if (key.kind == ArtKind.BANNER) gridBanner()?.let { return it }
        val drawable = loadDrawable() ?: throw NoSuchElementException("No ${key.kind} for ${key.packageName}")
        return ImageFetchResult(rasterize(drawable).asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    private suspend fun gridBanner(): FetchResult? {
        if (key.label.isBlank()) return null
        return try {
            val url = gridBannerUrl(key.label) ?: return null
            firstServed(listOf(url), options, imageLoader).result
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            null
        }
    }

    private fun rasterize(drawable: Drawable): Bitmap {
        val size = artRasterSize(key.kind, drawable.intrinsicWidth, drawable.intrinsicHeight, requestedSize(), cover = options.scale == Scale.FILL)
        val bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        drawable.setBounds(0, 0, size.width, size.height)
        drawable.draw(Canvas(bitmap))
        return bitmap
    }

    private fun requestedSize(): ArtSize? {
        val width = (options.size.width as? Dimension.Pixels)?.px
        val height = (options.size.height as? Dimension.Pixels)?.px
        return if (width != null && height != null) ArtSize(width, height) else null
    }

    private fun loadDrawable(): Drawable? {
        val pm = context.packageManager
        val activityInfo = launchActivityInfo(pm)
        val appInfo = pm.getApplicationInfo(key.packageName, 0)
        return when (key.kind) {
            ArtKind.BANNER -> activityInfo?.loadBanner(pm) ?: appInfo.loadBanner(pm)
            ArtKind.ICON -> activityInfo?.loadIcon(pm) ?: appInfo.loadIcon(pm)
        }
    }

    private fun launchActivityInfo(pm: PackageManager) =
        listOf(Intent.CATEGORY_LEANBACK_LAUNCHER, Intent.CATEGORY_LAUNCHER).firstNotNullOfOrNull { category ->
            val intent = Intent(Intent.ACTION_MAIN).addCategory(category).setPackage(key.packageName)
            pm.queryIntentActivities(intent, 0).firstOrNull()?.activityInfo
        }

    class Factory(
        private val context: Context,
        private val gridBannerUrl: suspend (title: String) -> String? = { null },
    ) : Fetcher.Factory<AppArtKey> {
        override fun create(data: AppArtKey, options: Options, imageLoader: ImageLoader): Fetcher =
            AppArtFetcher(data, context, options, imageLoader, gridBannerUrl)
    }
}
