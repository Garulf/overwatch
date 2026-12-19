package com.garulf.overwatch.sync.data

import com.garulf.overwatch.sync.BINDER_LIMIT
import com.garulf.overwatch.sync.Kind
import com.garulf.overwatch.sync.Packet
import com.garulf.overwatch.sync.lan.MAX_FRAME_BYTES
import com.garulf.overwatch.sync.stamped
import com.garulf.overwatch.watchlater.SavedTitle
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryPagesTest {
    private val version = Version.first("00000000-0000-0000-0000-000000000001")

    @Test fun savesAndRemovalsShareTheManagedBudgetWithArtwork() {
        val saved = Json.encodeToString(SavedTitle("界".repeat(215), 1))
        val fields = (1..800).associate {
            WATCH_LATER + "youtube/" + it.toString().padStart(11, '0') to Field(if (it % 3 == 0) null else saved, version)
        } + mapOf(
            ARTWORK + "COVER:steam:1" to Field(null, version),
            ORDER to Field("[]", version),
        )
        val packet = SyncPacket(SCHEMA, mapOf("owner" to fields), emptySet(), true)
        assertTrue(Json.encodeToString(packet).length > BINDER_LIMIT)
        val pages = LibraryPages()
        val received = mutableMapOf<String, Field>()
        repeat(8) {
            val page = pages.next("main", packet)
            assertTrue(Json.encodeToString(page.payload).length < BINDER_LIMIT)
            val items = Json.decodeFromString<SyncPacket>(page.payload).groups.getValue("owner")
            assertTrue(ORDER in items)
            received.putAll(items)
        }
        assertEquals(fields, received)
    }

    @Test fun largeRemovalHistoryRespectsTheGroupLimit() {
        val fields = (1..MAX_GROUP_FIELDS).associate {
            WATCH_LATER + "youtube/" + it.toString().padStart(11, '0') to Field(null, version)
        } + (ORDER to Field("[]", version))
        val packet = SyncPacket(SCHEMA, mapOf("owner" to fields), emptySet(), false)
        val pages = LibraryPages()
        val received = mutableMapOf<String, Field>()
        repeat(2) {
            val items = Json.decodeFromString<SyncPacket>(pages.next("peer", packet).payload).groups.getValue("owner")
            assertTrue(ORDER in items && items.size <= MAX_GROUP_FIELDS)
            received.putAll(items)
        }
        assertEquals(fields, received)
    }

    @Test fun longUrlsShareOnePayloadBudgetAcrossProfiles() {
        val url = "https://cdn2.steamgriddb.com/grids/" + "a".repeat(1980) + ".png"
        val fields = (1..300).associate { ARTWORK + "COVER:steam:$it" to Field(url, version) }
        val profiles = listOf("owner", "p12345678").associateWith { fields + (ORDER to Field("[]", version)) }
        val packet = SyncPacket(SCHEMA, profiles, emptySet(), false)
        assertTrue(Json.encodeToString(packet).length > MAX_PAYLOAD)
        val pages = LibraryPages()
        val first = pages.next("den", packet)
        assertEquals(first.payload, pages.next("den", packet, retryOffset = first.offset).payload)
        val second = pages.next("den", packet)
        val parts = listOf(first, second).map { page ->
            assertTrue(page.payload.length <= MAX_PAYLOAD)
            Json.decodeFromString<SyncPacket>(page.payload).groups
        }
        for ((id, expected) in profiles) {
            assertTrue(parts.all { ORDER in it.getValue(id) })
            assertEquals(expected, parts.first().getValue(id) + parts.last().getValue(id))
        }
        assertEquals(first.payload, pages.next("den", packet).payload)
    }

    @Test fun unicodeSlotNamesFitTheEncodedLanFrame() {
        val title = "界".repeat(490)
        val fields = (1..1500).associate {
            ARTWORK + "HERO:hostapp:$title:$it" to Field(null, version)
        }
        val packet = SyncPacket(SCHEMA, mapOf("owner" to fields), emptySet(), false)
        fun frameSize(payload: String) = Json.encodeToString(Packet(Kind.DATA, version.writer, payload = payload).stamped())
            .toByteArray().size
        val raw = Json.encodeToString(packet)
        assertTrue(raw.length < MAX_PAYLOAD)
        assertTrue(frameSize(raw) > MAX_FRAME_BYTES)
        val pages = LibraryPages()
        val received = mutableMapOf<String, Field>()
        repeat(2) {
            val payload = pages.next("den", packet).payload
            assertTrue(frameSize(payload) <= MAX_FRAME_BYTES)
            received.putAll(Json.decodeFromString<SyncPacket>(payload).groups.getValue("owner"))
        }
        assertEquals(fields, received)
    }
}
