package com.garulf.overwatch.home.band

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.home.CapsuleFrame
import com.garulf.overwatch.home.CapsuleStyle
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.ui.LocalMediaMenu
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.RecomposeProbe
import com.garulf.overwatch.ui.art.rememberArtGlow
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.watchlater.LocalWatchLater
import com.garulf.overwatch.watchlater.WatchAction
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
    val game = card.gameTile()
    val header = game?.let { LocalArtwork.current[it.key]?.get(GridKind.HEADER) }
    val model = header ?: artModel(card.art)
    val glow by rememberArtGlow(model, imageLoader, OverwatchColors.Pill, focused && !LocalLowEffects.current)
    val style = CapsuleStyle(BAND_CAPSULE_WIDTH, BAND_CAPSULE_HEIGHT, hero = true, focused = focused, tint = glow)
    val action = bandCardAction(card)
    CapsuleFrame(
        style, onClick, modifier.testTag(bandCardTag(card.key)), game,
        watchAction = action, okLabel = if (card.target is BandTarget.Play || card.target is BandTarget.Shuffle) "Play" else "Open",
    ) {
        val app = (card.target as? BandTarget.App)?.app
        if (app != null) {
            com.garulf.overwatch.home.HeroAppArt(app, glow, imageLoader)
        } else if (card.saved != null || card.shortcut != null || card.target is BandTarget.Shuffle) {
            Text(
                card.title, color = OverwatchColors.Text, fontWeight = FontWeight.Bold,
                fontSize = 16.sp, textAlign = TextAlign.Center, maxLines = 4, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Center).padding(14.dp),
            )
        }
        AsyncImage(
            model = model,
            contentDescription = card.title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

internal fun BandCard.gameTile(): TileItem? =
    ((target as? BandTarget.Open)?.page as? Page.Game)?.let { TileItem(it.key, title) }

/** What holding OK on a card does, for cards that aren't games or apps with their own options. */
@Composable
internal fun bandCardAction(card: BandCard): WatchAction? {
    val editor = LocalHomeEditor.current
    val menu = LocalMediaMenu.current
    return card.saved?.let { LocalWatchLater.current?.remove(it.key) }
        ?: card.shortcut?.let { editor?.shortcut(it, card.title) }
        ?: card.media?.let { item -> menu?.let { WatchAction("Options") { it.item = item } } }
}

internal fun artModel(art: BandArt): Any? = when (art) {
    is BandArt.Plex -> art.path?.let { PlexArt(it, PlexArtSizes.WIDE) }
    is BandArt.Video -> YouTubeThumb(art.videoId, ThumbKind.WIDE)
    is BandArt.Steam -> SteamArt(art.appId, SteamArtKind.HEADER)
}
