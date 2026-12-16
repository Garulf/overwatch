package com.garulf.overwatch.web.registry

import com.garulf.overwatch.plex.HomeUsersResult
import com.garulf.overwatch.plex.LinkResult
import com.garulf.overwatch.plex.PlexHomeUser
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PickerRule
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileEntriesTest {
    private val kid = Profile(ProfileId("kid"), "Kid", AvatarArt.SUN, AccentColor.ORANGE, pinHash = "SECRET-HASH", plexUser = null)
    private val people = MutableStateFlow(listOf(OWNER_SEED, kid))
    private val removed = mutableListOf<ProfileId>()
    private val pins = mutableListOf<Pair<ProfileId, String>>()
    private val unhidden = mutableListOf<Pair<ProfileId, String>>()

    private val profiles = ProfilesActions(
        profiles = people,
        active = OWNER_PROFILE,
        add = { ProfileChange.Invalid("Pick a different name.") },
        rename = { _, _ -> ProfileChange.Invalid("") },
        setAvatar = { _, _ -> },
        setAccent = { _, _ -> },
        setPin = { id, pin -> pins += id to pin },
        removePin = {},
        remove = { removed += it },
        checkPin = { _, _ -> PinCheck.Wrong },
        pickerRule = flowOf(PickerRule.AFTER_30_MIN),
        setPickerRule = {},
        plexUsers = { HomeUsersResult.NotSignedIn },
        linkPlex = { _, _, _ -> LinkResult.NotSignedIn },
        unlinkPlex = {},
    )
    private val actions = SettingsActions({}, {}, {}, { emptyList() }, {}, {}, {}, profiles = profiles)
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))
    private val registry = SettingsRegistry(
        profileEntries(
            hiddenApps = { flowOf(listOf(HiddenApp("tv.hidden", null))) },
            unhide = { person, pkg -> unhidden += person to pkg },
        ),
    )

    private fun context(person: ProfileId = OWNER_PROFILE) = EntryContext(person, actions, settings, null, "phone", flowOf(OWNER_PROFILE))

    private fun entry(id: String) = registry.entry(id) ?: error("no entry $id")

    private suspend fun act(id: String, action: String, args: JsonObject) =
        entry(id).actions.getValue(action)(context(), args)

    @Test
    fun profilesReadHasNoPinHash() = runBlocking {
        val read = entry("profiles.list").read(context()).first()
        assertFalse(read.toString().contains("SECRET-HASH"))
        val row = read.jsonArray.first { it.jsonObject["id"]?.jsonPrimitive?.content == "kid" }.jsonObject
        assertEquals("true", row.getValue("hasPin").jsonPrimitive.content)
        assertEquals("false", row.getValue("active").jsonPrimitive.content)
    }

    @Test
    fun staleProfileWriteIs409() = runBlocking {
        val result = act("profiles.list", "setPin", buildJsonObject { put("id", "gone"); put("pin", "1234") })
        assertEquals(ActionResult.Stale, result)
        assertTrue(pins.isEmpty())
    }

    @Test
    fun pinMustBeFourDigits() = runBlocking {
        val result = act("profiles.list", "setPin", buildJsonObject { put("id", "kid"); put("pin", "12") })
        assertEquals(ActionResult.Invalid("Choose a 4-digit PIN."), result)
        act("profiles.list", "setPin", buildJsonObject { put("id", "kid"); put("pin", "1234") })
        assertEquals(listOf(kid.id to "1234"), pins)
    }

    @Test
    fun protectedPlexUserNeedsPin() = runBlocking {
        val linked = mutableListOf<String?>()
        val withPlex = SettingsActions(
            {}, {}, {}, { emptyList() }, {}, {}, {},
            profiles = profiles.copy(
                plexUsers = { HomeUsersResult.Ok(listOf(PlexHomeUser(1, "u1", "Sam", protected = true))) },
                linkPlex = { _, _, pin -> linked += pin; LinkResult.Linked },
            ),
        )
        val ctx = EntryContext(OWNER_PROFILE, withPlex, settings, null, "phone", flowOf(OWNER_PROFILE))
        val link = entry("profiles.list").actions.getValue("linkPlex")
        val args = buildJsonObject { put("id", "kid"); put("userId", "u1") }
        assertTrue(link(ctx, args) is ActionResult.Invalid)
        assertTrue(linked.isEmpty())
        assertEquals(ActionResult.Ok(), link(ctx, buildJsonObject { put("id", "kid"); put("userId", "u1"); put("pin", "1234") }))
        assertEquals(listOf<String?>("1234"), linked)
    }

    @Test
    fun managedPhoneSettingsRequestTheProtectedPlexAdminsPin() = runBlocking {
        val admin = PlexHomeUser(1, "u1", "Admin", admin = true, protected = true)
        val managed = profiles.copy(
            managedSecondary = true,
            plexUsers = { HomeUsersResult.Ok(listOf(admin)) },
            linkPlex = { _, _, _ -> error("Must prompt for the PIN first") },
        )
        val ctx = EntryContext(OWNER_PROFILE, actions.copy(profiles = managed), settings, null, "phone", flowOf(OWNER_PROFILE))
        val handlers = entry("profiles.list").actions
        val response = handlers.getValue("plexUsers")(ctx, buildJsonObject {}) as ActionResult.Ok
        assertEquals("true", response.result.jsonArray.single().jsonObject.getValue("protected").jsonPrimitive.content)
        val args = buildJsonObject { put("id", OWNER_PROFILE.value); put("userId", admin.uuid) }
        assertEquals(ActionResult.Invalid("Enter Admin's Plex PIN."), handlers.getValue("linkPlex")(ctx, args))
    }

    @Test
    fun activeComesFromTheFlow() = runBlocking {
        val ctx = EntryContext(OWNER_PROFILE, actions, settings, null, "phone", flowOf(kid.id))
        val rows = entry("profiles.list").read(ctx).first().jsonArray.map { it.jsonObject }
        assertEquals(listOf("false", "true"), rows.map { it.getValue("active").jsonPrimitive.content })
    }

    @Test
    fun addReportsTheTvMessage() = runBlocking {
        val result = act("profiles.list", "add", buildJsonObject { put("name", "Kid") })
        assertEquals(ActionResult.Invalid("Pick a different name."), result)
    }

    @Test
    fun ownerCannotBeRemoved() = runBlocking {
        val result = act("profiles.list", "remove", buildJsonObject { put("id", "owner") })
        assertTrue(result is ActionResult.Invalid)
        assertTrue(removed.isEmpty())
        assertEquals(ActionResult.Ok(), act("profiles.list", "remove", buildJsonObject { put("id", "kid") }))
        assertEquals(listOf(kid.id), removed)
    }

    @Test
    fun editingForOtherPersonNeedsUnlock() {
        val hidden = entry("homeRows.hidden")
        assertTrue(requiresUnlock(hidden, person = ProfileId("kid"), active = OWNER_PROFILE))
        assertFalse(requiresUnlock(hidden, person = OWNER_PROFILE, active = OWNER_PROFILE))
        assertFalse(requiresUnlock(entry("profiles.list"), person = ProfileId("kid"), active = OWNER_PROFILE))
    }

    @Test
    fun unhideCallsWithPackage() = runBlocking {
        val kidContext = context(kid.id)
        val result = entry("homeRows.hidden").actions.getValue("unhide")(kidContext, buildJsonObject { put("package", "tv.hidden") })
        assertEquals(ActionResult.Ok(), result)
        assertEquals(listOf(kid.id to "tv.hidden"), unhidden)
        val read = entry("homeRows.hidden").read(kidContext).first().jsonArray.first().jsonObject
        assertEquals("tv.hidden", read.getValue("package").jsonPrimitive.content)
        assertTrue(entry("homeRows.hidden").actions.getValue("unhide")(kidContext, buildJsonObject { }) is ActionResult.Invalid)
    }
}
