package com.garulf.overwatch.plex

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class PlexArtTest {
    private val base = "http://192.168.1.10:32400"

    @Test
    fun transcodeUrlHasPinnedParams() {
        val url = transcodeUrl(base, PlexArt("/library/metadata/7/thumb/1700000000", PlexArtSizes.POSTER))
        assertEquals(
            "http://192.168.1.10:32400/photo/:/transcode?width=240&height=360&minSize=1&upscale=1" +
                "&url=%2Flibrary%2Fmetadata%2F7%2Fthumb%2F1700000000",
            url,
        )
    }

    @Test
    fun urlNeverContainsToken() {
        val url = transcodeUrl(base, PlexArt("/library/metadata/7/art/1", PlexArtSizes.WIDE))
        assertFalse(url.contains("X-Plex-Token", ignoreCase = true))
        assertFalse(url.contains("test-server-token"))
    }

    @Test
    fun trailingSlashOnBaseIsDropped() {
        val url = transcodeUrl("$base/", PlexArt("/a", PlexArtSizes.HERO))
        assertEquals("$base/photo/:/transcode?width=1280&height=720&minSize=1&upscale=1&url=%2Fa", url)
    }

    @Test
    fun episodePosterIsShowPoster() {
        val episode = plexItem("5", PlexKind.EPISODE).copy(thumb = "/ep", grandparentThumb = "/show")
        assertEquals("/show", posterPath(episode))
        assertEquals("/ep", posterPath(episode.copy(grandparentThumb = null)))
        assertEquals("/ep", episodePath(episode))
    }

    @Test
    fun seasonPosterPrefersOwnThumb() {
        val season = plexItem("6", PlexKind.SEASON).copy(thumb = "/season", grandparentThumb = "/show")
        assertEquals("/season", posterPath(season))
        assertEquals("/show", posterPath(season.copy(thumb = null)))
    }

    @Test
    fun episodeWidePrefersShowArt() {
        val episode = plexItem("5", PlexKind.EPISODE).copy(thumb = "/ep", art = "/art", grandparentArt = "/showart")
        assertEquals("/showart", widePath(episode))
        assertEquals("/art", widePath(episode.copy(grandparentArt = null)))
        assertEquals("/ep", widePath(episode.copy(grandparentArt = null, art = null)))
    }

    @Test
    fun missingArtFallsBack() {
        val movie = plexItem("1").copy(thumb = "/thumb")
        assertEquals("/thumb", widePath(movie))
        assertNull(widePath(plexItem("2")))
        assertNull(posterPath(plexItem("2")))
        assertNull(episodePath(plexItem("2")))
    }

    @Test
    fun mapperUsesCurrentBase() {
        var current: String? = base
        val mapper = PlexArtMapper { current }
        val art = PlexArt("/a", PlexArtSizes.EPISODE)
        assertEquals(transcodeUrl(base, art), mapper.urlFor(art))
        current = null
        assertNull(mapper.urlFor(art))
    }
}
