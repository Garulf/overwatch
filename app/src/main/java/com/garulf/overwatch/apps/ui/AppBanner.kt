package com.garulf.overwatch.apps.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.asPainter
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.garulf.overwatch.apps.AppBanners
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GridKind

internal val LocalAppBanners = compositionLocalOf<AppBanners?> { null }

@Composable
internal fun AppBanner(
    app: LaunchableApp,
    imageLoader: ImageLoader,
    backdrop: @Composable (loaded: Boolean, missing: Boolean) -> Unit,
) {
    val context = LocalContext.current
    val banners = LocalAppBanners.current
    var grid by remember(app, banners, imageLoader) { mutableStateOf<Painter?>(null) }
    if (banners != null) {
        LaunchedEffect(app, banners, imageLoader) {
            banners.load(app.label) { url, cacheOnly ->
                val size = GridKind.HEADER.size
                val request = ImageRequest.Builder(context).data(url).size(size.width, size.height)
                    .apply { if (cacheOnly) networkCachePolicy(CachePolicy.DISABLED) }
                    .build()
                val result = imageLoader.execute(request) as? SuccessResult ?: return@load false
                grid = result.image.asPainter(context)
                true
            }
        }
    }

    val installed = app.artKey(ArtKind.BANNER)
    var loaded by remember(installed, imageLoader) { mutableStateOf(false) }
    var missing by remember(installed, imageLoader) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize()) {
        val painter = grid
        backdrop(painter != null || loaded, painter == null && missing)
        if (painter != null) {
            Image(painter, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else if (!missing) {
            AsyncImage(
                model = installed,
                contentDescription = app.label,
                imageLoader = imageLoader,
                onLoading = { loaded = false },
                onSuccess = { loaded = true },
                onError = { loaded = false; missing = true },
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
