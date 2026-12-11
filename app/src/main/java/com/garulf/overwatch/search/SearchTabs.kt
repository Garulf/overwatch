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

/** The label under a result tile, naming what it is. */
val SearchResult.typeLabel: String
    get() = when (this) {
        is SearchResult.Game -> "GAME"
        is SearchResult.Media -> if (item.kind == PlexKind.SHOW) "SHOW" else "MOVIE"
        is SearchResult.App -> "APP"
        is SearchResult.Video -> "VIDEO"
    }

fun resultsIn(tab: SearchTab, results: List<SearchResult>): List<SearchResult> =
    if (tab == SearchTab.ALL) results else results.filter { it.tab == tab }

/** Each tab with its result count, in tab order, leaving out tabs with nothing to show. */
fun visibleTabs(results: List<SearchResult>): Map<SearchTab, Int> =
    SearchTab.entries
        .associateWith { resultsIn(it, results).size }
        .filterValues { it > 0 }

/** The tab to show: the chosen one while it has results, otherwise All. */
fun shownTab(chosen: SearchTab, visible: Map<SearchTab, Int>): SearchTab =
    if (chosen in visible) chosen else SearchTab.ALL
