package com.garulf.overwatch.search

import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.play.episodeNumbers

enum class SearchTab(val label: String) {
    ALL("All"),
    GAMES("Games"),
    MOVIES_TV("Movies & TV"),
    APPS("Apps"),
    VIDEOS("Videos"),
}

val SearchResult.tab: SearchTab
    get() = when (this) {
        is SearchResult.Game -> SearchTab.GAMES
        is SearchResult.Media -> SearchTab.MOVIES_TV
        is SearchResult.App -> SearchTab.APPS
        is SearchResult.Video -> SearchTab.VIDEOS
    }

val SearchResult.typeLabel: String
    get() = if (this is SearchResult.Media && item.kind == PlexKind.EPISODE) {
        val number = episodeNumbers(item).joinToString(" ").ifEmpty { "EPISODE" }
        listOfNotNull(number, item.grandparentTitle).joinToString(" · ")
    } else kind.name

fun resultsIn(tab: SearchTab, results: List<SearchResult>): List<SearchResult> =
    if (tab == SearchTab.ALL) results else results.filter { it.tab == tab }

fun visibleTabs(results: List<SearchResult>): Map<SearchTab, Int> {
    val counts = results.groupingBy { it.tab }.eachCount()
    return SearchTab.entries
        .associateWith { if (it == SearchTab.ALL) results.size else counts[it] ?: 0 }
        .filterValues { it > 0 }
}

fun shownTab(chosen: SearchTab, visible: Map<SearchTab, Int>): SearchTab =
    if (chosen in visible) chosen else SearchTab.ALL
