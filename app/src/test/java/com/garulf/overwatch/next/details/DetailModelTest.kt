package com.garulf.overwatch.next.details

import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexPerson
import com.garulf.overwatch.plex.PlexRating
import com.garulf.overwatch.plex.PlexRichDetail
import com.garulf.overwatch.plex.PlexStream
import com.garulf.overwatch.plex.RatingSource
import com.garulf.overwatch.plex.play.FULL_CAPS
import com.garulf.overwatch.plex.play.PlayAction
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.audio
import com.garulf.overwatch.plex.play.playButtonModel
import com.garulf.overwatch.plex.play.plexDetail
import com.garulf.overwatch.plex.play.subtitle
import com.garulf.overwatch.plex.plexItem
import com.garulf.overwatch.plex.ui.DetailsSection
import com.garulf.overwatch.plex.ui.ShowUiState
import com.garulf.overwatch.plex.ui.castCards
import com.garulf.overwatch.plex.ui.episodeItem
import com.garulf.overwatch.plex.ui.seasonItem
import com.garulf.overwatch.plex.ui.showItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MINUTE = 60_000L

class DetailModelTest {
    private val ran = mutableListOf<Any?>()
    private val commands = DetailCommands(
        play = { ran += "play" },
        pick = { ran += it },
        act = { ran += it },
        chooseStreams = { audio, subtitle -> ran += audio to subtitle },
    )
    private val film = plexItem("1").copy(title = "Arrival", year = 2016, durationMs = 116 * MINUTE, viewOffsetMs = 0, viewCount = 0)

    private fun controls(item: PlexItem, builtIn: Boolean = true, stored: PlayOption? = null, vararg streams: PlexStream): PlayControls {
        val detail = plexDetail(item, *streams)
        return playControls(playButtonModel(item, detail, stored, FULL_CAPS, builtIn = builtIn), item.viewOffsetMs, detail.streams, commands)
    }

    private fun List<DetailAction>.labels() = map { it.label }

    @Test
    fun aStartedFilmOffersToResumeOrStartOver() {
        val controls = controls(film.copy(viewOffsetMs = 56 * MINUTE))
        assertEquals(listOf("Resume from 56:00", "Play from beginning"), controls.pills.labels())
        assertEquals(listOf("Open in Plex app", "Mark as watched"), controls.more.labels())
        controls.pills.forEach { it.run() }
        controls.more.forEach { it.run() }
        assertEquals(listOf("play", PlayOption.FROM_START, PlayOption.PLEX_APP, PlayAction.MARK_WATCHED), ran)
    }

    @Test
    fun aNewFilmOnlyPlays() {
        assertEquals(listOf("Play"), controls(film).pills.labels())
    }

    @Test
    fun choosingThePlexAppMakesItThePlayPill() {
        val controls = controls(film.copy(viewOffsetMs = 56 * MINUTE), builtIn = false, stored = PlayOption.PLEX_APP)
        assertEquals(listOf("Play in Plex app"), controls.pills.labels())
        assertEquals(listOf("Resume", "Play from beginning", "Mark as watched"), controls.more.labels())
    }

    @Test
    fun audioAndSubtitlesOpenTheirChoices() {
        val more = controls(
            film, true, null,
            audio(11, "English", selected = true), audio(12, "French"), subtitle(13, "English (SRT)"),
        ).more
        val audio = more.first { it.key == AUDIO_KEY }
        val subtitles = more.first { it.key == SUBTITLES_KEY }
        assertEquals("English", audio.value)
        assertEquals("Off", subtitles.value)
        assertEquals(listOf("Off", "English (SRT)"), subtitles.choices.labels())
        assertTrue(subtitles.choices.first().checked)
        audio.choices.last().run()
        subtitles.choices.last().run()
        assertEquals(listOf<Any?>(12L to 0L, 11L to 13L), ran)
    }

    @Test
    fun oneAudioTrackIsNotAChoice() {
        assertTrue(controls(film, true, null, audio(11, "English")).more.none { it.key == AUDIO_KEY })
    }

    @Test
    fun theCertificateFollowsTheScore() {
        val rich = PlexRichDetail(
            contentRating = "PG-13",
            ratings = listOf(PlexRating(RatingSource.IMDB, critic = false, value = 7.9)),
            audio = "English (TrueHD 7.1)",
        )
        val item = film.copy(resolution = "1080")
        assertEquals(listOf("2016", "1 h 56 m", "7.9/10", "Rated PG-13", "1080p", "7.1"), titleFacts(item, plexDetail(item), rich))
    }

    @Test
    fun theHeaderShowsTheDynamicRangeAndAtmosOnce() {
        val item = film.copy(resolution = "4k")
        val rich = PlexRichDetail(video = "4K · Dolby Vision", audio = "English (TrueHD Atmos 7.1)")
        assertEquals(listOf("2016", "1 h 56 m", "4K", "Dolby Vision", "Atmos"), titleFacts(item, plexDetail(item), rich))
    }

    @Test
    fun theMediaPanelPutsWhatIsPlayingFirst() {
        val panel = mediaPanel(
            PlexRichDetail(video = "4K · HDR10", audio = "French"),
            listOf(audio(11, "English"), audio(12, "French", selected = true)),
        )
        assertEquals(listOf("Video" to "4K   HDR10", "Audio" to "French   English"), panel?.groups)
        assertNull(mediaPanel(null, emptyList()))
    }

    @Test
    fun peopleGetPortraitsAndEpisodesGetStills() {
        val rows = listOf(
            DetailsSection.People("people", "Cast", castCards(listOf(PlexPerson("1", "Amy Adams", "Louise", null)))),
            DetailsSection.Posters("season", "More from Season 1", listOf(episodeItem("101", 1, 1), episodeItem("101", 1, 1))),
            DetailsSection.Posters("related:0", "More like this", listOf(film)),
            DetailsSection.Posters("related:1", "Empty", emptyList()),
        ).cardRows()
        assertEquals(listOf(NextShape.PERSON, NextShape.LANDSCAPE, NextShape.POSTER), rows.map { it.shape })
        assertEquals(listOf("101"), rows[1].entries.map { it.key })
    }

    @Test
    fun aShowCountsItsSeasonsAndOpensOnTheCurrentOne() {
        val state = showState(seasons = listOf(seasonItem("10", 0), seasonItem("11", 1), seasonItem("12", 2)), refreshing = false)
        val content = checkNotNull(showContent(state.copy(currentSeason = "12"), commands, shuffle = {}, retry = {}))
        assertEquals(listOf("2022", "2 seasons", "19 episodes"), content.facts)
        assertEquals(mapOf(SEASONS_ROW to "12"), content.startCards)
        assertEquals(listOf(SEASONS_ROW), content.rows.map { it.key })
    }

    @Test
    fun aShowWithoutSeasonsOffersToTryAgain() {
        var retried = false
        val content = checkNotNull(showContent(showState(null, refreshing = false), commands, shuffle = {}, retry = { retried = true }))
        assertEquals(listOf("Try again"), content.pills.labels())
        content.pills.single().run()
        assertTrue(retried)
        val loading = checkNotNull(showContent(showState(null, refreshing = true), commands, shuffle = {}, retry = {}))
        assertTrue(loading.pills.isEmpty())
        assertFalse(loading.ready)
    }

    @Test
    fun cardsSayHowFarAlongTheyAre() {
        val season = seasonItem("11", 1).copy(leafCount = 10, viewedLeafCount = 0)
        assertEquals("Season 1", cardTitle(season))
        assertEquals("Specials", cardTitle(season.copy(index = 0)))
        assertEquals("10 episodes", cardSubtitle(season, now = 0))
        assertEquals("3/10 watched", cardSubtitle(season.copy(viewedLeafCount = 3), now = 0))
        assertEquals("S1 E2 · 46 m · Watched", cardSubtitle(episodeItem("102", 1, 2, viewCount = 1), now = 0))
    }

    private fun showState(seasons: List<PlexItem>?, refreshing: Boolean) = ShowUiState(
        show = showItem().copy(year = 2022, leafCount = 19, durationMs = null, resolution = null),
        seasons = seasons,
        currentSeason = null,
        nextUp = null,
        model = null,
        message = null,
        refreshing = refreshing,
    )
}
