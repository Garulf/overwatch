package com.garulf.overwatch.plex.play

import com.garulf.overwatch.plex.PlexKind
import org.junit.Assert.assertEquals
import org.junit.Test

class PlexLinksTest {
    private val machine = "0123456789abcdef0123456789abcdef01234567"
    private val movie = plexItem(ratingKey = "7")
    private val episode = plexItem(ratingKey = "9", kind = PlexKind.EPISODE, grandparentRatingKey = "5")

    private fun uri(form: PlexLinkForm, item: com.garulf.overwatch.plex.PlexItem, option: PlayOption = PlayOption.PLEX_APP) =
        plexLinkUri(form, machine, item, option)

    @Test
    fun unmatchedMovie() = assertEquals(
        "plex://libraries/$machine/unmatched/%2Flibrary%2Fmetadata%2F7",
        uri(PlexLinkForm.LIBRARIES_UNMATCHED, movie),
    )

    @Test
    fun unmatchedEpisodeUsesTheShow() = assertEquals(
        "plex://libraries/$machine/unmatched/tv/%2Flibrary%2Fmetadata%2F5",
        uri(PlexLinkForm.LIBRARIES_UNMATCHED, episode),
    )

    @Test
    fun preplay() {
        assertEquals("plex://preplay/?metadataKey=%2Flibrary%2Fmetadata%2F7&server=$machine", uri(PlexLinkForm.PREPLAY, movie))
        assertEquals("plex://preplay/?metadataKey=%2Flibrary%2Fmetadata%2F9&server=$machine", uri(PlexLinkForm.PREPLAY, episode))
    }

    @Test
    fun play() {
        assertEquals("plex://play/?metadataKey=%2Flibrary%2Fmetadata%2F7&server=$machine", uri(PlexLinkForm.PLAY, movie))
        assertEquals("plex://play/?metadataKey=%2Flibrary%2Fmetadata%2F9&server=$machine", uri(PlexLinkForm.PLAY, episode))
    }

    @Test
    fun webDetails() {
        assertEquals(
            "https://app.plex.tv/desktop#!/server/$machine/details?key=%2Flibrary%2Fmetadata%2F7",
            uri(PlexLinkForm.WEB_DETAILS, movie),
        )
        assertEquals(
            "https://app.plex.tv/desktop#!/server/$machine/details?key=%2Flibrary%2Fmetadata%2F9",
            uri(PlexLinkForm.WEB_DETAILS, episode),
        )
    }

    @Test
    fun noFormExpressesStartAtYetSoTheOptionDoesNotChangeTheUri() {
        PlexLinkForm.entries.forEach { form ->
            assertEquals(uri(form, movie), uri(form, movie, PlayOption.FROM_START))
        }
    }

    @Test
    fun activeFormIsUnmatched() = assertEquals(PlexLinkForm.LIBRARIES_UNMATCHED, ACTIVE_LINK_FORM)
}
