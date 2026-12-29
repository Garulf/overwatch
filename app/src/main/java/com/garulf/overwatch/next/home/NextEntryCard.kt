package com.garulf.overwatch.next.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.WideGameArt
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.home.BannerArt
import com.garulf.overwatch.home.BannerArtStyle
import com.garulf.overwatch.home.band.BandCard
import com.garulf.overwatch.home.band.BandTarget
import com.garulf.overwatch.home.band.artModel
import com.garulf.overwatch.home.band.bandCardAction
import com.garulf.overwatch.home.band.gameTile
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextShape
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
)

@Composable
internal fun NextEntryCard(
    entry: NextEntry,
    shape: NextShape,
    focused: Boolean,
    actions: EntryActions,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    NextCard(
        shape = shape,
        title = entry.title,
        subtitle = entry.subtitle,
        focused = focused,
        progress = entry.progress,
        modifier = modifier.entryClicks(entry, actions),
    ) {
        when (entry) {
            is NextEntry.Recent -> ShelfArt(entry.item, entry.title, imageLoader)
            is NextEntry.Band -> CardArt(entry.card, shape, imageLoader)
            is NextEntry.App -> AppArt(entry.app, imageLoader)
            NextEntry.AllApps -> AllAppsArt()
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
        NextEntry.AllApps -> clickable(interactionSource = null, indication = null, onClick = open)
    }
}

@Composable
private fun BoxScope.ShelfArt(item: ShelfItem, title: String, imageLoader: ImageLoader) {
    when (item) {
        is ShelfEntry -> AppArt(item.app, imageLoader)
        is GameShelfEntry -> WideGameArt(item.entry, imageLoader)
        is VideoShelfEntry -> Picture(YouTubeThumb(item.video.videoId, ThumbKind.WIDE), title, imageLoader)
        is MediaShelfEntry -> Picture(widePath(item.item)?.let { PlexArt(it, PlexArtSizes.WIDE) }, title, imageLoader)
        is ResumeShelfEntry -> {
            val video = item.card.itemKey?.takeIf { it.startsWith("youtube:") }?.substringAfter(':')
            when {
                item.matched != null -> ShelfArt(item.matched, title, imageLoader)
                video != null -> Picture(YouTubeThumb(video, ThumbKind.WIDE), title, imageLoader)
                else -> AppArt(item.app, imageLoader)
            }
        }
    }
}

@Composable
private fun CardArt(card: BandCard, shape: NextShape, imageLoader: ImageLoader) {
    val app = (card.target as? BandTarget.App)?.app
    if (app != null) return AppArt(app, imageLoader)
    val custom = card.gameTile()?.let { LocalArtwork.current[it.key]?.get(GridKind.HEADER) }
    val poster = card.media?.takeIf { shape == NextShape.POSTER }?.let(::posterPath)?.let { PlexArt(it, PlexArtSizes.POSTER) }
    Picture(custom ?: poster ?: artModel(card.art), card.title, imageLoader)
}

@Composable
private fun Picture(model: Any?, title: String, imageLoader: ImageLoader) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(
            text = title,
            style = NextType.action.copy(color = LocalNextTokens.current.dim, textAlign = TextAlign.Center),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp),
        )
        AsyncImage(
            model = model,
            contentDescription = title,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

private val appArtStyle = BannerArtStyle(iconSize = 40.dp, labelSize = 15.sp, padding = 16.dp, gap = 12.dp)

@Composable
private fun AppArt(app: LaunchableApp, imageLoader: ImageLoader) {
    BannerArt(app, LocalNextTokens.current.line, imageLoader, appArtStyle, Modifier.fillMaxSize())
}

@Composable
private fun AllAppsArt() {
    val tokens = LocalNextTokens.current
    Column(
        Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        NextIcon(NextGlyph.APPS, tokens.screen, size = 24.dp)
        BasicText(NextEntry.AllApps.title, style = NextType.action.copy(color = tokens.screen))
    }
}
