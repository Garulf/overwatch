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
    fun theMostRecentPartialRewatchWinsOverAnUnstartedEpisode() {
        val older = first.copy(viewOffsetMs = 5000, lastViewedAt = 10)
        val latest = third.copy(viewCount = 2, viewOffsetMs = 9000, lastViewedAt = 20)
        val episodes = listOf(older, second, latest)
        assertEquals(latest, nextUp("5", null, emptyList(), episodes))
        val finished = first.copy(durationMs = 10_000, viewOffsetMs = 10_000)
        assertEquals(second, nextUp("5", null, emptyList(), listOf(finished, second)))
    }

    @Test
    fun theEarliestUnfinishedRegularSeasonSkipsCompletedAndEmptySeasons() {
        val specials = seasonItem("10", 0).copy(leafCount = 4)
        val one = seasonItem("11", 1).copy(leafCount = 3, viewedLeafCount = 3)
        val two = seasonItem("12", 2).copy(leafCount = 0)
        val three = seasonItem("13", 3).copy(leafCount = 4, viewedLeafCount = 1)
        val four = seasonItem("14", 4).copy(leafCount = 5)
        assertEquals(three, fallbackSeason(listOf(specials, four, one, two, three)))
        assertEquals(four, fallbackSeason(listOf(specials, one, two, four)))
    }

    @Test
    fun replayStartsWithTheFirstRegularSeasonAndSpecialsCanStandAlone() {
        val specials = seasonItem("10", 0)
        val one = seasonItem("11", 1).copy(leafCount = 3, viewedLeafCount = 3)
        val two = seasonItem("12", 2).copy(leafCount = 2, viewedLeafCount = 2)
        assertEquals(one, fallbackSeason(listOf(specials, two, one)))
        assertEquals(specials, fallbackSeason(listOf(specials)))
        assertNull(fallbackSeason(emptyList()))
    }

    @Test
    fun allWatchedGivesFirst() {
        val watched = listOf(first, second.copy(viewCount = 2))
        assertEquals(first, nextUp("5", null, emptyList(), watched))
    }

    @Test
    fun nextUpStatShowsTimeLeftOnlyWhenStarted() {
        assertEquals("S1 E2 · 46 MIN", nextUpStat(second))
        assertEquals("S1 E2 · 26 MIN LEFT", nextUpStat(second.copy(viewOffsetMs = 20 * 60_000L)))
    }

    @Test
    fun continueLabelDropsMissingNumbers() {
        assertEquals("S1 · E2", continueLabel(second))
        assertEquals("E2", continueLabel(second.copy(parentIndex = null)))
        assertEquals("S1", continueLabel(second.copy(index = null)))
        assertEquals("EPISODE", continueLabel(second.copy(parentIndex = null, index = null)))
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
    fun suffixIsEmptyWithoutIndices() {
        val bare = episodeItem("39", season = 3, index = 4).copy(index = null, parentIndex = null)
        assertEquals("", episodeSuffix(bare))
        assertEquals("", episodeNumber(bare))
        assertEquals(" S3", episodeSuffix(bare.copy(parentIndex = 3)))
    }

    @Test
    fun watchedEpisodeIsNotNew() {
        val now = 100 * DAY_MS
        assertEquals(false, isNewEpisode(episodeItem("1", 1, 1, addedAt = now, viewCount = 1), now))
    }

    @Test
    fun specialsAreNeitherFirstNorCounted() {
        val specials = seasonItem("10", 0)
        val one = seasonItem("11", 1)
        assertEquals(one, firstRegularSeason(listOf(specials, one)))
        assertEquals(1, countedSeasons(listOf(specials, one)))
        assertEquals(specials, firstRegularSeason(listOf(specials)))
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
