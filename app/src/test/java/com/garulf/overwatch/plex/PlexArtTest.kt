package com.garulf.overwatch.plex

import com.garulf.overwatch.settings.PlexSecrets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import kotlinx.coroutines.async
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
        val account = PlexAccount(
            PlexServerConfig("m", "Test Server", listOf(base), base),
            PlexSecrets(accountToken = "test-account-token", serverToken = "test-server-token"),
        )
        val mapper = PlexArtMapper { account.server.preferredUri }
        val art = PlexArt("/library/metadata/7/art/1", PlexArtSizes.WIDE)
        val mapped = checkNotNull(mapper.urlFor(art))
        listOf(mapped, art.toString()).forEach { text ->
            assertFalse(text, text.contains(account.secrets.serverToken))
            assertFalse(text, text.contains(account.secrets.accountToken))
            assertFalse(text, text.contains("X-Plex-Token", ignoreCase = true))
        }
        assertFalse(account.toString().contains(account.secrets.serverToken))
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

    @Test
    fun gateWaitsForServerUri() = kotlinx.coroutines.test.runTest {
        val uri = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        val status = kotlinx.coroutines.flow.MutableStateFlow<PlexStatus>(PlexStatus.Loading)
        val waiting = async { awaitServerUri(uri, status, timeoutMs = 10_000) }
        testScheduler.runCurrent()
        assertFalse(waiting.isCompleted)
        uri.value = base
        assertEquals(base, waiting.await())
    }

    @Test
    fun gateDoesNotWaitWhenSignedOut() = kotlinx.coroutines.test.runTest {
        val uri = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        val status = kotlinx.coroutines.flow.MutableStateFlow<PlexStatus>(PlexStatus.SignedOut)
        assertNull(awaitServerUri(uri, status, timeoutMs = 10_000))
    }

    @Test
    fun gateGivesUpAfterTimeout() = kotlinx.coroutines.test.runTest {
        val uri = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        val status = kotlinx.coroutines.flow.MutableStateFlow<PlexStatus>(PlexStatus.Loading)
        assertNull(awaitServerUri(uri, status, timeoutMs = 50))
    }

    @Test
    fun logoUrlUsesLogoSizeAndNoToken() {
        val url = transcodeUrl(base, PlexArt("/library/metadata/7/clearLogo/1", PlexArtSizes.LOGO))
        assertEquals(
            "$base/photo/:/transcode?width=600&height=240&minSize=1&upscale=1&url=%2Flibrary%2Fmetadata%2F7%2FclearLogo%2F1",
            url,
        )
    }
}
