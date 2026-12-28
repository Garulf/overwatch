package com.garulf.overwatch.web.registry

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.ui.MoonlightActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.stream.StreamCodec
import com.garulf.overwatch.stream.StreamOptions
import com.garulf.overwatch.stream.StreamingSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamingEntriesTest {
    private val streaming = MutableStateFlow(StreamingSettings())
    private val entries = streamingEntries().associateBy { it.id }
    private val ctx = EntryContext(
        person = OWNER_PROFILE,
        actions = SettingsActions(
            {}, {}, {}, { emptyList() }, {}, {}, {},
            moonlight = MoonlightActions.Unavailable.copy(
                streaming = streaming,
                setStreaming = { change -> streaming.update(change) },
                tenBitCodecs = { setOf(StreamCodec.HEVC) },
            ),
        ),
        settings = emptyFlow(),
        status = null,
        client = "phone",
        activeProfile = flowOf(OWNER_PROFILE),
    )

    private fun read(id: String) = runBlocking { entries.getValue(id).read(ctx).first() }

    private fun write(id: String, value: JsonPrimitive) = runBlocking { requireNotNull(entries.getValue(id).write)(ctx, value) }

    @Test
    fun everyChoiceStoresWhatItShows() {
        entries.values.forEach { entry ->
            val kind = entry.kind as? Kind.Choice ?: return@forEach
            kind.options.forEach { option ->
                assertEquals(entry.id, WriteResult.Ok, write(entry.id, JsonPrimitive(option.value)))
                assertEquals(entry.id, JsonPrimitive(option.value), read(entry.id))
            }
            assertTrue(entry.id, write(entry.id, JsonPrimitive("nope")) is WriteResult.Invalid)
        }
    }

    @Test
    fun everyToggleFlipsOnlyItself() {
        val toggles = entries.values.filter { it.kind == Kind.Toggle && it.id != "stream.sdrTenBit" }
        toggles.forEach { entry ->
            streaming.value = StreamingSettings()
            val before = toggles.associate { it.id to read(it.id) }
            val flipped = JsonPrimitive(before.getValue(entry.id).jsonPrimitive.content != "true")
            assertEquals(WriteResult.Ok, write(entry.id, flipped))
            assertEquals(before + (entry.id to flipped), toggles.associate { it.id to read(it.id) })
        }
    }

    @Test
    fun automaticBitrateClearsTheNumber() {
        write("stream.bitrateKbps", JsonPrimitive("20000"))
        assertEquals(20_000, streaming.value.options.bitrateKbps)
        write("stream.bitrateKbps", JsonPrimitive("auto"))
        assertEquals(null, streaming.value.options.bitrateKbps)
    }

    @Test
    fun tenBitSaysWhenTheCodecCannotDoIt() {
        fun unsupported() = read("stream.sdrTenBit").jsonObject.getValue("unsupported").jsonPrimitive.content
        assertEquals("false", unsupported())
        streaming.value = StreamingSettings(options = StreamOptions(codec = StreamCodec.H264))
        assertEquals("true", unsupported())
        write("stream.sdrTenBit", JsonPrimitive(true))
        assertTrue(streaming.value.options.sdrTenBit)
    }
}
