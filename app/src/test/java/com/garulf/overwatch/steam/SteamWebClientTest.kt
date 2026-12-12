package com.garulf.overwatch.steam

import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.util.concurrent.TimeUnit
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class SteamWebClientTest {
    private val server = MockWebServer()
    private val key = SteamApiKey("00000000000000000000000000000000")
    private val steamId = "76561198000000001"
    private lateinit var client: SteamWebClient

    @Before
    fun setUp() {
        server.start()
        client = SteamWebClient({ OkHttpClient() }, base = server.url("/"), cdnBase = server.url("/cdn/").toString())
    }

    @After
    fun tearDown() = server.shutdown()

    private fun fixture(name: String) = checkNotNull(javaClass.getResource("/steam/$name")).readText()

    private fun enqueue(body: String = "", code: Int = 200) =
        server.enqueue(MockResponse().setResponseCode(code).setBody(body))

    private suspend fun owned() = run { enqueue(fixture("owned-games.json")); client.ownedGames(key, steamId) }

    @Test
    fun theHttpClientIsBuiltOnFirstUseNotOnConstruction() = runTest {
        var built = 0
        client = SteamWebClient({ built++; OkHttpClient() }, base = server.url("/"), cdnBase = server.url("/cdn/").toString())
        assertEquals(0, built)
        owned()
        owned()
        assertEquals(1, built)
    }

    @Test
    fun ownedGamesQueryPinned() = runTest {
        owned()
        val url = server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!
        assertEquals("/IPlayerService/GetOwnedGames/v1/", url.encodedPath)
        assertEquals(
            mapOf(
                "key" to key.value, "steamid" to steamId, "include_appinfo" to "1",
                "include_played_free_games" to "1", "format" to "json",
            ),
            url.queryParameterNames.associateWith { url.queryParameter(it) },
        )
    }

    @Test
    fun recentQueryPinned() = runTest {
        enqueue(fixture("recent.json"))
        client.recentlyPlayed(key, steamId)
        val url = server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!
        assertEquals("/IPlayerService/GetRecentlyPlayedGames/v1/", url.encodedPath)
        assertEquals(
            mapOf("key" to key.value, "steamid" to steamId, "count" to "0", "format" to "json"),
            url.queryParameterNames.associateWith { url.queryParameter(it) },
        )
    }

    @Test
    fun keyOnlyInPlayerServiceAndSummariesQueries() = runTest {
        enqueue(fixture("store-items.json"))
        client.assets(listOf(440))
        val request = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/IStoreBrowseService/GetItems/v1/", request.requestUrl?.encodedPath)
        assertFalse(request.requestLine.contains(key.value))
        assertNull(request.requestUrl?.queryParameter("key"))
        owned()
        val player = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertTrue(player.headers.names().none { player.getHeader(it)!!.contains(key.value) })
        enqueue(fixture("summaries.json"))
        client.summaries(key, listOf(steamId))
        val summaries = server.takeRequest(5, TimeUnit.SECONDS)!!
        assertEquals("/ISteamUser/GetPlayerSummaries/v2/", summaries.requestUrl?.encodedPath)
        assertEquals(key.value, summaries.requestUrl?.queryParameter("key"))
        assertTrue(summaries.headers.names().none { summaries.getHeader(it)!!.contains(key.value) })
    }

    @Test
    fun summariesParsed() = runTest {
        enqueue(fixture("summaries.json"))
        val ids = listOf("76561198000000001", "76561198000000002")
        val result = client.summaries(key, ids)
        val url = server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!
        assertEquals("/ISteamUser/GetPlayerSummaries/v2/", url.encodedPath)
        assertEquals(
            mapOf("key" to key.value, "steamids" to ids.joinToString(","), "format" to "json"),
            url.queryParameterNames.associateWith { url.queryParameter(it) },
        )
        assertEquals(
            listOf(
                SteamPresence("76561198000000001", "Team Fortress 2", 440),
                SteamPresence("76561198000000002", null, null),
            ),
            result,
        )
    }

    @Test
    fun parsesOwnedGames() = runTest {
        val result = owned()
        assertTrue(result.visible)
        assertEquals(listOf(440, 620, 3768760, 99999), result.games.map { it.appId })
        val tf2 = result.games.first()
        assertEquals("Team Fortress 2", tf2.name)
        assertEquals(5000, tf2.playtimeForeverMin)
        assertEquals(216, tf2.playtime2WeeksMin)
        assertEquals("steam:440", tf2.itemKey)
        assertEquals("Café Ünïcode™", result.games[2].name)
        assertEquals(0, result.games[1].playtime2WeeksMin)
    }

    @Test
    fun secondsBecomeMillis() = runTest {
        assertEquals(1_765_000_000_000L, owned().games.first().lastPlayedAt)
    }

    @Test
    fun neverPlayedIsNull() = runTest {
        assertNull(owned().games[1].lastPlayedAt)
    }

    @Test
    fun missingNameFallsBack() = runTest {
        assertEquals("App 99999", owned().games.last().name)
    }

    @Test
    fun privateProfileNotVisible() = runTest {
        enqueue(fixture("owned-private.json"))
        val result = client.ownedGames(key, steamId)
        assertFalse(result.visible)
        assertTrue(result.games.isEmpty())
    }

    @Test
    fun recentMergeOverridesAndAdds() = runTest {
        val ownedGames = owned().games
        enqueue(fixture("recent.json"))
        val merged = mergeRecent(ownedGames, client.recentlyPlayed(key, steamId))
        assertEquals(300, merged.first { it.appId == 440 }.playtime2WeeksMin)
        assertEquals(5000, merged.first { it.appId == 440 }.playtimeForeverMin)
        assertEquals(60, merged.first { it.appId == 570 }.playtime2WeeksMin)
        assertEquals(5, merged.size)
    }

    @Test
    fun assetsHashedAndFixed() = runTest {
        enqueue(fixture("store-items.json"))
        val cdn = server.url("/cdn/").toString()
        val result = client.assets(listOf(440, 3768760)).associateBy { it.appId }
        val tf2 = result.getValue(440)
        assertEquals("${cdn}steam/apps/440/library_600x900.jpg?t=1", tf2.capsule)
        assertEquals("${cdn}steam/apps/440/header.jpg?t=1", tf2.header)
        assertNull(tf2.hero)
        assertNull(tf2.logo)
        val cafe = result.getValue(3768760)
        assertEquals("${cdn}steam/apps/3768760/1159a696d257cbeb3f4479be3466cfba2ae938a0/library_600x900.jpg", cafe.capsule)
        assertEquals("${cdn}steam/apps/3768760/136e92ac58ef98f53885421391c0f1c08c899cdf/library_hero.jpg", cafe.hero)
        assertNull(cafe.header)
    }

    @Test
    fun assetsInputJsonPinned() = runTest {
        enqueue(fixture("store-items.json"))
        client.assets(listOf(440, 620))
        val input = server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!.queryParameter("input_json")!!
        val expected = buildJsonObject {
            put("ids", buildJsonArray {
                add(buildJsonObject { put("appid", 440) })
                add(buildJsonObject { put("appid", 620) })
            })
            putJsonObject("context") {
                put("language", "english")
                put("country_code", "US")
            }
            putJsonObject("data_request") {
                put("include_assets", true)
                put("include_basic_info", true)
                put("include_tag_count", 20)
                put("include_release", true)
                put("include_reviews", true)
            }
        }
        assertEquals(expected, Json.parseToJsonElement(input))
    }

    @Test
    fun assetsBatchedAtFifty() = runTest {
        repeat(2) { enqueue("""{"response":{"store_items":[]}}""") }
        client.assets((1..51).toList())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun unauthorizedTyped() = runTest {
        listOf(401, 403).forEach { code ->
            enqueue(code = code)
            assertThrows(SteamApiException.Unauthorized::class.java) { kotlinx.coroutines.runBlocking { client.ownedGames(key, steamId) } }
        }
    }

    @Test
    fun rateLimitedTyped() = runTest {
        enqueue(code = 429)
        assertThrows(SteamApiException.RateLimited::class.java) { kotlinx.coroutines.runBlocking { client.recentlyPlayed(key, steamId) } }
    }

    @Test
    fun otherStatusIsHttp() = runTest {
        enqueue(code = 503)
        val e = assertThrows(SteamApiException.Http::class.java) { kotlinx.coroutines.runBlocking { client.ownedGames(key, steamId) } }
        assertEquals(503, e.code)
    }

    @Test
    fun errorsCarryNoUrl() = runTest {
        val errors = listOf(401, 429, 500).map { code ->
            enqueue(code = code)
            assertThrows(SteamApiException::class.java) { kotlinx.coroutines.runBlocking { client.ownedGames(key, steamId) } }
        }
        errors.forEach { e ->
            listOf(e.message.orEmpty(), e.toString()).forEach { text ->
                assertFalse(text, text.contains(key.value))
                assertFalse(text, text.contains("key="))
                assertFalse(text, text.contains(server.url("/").toString()))
            }
        }
    }
    @Test
    fun storeItemsCarryTheStoreData() = runTest {
        enqueue(fixture("store-items-rich.json"))
        val items = client.storeItems(listOf(440, 620, 999)).associateBy { it.info.appId }
        val tf2 = items.getValue(440).info
        assertTrue(tf2.description!!.startsWith("Nine distinct classes"))
        assertEquals(listOf("Valve"), tf2.developers)
        assertEquals(listOf("Valve"), tf2.publishers)
        assertEquals(listOf("Team Fortress"), tf2.franchises)
        assertEquals(1_191_999_600_000L, tf2.releasedAt)
        assertEquals(91, tf2.reviewPercent)
        assertEquals("Very Positive", tf2.reviewLabel)
        assertEquals(SteamTagWeight(113, 2216), tf2.tags.first())
        assertEquals(4, tf2.tags.size)
        assertEquals(ControllerSupport.PARTIAL, tf2.controller)
        assertEquals(ControllerSupport.FULL, items.getValue(620).info.controller)
        assertEquals(SteamStoreInfo(999), items.getValue(999).info)
        assertEquals("${server.url("/cdn/")}steam/apps/440/header.jpg?t=1", items.getValue(440).assets.header)
    }

    @Test
    fun tagListParsedWithItsVersion() = runTest {
        enqueue(fixture("tag-list.json"))
        val list = client.tagList(haveVersionHash = null)
        assertEquals("8d2cd6a5d3a2b1a1", list.versionHash)
        assertEquals("Free to Play", list.names[113])
        val url = server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!
        assertEquals("/IStoreService/GetTagList/v1/", url.encodedPath)
        assertEquals("english", url.queryParameter("language"))
        assertNull(url.queryParameter("have_version_hash"))
        assertNull(url.queryParameter("key"))
    }

    @Test
    fun tagListSendsTheVersionItHas() = runTest {
        enqueue("""{"response":{"version_hash":"abc"}}""")
        assertTrue(client.tagList(haveVersionHash = "abc").names.isEmpty())
        assertEquals("abc", server.takeRequest(5, TimeUnit.SECONDS)!!.requestUrl!!.queryParameter("have_version_hash"))
    }
}
