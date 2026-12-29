package com.garulf.overwatch.next.details

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.games.ui.GameCover
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.next.library.watchState
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.episodeNumber
import com.garulf.overwatch.next.ui.runtime
import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.episodePath
import com.garulf.overwatch.plex.posterPath
import com.garulf.overwatch.plex.ui.PersonCard
import com.garulf.overwatch.plex.ui.initialsOf
import com.garulf.overwatch.plex.ui.isNewEpisode
import com.garulf.overwatch.plex.ui.mediaClick
import com.garulf.overwatch.plex.ui.pageFor
import com.garulf.overwatch.shell.Page

@Composable
internal fun NextDetailCard(
    card: DetailCard,
    shape: NextShape,
    focused: Boolean,
    onOpenPage: (Page) -> Unit,
    imageLoader: ImageLoader,
    modifier: Modifier = Modifier,
) {
    when (card) {
        is DetailCard.Person -> NextCard(shape, card.person.name, card.person.subtitle, focused, modifier.focusable()) {
            Portrait(card.person, imageLoader)
        }
        is DetailCard.Title -> NextCard(
            shape = shape,
            title = cardTitle(card.item),
            subtitle = cardSubtitle(card.item, System.currentTimeMillis()),
            focused = focused,
            modifier = modifier.mediaClick(card.item) { onOpenPage(pageFor(card.item)) },
            progress = watchState(card.item)?.takeUnless { it.done }?.fraction ?: 0f,
        ) {
            CardPicture(cardArt(card.item, shape), cardTitle(card.item), imageLoader)
        }
        is DetailCard.Game -> {
            val open = Modifier.tileClick(TileItem(card.game), onClick = { onOpenPage(Page.Game(card.game.key)) })
            NextCard(shape, card.game.title, null, focused, modifier.then(open)) { GameCover(card.game, card.hostId, imageLoader) }
        }
    }
}

internal fun cardTitle(item: PlexItem): String = if (item.kind == PlexKind.SEASON) seasonTitle(item) else item.title

internal fun cardSubtitle(item: PlexItem, now: Long): String? = when (item.kind) {
    PlexKind.SEASON -> watchState(item)?.let { if (it.fraction > 0f) it.label else counted(item.leafCount ?: 0, "episode") }
    PlexKind.EPISODE -> listOfNotNull(
        item.episodeNumber,
        item.runtime,
        if (isNewEpisode(item, now)) "New" else watchState(item)?.label,
    ).joinToString(" · ")
    else -> item.year?.toString()
}

@Composable
private fun cardArt(item: PlexItem, shape: NextShape): PlexArt? =
    if (shape == NextShape.LANDSCAPE) episodePath(item.displayItem())?.let { PlexArt(it, PlexArtSizes.EPISODE) }
    else posterPath(item)?.let { PlexArt(it, PlexArtSizes.POSTER) }

@Composable
private fun Portrait(person: PersonCard, imageLoader: ImageLoader) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        BasicText(initialsOf(person.name), style = NextType.row.copy(color = LocalNextTokens.current.dim))
        AsyncImage(
            model = person.thumb?.let { PlexArt(it, PlexArtSizes.PERSON) },
            contentDescription = person.name,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}
