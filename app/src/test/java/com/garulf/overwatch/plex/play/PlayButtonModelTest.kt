package com.garulf.overwatch.plex.play

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayButtonModelTest {
    private fun picks(model: PlayButtonModel) = model.rows.filterIsInstance<PlayRow.Pick>()

    private fun actions(model: PlayButtonModel) = model.rows.filterIsInstance<PlayRow.Action>()

    @Test
    fun startedWithNoCapsReadsResumeAndOpensApp() {
        val model = playButtonModel(startedItem(), null, null, NO_CAPS)
        assertEquals("Resume", model.label)
        assertTrue(model.resuming)
        assertEquals(PlayOption.PLEX_APP, model.default)
        assertEquals(listOf(PlayOption.PLEX_APP), picks(model).map { it.option })
        assertEquals("in the Plex app", model.how)
    }

    @Test
    fun builtInDoesNotInheritAnExternalAppDefaultOrNeedDeepLinkSupport() {
        val model = playButtonModel(startedItem(18), null, PlayOption.PLEX_APP, NO_CAPS, builtIn = true)
        assertEquals("Resume", model.label)
        assertEquals("in Overwatch", model.how)
        assertTrue(model.resuming)
        assertEquals(PlayOption.RESUME, model.default)
        assertEquals(
            listOf(
                PlayRow.Pick(PlayOption.RESUME, "Resume", "18 MIN LEFT"),
                PlayRow.Pick(PlayOption.FROM_START, "Play from beginning", null),
                PlayRow.Pick(PlayOption.PLEX_APP, "Open in Plex app", null),
            ),
            picks(model),
        )
    }

    @Test
    fun builtInWithoutProgressOnlyOffersPlayAndTheExternalApp() {
        val model = playButtonModel(plexItem(), null, PlayOption.FROM_START, NO_CAPS, " S1 E3", builtIn = true)
        assertEquals("Play S1 E3", model.label)
        assertFalse(model.resuming)
        assertEquals(PlayOption.RESUME, model.default)
        assertEquals(listOf(PlayOption.RESUME, PlayOption.PLEX_APP), picks(model).map { it.option })
    }

    @Test
    fun startedFullCapsHasAllPicks() {
        val model = playButtonModel(startedItem(18), null, null, FULL_CAPS)
        assertEquals(
            listOf(
                PlayRow.Pick(PlayOption.RESUME, "Resume", "18 MIN LEFT"),
                PlayRow.Pick(PlayOption.FROM_START, "Play from beginning", null),
                PlayRow.Pick(PlayOption.PLEX_APP, "Play in Plex app", null),
            ),
            picks(model),
        )
    }

    @Test
    fun fullCapsDefaultsToResume() {
        assertEquals(PlayOption.RESUME, playButtonModel(startedItem(), null, null, FULL_CAPS).default)
    }

    @Test
    fun notStartedLabelIsPlay() {
        val model = playButtonModel(plexItem(), null, null, FULL_CAPS)
        assertEquals("Play", model.label)
        assertFalse(model.resuming)
        assertEquals(PlayRow.Pick(PlayOption.RESUME, "Play", null), picks(model).first())
        assertEquals(listOf(PlayOption.RESUME, PlayOption.PLEX_APP), picks(model).map { it.option })
    }

    @Test
    fun storedFromStartChangesLabel() {
        val model = playButtonModel(startedItem(), null, PlayOption.FROM_START, FULL_CAPS)
        assertEquals("Play", model.label)
        assertFalse(model.resuming)
        assertEquals(PlayOption.FROM_START, model.default)
        assertEquals("from the start in the Plex app", model.how)
    }

    @Test
    fun storedOptionNotOfferedFallsBack() {
        val model = playButtonModel(startedItem(), null, PlayOption.RESUME, NO_CAPS)
        assertEquals(PlayOption.PLEX_APP, model.default)
    }

    @Test
    fun suffixOnShowPage() {
        val model = playButtonModel(startedItem(), null, null, FULL_CAPS, suffix = " S3 E4")
        assertEquals("Resume S3 E4", model.label)
        assertEquals("Resume S3 E4", picks(model).first().label)
    }

    @Test
    fun audioRowOnlyWithChoices() {
        val item = startedItem()
        val single = plexDetail(item, audio(1, "English 5.1", selected = true))
        assertTrue(actions(playButtonModel(item, single, null, NO_CAPS)).none { it.action == PlayAction.AUDIO_SUBTITLES })

        val choices = plexDetail(
            item,
            audio(1, "English 5.1", selected = true),
            audio(2, "French"),
            subtitle(3, "English SDH"),
        )
        val row = actions(playButtonModel(item, choices, null, NO_CAPS)).first { it.action == PlayAction.AUDIO_SUBTITLES }
        assertEquals("Audio and subtitles...", row.label)
        assertEquals("English 5.1 · Off", row.tag)

        val withSubtitle = plexDetail(item, audio(1, "English", selected = true), subtitle(3, "English SDH", selected = true))
        val tag = actions(playButtonModel(item, withSubtitle, null, NO_CAPS)).first { it.action == PlayAction.AUDIO_SUBTITLES }.tag
        assertEquals("English · English SDH", tag)
    }

    @Test
    fun watchedShowsMarkUnwatched() {
        val watched = actions(playButtonModel(plexItem(viewCount = 1), null, null, NO_CAPS))
        assertEquals(listOf(PlayAction.MARK_UNWATCHED), watched.map { it.action })
        assertEquals("Mark as unwatched", watched.single().label)
        val unwatched = actions(playButtonModel(plexItem(), null, null, NO_CAPS))
        assertEquals(listOf(PlayAction.MARK_WATCHED), unwatched.map { it.action })
        assertEquals("Mark as watched", unwatched.single().label)
    }

    @Test
    fun markLabelNamesTheEpisode() {
        val label = { suffix: String -> actions(playButtonModel(plexItem(), null, null, NO_CAPS, suffix)).single().label }
        assertEquals("Mark S1 E2 as watched", label(" S1 E2"))
        assertEquals("Mark S1 as watched", label(" S1"))
        assertEquals("Mark as watched", label(""))
    }

    @Test
    fun dividerSeparatesPicksFromActions() {
        val rows = playButtonModel(plexItem(), null, null, NO_CAPS).rows
        assertEquals(PlayRow.Divider, rows[rows.indexOfFirst { it is PlayRow.Action } - 1])
    }
}
