package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind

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

fun continueFor(kind: PlexKind, items: List<PlexItem>): List<PlexItem> {
    val wanted = if (kind == PlexKind.SHOW) PlexKind.EPISODE else kind
    return items.filter { it.kind == wanted }
}
