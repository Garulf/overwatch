package com.garulf.overwatch.next.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.gridArt
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.home.BannerArt
import com.garulf.overwatch.home.BannerArtStyle
import com.garulf.overwatch.home.band.BandArt
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.artModel
import com.garulf.overwatch.home.band.bandCardAction
import com.garulf.overwatch.home.band.gameTile
import com.garulf.overwatch.next.live.LiveArt
import com.garulf.overwatch.next.live.LiveTile
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextGameArt
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.gameArtStages
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.widePath
import com.garulf.overwatch.shelf.GameShelfEntry
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.ShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import com.garulf.overwatch.shelf.VideoShelfEntry
import com.garulf.overwatch.watchlater.watchClick
import com.garulf.overwatch.youtube.ThumbKind
import com.garulf.overwatch.youtube.YouTubeThumb

internal class EntryActions(
    val open: (NextEntry) -> Unit,
    val options: (ShelfItem) -> Unit,
    val remove: (ShelfItem) -> Unit,
    val favorite: (LiveTile) -> Unit,
)

@Composable
internal fun NextEntryCard(
    entry: NextEntry,
    shape: NextShape,
    focused: Boolean,
    actions: EntryActions?,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    NextCard(
        shape = shape,
        title = entry.title,
        subtitle = entry.subtitle,
        focused = focused,
        progress = entry.progress,
        modifier = if (actions == null) modifier else modifier.entryClicks(entry, actions),
    ) {
        when (entry) {
            is NextEntry.Recent -> ShelfArt(entry.item, entry.title, imageLoader)
            is NextEntry.Band -> CardArt(entry.card, shape, imageLoader)
            is NextEntry.App -> AppArt(entry.app, imageLoader)
            is NextEntry.Live -> LiveArt(entry.tile, DpSize(shape.width, shape.height), imageLoader)
            NextEntry.LiveTv -> SectionArt(NextGlyph.LIVE_TV, entry.title)
            NextEntry.AllApps -> SectionArt(NextGlyph.APPS, entry.title)
        }
    }
}

@Composable
private fun Modifier.entryClicks(entry: NextEntry, actions: EntryActions): Modifier {
    val open = { actions.open(entry) }
    return when (entry) {
        is NextEntry.Recent -> when (val item = entry.item) {
            is ShelfEntry -> tileClick(TileItem(item.app).copy(removeRecent = { actions.remove(item) }), open)
            is GameShelfEntry -> tileClick(TileItem(item.entry).copy(removeRecent = { actions.remove(item) }), open)
            else -> tileClick(item = null, onClick = open, onOptions = { actions.options(item) })
        }
        is NextEntry.Band -> {
            val action = bandCardAction(entry.card)
            if (action != null) watchClick(action, open) else tileClick(entry.card.gameTile(), open)
        }
        is NextEntry.App -> tileClick(TileItem(entry.app), open)
        is NextEntry.Live -> tileClick(item = null, onClick = open, okLabel = "Watch", onOptions = { actions.favorite(entry.tile) })
        NextEntry.AllApps, NextEntry.LiveTv -> clickable(interactionSource = null, indication = null, onClick = open)
    }
}

@Composable
private fun ShelfArt(item: ShelfItem, title: String, imageLoader: ImageLoader) {
    when (item) {
        is ShelfEntry -> AppArt(item.app, imageLoader)
        is GameShelfEntry -> GameEntryArt(item.entry, imageLoader)
        is VideoShelfEntry -> CardPicture(YouTubeThumb(item.video.videoId, ThumbKind.WIDE), title, imageLoader)
        is MediaShelfEntry -> CardPicture(widePath(item.item)?.let { PlexArt(it, PlexArtSizes.WIDE) }, title, imageLoader)
        is ResumeShelfEntry -> {
            val video = item.card.itemKey?.takeIf { it.startsWith("youtube:") }?.substringAfter(':')
            when {
                item.matched != null -> ShelfArt(item.matched, title, imageLoader)
                video != null -> CardPicture(YouTubeThumb(video, ThumbKind.WIDE), title, imageLoader)
                else -> AppArt(item.app, imageLoader)
            }
        }
    }
}

@Composable
internal fun GameEntryArt(entry: GameEntry, imageLoader: ImageLoader) {
    val own = LocalArtwork.current[entry.key]
    val stages = remember(entry, own) {
        gameArtStages(entry.artAppId, own?.get(GridKind.HEADER), own?.get(GridKind.LOGO), entry.gridArt(GridKind.HEADER))
    }
    NextGameArt(entry.title, stages, imageLoader)
}

@Composable
private fun SteamCardArt(card: BandCard, appId: Int, imageLoader: ImageLoader) {
    val own = card.gameTile()?.let { LocalArtwork.current[it.key] }
    val stages = remember(appId, own) { gameArtStages(appId, own?.get(GridKind.HEADER), own?.get(GridKind.LOGO), grid = null) }
    NextGameArt(card.title, stages, imageLoader)
}

@Composable
private fun CardArt(card: BandCard, shape: NextShape, imageLoader: ImageLoader) {
    val app = (card.target as? BandTarget.App)?.app
    if (app != null) return AppArt(app, imageLoader)
    val steam = card.art as? BandArt.Steam
    if (steam != null && shape != NextShape.POSTER) return SteamCardArt(card, steam.appId, imageLoader)
    val custom = card.gameTile()?.let { LocalArtwork.current[it.key]?.get(GridKind.HEADER) }
    val poster = card.media?.takeIf { shape == NextShape.POSTER }?.let(::posterPath)?.let { PlexArt(it, PlexArtSizes.POSTER) }
    CardPicture(custom ?: poster ?: artModel(card.art), card.title, imageLoader)
}

private val appArtStyle = BannerArtStyle(iconSize = 40.dp, labelSize = 15.sp, padding = 16.dp, gap = 12.dp)

@Composable
internal fun AppArt(app: LaunchableApp, imageLoader: ImageLoader) {
    BannerArt(app, LocalNextTokens.current.line, imageLoader, appArtStyle, Modifier.fillMaxSize())
}

@Composable
private fun SectionArt(glyph: NextGlyph, title: String) {
    val tokens = LocalNextTokens.current
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        NextIcon(glyph, tokens.screen, size = 24.dp)
        BasicText(title, style = NextType.action.copy(color = tokens.screen))
    }
}
