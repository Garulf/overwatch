package com.garulf.overwatch.next.music

import com.garulf.overwatch.music.MOST_ITEMS
import com.garulf.overwatch.music.MusicItem
import com.garulf.overwatch.music.MusicKind
import com.garulf.overwatch.music.MusicOrder
import com.garulf.overwatch.music.MusicShelf
import com.garulf.overwatch.music.MusicUiState
import com.garulf.overwatch.music.MusicView
import com.garulf.overwatch.next.section.SectionLayout
import com.garulf.overwatch.next.section.SectionView
import com.garulf.overwatch.next.ui.CardEntry

/** [item] as [view] shows it. A playlist can hold a song twice, so [key] counts the repeats. */
internal data class MusicTile(val item: MusicItem, val view: MusicView, override val key: String) : CardEntry

internal fun tiles(items: List<MusicItem>, view: MusicView): List<MusicTile> {
    val seen = HashMap<String, Int>()
    return items.map { item ->
        val before = seen.merge(item.uri, 1, Int::plus)!! - 1
        MusicTile(item, view, if (before == 0) item.uri else "${item.uri}#$before")
    }
}

internal val MusicView.title: String
    get() = when (this) {
        is MusicView.Shelf -> shelf.title
        is MusicView.Inside -> item.name
    }

/** Views of the same shelf in another order share the card they were left on. */
internal val MusicView.place: String
    get() = when (this) {
        is MusicView.Shelf -> shelf.name
        is MusicView.Inside -> item.uri
    }

internal val MusicView.layout: SectionLayout
    get() = when (this) {
        is MusicView.Shelf -> if (shelf == MusicShelf.SONGS) SectionLayout.ROWS else SectionLayout.SQUARES
        is MusicView.Inside -> if (item.kind == MusicKind.ARTIST) SectionLayout.SQUARES else SectionLayout.ROWS
    }

private val MusicView.unit: Pair<String, String>
    get() = when (this) {
        is MusicView.Shelf -> when (shelf) {
            MusicShelf.ALBUMS -> "album" to "albums"
            MusicShelf.ARTISTS -> "artist" to "artists"
            MusicShelf.PLAYLISTS -> "playlist" to "playlists"
            MusicShelf.SONGS -> "song" to "songs"
            MusicShelf.RADIO -> "station" to "stations"
            MusicShelf.RECENT -> "item" to "items"
        }
        is MusicView.Inside -> if (item.kind == MusicKind.ARTIST) "album" to "albums" else "song" to "songs"
    }

private fun emptyText(view: MusicView): String = when {
    view is MusicView.Shelf && view.shelf == MusicShelf.RECENT -> "Nothing played yet."
    view is MusicView.Shelf && view.favorites -> "No favorite ${view.unit.second}."
    view is MusicView.Shelf -> "No ${view.unit.second} in this library."
    else -> "Nothing in here."
}

internal fun sectionView(state: MusicUiState, tiles: List<MusicTile>?): SectionView<MusicTile> {
    val view = state.view
    val (one, many) = view.unit
    return SectionView(
        id = view,
        place = view.place,
        title = view.title,
        entries = tiles.takeUnless { it.isNullOrEmpty() && state.loading },
        message = state.failure ?: if (state.loading) "Loading music…" else emptyText(view),
        count = tiles?.let {
            when (it.size) {
                0 -> null
                1 -> "1 $one"
                MOST_ITEMS -> "First $MOST_ITEMS $many"
                else -> "${it.size} $many"
            }
        },
        narrowing = if (view is MusicView.Shelf && view.favorites) listOf("Favorites") else emptyList(),
    )
}

internal fun letters(view: SectionView<MusicTile>): List<String> {
    val shelf = view.id as? MusicView.Shelf ?: return emptyList()
    if (shelf.shelf == MusicShelf.RECENT || shelf.order != MusicOrder.NAME) return emptyList()
    return view.entries.orEmpty().map { it.item.sortName }
}

/** Track length such as 3:07, or 1:02:30. */
internal fun trackLength(seconds: Int?): String? {
    if (seconds == null) return null
    val hours = seconds / 3600
    val minutes = seconds / 60 % 60
    val rest = (seconds % 60).toString().padStart(2, '0')
    return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}
