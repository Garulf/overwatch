package com.garulf.overwatch.games.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.HttpException
import coil3.request.ImageRequest
import coil3.size.Size
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.gamestream.HostAppArt
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.theme.OverwatchColors
import java.util.concurrent.ConcurrentHashMap

/** One try at wide art: the picture and, where it carries no title of its own, the logo to lay over it. */
internal data class WideStage(val picture: SteamArt, val logo: SteamArt?)

/** Best first: hero with the logo over it, then the capsule and the header, which have the logo baked in. */
internal fun wideStages(appId: Int): List<WideStage> = listOf(
    WideStage(SteamArt(appId, SteamArtKind.TILE_HERO), SteamArt(appId, SteamArtKind.LOGO)),
    WideStage(SteamArt(appId, SteamArtKind.CAPSULE_WIDE), null),
    WideStage(SteamArt(appId, SteamArtKind.HEADER), null),
)

private val bottomLeftShade = Brush.linearGradient(
    colors = listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent),
    start = androidx.compose.ui.geometry.Offset(0f, Float.POSITIVE_INFINITY),
    end = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, 0f),
)
private val titleShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
private const val LOGO_WIDTH_FRACTION = 0.6f
private const val LOGO_HEIGHT_FRACTION = 0.45f
private const val BLUR_SOURCE_PX = 32

/**
 * The wide tile for a game: Steam art when the game has a Steam app id, falling to the next kind of art
 * when one is missing. The blurred host portrait sits underneath, so it shows while art loads and when Steam has none.
 */
@Composable
internal fun BoxScope.WideGameArt(entry: GameEntry, hostId: String, imageLoader: ImageLoader) {
    val appId = entry.artAppId
    BlurredPortraitArt(entry, hostId, imageLoader)
    if (appId == null) return
    val stages = remember(appId) { wideStages(appId) }
    var stage by remember(appId) { mutableIntStateOf(wideArtMemory.startStage(appId, stages.size)) }
    if (stage >= stages.size) return
    val current = stages[stage]
    AsyncImage(
        model = current.picture,
        contentDescription = entry.title,
        imageLoader = imageLoader,
        onError = { error ->
            if (isMissing(error.result.throwable)) wideArtMemory.missing(appId, stage)
            stage++
        },
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    current.logo?.let { LogoOverlay(appId, it, entry.title, imageLoader) }
}

private fun isMissing(error: Throwable): Boolean =
    error is NoSuchElementException || (error is HttpException && error.response.code == NOT_FOUND)

private const val NOT_FOUND = 404

/**
 * What the tile already learned about a game's art in this process, so a 404 is not asked again on every visit to
 * Home. Only "not there" answers are kept; a timeout or server error is retried on the next composition.
 */
internal class WideArtMemory {
    private val firstStage = ConcurrentHashMap<Int, Int>()
    private val logoless = ConcurrentHashMap.newKeySet<Int>()

    fun startStage(appId: Int, count: Int): Int = (firstStage[appId] ?: 0).coerceAtMost(count)

    fun missing(appId: Int, stage: Int) {
        firstStage.merge(appId, stage + 1, ::maxOf)
    }

    fun logoMissing(appId: Int) = logoless.add(appId)

    fun hasNoLogo(appId: Int) = appId in logoless

    fun clear() {
        firstStage.clear()
        logoless.clear()
    }
}

internal val wideArtMemory = WideArtMemory()

@Composable
private fun BoxScope.LogoOverlay(appId: Int, logo: SteamArt, title: String, imageLoader: ImageLoader) {
    var failed by remember(logo) { mutableStateOf(wideArtMemory.hasNoLogo(appId)) }
    Box(Modifier.fillMaxSize().background(bottomLeftShade))
    if (failed) {
        GameHeroTitle(title)
    } else {
        AsyncImage(
            model = logo,
            contentDescription = null,
            imageLoader = imageLoader,
            onError = { error ->
                if (isMissing(error.result.throwable)) wideArtMemory.logoMissing(appId)
                failed = true
            },
            contentScale = ContentScale.Fit,
            alignment = Alignment.BottomStart,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth(LOGO_WIDTH_FRACTION)
                .fillMaxHeight(LOGO_HEIGHT_FRACTION)
                .padding(start = 16.dp, bottom = 14.dp),
        )
    }
}

/**
 * No Steam art: the host's portrait over a darkened copy of itself that fills the tile. The copy is decoded
 * at a few pixels and stretched, so the blur costs one tiny bitmap rather than a per-frame filter.
 */
@Composable
internal fun BoxScope.BlurredPortraitArt(entry: GameEntry, hostId: String, imageLoader: ImageLoader) {
    HostPortrait(entry, hostId, imageLoader, Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 60.dp))
    GameHeroTitle(entry.title)
}

@Composable
internal fun HostPortrait(entry: GameEntry, hostId: String, imageLoader: ImageLoader, portrait: Modifier) {
    Box(Modifier.fillMaxSize().background(GameCardColor))
    entry.hostApp?.let { app ->
        val art = remember(hostId, app.appId) { HostAppArt(hostId, app.appId) }
        val context = LocalContext.current
        val tiny = remember(art) { ImageRequest.Builder(context).data(art).size(Size(BLUR_SOURCE_PX, BLUR_SOURCE_PX)).build() }
        AsyncImage(
            model = tiny,
            contentDescription = null,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.4f)))
        AsyncImage(
            model = art,
            contentDescription = entry.title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Fit,
            modifier = portrait,
        )
    }
}

@Composable
internal fun BoxScope.GameHeroTitle(title: String) {
    Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(72.dp).background(titleShade))
    Text(
        text = title,
        color = OverwatchColors.Text,
        fontSize = 20.sp,
        fontWeight = FontWeight.ExtraBold,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.align(Alignment.BottomStart).padding(start = 16.dp, end = 16.dp, bottom = 14.dp),
    )
}
