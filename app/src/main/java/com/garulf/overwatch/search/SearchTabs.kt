package com.garulf.overwatch.search

import com.garulf.overwatch.plex.PlexKind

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
    get() = when (this) {
        is SearchResult.Game -> "GAME"
        is SearchResult.Media -> if (item.kind == PlexKind.SHOW) "SHOW" else "MOVIE"
        is SearchResult.App -> "APP"
        is SearchResult.Video -> "VIDEO"
    }

fun resultsIn(tab: SearchTab, results: List<SearchResult>): List<SearchResult> =
    if (tab == SearchTab.ALL) results else results.filter { it.tab == tab }

fun visibleTabs(results: List<SearchResult>): Map<SearchTab, Int> =
    SearchTab.entries
        .associateWith { resultsIn(it, results).size }
        .filterValues { it > 0 }

fun shownTab(chosen: SearchTab, visible: Map<SearchTab, Int>): SearchTab =
    if (chosen in visible) chosen else SearchTab.ALL
