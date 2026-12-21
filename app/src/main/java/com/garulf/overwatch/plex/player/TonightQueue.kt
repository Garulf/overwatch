package com.garulf.overwatch.plex.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer

internal class TonightQueue {
    private var owner by mutableStateOf<PlexViewer?>(null)
    private var titles by mutableStateOf(emptyList<PlexItem>())

    fun items(viewer: PlexViewer) = if (viewer == owner) titles else emptyList()

    fun add(viewer: PlexViewer, item: PlexItem, first: Boolean) {
        if (item.kind != PlexKind.MOVIE && item.kind != PlexKind.EPISODE) return
        val rest = items(viewer).filterNot { it.ratingKey == item.ratingKey }
        owner = viewer
        titles = if (first) listOf(item) + rest else rest + item
    }

    fun remove(viewer: PlexViewer, key: String) {
        if (owner == viewer) titles = titles.filterNot { it.ratingKey == key }
    }

    fun move(viewer: PlexViewer, index: Int, delta: Int) {
        val list = items(viewer).toMutableList()
        if (index !in list.indices || index + delta !in list.indices) return
        list.add(index + delta, list.removeAt(index))
        titles = list
    }

    fun clear() {
        titles = emptyList()
        owner = null
    }
}

internal fun remainingQueueMs(items: List<PlexItem>): Long? {
    var total = 0L
    for (item in items) {
        val duration = item.durationMs?.takeIf { it > 0 } ?: return null
        total += (duration - item.viewOffsetMs).coerceAtLeast(0)
    }
    return total
}
