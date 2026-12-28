package com.garulf.overwatch.web.registry

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.IndicatorOptions
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.status.SystemItem
import com.garulf.overwatch.status.Visibility
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StatusEntriesTest {
    private class FakeStatus : StatusControls {
        val state = MutableStateFlow(StatusSettings(enabled = true))
        val items = MutableStateFlow(
            listOf(
                Indicator("door", "Back door", "lock", 0, "open"),
                Indicator("garage", "Garage", "car", 0, "closed"),
            ),
        )
        override val settings: Flow<StatusSettings> = state
        override fun edit(transform: (StatusSettings) -> StatusSettings) {
            state.value = transform(state.value).normalized()
        }
        override val indicators: Flow<List<Indicator>> = items
        override val overlayGranted: Flow<Boolean> = MutableStateFlow(true)
        override val usageGranted: Flow<Boolean> = MutableStateFlow(false)
        override val receiverEnabled: Flow<Boolean> = MutableStateFlow(false)
        override fun enableReceiver(on: Boolean) = Unit
        val doorbellUrl = MutableStateFlow("")
        override val doorbellCameraSet: Flow<Boolean> = doorbellUrl.map { it.isNotEmpty() }
        override fun setDoorbellCamera(url: String) {
            doorbellUrl.value = url
        }
        override val launchableApps: Flow<List<Pair<String, String>>> = MutableStateFlow(listOf("tv.app" to "App"))
    }

    private val status = FakeStatus()
    private val registry = SettingsRegistry(statusEntries { ActionResult.Ok() })
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))
    private val actions = SettingsActions({}, {}, {}, { emptyList() }, {}, {}, {})

    private fun context(withStatus: Boolean = true) =
        EntryContext(OWNER_PROFILE, actions, settings, if (withStatus) status else null, "", flowOf(OWNER_PROFILE))

    private fun entry(id: String) = registry.entry(id) ?: error("no entry $id")

    private suspend fun act(id: String, action: String, args: kotlinx.serialization.json.JsonObject) =
        entry(id).actions.getValue(action)(context(), args)

    @Test
    fun doorbellCameraIsForTheOwnerAndNeverReadsItsAddress() = runBlocking {
        val camera = entry("notifications.doorbellCamera")
        val write = requireNotNull(camera.write)
        assertEquals(Gate.OWNER, camera.gate)
        assertTrue(write(context(), JsonPrimitive(" ")) is WriteResult.Invalid)
        assertTrue(write(context(), JsonPrimitive("rtsp://door/live")) is WriteResult.Invalid)
        assertTrue(write(context(), JsonPrimitive("https://me:pass@door/live.m3u8")) is WriteResult.Invalid)
        assertEquals("", status.doorbellUrl.value)
        assertEquals(WriteResult.Ok, write(context(), JsonPrimitive(" https://door/live.m3u8 ")))
        assertEquals("https://door/live.m3u8", status.doorbellUrl.value)
        assertEquals(buildJsonObject { put("set", true) }, camera.read(context()).first())
        assertEquals(ActionResult.Ok(), act("notifications.doorbellCamera", "clear", buildJsonObject {}))
        assertEquals("", status.doorbellUrl.value)
        assertTrue(write(context(withStatus = false), JsonPrimitive("https://door/live.m3u8")) is WriteResult.Invalid)
    }

    @Test
    fun statusSecondsRejectsUnlistedDuration() = runBlocking {
        val seconds = entry("statusBar.seconds")
        assertEquals(JsonPrimitive("5"), runBlocking { seconds.read(context()).first() })
        assertTrue(seconds.write!!(context(), JsonPrimitive(7)) is WriteResult.Invalid)
        assertEquals(5, status.state.value.seconds)
        assertEquals(WriteResult.Ok, seconds.write!!(context(), JsonPrimitive(10)))
        assertEquals(10, status.state.value.seconds)
    }

    @Test
    fun statusVisibilitySetsOneItem() = runBlocking {
        val result = act("statusBar.visibility", "set", buildJsonObject {
            put("item", "WEATHER")
            put("mode", "ALWAYS")
        })
        assertEquals(ActionResult.Ok(), result)
        assertEquals(mapOf(SystemItem.WEATHER to Visibility.ALWAYS), status.state.value.visibility)
        val bad = act("statusBar.visibility", "set", buildJsonObject {
            put("item", "NOPE")
            put("mode", "ALWAYS")
        })
        assertTrue(bad is ActionResult.Invalid)
    }

    @Test
    fun statusOrderMoveKeepsEveryItem() = runBlocking {
        val result = act("statusBar.systemOrder", "move", buildJsonObject {
            put("id", "CLOCK")
            put("to", 0)
        })
        assertEquals(ActionResult.Ok(), result)
        val order = status.state.value.systemItems
        assertEquals(SystemItem.CLOCK, order.first())
        assertEquals(SystemItem.entries.toSet(), order.toSet())
        assertEquals(SystemItem.entries.size, order.size)
        val outOfRange = act("statusBar.systemOrder", "move", buildJsonObject {
            put("id", "CLOCK")
            put("to", 99)
        })
        assertTrue(outOfRange is ActionResult.Invalid)
    }

    @Test
    fun indicatorOrderMoveWritesFullOrder() = runBlocking {
        act("statusBar.indicatorOrder", "move", buildJsonObject {
            put("id", "garage")
            put("to", 0)
        })
        assertEquals(listOf("garage", "door"), status.state.value.indicatorOrder)
    }

    @Test
    fun indicatorResetClearsOverride() = runBlocking {
        act("statusBar.indicators", "set", buildJsonObject {
            put("id", "door")
            put("field", "showTitle")
            put("value", false)
        })
        assertEquals(IndicatorOptions(showTitle = false), status.state.value.overrides["door"])
        val row = entry("statusBar.indicators").read(context()).first().jsonArray.first().jsonObject
        assertEquals("false", row.getValue("showTitle").jsonPrimitive.content)
        act("statusBar.indicators", "reset", buildJsonObject { put("id", "door") })
        assertNull(status.state.value.overrides["door"])
    }

    @Test
    fun excludedAppsToggleByPackage() = runBlocking {
        act("statusBar.excluded", "set", buildJsonObject {
            put("package", "tv.app")
            put("hidden", true)
        })
        assertEquals(setOf("tv.app"), status.state.value.excluded)
        act("statusBar.excluded", "set", buildJsonObject {
            put("package", "tv.app")
            put("hidden", false)
        })
        assertTrue(status.state.value.excluded.isEmpty())
    }

    @Test
    fun withoutStatusRuntimeEntriesAreUnavailable() = runBlocking {
        val enabled = entry("statusBar.enabled")
        assertEquals(JsonNull, enabled.read(context(withStatus = false)).first())
        assertTrue(enabled.write!!(context(withStatus = false), JsonPrimitive(true)) is WriteResult.Invalid)
    }
}
