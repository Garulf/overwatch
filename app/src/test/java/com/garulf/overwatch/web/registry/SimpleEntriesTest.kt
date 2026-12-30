package com.garulf.overwatch.web.registry

import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SimpleEntriesTest {
    @Test
    fun revisionIsMonotonicAcrossCollectors() = runTest(UnconfinedTestDispatcher()) {
        val small = SettingsRegistry(simpleEntries("1.2.3").take(2))
        val first = mutableListOf<Long>()
        val second = mutableListOf<Long>()
        backgroundScope.launch { small.snapshot { context() }.collect { first += it.revision } }
        backgroundScope.launch { small.snapshot { context() }.collect { second += it.revision } }
        runCurrent()
        val all = first + second
        assertEquals(all.size, all.toSet().size)
        assertTrue(second.min() > first.min())
    }

    @Test
    fun failingReadDoesNotStopOthers() = runTest(UnconfinedTestDispatcher()) {
        val good = simpleEntries("1.2.3").first { it.id == "about.version" }
        val bad = SettingEntry(
            "bad", good.category, "Bad", gate = Gate.NONE, scope = Scope.DEVICE, kind = Kind.Info,
            covers = emptySet(), read = { kotlinx.coroutines.flow.flow { error("boom") } },
        )
        val seen = mutableListOf<RegistrySnapshot>()
        backgroundScope.launch { SettingsRegistry(listOf(bad, good)).snapshot { context() }.collect { seen += it } }
        runCurrent()
        assertEquals(kotlinx.serialization.json.JsonNull, seen.last().values.getValue("bad"))
        assertEquals("Version 1.2.3", seen.last().values.getValue("about.version").jsonPrimitive.content)
    }

    private val calls = mutableListOf<String>()
    private val kid = Profile(ProfileId("kid"), "Kid", AvatarArt.ORBIT, AccentColor.GREEN, pinHash = null, plexUser = null)
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))
    private val registry = SettingsRegistry(simpleEntries("1.2.3"))

    private val actions = SettingsActions(
        setUnit = { calls += "unit=$it" },
        setLocation = {},
        setLowEffects = { calls += "lowEffects=$it" },
        searchPlaces = { emptyList() },
        unhide = {},
        launchSettings = {},
        openMenu = {},
        setUiScale = { calls += "uiScale=$it" },
        setUiSounds = { calls += "uiSounds=$it" },
        setInterfaceStyle = { calls += "interfaceStyle=$it" },
        setColorMode = { calls += "colorMode=$it" },
        setFeaturedRow = { calls += "featuredRow=$it" },
        setAppsOrder = { calls += "appsOrder=$it" },
        profiles = ProfilesActions.Unavailable.copy(
            profiles = flowOf(listOf(OWNER_SEED, kid)),
            setAccent = { id, color -> calls += "accent ${id.value}=$color" },
        ),
    )

    private fun context(person: ProfileId = OWNER_PROFILE) = EntryContext(person, actions, settings, status = null, client = "", activeProfile = flowOf(OWNER_PROFILE))

    private fun entry(id: String) = registry.entry(id) ?: error("no entry $id")

    @Test
    fun toggleReadsAndWrites() = runBlocking {
        val lowEffects = entry("appearance.lowEffects")
        assertFalse(lowEffects.read(context()).first().jsonPrimitive.boolean)
        assertEquals(WriteResult.Ok, lowEffects.write!!(context(), JsonPrimitive(true)))
        assertEquals(listOf("lowEffects=true"), calls)
        assertTrue(lowEffects.write!!(context(), JsonPrimitive("yes")) is WriteResult.Invalid)
        assertEquals(1, calls.size)
    }

    @Test
    fun featuredRowStartsOffAndCanBeEnabledFromThePhone() = runBlocking {
        val featured = entry("display.featuredRow")
        assertFalse(featured.read(context()).first().jsonPrimitive.boolean)
        assertEquals(WriteResult.Ok, featured.write!!(context(), JsonPrimitive(true)))
        assertEquals(listOf("featuredRow=true"), calls)
    }

    @Test
    fun sliderRejectsOffStepValue() = runBlocking {
        val scale = entry("display.uiScale")
        assertTrue(scale.write!!(context(), JsonPrimitive(97)) is WriteResult.Invalid)
        assertTrue(scale.write!!(context(), JsonPrimitive(115)) is WriteResult.Invalid)
        assertTrue(calls.isEmpty())
        assertEquals(WriteResult.Ok, scale.write!!(context(), JsonPrimitive(95)))
        assertEquals(listOf("uiScale=95"), calls)
    }

    @Test
    fun choiceRejectsUnknownOption() = runBlocking {
        val unit = entry("weather.unit")
        assertTrue(unit.write!!(context(), JsonPrimitive("KELVIN")) is WriteResult.Invalid)
        assertTrue(calls.isEmpty())
        assertEquals(WriteResult.Ok, unit.write!!(context(), JsonPrimitive("FAHRENHEIT")))
        assertEquals(listOf("unit=FAHRENHEIT"), calls)
    }

    @Test
    fun colorModeStartsDarkAndTakesTheOtherModes() = runBlocking {
        val mode = entry("display.colorMode")
        assertEquals("DARK", mode.read(context()).first().jsonPrimitive.content)
        assertEquals(WriteResult.Ok, mode.write!!(context(), JsonPrimitive("SUN")))
        assertEquals(listOf("colorMode=SUN"), calls)
        assertTrue(mode.write!!(context(), JsonPrimitive("SEPIA")) is WriteResult.Invalid)
    }

    @Test
    fun interfaceStyleListsBothInterfaces() = runBlocking {
        val style = entry("display.interfaceStyle")
        assertEquals("BIG_PICTURE", style.read(context()).first().jsonPrimitive.content)
        assertEquals(WriteResult.Ok, style.write!!(context(), JsonPrimitive("NEXT")))
        assertEquals(listOf("interfaceStyle=NEXT"), calls)
        assertTrue(style.write!!(context(), JsonPrimitive("LCARS")) is WriteResult.Invalid)
    }

    @Test
    fun navigationSoundsDisabledWhenUiSoundsOff() = runBlocking {
        val sounds = entry("appearance.navigationSounds")
        assertTrue(sounds.read(context()).first().jsonObject["enabled"]!!.jsonPrimitive.boolean)
        settings.value = settings.value.copy(uiSounds = false)
        val read = sounds.read(context()).first().jsonObject
        assertFalse(read["enabled"]!!.jsonPrimitive.boolean)
        assertTrue(read["value"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun revisionIncrementsOnChange() = runTest(UnconfinedTestDispatcher()) {
        val small = SettingsRegistry(simpleEntries("1").filter { it.id == "appearance.lowEffects" })
        val revisions = mutableListOf<Long>()
        backgroundScope.launch { small.snapshot { context() }.collect { revisions += it.revision } }
        runCurrent()
        settings.value = settings.value.copy(lowEffects = true)
        runCurrent()
        assertEquals(listOf(1L, 2L), revisions)
    }

    @Test
    fun unchangedValuesDoNotBumpRevision() = runTest(UnconfinedTestDispatcher()) {
        val small = SettingsRegistry(simpleEntries("1").filter { it.id == "appearance.lowEffects" })
        val seen = mutableListOf<RegistrySnapshot>()
        backgroundScope.launch { small.snapshot { context() }.collect { seen += it } }
        runCurrent()
        settings.value = settings.value.copy(unit = TemperatureUnit.FAHRENHEIT)
        runCurrent()
        assertEquals(1, seen.size)
        assertEquals(buildJsonValue(false), seen.single().values["appearance.lowEffects"])
    }

    @Test
    fun accentWritesForEditedPerson() = runBlocking {
        val accent = entry("appearance.accent")
        assertEquals(Scope.PERSON, accent.scope)
        assertEquals("GREEN", accent.read(context(kid.id)).first().jsonPrimitive.content)
        assertEquals(WriteResult.Ok, accent.write!!(context(kid.id), JsonPrimitive("PINK")))
        assertEquals(listOf("accent kid=PINK"), calls)
    }

    @Test
    fun everyEntryIdIsUnique() {
        val ids = registry.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    private fun buildJsonValue(value: Boolean) = JsonPrimitive(value)
}
