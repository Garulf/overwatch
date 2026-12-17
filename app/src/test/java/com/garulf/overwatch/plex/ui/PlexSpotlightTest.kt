package com.garulf.overwatch.plex.ui

import com.garulf.overwatch.plex.play.plexItem
import org.junit.Assert.assertEquals
import org.junit.Test

class PlexSpotlightTest {
    @Test
    fun durationAndWatchedStatusGiveWayToRemainingTimeDuringARewatch() {
        val film = plexItem(viewCount = 1).copy(year = 2016, resolution = "1080")
        assertEquals("2016  ·  1 h 40 min  ·  1080p  ·  Watched", film.spotlightMetadata())
        val rewatch = film.copy(viewOffsetMs = 79 * 60_000L)
        assertEquals("2016  ·  21 min left  ·  1080p", rewatch.spotlightMetadata())
    }

    @Test
    fun showsUseRemainingEpisodeCountWithoutMistakingAnEpisodeRuntimeForSeriesLength() {
        val show = showItem().copy(leafCount = 12)
        assertEquals("12 episodes", show.spotlightMetadata())
        assertEquals("1 episode left", show.copy(viewedLeafCount = 11).spotlightMetadata())
        assertEquals("12 episodes  ·  Watched", show.copy(viewedLeafCount = 12).spotlightMetadata())
    }

    @Test
    fun episodeHeadingIncludesSeriesAndNumbersWhenAvailable() {
        val episode = episodeItem("42", 2, 3).copy(grandparentTitle = "The Expanse")
        assertEquals("S2 E3  ·  THE EXPANSE", episode.spotlightHeading())
        val sparse = episode.copy(grandparentTitle = null, parentIndex = null, index = null, durationMs = null)
        assertEquals("EPISODE", sparse.spotlightHeading())
        assertEquals("", sparse.spotlightMetadata())
    }
}
