package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.formatTimeLeft

enum class LibrarySort(val label: String) {
    RECENTLY_ADDED("RECENTLY ADDED"),
    A_TO_Z("A TO Z"),
    UNWATCHED("UNWATCHED"),
}

private val newestFirst = compareByDescending<PlexItem> { it.addedAt != null }.thenByDescending { it.addedAt ?: 0L }

fun sortLibrary(items: List<PlexItem>, sort: LibrarySort): List<PlexItem> = when (sort) {
    LibrarySort.RECENTLY_ADDED -> items.sortedWith(newestFirst)
    LibrarySort.A_TO_Z -> items.sortedBy { (it.titleSort ?: it.title).lowercase() }
    LibrarySort.UNWATCHED -> items.filter(::isUnwatched).sortedWith(newestFirst)
}

private fun isFullyViewed(item: PlexItem) = (item.viewedLeafCount ?: 0) >= (item.leafCount ?: 0)

fun isWatched(item: PlexItem): Boolean = when (item.kind) {
    PlexKind.SHOW -> isFullyViewed(item) && (item.leafCount ?: 0) > 0
    else -> item.viewCount > 0
}

private fun isUnwatched(item: PlexItem): Boolean = when (item.kind) {
    PlexKind.SHOW -> (item.viewedLeafCount ?: 0) < (item.leafCount ?: 0)
    else -> item.viewCount == 0
}

fun isStarted(item: PlexItem) = item.viewOffsetMs > 0

fun posterInfo(item: PlexItem): String {
    val status = when {
        item.kind == PlexKind.SHOW -> showStatus(item)
        isStarted(item) -> formatTimeLeft(item)?.let { "$it LEFT" }
        isWatched(item) -> "WATCHED"
        else -> "UNWATCHED"
    }
    return listOfNotNull("PLEX", status).joinToString(" · ")
}

private fun showStatus(item: PlexItem): String? = when {
    isWatched(item) -> "WATCHED"
    else -> item.childCount?.let { "$it ${if (it == 1) "SEASON" else "SEASONS"}" }
}

fun libraryCountLabel(kind: PlexKind, count: Int?): String? {
    if (count == null) return null
    val noun = if (kind == PlexKind.SHOW) "show" else "film"
    return "$count ${if (count == 1) noun else "${noun}s"} from Plex"
}

fun continueFor(kind: PlexKind, items: List<PlexItem>): List<PlexItem> {
    val wanted = if (kind == PlexKind.SHOW) PlexKind.EPISODE else kind
    return items.filter { it.kind == wanted }
}
