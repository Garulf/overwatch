package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.YouTubeVideo
import org.junit.Assert.assertEquals
import org.junit.Test

class SearchTabsTest {
    private val apps = listOf("Plex", "Pluto").mapIndexed { i, label ->
        SearchResult.App(LaunchableApp("pkg.$i", "$i.Main", label, isLeanback = true))
    }
    private val video = SearchResult.Video(
        YouTubeVideo("v0000000001", ChannelId("UC0000000000000000000001"), "Channel", "Plex tips", 0L),
    )

    @Test
    fun tabsWithNoResultsAreHidden() {
        val tabs = visibleTabs(apps + video)
        assertEquals(listOf(SearchTab.ALL, SearchTab.APPS, SearchTab.VIDEOS), tabs.keys.toList())
        assertEquals(3, tabs[SearchTab.ALL])
        assertEquals(2, tabs[SearchTab.APPS])
        assertEquals(1, tabs[SearchTab.VIDEOS])
    }

    @Test
    fun noResultsHidesEveryTab() {
        assertEquals(emptyMap<SearchTab, Int>(), visibleTabs(emptyList()))
    }

    @Test
    fun aTabShowsOnlyItsGroupAndAllShowsEverything() {
        val results = apps + video
        assertEquals(listOf(video), resultsIn(SearchTab.VIDEOS, results))
        assertEquals(results, resultsIn(SearchTab.ALL, results))
    }

    @Test
    fun aChosenTabThatEmptiesFallsBackToAll() {
        val tabs = visibleTabs(apps)
        assertEquals(SearchTab.APPS, shownTab(SearchTab.APPS, tabs))
        assertEquals(SearchTab.ALL, shownTab(SearchTab.VIDEOS, tabs))
    }
}
