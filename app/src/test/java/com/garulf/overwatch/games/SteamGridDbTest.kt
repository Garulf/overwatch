package com.garulf.overwatch.games

import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SteamGridDbTest {
    @get:Rule val folder = TemporaryFolder()
    private val server = MockWebServer()
    private val token = GridKey("test-credential")
    private val key = MutableStateFlow<GridKey?>(token)
    private val art = SteamGridArt("Super Smash Bros. Ultimate", GridKind.HEADER)
    private val cdn = "https://cdn2.steamgriddb.com"
    private val game = """{"id":17,"name":"Super Smash Bros Ultimate™"}"""

    @After
    fun tearDown() = server.shutdown()

    private fun client() = SteamGridDb(key, folder.root, OkHttpClient(), server.url("/api/v2/"))

    private fun reply(vararg rows: String) {
        server.enqueue(MockResponse().setBody("""{"success":true,"data":[${rows.joinToString()}]}"""))
    }

    private fun image(name: String, width: Int = 920, height: Int = 430, extra: String = "") =
        """{"url":"$cdn/$name.png","width":$width,"height":$height,"mime":"image/png"$extra}"""

    @Test
    fun exactMatchPrefersFullResolutionAndSurvivesRestartWithoutSavingCredentials() = runTest {
        val db = client()
        reply("""{"id":1,"name":"Super Smash Bros."}""", game)
        reply(
            image("portrait", 600, 900), image("small", 460, 215),
            image("adult", extra = ""","nsfw":true"""), image("joke", extra = ""","humor":1"""),
            image("unsafe", extra = ""","epilepsy":true"""),
            image("tagged", extra = ""","tags":["NSFW"]"""),
            image("foreign").replace(cdn, "https://steamgriddb.com.example.org"),
            image("http").replace("https:", "http:"), image("header"),
        )
        assertEquals("$cdn/header.png", db.url(art))
        val search = server.takeRequest()
        assertEquals(listOf("api", "v2", "search", "autocomplete", art.title), search.requestUrl!!.pathSegments)
        assertEquals("Bearer ${token.value}", search.getHeader("Authorization"))
        val grids = server.takeRequest().requestUrl!!
        assertEquals("/api/v2/grids/game/17", grids.encodedPath)
        assertEquals("920x430,460x215", grids.queryParameter("dimensions"))
        assertEquals("static", grids.queryParameter("types"))
        assertEquals("false", grids.queryParameter("nsfw"))
        assertFalse(grids.toString().contains(token.value))
        assertFalse(token.toString().contains(token.value))
        assertTrue(folder.root.listFiles()!!.none { it.readText().contains(token.value) })
        assertEquals("$cdn/header.png", client().url(art))
        assertEquals(2, server.requestCount)
        key.value = null
        assertNull(db.url(art))
    }

    @Test
    fun heroAndLogoShareTheSearchButUseSeparateAssets() = runTest {
        val db = client()
        reply(game)
        reply(image("portrait", 600, 900), image("hero", 1920, 620))
        reply(image("logo", 500, 300))
        assertEquals("$cdn/hero.png", db.url(art.copy(kind = GridKind.HERO)))
        assertEquals("$cdn/logo.png", db.url(art.copy(kind = GridKind.LOGO)))
        server.takeRequest()
        assertEquals("/api/v2/heroes/game/17", server.takeRequest().requestUrl!!.encodedPath)
        assertEquals("/api/v2/logos/game/17", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun aSteamIdSkipsTitleSearch() = runTest {
        val db = client()
        reply(image("header"))
        assertEquals("$cdn/header.png", db.url(SteamGridArt("Portal 2", GridKind.HEADER, 620)))
        assertEquals("/api/v2/grids/steam/620", server.takeRequest().requestUrl!!.encodedPath)
    }

    @Test
    fun ambiguousOrPartialMatchesStayUnmatched() = runTest {
        val db = client()
        reply(game, game.replace("17", "23"))
        assertNull(db.url(art))
        assertNull(db.url(art.copy(kind = GridKind.LOGO)))
        reply(game)
        assertNull(db.url(art.copy(title = "Super Smash Bros")))
        assertEquals(2, server.requestCount)
    }

    @Test
    fun noKeyAndGenericToolsMakeNoRequests() = runTest {
        val db = client()
        assertNull(db.url(art.copy(title = "Desktop")))
        key.value = null
        assertNull(db.url(art))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun redirectsAreNotFollowedAndRejectionsDoNotPoisonTheCache() = runTest {
        val db = client()
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/redirect")))
        server.enqueue(MockResponse().setResponseCode(401))
        repeat(2) { assertTrue(runCatching { db.url(art) }.exceptionOrNull() is IOException) }
        assertTrue(db.rejected.value)
        reply(game)
        reply(image("header"))
        assertEquals("$cdn/header.png", db.url(art))
        assertFalse(db.rejected.value)
        assertEquals(4, server.requestCount)
    }
}
