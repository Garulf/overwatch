package com.garulf.overwatch.next.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.SingletonImageLoader
import com.garulf.overwatch.next.details.DetailCard
import com.garulf.overwatch.next.details.DetailCardRow
import com.garulf.overwatch.next.details.NextDetailCard
import com.garulf.overwatch.next.details.cardRows
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.ui.NextMenu
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.next.ui.rememberNextRowsFocus
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.displayItem
import com.garulf.overwatch.plex.player.PlayerSession
import com.garulf.overwatch.plex.player.TitleExtras
import com.garulf.overwatch.plex.player.TitlePicks
import com.garulf.overwatch.plex.ui.episodeSections
import com.garulf.overwatch.plex.ui.movieSections
import com.garulf.overwatch.plex.ui.showSections
import com.garulf.overwatch.ui.requestFocusIfAttached

private val MENU_WIDTH = 220.dp
private val ABOVE_ROWS = 264.dp

private enum class TitleChoice(val label: String) { NOW("Play now"), NEXT("Play next") }

/** The info sheet of a movie or an episode. A title picked from its rows plays now, or after this one. */
@Composable
internal fun PlayerInfoSheet(session: PlayerSession, extras: TitleExtras, picks: TitlePicks?, imageLoader: ImageLoader?, close: () -> Unit) {
    val loader = imageLoader ?: SingletonImageLoader.get(LocalContext.current)
    val item = session.media.item.displayItem()
    val rich = session.media.detail.rich
    val text = remember(item, rich, extras.show) { sheetText(item, rich, extras.show) }
    val rows = remember(item, rich, extras) { sheetRows(item, rich, extras) }
    val focus = rememberNextRowsFocus()
    var chosen by remember { mutableStateOf<PlexItem?>(null) }

    fun closeMenu() {
        focus.destination(rows.getOrNull(focus.rowIndex(rows)))?.requestFocusIfAttached()
        chosen = null
    }

    Box(Modifier.fillMaxSize()) {
        InfoSheet(text, rows, close, focus) { card, shape, focused, modifier ->
            NextDetailCard(card, shape, focused, onOpenPage = { chosen = (card as? DetailCard.Title)?.item }, loader, modifier)
        }
        val title = chosen
        if (title != null && picks != null) {
            Column(Modifier.align(Alignment.BottomEnd).padding(end = SAFE_X, bottom = ABOVE_ROWS).width(MENU_WIDTH)) {
                BasicText(
                    title.title,
                    style = NextType.item.copy(color = LocalNextTokens.current.screen),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(bottom = 10.dp),
                )
                NextMenu(
                    items = TitleChoice.entries.filter { it == TitleChoice.NOW || picks.queues },
                    label = { it.label },
                    onChoose = {
                        closeMenu()
                        if (it == TitleChoice.NOW) picks.play(title) else picks.playNext(title)
                    },
                    onDismiss = ::closeMenu,
                    width = MENU_WIDTH,
                )
            }
        }
    }
}

/** What became of a picked title. It stays while the sheet closes. */
@Composable
internal fun PickNote(picks: TitlePicks, modifier: Modifier = Modifier) {
    val text = picks.note.collectAsStateWithLifecycle().value ?: return
    val tokens = LocalNextTokens.current
    BasicText(
        text,
        style = NextType.action.copy(color = tokens.screen),
        modifier = modifier.padding(horizontal = SAFE_X, vertical = 38.dp).background(tokens.seat, RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 12.dp),
    )
}

/** An episode says little about itself, so its [show] fills in the rest. */
private fun sheetText(item: PlexItem, rich: PlexRichDetail?, show: PlexRichDetail?): SheetText {
    val own = rich ?: PlexRichDetail()
    val about = own.copy(
        contentRating = own.contentRating ?: show?.contentRating,
        ratings = own.ratings.ifEmpty { show?.ratings.orEmpty() },
        genres = own.genres.ifEmpty { show?.genres.orEmpty() },
    )
    val year = item.year?.toString().takeIf { item.kind == PlexKind.MOVIE && own.releaseDate == null }
    return SheetText(
        title = item.grandparentTitle?.takeIf { item.kind == PlexKind.EPISODE } ?: item.title,
        facts = listOfNotNull(item.episodeLabel, year) + about.sheetFacts(movie = item.kind == PlexKind.MOVIE),
        genres = about.genres,
        plot = item.summary,
    )
}

private fun sheetRows(item: PlexItem, rich: PlexRichDetail?, extras: TitleExtras): List<DetailCardRow> {
    val sections = if (item.kind == PlexKind.EPISODE) {
        episodeSections(item, rich, season = null, show = extras.show) + showSections(rich = null, extras.related)
    } else {
        movieSections(item, rich, extras.related, collection = emptyList())
    }
    return sections.cardRows()
}
