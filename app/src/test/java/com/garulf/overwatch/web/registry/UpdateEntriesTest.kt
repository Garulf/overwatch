package com.garulf.overwatch.web.registry

import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.settingsCategoryFor
import com.garulf.overwatch.update.Asset
import com.garulf.overwatch.update.Release
import com.garulf.overwatch.update.ReleaseVersion
import com.garulf.overwatch.update.UpdateChannel
import com.garulf.overwatch.update.UpdateError
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.UpdatePrefs
import com.garulf.overwatch.update.UpdateState
import com.garulf.overwatch.update.ui.UpdateActions
import com.garulf.overwatch.update.ui.updateStatusText
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateEntriesTest {
    private val calls = mutableListOf<String>()
    private val state = MutableStateFlow<UpdateState>(UpdateState.UpToDate(null))
    private val prefs = MutableStateFlow(UpdatePrefs())
    private val registry = SettingsRegistry(updateEntries())

    private val updates = UpdateActions.Unavailable.copy(
        state = state,
        prefs = prefs,
        checkNow = { calls += "check" },
        apply = { calls += "apply" },
        applyFromPhone = { calls += "applyFromPhone" },
        setChannel = { calls += "channel=$it" },
        setInterval = { calls += "interval=$it" },
        setAutoInstall = { calls += "auto=$it" },
    )

    private val actions = SettingsActions(
        setUnit = {},
        setLocation = {},
        setLowEffects = {},
        searchPlaces = { emptyList() },
        unhide = {},
        launchSettings = {},
        openMenu = {},
        updates = updates,
    )

    private fun context() = EntryContext(
        OWNER_PROFILE, actions, MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false)),
        status = null, client = "", activeProfile = flowOf(OWNER_PROFILE),
    )

    private fun entry(id: String) = registry.entry(id) ?: error("no entry $id")

    private fun release(name: String): Release {
        val url = "https://example.invalid/".toHttpUrl()
        val version = ReleaseVersion(name, null)
        return Release(
            version, name, "", Instant.EPOCH,
            Asset("a.apk", url, 1), Asset("a.dm", url, 1), Asset("SHA256SUMS", url, 0),
        )
    }

    @Test
    fun systemCategoryBeforeAbout() {
        val order = SettingsCategory.entries
        assertEquals(order.indexOf(SettingsCategory.ABOUT) - 1, order.indexOf(SettingsCategory.SYSTEM))
        assertEquals("System", SettingsCategory.SYSTEM.label)
        assertEquals(SettingsArea.SYSTEM, SettingsCategory.SYSTEM.area)
    }

    @Test
    fun softwareUpdatesNoticeOpensSystem() {
        assertEquals(SettingsCategory.SYSTEM, settingsCategoryFor(NoticeTarget.SoftwareUpdates))
    }

    @Test
    fun statusReadsState() = runBlocking {
        val status = entry("system.updates.status")
        assertEquals(Kind.Info, status.kind)
        assertEquals(Gate.NONE, status.gate)
        assertEquals("Up to date", status.read(context()).first().jsonPrimitive.content)
        state.value = UpdateState.Available(release("0.23.0"))
        assertEquals("Update available: 0.23.0", status.read(context()).first().jsonPrimitive.content)
    }

    @Test
    fun statusActionsRunCheckAndPhoneApply() = runBlocking {
        val status = entry("system.updates.status")
        status.actions.getValue("check")(context(), JsonObject(emptyMap()))
        status.actions.getValue("apply")(context(), JsonObject(emptyMap()))
        assertEquals(listOf("check", "applyFromPhone"), calls)
    }

    @Test
    fun channelWriteNeedsOwner() = runBlocking {
        val channel = entry("system.updates.channel")
        assertEquals(Gate.AREA, channel.gate)
        assertEquals("STABLE", channel.read(context()).first().jsonPrimitive.content)
        assertEquals(WriteResult.Ok, channel.write!!(context(), JsonPrimitive("BETA")))
        assertTrue(channel.write!!(context(), JsonPrimitive("NIGHTLY")) is WriteResult.Invalid)
        assertEquals(listOf("channel=${UpdateChannel.BETA}"), calls)
    }

    @Test
    fun intervalChoiceNeedsOwnerAndAcceptsOnlyListedIntervals() = runBlocking {
        val interval = entry("system.updates.interval")
        assertEquals(Gate.AREA, interval.gate)
        assertEquals(Scope.DEVICE, interval.scope)
        assertEquals(Kind.Choice(UpdateInterval.entries.map { Kind.Option(it.name, it.label) }), interval.kind)
        prefs.value = UpdatePrefs(interval = UpdateInterval.HOURS_6)
        assertEquals("HOURS_6", interval.read(context()).first().jsonPrimitive.content)
        assertEquals(WriteResult.Ok, interval.write!!(context(), JsonPrimitive("MINUTES_30")))
        assertTrue(interval.write!!(context(), JsonPrimitive("MINUTES_5")) is WriteResult.Invalid)
        assertEquals(listOf("interval=MINUTES_30"), calls)
    }

    @Test
    fun autoInstallToggleNeedsOwner() = runBlocking {
        val auto = entry("system.updates.auto")
        assertEquals(Gate.AREA, auto.gate)
        assertEquals("Install updates automatically", auto.label)
        assertEquals(true, auto.read(context()).first().jsonPrimitive.content.toBoolean())
        assertEquals(WriteResult.Ok, auto.write!!(context(), JsonPrimitive(false)))
        assertEquals(listOf("auto=false"), calls)
    }

    @Test
    fun applyFromPhoneIsNotPersonInitiated() = runBlocking {
        entry("system.updates.status").actions.getValue("apply")(context(), JsonObject(emptyMap()))
        assertTrue("apply" !in calls)
        assertNotNull(calls.singleOrNull { it == "applyFromPhone" })
    }

    @Test
    fun statusTextCoversEveryState() {
        val r = release("0.23.0")
        assertEquals("Checking", updateStatusText(UpdateState.Checking))
        assertEquals("Downloading 0.23.0 (68%)", updateStatusText(UpdateState.Downloading(r, 68, 100)))
        assertEquals("Downloading 0.23.0 (0%)", updateStatusText(UpdateState.Downloading(r, 0, 0)))
        assertEquals("Ready to install 0.23.0", updateStatusText(UpdateState.Ready(r)))
        assertEquals("Installing 0.23.0", updateStatusText(UpdateState.Installing(r)))
        assertEquals("Restart required for 0.23.0", updateStatusText(UpdateState.RestartRequired(r)))
        assertEquals("Update error", updateStatusText(UpdateState.Failed(UpdateError.INSTALL, r)))
    }
}
