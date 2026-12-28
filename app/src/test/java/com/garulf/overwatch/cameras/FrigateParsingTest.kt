package com.garulf.overwatch.cameras

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FrigateParsingTest {
    private fun cameras(vararg entries: String, allowed: Set<String>? = null) =
        parseCameras(Json.parseToJsonElement("""{"cameras":{${entries.joinToString()}},"other":[1]}""").jsonObject, allowed)

    @Test
    fun camerasFollowTheOrderInFrigate() {
        val found = cameras(
            """"front_door":{"ui":{"order":2}}""",
            """"back":{"ui":{"order":1},"friendly_name":"Garden"}""",
            """"side":{}""",
        )
        assertEquals(listOf("Side", "Garden", "Front Door"), found.map { it.name })
        assertEquals(listOf("side", "back", "front_door"), found.map { it.id })
    }

    @Test
    fun hiddenDisabledAndForbiddenCamerasAreLeftOut() {
        val found = cameras(
            """"one":{"enabled":true}""",
            """"two":{"ui":{"dashboard":false}}""",
            """"three":{"enabled":false,"enabled_in_config":false}""",
            """"four":{}""",
            allowed = setOf("one", "two", "three"),
        )
        assertEquals(listOf("one"), found.map { it.id })
    }

    @Test
    fun aCameraSwitchedOffAtRuntimeStaysListed() {
        val camera = cameras(""""one":{"enabled":false,"enabled_in_config":true,"detect":{"enabled":false}}""").single()
        assertTrue(camera.off)
        assertFalse(camera.detecting)
    }

    @Test
    fun aCameraWithoutStreamsUsesItsOwnName() {
        val own = listOf(LiveStream("one", "one"))
        assertEquals(own, cameras(""""one":{"live":{"streams":[]}}""").single().streams)
        assertEquals(own, cameras(""""one":{"live":{"streams":{}}}""").single().streams)
        assertEquals(own, cameras(""""one":{}""").single().streams)
    }

    @Test
    fun theOverviewTakesTheSmallStreamAndFullScreenTheOther() {
        val camera = cameras(""""one":{"live":{"streams":{"Main":"one","Sub":"one_sub","Third":"one_3"}}}""").single()
        assertEquals("one_sub", camera.overview(null).name)
        assertEquals("one", camera.fullScreen(null).name)
        assertEquals("one", camera.overview("one").name)
        assertEquals("one_sub", camera.fullScreen("one").name)
        assertEquals("one_sub", camera.overview("gone").name)
    }

    @Test
    fun unnamedStreamsUseTheLastOneForTheOverview() {
        val camera = cameras(""""one":{"live":{"streams":{"HD":"subway","Other":"plain"}}}""").single()
        assertEquals("plain", camera.overview(null).name)
        assertEquals("subway", camera.fullScreen(null).name)
    }

    @Test
    fun clipsReadWithMissingAndUnknownFields() {
        val clips = parseClips(
            Json.parseToJsonElement(
                """[
                {"id":"a","camera":"one","start_time":10.5,"end_time":20.0,"severity":"alert","new":{},
                 "thumb_path":"/media/frigate/clips/review/thumb-one-a.webp","data":{"objects":["person-verified","person","dog"]}},
                {"id":"b","camera":"one","start_time":30,"end_time":null,"severity":"detection","thumb_path":"/etc/passwd"},
                {"id":"c","camera":"one"},
                "text"
                ]""",
            ).jsonArray,
        )
        assertEquals(listOf("b", "a"), clips.map { it.id })
        val (running, done) = clips
        assertNull(running.end)
        assertNull(running.thumb)
        assertFalse(running.alert)
        assertTrue(running.objects.isEmpty())
        assertTrue(done.alert)
        assertEquals("/clips/review/thumb-one-a.webp", done.thumb)
        assertEquals(listOf("person", "dog"), done.objects)
    }

    @Test
    fun addressesAreCompletedAndChecked() {
        assertEquals("https://192.168.1.10:8971/", frigateAddress(" 192.168.1.10 ").toString())
        assertEquals("https://frigate.local:9000/", frigateAddress("frigate.local:9000").toString())
        assertEquals("https://nvr.example.com/", frigateAddress("https://nvr.example.com").toString())
        assertEquals("https://nvr.example.com/cams/", frigateAddress("https://nvr.example.com/cams").toString())
        for (bad in listOf("", "http://", "https://user:pw@host", "https://host/?a=b", "https://a b")) {
            assertThrows(bad, FrigateFailure::class.java) { frigateAddress(bad) }
        }
        val open = assertThrows(FrigateFailure::class.java) { frigateAddress("http://192.168.1.10:5000") }
        assertTrue("8971" in open.reason)
    }
}
