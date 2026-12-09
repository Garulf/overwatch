package com.garulf.overwatch.apps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import coil3.ImageLoader
import coil3.Image
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options

enum class ArtKind { BANNER, ICON }

data class AppArtKey(val packageName: String, val kind: ArtKind, val lastUpdateTime: Long) {
    val cacheKey: String get() = "appart:$kind:$packageName:$lastUpdateTime"
}

class AppArtKeyer : Keyer<AppArtKey> {
    override fun key(data: AppArtKey, options: Options) = data.cacheKey
}

class AppArtFetcher(
    private val key: AppArtKey,
    private val context: Context,
) : Fetcher {
    override suspend fun fetch(): FetchResult {
        val drawable = loadDrawable() ?: throw NoSuchElementException("No ${key.kind} for ${key.packageName}")
        return ImageFetchResult(drawable.asImage(), isSampled = false, dataSource = DataSource.DISK)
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

    class Factory(private val context: Context) : Fetcher.Factory<AppArtKey> {
        override fun create(data: AppArtKey, options: Options, imageLoader: ImageLoader): Fetcher =
            AppArtFetcher(data, context)
    }
}
