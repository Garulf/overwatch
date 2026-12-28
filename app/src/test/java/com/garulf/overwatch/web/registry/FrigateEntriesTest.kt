package com.garulf.overwatch.web.registry

import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.FrigateConnect
import com.garulf.overwatch.cameras.FrigateDetails
import com.garulf.overwatch.cameras.FrigateFailure
import com.garulf.overwatch.cameras.LiveStream
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.settings.ui.FRIGATE_ADMIN
import com.garulf.overwatch.settings.ui.FRIGATE_NEEDS_PIN
import com.garulf.overwatch.settings.ui.FrigateActions
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SET_ON_MAIN_USER
import com.garulf.overwatch.settings.ui.SettingsActions
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrigateEntriesTest {
    private val details = MutableStateFlow<FrigateDetails?>(null)
    private val people = MutableStateFlow(listOf(OWNER_SEED.copy(pinHash = "hash")))
    private val attempts = mutableListOf<List<String?>>()
    private var answer: FrigateConnect = FrigateConnect.Connected
    private var offline = false
    private val picked = mutableListOf<Pair<String, String>>()
    private val cameras = listOf(
        Camera("door", "Front door", streams = listOf(LiveStream("Main", "door_main"), LiveStream("Sub", "door_sub"))),
        Camera("yard", "Yard"),
    )
    private val entry = frigateEntry()

    private fun context(mainUser: Boolean = true) = EntryContext(
        person = OWNER_PROFILE,
        actions = SettingsActions(
            {}, {}, {}, { emptyList() }, {}, {}, {},
            profiles = ProfilesActions.Unavailable.copy(profiles = people),
            frigate = FrigateActions(
                mainUser = mainUser,
                details = details,
                connect = { address, user, password, trusted ->
                    attempts += listOf(address, user, password, trusted)
                    answer
                },
                disconnect = { details.value = null },
                cameras = { if (offline) throw FrigateFailure("Offline.") else cameras },
                setOverview = { camera, stream -> picked += camera to stream },
            ),
        ),
        settings = emptyFlow(),
        status = null,
        client = "phone",
        activeProfile = flowOf(OWNER_PROFILE),
    )

    private fun act(name: String, args: JsonObject = JsonObject(emptyMap()), ctx: EntryContext = context()) =
        runBlocking { entry.actions.getValue(name)(ctx, args) }

    private fun read(ctx: EntryContext = context()) = runBlocking { entry.read(ctx).first().jsonObject }

    private fun login(password: String = " pass ", trusted: String? = null) = buildJsonObject {
        put("address", " https://10.0.0.5:8971 ")
        put("user", " viewer ")
        put("password", password)
        put("trusted", trusted)
    }

    @Test
    fun alwaysNeedsTheOwner() {
        assertEquals(Gate.OWNER, entry.gate)
    }

    @Test
    fun connectsWithThePasswordAsTyped() {
        assertEquals(ActionResult.Ok(), act("connect", login()))
        assertEquals(listOf(listOf("https://10.0.0.5:8971", "viewer", " pass ", null)), attempts)
    }

    @Test
    fun missingFieldsNeverReachFrigate() {
        assertTrue(act("connect", login(password = "")) is ActionResult.Invalid)
        assertTrue(act("connect") is ActionResult.Invalid)
        assertTrue(attempts.isEmpty())
    }

    @Test
    fun unknownCertificateIsShownThenTrusted() {
        answer = FrigateConnect.Untrusted("AB:CD")
        assertEquals(ActionResult.Ok(buildJsonObject { put("fingerprint", "AB:CD") }), act("connect", login()))
        answer = FrigateConnect.Connected
        assertEquals(ActionResult.Ok(), act("connect", login(trusted = "AB:CD")))
        assertEquals(listOf(null, "AB:CD"), attempts.map { it.last() })
    }

    @Test
    fun refusedLoginShowsTheReason() {
        answer = FrigateConnect.Failed("Wrong password.")
        assertEquals(ActionResult.Invalid("Wrong password."), act("connect", login()))
    }

    @Test
    fun ownerWithoutPinCannotConnect() {
        people.value = listOf(OWNER_SEED)
        assertEquals(ActionResult.Invalid(FRIGATE_NEEDS_PIN), act("connect", login()))
        assertEquals(FRIGATE_NEEDS_PIN, read().getValue("blocked").jsonPrimitive.content)
        assertTrue(attempts.isEmpty())
    }

    @Test
    fun separateAndroidUserCannotConnect() {
        val ctx = context(mainUser = false)
        assertEquals(ActionResult.Invalid(SET_ON_MAIN_USER), act("connect", login(), ctx))
        assertEquals(SET_ON_MAIN_USER, read(ctx).getValue("blocked").jsonPrimitive.content)
    }

    @Test
    fun stateWarnsAboutAdminAccounts() {
        assertEquals("false", read().getValue("connected").jsonPrimitive.content)
        assertEquals(JsonNull, read().getValue("warning"))
        details.value = FrigateDetails("https://10.0.0.5:8971", admin = true)
        assertEquals("true", read().getValue("connected").jsonPrimitive.content)
        assertEquals(FRIGATE_ADMIN, read().getValue("warning").jsonPrimitive.content)
        assertEquals(ActionResult.Ok(), act("disconnect"))
        assertEquals("false", read().getValue("connected").jsonPrimitive.content)
    }

    @Test
    fun listsOnlyCamerasWithAChoice() {
        details.value = FrigateDetails("https://10.0.0.5:8971", admin = false, overview = mapOf("door" to "door_main"))
        val listed = (act("streams") as ActionResult.Ok).result.jsonArray.map { it.jsonObject }
        assertEquals(listOf("door"), listed.map { it.getValue("id").jsonPrimitive.content })
        assertEquals("door_main", listed.single().getValue("stream").jsonPrimitive.content)
        offline = true
        assertEquals(ActionResult.Invalid("Offline."), act("streams"))
    }

    @Test
    fun picksOnlyKnownStreams() {
        fun choice(camera: String, stream: String) = buildJsonObject { put("camera", camera); put("stream", stream) }
        assertTrue(act("setStream", choice("door", "yard")) is ActionResult.Invalid)
        assertTrue(act("setStream", choice("nope", "door_sub")) is ActionResult.Invalid)
        assertTrue(picked.isEmpty())
        assertEquals(ActionResult.Ok(), act("setStream", choice("door", "door_sub")))
        assertEquals(listOf("door" to "door_sub"), picked)
    }
}
