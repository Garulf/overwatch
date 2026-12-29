package com.garulf.overwatch.next.library

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.garulf.overwatch.next.section.SectionView
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.episodeLabel
import com.garulf.overwatch.next.ui.runtime
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.plex.PlexDiscovery
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexSection
import com.garulf.overwatch.plex.PlexShelf
import com.garulf.overwatch.plex.ui.ClientOrder
import com.garulf.overwatch.plex.ui.LibraryUiState
import com.garulf.overwatch.plex.ui.PlayFilter
import com.garulf.overwatch.plex.ui.isWatched
import com.garulf.overwatch.plex.ui.progressOf

internal enum class ViewType { TITLES, SHELF, COLLECTIONS, COLLECTION, RECENT, CHANNELS }

/** One of the ways to browse a library. [id] says which shelf or collection. */
internal data class LibraryView(val type: ViewType, val title: String, val id: String = "") {
    val key get() = "${type.name}:$id"

    companion object {
        val Titles = LibraryView(ViewType.TITLES, "Titles")
        val Collections = LibraryView(ViewType.COLLECTIONS, "Collections")
        val Recent = LibraryView(ViewType.RECENT, "Recently played")
        val Channels = LibraryView(ViewType.CHANNELS, "Channels")

        fun of(shelf: PlexShelf) = LibraryView(ViewType.SHELF, shelf.title, shelf.id)
        fun of(collection: PlexCollection) = LibraryView(ViewType.COLLECTION, collection.title, collection.key)
    }
}

internal data class LibraryQuery(
    val view: LibraryView = LibraryView.Titles,
    val section: String? = null,
    val filter: PlayFilter = PlayFilter.ALL,
    val order: ClientOrder = ClientOrder.TITLE,
    val minutes: Int = 0,
) {
    /** What narrows the titles, as shown beside the page's name. */
    fun narrowing(sections: List<PlexSection>): List<String> = if (view != LibraryView.Titles) emptyList() else listOfNotNull(
        sections.firstOrNull { it.key == section }?.title,
        filter.label.takeIf { filter != PlayFilter.ALL },
        "Under $minutes min".takeIf { minutes > 0 },
    )

    companion object {
        val Saver: Saver<LibraryQuery, Any> = listSaver<LibraryQuery, Any>(
            save = {
                listOf(it.view.type.name, it.view.title, it.view.id, it.section.orEmpty(), it.filter.name, it.order.name, it.minutes)
            },
            restore = { (type, title, id, section, filter, order, minutes) ->
                LibraryQuery(
                    view = LibraryView(ViewType.valueOf(type as String), title as String, id as String),
                    section = (section as String).ifEmpty { null },
                    filter = PlayFilter.valueOf(filter as String),
                    order = ClientOrder.valueOf(order as String),
                    minutes = minutes as Int,
                )
            },
        )
    }
}

private operator fun <T> List<T>.component6(): T = get(5)

private operator fun <T> List<T>.component7(): T = get(6)

internal sealed interface LibraryEntry : CardEntry {
    val title: String
    val subtitle: String?

    data class Title(val item: PlexItem, val date: String? = null) : LibraryEntry {
        override val key get() = "title-${item.ratingKey}"
        val isEpisode get() = item.kind == PlexKind.EPISODE
        override val title get() = item.grandparentTitle?.takeIf { isEpisode } ?: item.title
        override val subtitle get() = date ?: item.episodeLabel ?: item.year?.toString()
    }

    data class Group(val collection: PlexCollection) : LibraryEntry {
        override val key get() = "group-${collection.key}"
        override val title get() = collection.title
        override val subtitle get() = collection.size?.let { counted(it, "title") }
    }

    class Channel(
        id: String,
        override val title: String,
        override val subtitle: String?,
        val value: String? = null,
        val onClick: () -> Unit,
    ) : LibraryEntry {
        override val key = "channel-$id"
    }
}

/** What the library is showing. [entries] is null while it loads, and [message] stands in while there are none. */
internal data class LibraryPage(val query: LibraryQuery, val entries: List<LibraryEntry>?, val message: String) {
    val count: String?
        get() = when (query.view.type) {
            ViewType.CHANNELS -> null
            ViewType.COLLECTIONS -> entries?.let { counted(it.size, "collection") }
            else -> entries?.let { counted(it.size, "title") }
        }

    fun view(sections: List<PlexSection>) =
        SectionView(query, query.view.key, query.view.title, entries, message, count, query.narrowing(sections))
}

internal fun counted(count: Int, noun: String) = if (count == 1) "1 $noun" else "$count ${noun}s"

internal fun libraryShelves(state: LibraryUiState, discovery: PlexDiscovery?): List<PlexShelf> {
    val continuing = PlexShelf("continue", "Continue watching", state.continueItems).takeIf { it.items.isNotEmpty() }
    return listOfNotNull(continuing) + discovery?.shelves.orEmpty()
}

/** How much of a title has been watched: nothing to show, part of it, or all of it. */
internal class WatchState(val fraction: Float, val label: String) {
    val done get() = fraction >= 1f
}

internal fun watchState(item: PlexItem): WatchState? {
    val episodes = item.leafCount ?: 0
    val progress = progressOf(item)
    return when {
        item.kind == PlexKind.SHOW || item.kind == PlexKind.SEASON -> {
            val watched = (item.viewedLeafCount ?: 0).coerceAtMost(episodes)
            if (episodes == 0) null else WatchState(watched.toFloat() / episodes, "$watched/$episodes watched")
        }
        progress > 0f -> WatchState(progress.coerceAtMost(0.99f), "${(progress * 100).toInt()}% watched")
        isWatched(item) -> WatchState(1f, "Watched")
        else -> null
    }
}

/** What a list row says on its right: the year, the runtime and how far along it is. */
internal class RowColumns(val year: String?, val runtime: String?, val status: String?, val watched: Boolean)

internal fun rowColumns(entry: LibraryEntry): RowColumns = when (entry) {
    is LibraryEntry.Title -> {
        val watch = watchState(entry.item)
        RowColumns(
            year = entry.date ?: entry.item.year?.takeUnless { entry.isEpisode }?.toString(),
            runtime = entry.item.runtime,
            status = watch?.takeUnless { it.done }?.label?.removeSuffix(" watched"),
            watched = watch?.done == true,
        )
    }
    is LibraryEntry.Group -> RowColumns(null, null, entry.collection.size?.toString(), watched = false)
    is LibraryEntry.Channel -> RowColumns(null, null, entry.value, watched = false)
}
