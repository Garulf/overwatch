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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.HttpException
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.gridArt
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.StreamTarget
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
    start = Offset(0f, Float.POSITIVE_INFINITY),
    end = Offset(Float.POSITIVE_INFINITY, 0f),
)
private val titleShade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
private const val LOGO_WIDTH_FRACTION = 0.6f
private const val LOGO_HEIGHT_FRACTION = 0.45f

@Composable
internal fun BoxScope.WideGameArt(entry: GameEntry, imageLoader: ImageLoader) {
    val custom = LocalArtwork.current[entry.key]
    CustomArtwork(custom?.get(GridKind.HEADER), entry.title, imageLoader) {
        AutomaticWideArt(entry, imageLoader, custom?.get(GridKind.LOGO))
    }
}

@Composable
private fun BoxScope.AutomaticWideArt(entry: GameEntry, imageLoader: ImageLoader, customLogo: String?) {
    val appId = entry.artAppId
    val direct = entry.target is StreamTarget.PerGame
    val stages = remember(appId, direct) {
        when {
            appId == null -> emptyList()
            direct -> listOf(WideStage(SteamArt(appId, SteamArtKind.HEADER), null))
            else -> wideStages(appId)
        }.filterNot { it.picture in missingWideArt }
    }
    var stage by remember(stages) { mutableIntStateOf(0) }
    val current = stages.getOrNull(stage)
    if (current == null) {
        if (direct) MoonlightHeader(entry, imageLoader) else GameHeroTitle(entry.title)
        return
    }
    AsyncImage(
        model = current.picture,
        contentDescription = entry.title,
        imageLoader = imageLoader,
        onError = { error ->
            if (isMissing(error.result.throwable)) missingWideArt.add(current.picture)
            stage++
        },
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize(),
    )
    current.logo?.let { LogoOverlay(it, customLogo, entry.title, imageLoader) }
}

@Composable
private fun MoonlightHeader(entry: GameEntry, imageLoader: ImageLoader) {
    val header = entry.gridArt(GridKind.HEADER)
    var loaded by remember(header) { mutableStateOf(false) }
    if (!loaded) DefaultHeader(entry.title)
    if (header != null) {
        AsyncImage(
            model = header,
            contentDescription = entry.title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onSuccess = { loaded = true },
        )
    }
}

internal fun isMissing(error: Throwable): Boolean =
    error is NoSuchElementException || (error is HttpException && error.response.code == NOT_FOUND)

private const val NOT_FOUND = 404

/** Remember missing assets across Home visits, but retry transient failures. */
internal val missingWideArt = ConcurrentHashMap.newKeySet<SteamArt>()

@Composable
private fun BoxScope.LogoOverlay(logo: SteamArt, customLogo: String?, title: String, imageLoader: ImageLoader) {
    var logos by remember(logo, customLogo) {
        mutableStateOf(listOfNotNull(customLogo, logo.takeUnless { it in missingWideArt }))
    }
    val model = logos.firstOrNull()
    Box(Modifier.fillMaxSize().background(bottomLeftShade))
    if (model == null) {
        GameHeroTitle(title)
    } else {
        AsyncImage(
            model = model,
            contentDescription = null,
            imageLoader = imageLoader,
            onError = { error ->
                if (model == logo && isMissing(error.result.throwable)) missingWideArt.add(logo)
                logos = logos.drop(1)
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

@Composable
private fun DefaultHeader(title: String) {
    Box(
        Modifier.fillMaxSize().drawWithCache {
            val center = Offset(size.width / 2, size.height * 0.12967f)
            val radius = size.height * 1.11377f
            val gradient = Brush.radialGradient(
                0f to Color(0xFF184E7B),
                0.7452f to Color(0xFF001427),
                center = center,
                radius = radius,
            )
            onDrawBehind {
                scale(size.width * 1.14286f / radius, 1f, center) { drawRect(gradient) }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = title,
            color = Color(0xFFDCDEDF),
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxSize(0.8f),
        )
    }
}

@Composable
private fun BoxScope.GameHeroTitle(title: String) {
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
