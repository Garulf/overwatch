package com.garulf.overwatch.plex.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextUpTest {
    private val first = episodeItem("21", season = 1, index = 1, viewCount = 1)
    private val second = episodeItem("22", season = 1, index = 2)
    private val third = episodeItem("23", season = 1, index = 3)

    @Test
    fun onDeckWins() {
        val deck = episodeItem("39", season = 3, index = 4)
        val continuing = episodeItem("38", season = 2, index = 1)
        assertEquals(deck, nextUp("5", deck, listOf(continuing), listOf(first, second)))
    }

    @Test
    fun continueItemNext() {
        val otherShow = episodeItem("50", season = 1, index = 1, showKey = "6")
        val ours = episodeItem("38", season = 2, index = 1)
        assertEquals(ours, nextUp("5", null, listOf(otherShow, ours), listOf(first, second)))
    }

    @Test
    fun firstUnwatched() {
        assertEquals(second, nextUp("5", null, emptyList(), listOf(first, second, third)))
    }

    @Test
    fun allWatchedGivesFirst() {
        val watched = listOf(first, second.copy(viewCount = 2))
        assertEquals(first, nextUp("5", null, emptyList(), watched))
    }

    @Test
    fun emptyGivesNull() {
        assertNull(nextUp("5", null, emptyList(), emptyList()))
    }

    @Test
    fun episodeSuffixFormat() {
        assertEquals(" S3 E4", episodeSuffix(episodeItem("39", season = 3, index = 4)))
    }

    @Test
    fun newEpisodeNeedsNoProgressAndAWeekOldAdd() {
        val now = 100 * DAY_MS
        assertEquals(true, isNewEpisode(episodeItem("1", 1, 1, addedAt = now - 6 * DAY_MS), now))
        assertEquals(false, isNewEpisode(episodeItem("1", 1, 1, addedAt = now - 8 * DAY_MS), now))
        assertEquals(false, isNewEpisode(episodeItem("1", 1, 1, addedAt = now, viewOffsetMs = 1000), now))
        assertEquals(false, isNewEpisode(episodeItem("1", 1, 1, addedAt = null), now))
    }
}

private const val DAY_MS = 24 * 60 * 60 * 1000L
