package com.garulf.overwatch.web

import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Base64
import coil3.asDrawable
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.apps.ArtKind
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.plex.*
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

internal suspend fun AppContainer.phoneThumbnail(item: SearchResult): String? = withContext(Dispatchers.IO) {
    suspend fun load(model: Any?): SuccessResult? {
        if (model == null) return null
        val request = ImageRequest.Builder(context).data(model).size(360).allowHardware(false).build()
        return imageLoader.execute(request) as? SuccessResult
    }
    val result = when (item) {
        is SearchResult.App -> load(item.app.artKey(ArtKind.BANNER)) ?: load(item.app.artKey(ArtKind.ICON))
        is SearchResult.Video -> load(YouTubeThumb(item.video.videoId, ThumbKind.CARD))
        is SearchResult.Media -> if (item.item.kind == PlexKind.EPISODE) {
            load(episodePath(item.item)?.let { PlexArt(it, PlexArtSizes.EPISODE) })
        } else load(posterPath(item.item)?.let { PlexArt(it, PlexArtSizes.POSTER) })
        is SearchResult.Game -> {
            val id = item.entry.artAppId
            if (id != null) load(SteamArt(id, SteamArtKind.CAPSULE))
            else item.entry.hostApp?.let { app -> cachedArtHostId.first()?.let { load(HostAppArt(it, app.appId)) } }
        }
    } ?: return@withContext null
    val source = result.image.asDrawable(context.resources)
    val drawable = source.constantState?.newDrawable(context.resources)?.mutate() ?: source
    val w = drawable.intrinsicWidth.coerceAtLeast(1)
    val h = drawable.intrinsicHeight.coerceAtLeast(1)
    val scale = 360f / maxOf(w, h)
    val width = (w * scale).toInt().coerceAtLeast(1)
    val height = (h * scale).toInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    try {
        drawable.setBounds(0, 0, width, height)
        drawable.draw(Canvas(bitmap))
        val buffer = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 83, buffer)
        Base64.encodeToString(buffer.toByteArray(), Base64.NO_WRAP)
    } finally {
        bitmap.recycle()
    }
}
