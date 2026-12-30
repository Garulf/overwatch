package com.garulf.overwatch.music

import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicServerTest {
    private val fake = FakeMusicServer().apply { accepted += "t" }
    private val library by lazy { ServerMusicLibrary(MusicServer(fake.server.url("/"), "t")) }

    @After
    fun tearDown() = fake.server.shutdown()

    private fun load(view: MusicView) = runBlocking { library.items(view).toList() }

    private fun parse(json: String) = parseMusic(Json.parseToJsonElement(json), "http://10.0.0.5:8095/".toHttpUrl())

    @Test
    fun addressesGetTheUsualPortAndKeepTheirPath() {
        assertEquals("http://10.0.0.5:8095/", musicAddress(" 10.0.0.5 ").toString())
        assertEquals("http://music.local:9000/", musicAddress("music.local:9000").toString())
        assertEquals("https://home.example/music/", musicAddress("https://home.example/music").toString())
        listOf("", "two words", "http://me:pw@10.0.0.5", "http://10.0.0.5?x=1").forEach { typed ->
            assertThrows(typed, MusicFailure::class.java) { musicAddress(typed) }
        }
    }

    @Test
    fun plainHttpStaysOnTheLocalNetwork() {
        val away = MusicServer("http://93.184.216.34:8095/".toHttpUrl(), "t")
        val failure = assertThrows(MusicFailure::class.java) { runBlocking { away.command("players/all") } }
        assertTrue(failure.reason, "HTTPS" in failure.reason)
    }

    @Test
    fun readsATrackWithItsAlbumsCover() {
        val track = parse(
            """[{"media_type":"track","item_id":"7","provider":"library","name":"Song","version":"Live","uri":"library://track/7",
            "duration":187.4,"track_number":3,"disc_number":1,"artists":[{"name":"One"},{"name":"Two"}],
            "album":{"name":"Record","image":{"type":"thumb","path":"x","provider":"p","proxy_id":"abc"}},"metadata":{}}]""",
        ).single()
        assertEquals("Song (Live)", track.name)
        assertEquals("One, Two", track.artist)
        assertEquals("Record", track.album)
        assertEquals(187, track.seconds)
        assertEquals(3, track.number)
        assertEquals("http://10.0.0.5:8095/imageproxy/abc?size=256&fmt=jpg", track.picture?.url(MusicPicture.CARD))
    }

    @Test
    fun prefersTheCoverAndSkipsPicturesOnlyTheServerCanRead() {
        fun picture(images: String) =
            parse("""[{"media_type":"artist","item_id":"1","provider":"library","name":"A","metadata":{"images":[$images]}}]""").single().picture
        val fanart = """{"type":"fanart","path":"f","proxy_id":"fan"}"""
        val thumb = """{"type":"thumb","path":"t","proxy_id":"thumb"}"""
        assertTrue("imageproxy/thumb" in picture("$fanart,$thumb")!!.url(256))
        assertNull(picture("""{"type":"thumb","path":"/music/cover.jpg","remotely_accessible":false}"""))
        assertEquals("https://img.example/a.jpg", picture("""{"type":"thumb","path":"https://img.example/a.jpg","remotely_accessible":true}""")!!.url(256))
    }

    @Test
    fun skipsWhatItCannotShow() {
        val items = parse("""[{"media_type":"podcast","item_id":"1","provider":"library","name":"P"},{"name":"broken"},7,${albumJson(2)}]""")
        assertEquals(listOf("library://album/2"), items.map { it.uri })
        assertEquals(emptyList<MusicItem>(), parse("null"))
    }

    @Test
    fun readsALongShelfPageByPage() {
        fake.answers["music/albums/library_items"] = { args ->
            val offset = args.getValue("offset").jsonPrimitive.int
            fake.json((offset until minOf(offset + 500, 620)).joinToString(",", "[", "]") { albumJson(it) })
        }
        val pages = load(MusicView.Shelf(MusicShelf.ALBUMS, MusicOrder.ARTIST, favorites = true))
        assertEquals(listOf(500, 620), pages.map { it.size })
        val asked = fake.args("music/albums/library_items").first()
        assertEquals("artist_name", asked.getValue("order_by").jsonPrimitive.content)
        assertEquals(JsonPrimitive(true), asked["favorite"])
    }

    @Test
    fun aServerWithoutPagesIsNotReadTwice() {
        val all = (1..500).joinToString(",", "[", "]") { albumJson(it) }
        fake.answer("music/artists/artist_albums", all)
        val artist = MusicItem(MusicKind.ARTIST, "9", "library", "library://artist/9", "Artist")
        assertEquals(500, load(MusicView.Inside(artist)).last().size)
        assertEquals("9", fake.args("music/artists/artist_albums").first().getValue("item_id").jsonPrimitive.content)
    }

    @Test
    fun hidesPlayersThatPlayNoSound() = runBlocking {
        fake.answer(
            "players/all",
            """[{"player_id":"tv","name":"living room","type":"player","available":true,"enabled":true},
            {"player_id":"k","name":"Kitchen","type":"group","available":false,"enabled":true},
            {"player_id":"x","name":"Off","type":"player","available":true,"enabled":false},
            {"player_id":"h","name":"Hidden","type":"player","available":true,"enabled":true,"hide_in_ui":true},
            {"player_id":"l","name":"Lamp","type":"light","available":true,"enabled":true}]""",
        )
        assertEquals(listOf(MusicPlayer("k", "Kitchen", false), MusicPlayer("tv", "living room", true)), library.players())
    }

    @Test
    fun playsAnAlbumFromTheChosenSong() = runBlocking {
        fake.answer("player_queues/play_media", "null")
        library.play("tv", MusicPlay(listOf("library://album/1"), start = "library://track/4"))
        val asked = fake.args("player_queues/play_media").single()
        assertEquals("tv", asked.getValue("queue_id").jsonPrimitive.content)
        assertEquals("library://album/1", asked.getValue("media").jsonArray.single().jsonPrimitive.content)
        assertEquals("library://track/4", asked.getValue("start_item").jsonPrimitive.content)
        assertEquals("replace", asked.getValue("option").jsonPrimitive.content)
        assertEquals(JsonPrimitive(false), asked["shuffle"])
    }

    @Test
    fun saysWhatTheServerSays() {
        fake.answers["players/all"] = { fake.json("""{"error_code":10,"details":"Player tv is gone"}""", 404) }
        assertEquals("Player tv is gone", assertThrows(MusicFailure::class.java) { runBlocking { library.players() } }.reason)
        fake.accepted.clear()
        val ended = assertThrows(MusicFailure::class.java) { runBlocking { library.players() } }
        assertTrue(ended.reason, "Reconnect" in ended.reason)
    }
}
