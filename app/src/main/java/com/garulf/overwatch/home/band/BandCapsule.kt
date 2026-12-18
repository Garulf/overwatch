package com.garulf.overwatch.home.band

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.home.CapsuleFrame
import com.garulf.overwatch.home.CapsuleStyle
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.RecomposeProbe
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb

val BAND_CAPSULE_WIDTH = 256.dp
val BAND_CAPSULE_HEIGHT = BAND_CAPSULE_WIDTH * (9f / 16f)

/** One band card as a Recent-style capsule: rounded 16:9 art with the shelf's outline and art-coloured glow on focus. */
@Composable
internal fun BandCapsule(
    card: BandCard,
    imageLoader: ImageLoader,
    focused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    RecomposeProbe("card")
    val game = ((card.target as? BandTarget.Open)?.page as? Page.Game)?.let { TileItem(it.key, card.title) }
    val header = game?.let { LocalArtwork.current[it.key]?.get(GridKind.HEADER) }
    val model = header ?: artModel(card.art)
    val glow by rememberArtGlow(model, imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    val style = CapsuleStyle(BAND_CAPSULE_WIDTH, BAND_CAPSULE_HEIGHT, hero = true, focused = focused, tint = glow)
    CapsuleFrame(style, onClick, modifier.testTag(bandCardTag(card.key)), game) {
        AsyncImage(
            model = model,
            contentDescription = card.title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private fun artModel(art: BandArt): Any? = when (art) {
    is BandArt.Plex -> art.path?.let { PlexArt(it, PlexArtSizes.WIDE) }
    is BandArt.Video -> YouTubeThumb(art.videoId, ThumbKind.WIDE)
    is BandArt.Steam -> SteamArt(art.appId, SteamArtKind.HEADER)
}
