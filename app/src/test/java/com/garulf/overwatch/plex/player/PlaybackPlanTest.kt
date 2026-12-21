package com.garulf.overwatch.plex.player

import com.garulf.overwatch.plex.PlexMarker
import com.garulf.overwatch.plex.PlexPart
import com.garulf.overwatch.plex.PlexVersion
import com.garulf.overwatch.plex.play.plexItem
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.plex.ui.seasonItem
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackPlanTest {
    @Test
    fun automaticSkipRespectsPauseAndLetsYouRewindIntoAnIntro() {
        val intro = PlexMarker("intro", 0, 5000)
        val skips = AutomaticSkips { it == SKIP_INTROS }
        assertNull(skips.target(intro, false))
        assertNull(skips.target(intro.copy(type = "credits"), true))
        assertEquals(5000L, skips.target(intro, true))
        assertNull(skips.target(intro, true))
    }

    @Test
    fun onlyTheFinalCreditsReachingTheEndCanStartAutoplay() {
        val early = PlexMarker("credits", 60_000, 70_000)
        val final = PlexMarker("credits", 80_000, 89_800)
        val markers = listOf(early, final)
        assertFalse(listOf(early).inFinalCredits(61_000, 90_000))
        assertFalse(markers.inFinalCredits(65_000, 90_000))
        assertFalse(markers.inFinalCredits(79_999, 90_000))
        assertTrue(markers.inFinalCredits(80_000, 90_000))
        assertTrue(markers.inFinalCredits(89_999, 90_000))
        assertFalse(markers.inFinalCredits(90_000, 90_000))
        assertFalse(markers.inFinalCredits(80_000, 0))
        assertFalse(emptyList<PlexMarker>().inFinalCredits(89_999, 90_000))
    }

    private fun version(vararg durations: Long?) = PlexVersion(
        0,
        "Original",
        durations.mapIndexed { index, duration ->
            PlexPart(index, index.toLong(), "/library/parts/$index/file.mkv", duration, emptyList())
        },
    )

    @Test
    fun seekingUsesTheNextPartAtExactlyTheBoundaryAndClampsAtBothEnds() {
        val movie = version(10_000, 25_000, 5000)
        assertEquals(PartPosition(0, 0, 0), movie.locate(-1))
        assertEquals(PartPosition(0, 0, 9999), movie.locate(9999))
        assertEquals(PartPosition(1, 10_000, 0), movie.locate(10_000))
        assertEquals(PartPosition(1, 10_000, 24_999), movie.locate(34_999))
        assertEquals(PartPosition(2, 35_000, 0), movie.locate(35_000))
        assertEquals(PartPosition(2, 35_000, 5000), movie.locate(45_000))
    }

    @Test
    fun anUnknownDurationKeepsTheOffsetRelativeToTheLastKnownBoundary() {
        val movie = version(10_000, null)
        assertEquals(PartPosition(1, 10_000, 20_000), movie.locate(30_000))
    }

    @Test
    fun onlyAValidUnfinishedPositionResumes() {
        val movie = plexItem(durationMs = 60_000, viewOffsetMs = 59_999)
        assertEquals(59_999L, movie.resumePosition(fromStart = false))
        assertEquals(0L, movie.resumePosition(fromStart = true))
        assertEquals(0L, movie.copy(viewOffsetMs = -1).resumePosition(false))
        assertEquals(0L, movie.copy(viewOffsetMs = 60_000).resumePosition(false))
        assertEquals(0L, movie.copy(viewOffsetMs = 70_000).resumePosition(false))
        assertEquals(59_999L, movie.copy(durationMs = null).resumePosition(false))
    }

    @Test
    fun onlyIntroAndCreditsOfferSkipFromTheirStartThroughTheLastMillisecond() {
        val intro = PlexMarker("intro", 1000, 5000)
        val credits = PlexMarker("credits", 80_000, 90_000)
        val markers = listOf(PlexMarker("commercial", 0, 90_000), intro, credits)
        for (marker in listOf(intro, credits)) {
            assertNull(markers.activeSkip(marker.startMs - 1))
            assertEquals(marker, markers.activeSkip(marker.startMs))
            assertEquals(marker, markers.activeSkip(marker.endMs - 1))
            assertNull(markers.activeSkip(marker.endMs))
        }
    }

    @Test
    fun nextEpisodeUsesEpisodeOrderWithinTheSameShowAndSeason() = runTest {
        val current = episodeItem("21", 1, 1)
        val next = episodeItem("24", 1, 4)
        val result = followingEpisode(current) { key ->
            assertEquals("11", key)
            listOf(
                episodeItem("25", 1, 5),
                episodeItem("22", 1, 2, showKey = "6"),
                episodeItem("23", 2, 3),
                next,
                current,
            )
        }
        assertEquals(next, result)
    }

    @Test
    fun seasonEndSkipsSpecialsAndEmptySeasonsBeforeTheNextRegularEpisode() = runTest {
        val current = episodeItem("21", 1, 1)
        val next = episodeItem("31", 3, 1)
        val result = followingEpisode(current) { key ->
            when (key) {
                "11" -> listOf(current)
                "5" -> listOf(seasonItem("13", 3), seasonItem("10", 0), seasonItem("12", 2), seasonItem("11", 1))
                "12" -> emptyList()
                "13" -> listOf(episodeItem("32", 3, 2), next)
                else -> error("Unexpected season $key")
            }
        }
        assertEquals(next, result)
    }

    @Test
    fun specialsCanAdvanceWithinTheirSeasonButDoNotStartTheRegularSeries() = runTest {
        val first = episodeItem("1", 0, 1)
        val second = episodeItem("2", 0, 2)
        val specials = listOf(first, second)
        assertEquals(second, followingEpisode(first) { specials })
        assertNull(followingEpisode(second) { key ->
            assertEquals("10", key)
            specials
        })
    }

    @Test
    fun missingEpisodesAndMoviesDoNotJumpToAnotherTitle() = runTest {
        assertNull(followingEpisode(plexItem()) { error("Unexpected lookup") })
        assertNull(followingEpisode(episodeItem("21", 1, 1)) { key ->
            assertEquals("11", key)
            listOf(episodeItem("22", 1, 2))
        })
    }
}
