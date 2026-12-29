package com.garulf.overwatch.next.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.ui.isMissing
import com.garulf.overwatch.games.ui.missingWideArt
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind

private const val LOGO_WIDTH = 0.7f
private const val LOGO_HEIGHT = 0.5f
private const val BACKING_ALPHA = 0.45f
private val LogoShade = Color.Black.copy(alpha = 0.25f)

internal sealed interface GameArtStage {
    val picture: Any

    /** Art of the card's own shape, with the title already on it. */
    data class Capsule(override val picture: Any) : GameArtStage

    /** A picture without a title, which gets [logos] or the name in its middle. */
    data class Hero(override val picture: Any, val logos: List<Any>) : GameArtStage

    /** Art wider than the card. It is shown whole, because its title often reaches the edges. */
    data class Header(override val picture: Any) : GameArtStage
}

/** Best first. Art or a logo the owner picked comes before what Steam and SteamGridDB have. */
internal fun gameArtStages(appId: Int?, ownHeader: String?, ownLogo: String?, grid: Any?): List<GameArtStage> {
    val hero = appId?.let {
        GameArtStage.Hero(SteamArt(it, SteamArtKind.TILE_HERO), listOfNotNull(ownLogo, SteamArt(it, SteamArtKind.LOGO)))
    }
    val capsule = appId?.let { GameArtStage.Capsule(SteamArt(it, SteamArtKind.CAPSULE_WIDE)) }
    return listOfNotNull(
        ownHeader?.let(GameArtStage::Header),
        hero.takeIf { ownLogo != null },
        capsule,
        hero.takeIf { ownLogo == null },
        appId?.let { GameArtStage.Header(SteamArt(it, SteamArtKind.HEADER)) },
        grid?.let(GameArtStage::Header),
    )
}

/** A game's art on a wide card. Each picture that can't be loaded gives way to the next, and the name comes last. */
@Composable
internal fun NextGameArt(title: String, stages: List<GameArtStage>, imageLoader: ImageLoader) {
    val usable = remember(stages) { stages.filterNot { isKnownMissing(it.picture) } }
    var index by remember(usable) { mutableIntStateOf(0) }
    val stage = usable.getOrNull(index)
    val onError: (Throwable) -> Unit = { error ->
        if (stage != null) rememberMissing(stage.picture, error)
        index++
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when (stage) {
            null -> GameName(title)
            is GameArtStage.Capsule -> Picture(stage.picture, title, ContentScale.Crop, imageLoader, onError)
            is GameArtStage.Hero -> {
                Picture(stage.picture, title, ContentScale.Crop, imageLoader, onError)
                Box(Modifier.fillMaxSize().background(LogoShade))
                CentredLogo(title, stage.logos, imageLoader)
            }
            is GameArtStage.Header -> {
                Picture(stage.picture, null, ContentScale.Crop, imageLoader, {}, Modifier.alpha(BACKING_ALPHA))
                Picture(stage.picture, title, ContentScale.Fit, imageLoader, onError)
            }
        }
    }
}

private fun isKnownMissing(model: Any): Boolean = model is SteamArt && model in missingWideArt

private fun rememberMissing(model: Any, error: Throwable) {
    if (model is SteamArt && isMissing(error)) missingWideArt.add(model)
}

@Composable
private fun Picture(
    model: Any,
    description: String?,
    scale: ContentScale,
    imageLoader: ImageLoader,
    onError: (Throwable) -> Unit,
    modifier: Modifier = Modifier,
) {
    AsyncImage(
        model = model,
        contentDescription = description,
        imageLoader = imageLoader,
        contentScale = scale,
        onError = { onError(it.result.throwable) },
        modifier = modifier.fillMaxSize(),
    )
}

@Composable
private fun CentredLogo(title: String, logos: List<Any>, imageLoader: ImageLoader) {
    val usable = remember(logos) { logos.filterNot(::isKnownMissing) }
    var index by remember(usable) { mutableIntStateOf(0) }
    val logo = usable.getOrNull(index) ?: return GameName(title)
    AsyncImage(
        model = logo,
        contentDescription = null,
        imageLoader = imageLoader,
        contentScale = ContentScale.Fit,
        onError = {
            rememberMissing(logo, it.result.throwable)
            index++
        },
        modifier = Modifier.fillMaxWidth(LOGO_WIDTH).fillMaxHeight(LOGO_HEIGHT),
    )
}

@Composable
private fun GameName(title: String) {
    BasicText(
        text = title,
        style = NextType.item.copy(color = LocalNextTokens.current.screen, textAlign = TextAlign.Center),
        maxLines = 3,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(horizontal = 12.dp),
    )
}
