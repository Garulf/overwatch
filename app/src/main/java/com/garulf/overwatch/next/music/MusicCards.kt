package com.garulf.overwatch.next.music

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.music.MusicItem
import com.garulf.overwatch.music.MusicKind
import com.garulf.overwatch.music.MusicPicture
import com.garulf.overwatch.music.MusicView
import com.garulf.overwatch.next.section.INFO_WIDTH
import com.garulf.overwatch.next.section.RowDetail
import com.garulf.overwatch.next.section.SectionInfo
import com.garulf.overwatch.next.section.SectionRow
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.CardPicture
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextShape
import kotlinx.coroutines.delay

private const val SETTLE_MS = 300L
private const val TITLE_LINES = 3
private val COVER = 180.dp

@Composable
internal fun MusicCard(item: MusicItem, focused: Boolean, imageLoader: ImageLoader, modifier: Modifier) {
    NextCard(
        shape = NextShape.SQUARE,
        title = item.name,
        subtitle = item.artist,
        focused = focused,
        modifier = modifier,
        labelled = true,
    ) {
        CardPicture(item.picture?.url(MusicPicture.CARD), item.name, imageLoader)
    }
}

/** A song: its number and name on its own album, otherwise with the artist too. */
@Composable
internal fun MusicRow(item: MusicItem, view: MusicView, focused: Boolean, modifier: Modifier) {
    val album = (view as? MusicView.Inside)?.item?.takeIf { it.kind == MusicKind.ALBUM }
    SectionRow(focused, modifier) {
        if (album != null) RowDetail(item.number.takeIf { it > 0 }?.toString(), 30.dp, TextAlign.Start)
        BasicText(
            item.name,
            style = NextType.item.copy(color = LocalNextTokens.current.screen),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(end = 12.dp),
        )
        if (album == null || item.artist != album.artist) RowDetail(item.artist, 150.dp)
        RowDetail(trackLength(item.seconds), 64.dp)
    }
}

/** The focused card's name and story, or the cover of the focused song. */
@Composable
internal fun MusicInfo(item: MusicItem, view: MusicView, about: suspend (MusicItem) -> String?, imageLoader: ImageLoader) {
    key(item.uri) {
        if (item.kind == MusicKind.SONG) {
            SongInfo(item, view, imageLoader)
        } else {
            val story by produceState("", about) {
                delay(SETTLE_MS)
                value = about(item).orEmpty()
            }
            SectionInfo(item.name, null, listOfNotNull(item.kind.label, item.year?.toString()), story, imageLoader)
        }
    }
}

@Composable
private fun SongInfo(item: MusicItem, view: MusicView, imageLoader: ImageLoader) {
    val tokens = LocalNextTokens.current
    val album = item.album ?: (view as? MusicView.Inside)?.item?.name
    Column(Modifier.width(INFO_WIDTH), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.padding(bottom = 8.dp).size(COVER).clip(RoundedCornerShape(9.dp)).background(tokens.seat)) {
            CardPicture(pictureOf(item, view)?.url(MusicPicture.LARGE), album ?: item.name, imageLoader)
        }
        BasicText(item.name, style = NextType.row.copy(color = tokens.screen), maxLines = TITLE_LINES, overflow = TextOverflow.Ellipsis)
        item.artist?.let {
            BasicText(it, style = NextType.action.copy(color = tokens.screen), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        album?.let { BasicText(it, style = NextType.meta.copy(color = tokens.dim), maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
}

internal fun pictureOf(item: MusicItem, view: MusicView): MusicPicture? = item.picture ?: (view as? MusicView.Inside)?.item?.picture
