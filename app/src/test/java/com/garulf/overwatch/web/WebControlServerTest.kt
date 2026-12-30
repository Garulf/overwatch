package com.garulf.overwatch.web

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.backup.BackupFile
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.LauncherSection
import com.garulf.overwatch.backup.RestoreCategory
import com.garulf.overwatch.backup.RestoreRequest
import com.garulf.overwatch.backup.RestoreSelection
import com.garulf.overwatch.backup.share.rawExchange
import com.garulf.overwatch.backup.share.statusLine
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.web.registry.ActionResult
import com.garulf.overwatch.web.registry.EntryContext
import com.garulf.overwatch.web.registry.Gate
import com.garulf.overwatch.web.registry.Kind
import com.garulf.overwatch.web.registry.Scope
import com.garulf.overwatch.web.registry.SettingEntry
import com.garulf.overwatch.web.registry.SettingsRegistry
import com.garulf.overwatch.web.registry.WriteResult
import java.io.File
import java.net.ServerSocket
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebControlServerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = storeScope, produceFile = { File(folder.root, "phones.preferences_pb") })
    }
    private val pairings by lazy { PhonePairings(store, SecureRandom(), System::currentTimeMillis) }

    private val kid = Profile(ProfileId("kid"), "Kid", AvatarArt.ORBIT, AccentColor.GREEN, pinHash = null, plexUser = null)
    private val profiles = MutableStateFlow(listOf(OWNER_SEED.copy(pinHash = "owner-hash"), kid))
    private val tvs = MutableStateFlow(emptyList<LinkedTv>())
    private val active = MutableStateFlow(OWNER_PROFILE)
    private val lowEffects = MutableStateFlow(false)
    private val locks = MutableStateFlow(SettingsLocks())
    private val ownerToggle = MutableStateFlow(false)
    private val nicknames = MutableStateFlow(mapOf<String, String>())
    private val pinChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val exports = mutableListOf<Boolean>()
    private val uploads = mutableListOf<String>()
    private val imports = mutableListOf<RestoreRequest>()
    private val sample = BackupFile(
        2, "2026-01-01T00:00:00Z", "Den",
        LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
        emptyList(),
    )

    private val registry = SettingsRegistry(
        listOf(
            entry("about.version", SettingsCategory.ABOUT, Kind.Info, read = { flowOf(JsonPrimitive("Version 1.0")) }),
            toggle(
                "integrations.toggle", SettingsCategory.INTEGRATIONS, Gate.OWNER, ownerToggle,
                actions = mapOf(
                    "reset" to { _, _ ->
                        ownerToggle.value = false
                        ActionResult.Ok()
                    },
                ),
            ),
            toggle("appearance.lowEffects", SettingsCategory.APPEARANCE, Gate.AREA, lowEffects),
            entry(
                "profiles.nickname", SettingsCategory.PROFILES, Kind.Text("Nickname"), scope = Scope.PERSON,
                read = { ctx -> nicknames.map { JsonPrimitive(it[ctx.person.value].orEmpty()) } },
                write = { ctx, value ->
                    nicknames.update { it + (ctx.person.value to value.jsonPrimitive.content) }
                    WriteResult.Ok
                },
                actions = mapOf(
                    "clear" to { ctx, _ ->
                        nicknames.update { it - ctx.person.value }
                        ActionResult.Ok()
                    },
                ),
            ),
            entry(
                "appearance.flow", SettingsCategory.APPEARANCE, Kind.Flow, read = { flowOf(JsonPrimitive("idle")) },
                actions = mapOf(
                    "fail" to { _, _ -> ActionResult.Invalid("Nope.") },
                    "gone" to { _, _ -> ActionResult.Stale },
                    "echo" to { _, args -> ActionResult.Ok(args) },
                    "slow" to { _, _ ->
                        delay(5_000)
                        ActionResult.Ok()
                    },
                ),
            ),
        ),
    )

    private val actions = SettingsActions({}, {}, {}, { emptyList() }, {}, {}, {})
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))

    private val servers = mutableListOf<WebControlServer>()
    private lateinit var http: WebHttp

    private fun entry(
        id: String,
        category: SettingsCategory,
        kind: Kind,
        gate: Gate = Gate.NONE,
        scope: Scope = Scope.DEVICE,
        read: (EntryContext) -> kotlinx.coroutines.flow.Flow<kotlinx.serialization.json.JsonElement>,
        write: (suspend (EntryContext, kotlinx.serialization.json.JsonElement) -> WriteResult)? = null,
        actions: Map<String, suspend (EntryContext, kotlinx.serialization.json.JsonObject) -> ActionResult> = emptyMap(),
    ) = SettingEntry(id, category, id, null, gate, scope, kind, emptySet(), read, write, actions)

    private fun toggle(
        id: String,
        category: SettingsCategory,
        gate: Gate,
        state: MutableStateFlow<Boolean>,
        actions: Map<String, suspend (EntryContext, kotlinx.serialization.json.JsonObject) -> ActionResult> = emptyMap(),
    ) = entry(
        id, category, Kind.Toggle, gate = gate, actions = actions,
        read = { state.map { JsonPrimitive(it) } },
        write = { _, value ->
            state.value = value.jsonPrimitive.boolean
            WriteResult.Ok
        },
    )

    private fun newServer(requestDeadlineMs: Long = 20_000): WebControlServer {
        val unlocks = OwnerUnlocks(
            pins = PinChecker { _, pin -> if (pin == "1234") PinCheck.Ok else PinCheck.Wrong },
            ownerHasPin = { profiles.value.first { it.id == OWNER_PROFILE }.hasPin },
            clock = System::currentTimeMillis,
        )
        unlocks.lockOn(pinChanges, scope)
        val context = WebContext(
            tvName = { "Den" },
            linkedTvs = tvs,
            activeProfile = active,
            profiles = profiles,
            contextFor = { person, client -> EntryContext(person, actions, settings, null, client, active) },
            exportBackup = { secrets ->
                exports += secrets
                """{"schemaVersion":2}"""
            },
            backupFileName = { "overwatch-den.json" },
            previewBackup = { _, text ->
                uploads += text
                DecodeResult.Ok(sample, previewId = "preview")
            },
            importBackup = { _, request ->
                imports += request
                ImportResult.Applied("undo.json")
            },
            locks = locks,
        )
        val assets = mapOf("index.html" to "<html>Overwatch</html>", "app.js" to "go()")
        return WebControlServer(
            registry, pairings, WebGuard(pairings::verify) { null }, unlocks, context, assets::get, scope,
            requestDeadlineMs = requestDeadlineMs,
            readFont = { font -> File("src/main/res/font/${font.file}").readBytes() },
        ).also { servers += it }
    }

    @Before
    fun setUp() {
        http = WebHttp(newServer().start(0))
    }

    @After
    fun tearDown() {
        servers.forEach { it.stop() }
        scope.cancel()
        storeScope.cancel()
    }

    private fun state(person: String? = null) = http.get("/api/state" + (person?.let { "?person=$it" } ?: "")).also {
        assertEquals(it.body, 200, it.code)
    }.json

    private fun entries(state: kotlinx.serialization.json.JsonObject) =
        state["categories"]!!.jsonArray.flatMap { it.jsonObject["entries"]!!.jsonArray }.associateBy { it.jsonObject["id"]!!.jsonPrimitive.content }

    private fun set(id: String, value: String, person: String? = null) =
        http.post("/api/set", """{"id":"$id",${person?.let { "\"person\":\"$it\"," } ?: ""}"value":$value}""")

    private fun unlock(pin: String = "1234") = http.post("/api/unlock", """{"pin":"$pin"}""")

    @Test
    fun unpairedStateIs401() {
        assertEquals(401, http.get("/api/state").code)
        assertEquals(401, http.post("/api/remote", """{"action":"search","text":"films"}""").code)
        assertEquals(401, http.post("/api/set", """{"id":"appearance.lowEffects","value":true}""").code)
        assertFalse(lowEffects.value)
    }

    @Test
    fun pairedPhoneNeedsAForegroundLauncherForRemoteActions() {
        http.pair(pairings)
        assertEquals(409, http.post("/api/remote", """{"action":"open","text":"films"}""").code)
    }

    @Test
    fun pairSetsCookie() {
        val offer = pairings.offer()
        val reply = http.post("/api/pair", """{"code":"${offer.code}"}""")
        assertEquals(200, reply.code)
        val cookie = reply.headers["Set-Cookie"]!!
        assertTrue(cookie, Regex("""ow_phone=[A-Za-z0-9_-]{43}; HttpOnly; SameSite=Strict; Path=/; Max-Age=31536000""").matches(cookie))
        http.cookie = cookie.substringBefore(';')
        assertEquals(200, http.get("/api/state").code)
    }

    @Test
    fun pairWrongCodeIs403() {
        val offer = pairings.offer()
        val wrong = if (offer.code == "000000") "000001" else "000000"
        val reply = http.post("/api/pair", """{"code":"$wrong"}""")
        assertEquals(403, reply.code)
        assertEquals(null, reply.headers["Set-Cookie"])
    }

    @Test
    fun pairRedeemFailureIs500() {
        runBlocking { store.edit { it[stringPreferencesKey("paired_phones")] = "not json" } }
        val offer = pairings.offer()
        val reply = http.post("/api/pair", """{"code":"${offer.code}"}""")
        assertEquals(500, reply.code)
        assertEquals("Something went wrong.", reply.json["error"]!!.jsonPrimitive.content)
    }

    @Test
    fun pageAndAssetsServed() {
        val page = http.get("/")
        assertEquals(200, page.code)
        assertEquals("text/html; charset=utf-8", page.headers["Content-Type"])
        assertEquals(200, http.get("/pair").code)
        val script = http.get("/app.js")
        assertEquals("go()", script.body)
        assertEquals("text/javascript; charset=utf-8", script.headers["Content-Type"])
        assertEquals(404, http.get("/app.css").code)
    }

    @Test
    fun onlyPairedPhonesCanReadTheRemoteFonts() {
        assertEquals(401, http.get("/fonts/atkinson_next_regular.ttf").code)
        http.pair(pairings)
        val fonts = listOf("atkinson_next_regular", "atkinson_next_medium", "bricolage_semibold", "bricolage_extrabold")
        for (name in fonts) {
            val reply = http.get("/fonts/$name.ttf")
            assertEquals(200, reply.code)
            assertEquals("font/ttf", reply.headers["Content-Type"])
            assertArrayEquals(File("src/main/res/font/$name.ttf").readBytes(), reply.bytes)
        }
        assertEquals(404, http.get("/fonts/phosphor_bold.ttf").code)
        assertEquals(404, http.post("/fonts/atkinson_next_regular.ttf", "").code)
    }

    @Test
    fun stateListsCategoriesInTvOrder() {
        http.pair(pairings)
        val state = state()
        val categories = state["categories"]!!.jsonArray.map { it.jsonObject }
        assertEquals(listOf("profiles", "integrations", "appearance", "about"), categories.map { it["id"]!!.jsonPrimitive.content })
        assertEquals("Integrations", categories[1]["label"]!!.jsonPrimitive.content)
        assertTrue(categories[1]["gated"]!!.jsonPrimitive.boolean)
        val appearance = categories[2]["entries"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content }
        assertEquals(listOf("appearance.lowEffects", "appearance.flow"), appearance)
        assertEquals("Den", state["tv"]!!.jsonPrimitive.content)
        assertEquals("owner", state["active"]!!.jsonPrimitive.content)
        assertEquals("owner", state["editingFor"]!!.jsonPrimitive.content)
        assertEquals(listOf("owner", "kid"), state["people"]!!.jsonArray.map { it.jsonObject["id"]!!.jsonPrimitive.content })
        assertTrue(state["ownerHasPin"]!!.jsonPrimitive.boolean)
        assertFalse(state["unlocked"]!!.jsonPrimitive.boolean)
        val byId = entries(state)
        val gated = byId.getValue("integrations.toggle").jsonObject
        assertTrue(gated["readOnly"]!!.jsonPrimitive.boolean)
        assertEquals("owner", gated["gate"]!!.jsonPrimitive.content)
        assertEquals("toggle", gated["kind"]!!.jsonPrimitive.content)
        assertFalse(byId.getValue("appearance.lowEffects").jsonObject["readOnly"]!!.jsonPrimitive.boolean)
        assertEquals("Nickname", byId.getValue("profiles.nickname").jsonObject["placeholder"]!!.jsonPrimitive.content)
        assertEquals(listOf("fail", "gone", "echo", "slow"), byId.getValue("appearance.flow").jsonObject["actions"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun otherPersonEntriesAreReadOnlyWhileLocked() {
        http.pair(pairings)
        val kidState = state("kid")
        assertEquals("kid", kidState["editingFor"]!!.jsonPrimitive.content)
        assertTrue(entries(kidState).getValue("profiles.nickname").jsonObject["readOnly"]!!.jsonPrimitive.boolean)
        assertFalse(entries(kidState).getValue("appearance.lowEffects").jsonObject["readOnly"]!!.jsonPrimitive.boolean)
        assertEquals(403, set("profiles.nickname", "\"Ace\"", person = "kid").code)
        assertEquals(200, set("profiles.nickname", "\"Boss\"").code)
        assertEquals(mapOf("owner" to "Boss"), nicknames.value)
        assertEquals(404, http.get("/api/state?person=ghost").code)
    }

    @Test
    fun setChangesValueAndBumpsRevision() {
        http.pair(pairings)
        val before = state()["revision"]!!.jsonPrimitive.long
        val reply = set("appearance.lowEffects", "true")
        assertEquals(reply.body, 200, reply.code)
        val written = reply.json["revision"]!!.jsonPrimitive.long
        assertTrue(written > before)
        assertTrue(lowEffects.value)
        val after = state()
        assertTrue(after["revision"]!!.jsonPrimitive.long > written)
        assertTrue(entries(after).getValue("appearance.lowEffects").jsonObject["value"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun malformedBodyIs400() {
        http.pair(pairings)
        assertEquals(400, http.post("/api/set", "{not json").code)
        assertEquals(400, http.post("/api/set", "[1]").code)
        assertEquals(400, set("no.such", "true").code)
    }

    @Test
    fun oversizedBodyIs413() {
        http.pair(pairings)
        assertEquals(413, http.post("/api/set", "x".repeat(65_537)).code)
        unlock()
        assertEquals(413, http.post("/api/backup", "x".repeat(1_048_577)).code)
        assertTrue(uploads.isEmpty())
    }

    @Test
    fun areaEntriesFollowTheOwnersLocks() {
        http.pair(pairings)
        assertEquals(200, set("appearance.lowEffects", "true").code)
        locks.value = SettingsLocks(locked = setOf(SettingsArea.APPEARANCE))
        val appearance = state()["categories"]!!.jsonArray.map { it.jsonObject }.first { it["id"]!!.jsonPrimitive.content == "appearance" }
        assertTrue(appearance["gated"]!!.jsonPrimitive.boolean)
        assertEquals(403, set("appearance.lowEffects", "false").code)
        assertTrue(lowEffects.value)
        assertEquals(200, unlock().code)
        assertEquals(200, set("appearance.lowEffects", "false").code)
        assertFalse(lowEffects.value)
    }

    @Test
    fun gatedSetIs403UntilUnlock() {
        http.pair(pairings)
        val locked = set("integrations.toggle", "true")
        assertEquals(403, locked.code)
        assertEquals("locked", locked.json["error"]!!.jsonPrimitive.content)
        val wrong = unlock("9999")
        assertEquals(403, wrong.code)
        assertEquals("Wrong PIN.", wrong.json["error"]!!.jsonPrimitive.content)
        assertEquals(403, set("integrations.toggle", "true").code)
        assertFalse(ownerToggle.value)
    }

    @Test
    fun unlockThenGatedSetWorks() {
        http.pair(pairings)
        assertEquals(200, unlock().code)
        assertEquals(200, set("integrations.toggle", "true").code)
        assertTrue(ownerToggle.value)
        val state = state()
        assertTrue(state["unlocked"]!!.jsonPrimitive.boolean)
        assertFalse(entries(state).getValue("integrations.toggle").jsonObject["readOnly"]!!.jsonPrimitive.boolean)
        assertEquals(200, set("profiles.nickname", "\"Ace\"", person = "kid").code)
        assertEquals(200, http.post("/api/lock", "{}").code)
        assertEquals(403, set("integrations.toggle", "false").code)
    }

    @Test
    fun noOwnerPinLeavesGatesOpen() {
        profiles.value = listOf(OWNER_SEED, kid)
        http.pair(pairings)
        assertTrue(state()["unlocked"]!!.jsonPrimitive.boolean)
        assertEquals(200, set("integrations.toggle", "true").code)
    }

    @Test
    fun ownerPinChangeLocksPhones() {
        http.pair(pairings)
        assertEquals(200, unlock().code)
        assertEquals(200, set("integrations.toggle", "true").code)
        val deadline = System.currentTimeMillis() + 3_000
        while (pinChanges.subscriptionCount.value == 0 && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(pinChanges.tryEmit(Unit))
        while (state()["unlocked"]!!.jsonPrimitive.boolean && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(403, set("integrations.toggle", "false").code)
        assertTrue(ownerToggle.value)
    }

    @Test
    fun linkedTvsUpdateOnThePairedStreamWithoutASettingsChange() {
        assertEquals(401, http.get("/api/events").code)
        http.pair(pairings)
        http.events("/api/events").use { events ->
            assertTrue(events.next()!!["tvs"]!!.jsonArray.isEmpty())
            tvs.value = listOf(LinkedTv("Kitchen", PhoneAccessAddress("192.168.1.5", 8756)))
            val update = events.next()!!
            assertTrue(update["values"]!!.jsonObject.isEmpty())
            val tv = update["tvs"]!!.jsonArray.single().jsonObject
            assertEquals("Kitchen", tv["name"]!!.jsonPrimitive.content)
            assertEquals("http://192.168.1.5:8756", tv["url"]!!.jsonPrimitive.content)
            tvs.value = emptyList()
            assertTrue(events.next()!!["tvs"]!!.jsonArray.isEmpty())
        }
    }

    @Test
    fun eventsDeliverTvSideChange() {
        http.pair(pairings)
        http.events("/api/events").use { events ->
            assertEquals(200, events.code)
            assertEquals("text/event-stream", events.contentType)
            val first = events.next()!!
            val values = first["values"]!!.jsonObject
            assertEquals(
                setOf("about.version", "integrations.toggle", "appearance.lowEffects", "profiles.nickname", "appearance.flow"),
                values.keys,
            )
            lowEffects.value = true
            val second = events.next()!!
            assertEquals(mapOf("appearance.lowEffects" to JsonPrimitive(true)), second["values"]!!.jsonObject.toMap())
            assertTrue(second["revision"]!!.jsonPrimitive.long > first["revision"]!!.jsonPrimitive.long)
        }
    }

    @Test
    fun actionErrorIs400WithMessage() {
        http.pair(pairings)
        val failed = http.post("/api/action", """{"id":"appearance.flow","action":"fail","args":{}}""")
        assertEquals(400, failed.code)
        assertEquals("Nope.", failed.json["error"]!!.jsonPrimitive.content)
        assertEquals(400, http.post("/api/action", """{"id":"appearance.flow","action":"nope"}""").code)
        val echoed = http.post("/api/action", """{"id":"appearance.flow","action":"echo","args":{"a":1}}""")
        assertEquals(200, echoed.code)
        assertEquals(1, echoed.json["result"]!!.jsonObject["a"]!!.jsonPrimitive.long.toInt())
    }

    @Test
    fun staleActionIs409() {
        http.pair(pairings)
        val stale = http.post("/api/action", """{"id":"appearance.flow","action":"gone"}""")
        assertEquals(409, stale.code)
        val entry = stale.json["entry"]!!.jsonObject
        assertEquals("appearance.flow", entry["id"]!!.jsonPrimitive.content)
        assertEquals("idle", entry["value"]!!.jsonPrimitive.content)
    }

    @Test
    fun backupWithSecretsNeedsUnlock() {
        http.pair(pairings)
        assertEquals(403, http.get("/api/backup?secrets=1").code)
        assertEquals(403, http.get("/api/backup?secrets=0").code)
        assertTrue(exports.isEmpty())
        unlock()
        val download = http.get("/api/backup?secrets=1")
        assertEquals(200, download.code)
        assertEquals("""{"schemaVersion":2}""", download.body)
        assertEquals("attachment; filename=\"overwatch-den.json\"", download.headers["Content-Disposition"])
        assertEquals(listOf(true), exports)
    }

    @Test
    fun phoneConfirmRejectsStaleMalformedAndUnavailableChoicesWithoutFallingBackToFull() {
        http.pair(pairings)
        unlock()
        val preview = http.post("/api/backup", "{}")
        val id = preview.json.getValue("previewId").jsonPrimitive.content
        val path = "/api/backup/confirm"
        val invalid = listOf(
            "{}", """{"full":true}""", """{"categories":["HOME"]}""", """{"previewId":"$id"}""",
            """{"previewId":"stale","full":true}""", """{"previewId":"$id","full":"true"}""",
        )
        for (body in invalid) {
            assertEquals(400, http.post(path, body).code)
        }
        assertEquals(400, http.post(path, """{"previewId":"stale","categories":["HOME"]}""").code)
        for (selection in listOf("[]", "null", "true", """["REMOTE"]""", """["HOME","UNKNOWN"]""", """["HOME","HOME"]""")) {
            assertEquals(400, http.post(path, """{"previewId":"$id","categories":$selection}""").code)
        }
        assertEquals(400, http.post(path, """{"previewId":"$id","full":true,"categories":["HOME"]}""").code)
        assertTrue(imports.isEmpty())
        assertEquals(200, http.post(path, """{"previewId":"$id","categories":["HOME"]}""").code)
        assertEquals(RestoreSelection.Only(setOf(RestoreCategory.HOME)), imports.single().selection)
        assertEquals(400, http.post(path, "{}").code)
    }

    @Test
    fun lockingThePhoneAfterUploadBlocksConfirmationEvenWithBackupOpen() {
        http.pair(pairings)
        locks.value = SettingsLocks(locked = emptySet())
        unlock()
        val preview = http.post("/api/backup", "{}")
        val id = preview.json.getValue("previewId").jsonPrimitive.content
        assertEquals(200, http.post("/api/lock", "{}").code)
        val response = http.post("/api/backup/confirm", """{"previewId":"$id","full":true}""")
        assertEquals(403, response.code)
        assertTrue(imports.isEmpty())
    }

    @Test
    fun uploadPreviewThenConfirmImports() {
        http.pair(pairings)
        assertEquals(403, http.post("/api/backup", "{}").code)
        unlock()
        val text = """{"schemaVersion":2,"device":"Den"}"""
        val preview = http.post("/api/backup", text)
        assertEquals(preview.body, 200, preview.code)
        assertTrue(preview.json["ok"]!!.jsonPrimitive.boolean)
        assertEquals("Den", preview.json["device"]!!.jsonPrimitive.content)
        assertEquals(listOf(text), uploads)
        assertTrue(imports.isEmpty())
        val id = preview.json.getValue("previewId").jsonPrimitive.content
        val confirm = http.post("/api/backup/confirm", """{"previewId":"$id","full":true}""")
        assertEquals(confirm.body, 200, confirm.code)
        assertEquals("Imported. Undo with undo.json", confirm.json["message"]!!.jsonPrimitive.content)
        assertEquals(sample, imports.single().preview.backup)
        assertEquals(RestoreSelection.Full, imports.single().selection)
        assertEquals(400, http.post("/api/backup/confirm", "{}").code)
    }

    @Test
    fun phonesListAndForgetNeedsUnlock() {
        http.pair(pairings)
        val phones = http.get("/api/phones")
        assertEquals(200, phones.code)
        val list = kotlinx.serialization.json.Json.parseToJsonElement(phones.body).jsonArray
        assertEquals(1, list.size)
        val me = list[0].jsonObject
        assertTrue(me["current"]!!.jsonPrimitive.boolean)
        val id = me["id"]!!.jsonPrimitive.content
        assertEquals(403, http.post("/api/forget", """{"id":"$id"}""").code)
        unlock()
        assertEquals(200, http.post("/api/forget", """{"id":"$id"}""").code)
        assertEquals(401, http.get("/api/state").code)
    }

    @Test
    fun rebindHostIs421() {
        val port = http.url("").substringAfterLast(':').toInt()
        val response = rawExchange(port, "GET /api/state HTTP/1.1\r\nHost: evil.example\r\n\r\n")
        assertTrue(statusLine(response), statusLine(response).contains("421"))
    }

    @Test
    fun portFallsBackWhenBusy() {
        ServerSocket(0).use { busy ->
            val taken = busy.localPort
            val port = newServer().start(taken, attempts = 6)
            assertTrue("bound $port", port in (taken + 1)..(taken + 5))
        }
    }

    private fun myPhoneId(): String =
        kotlinx.serialization.json.Json.parseToJsonElement(http.get("/api/phones").body).jsonArray
            .map { it.jsonObject }.first { it["current"]!!.jsonPrimitive.boolean }["id"]!!.jsonPrimitive.content

    @Test
    fun streamEndsAfterApiForget() {
        http.pair(pairings)
        unlock()
        val id = myPhoneId()
        http.events("/api/events").use { events ->
            assertTrue(events.next() != null)
            assertFalse(events.awaitEnd(300))
            assertEquals(200, http.post("/api/forget", """{"id":"$id"}""").code)
            assertTrue("stream still open after forget", events.awaitEnd(3_000))
        }
    }

    @Test
    fun streamEndsWhenPhoneForgottenOnTv() {
        http.pair(pairings)
        val id = myPhoneId()
        http.events("/api/events").use { events ->
            assertTrue(events.next() != null)
            assertFalse(events.awaitEnd(300))
            runBlocking { pairings.forget(id) }
            assertTrue("stream still open after forget", events.awaitEnd(3_000))
        }
    }

    @Test
    fun slowActionIs503() {
        val quick = WebHttp(newServer(requestDeadlineMs = 2_000).start(0))
        quick.pair(pairings)
        val started = System.currentTimeMillis()
        val reply = quick.post("/api/action", """{"id":"appearance.flow","action":"slow"}""")
        assertEquals(503, reply.code)
        assertEquals("The TV took too long. Try again.", reply.json["error"]!!.jsonPrimitive.content)
        assertTrue(System.currentTimeMillis() - started < 2_000)
    }

    @Test
    fun gatedActionIs403WhileLocked() {
        http.pair(pairings)
        ownerToggle.value = true
        val locked = http.post("/api/action", """{"id":"integrations.toggle","action":"reset"}""")
        assertEquals(403, locked.code)
        assertEquals("locked", locked.json["error"]!!.jsonPrimitive.content)
        assertTrue(ownerToggle.value)
        unlock()
        assertEquals(200, http.post("/api/action", """{"id":"integrations.toggle","action":"reset"}""").code)
        assertFalse(ownerToggle.value)
    }

    @Test
    fun otherPersonActionIs403WhileLocked() {
        http.pair(pairings)
        nicknames.value = mapOf("owner" to "Boss", "kid" to "Ace")
        val locked = http.post("/api/action", """{"id":"profiles.nickname","person":"kid","action":"clear"}""")
        assertEquals(403, locked.code)
        assertEquals(mapOf("owner" to "Boss", "kid" to "Ace"), nicknames.value)
        assertEquals(200, http.post("/api/action", """{"id":"profiles.nickname","action":"clear"}""").code)
        assertEquals(mapOf("kid" to "Ace"), nicknames.value)
    }

    @Test
    fun postWithoutHeaderIs403() {
        http.pair(pairings)
        val client = okhttp3.OkHttpClient()
        val request = okhttp3.Request.Builder().url(http.url("/api/set"))
            .header("Cookie", http.cookie!!)
            .post("""{"id":"appearance.lowEffects","value":true}""".toRequestBody("application/json".toMediaType()))
            .build()
        client.newCall(request).execute().use { assertEquals(403, it.code) }
        assertFalse(lowEffects.value)
    }
}
