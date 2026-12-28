package com.garulf.overwatch.web.registry

import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.PairingState
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.ServerChoice
import com.garulf.overwatch.plex.SignInState
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.GridActions
import com.garulf.overwatch.settings.ui.HomeAssistantActions
import com.garulf.overwatch.settings.ui.MoonlightActions
import com.garulf.overwatch.settings.ui.PlexActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SteamActions
import com.garulf.overwatch.settings.ui.YouTubeAccountActions
import com.garulf.overwatch.settings.ui.YouTubeActions
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.settings.ui.SYNCED_CHANNEL_PROMPT
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.SyncResult
import com.garulf.overwatch.youtube.YouTubeStatus
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeSignInState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntegrationEntriesTest {
    private val plexState = MutableStateFlow<SignInState>(SignInState.Idle)
    private val plexStatus = MutableStateFlow<PlexStatus>(PlexStatus.SignedOut)
    private var chosen: String? = null
    private var steamKeyResult: String? = null
    private val steamKeySet = MutableStateFlow(true)
    private var gridResult: String? = null
    private val gridCalls = mutableListOf<String?>()
    private val homeAddress = MutableStateFlow<String?>(null)
    private var homeToken: String? = null
    private val pairing = MutableStateFlow<PairingState>(PairingState.Idle)
    private val clientSet = MutableStateFlow(true)
    private val signIn = MutableStateFlow<YouTubeSignInState>(YouTubeSignInState.Idle)
    private var addError: String? = null
    private val locations = mutableListOf<GeoLocation?>()
    private val searches = mutableMapOf(
        "paris" to listOf(GeoLocation("Paris", "Ile-de-France", "France", 48.85, 2.35)),
        "rome" to listOf(GeoLocation("Rome", "Lazio", "Italy", 41.9, 12.5)),
    )
    private val channels = MutableStateFlow(listOf(ChannelInfo(ChannelId("UC" + "a".repeat(22)), "Chan", null, null, false)))
    private val removedChannels = mutableListOf<ChannelId>()
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))

    private val actions = SettingsActions(
        setUnit = {},
        setLocation = { locations += it },
        setLowEffects = {},
        searchPlaces = { query -> searches.getValue(query) },
        unhide = {},
        launchSettings = {},
        openMenu = {},
        plex = PlexActions(
            plexState, plexStatus, flowOf("Den"), {}, {}, { chosen = it }, {},
            setBuiltInPlayer = { settings.value = settings.value.copy(builtInPlexPlayer = it) },
        ),
        steam = SteamActions(
            status = MutableStateFlow(SteamStatus.Ready),
            keySet = steamKeySet,
            steamId = flowOf("76561190000000000"),
            saveKey = { steamKeyResult },
            saveSteamId = { null },
            clearKey = {},
        ),
        grid = GridActions(
            enabled = MutableStateFlow(true),
            rejected = MutableStateFlow(false),
            setKey = { gridCalls += it; gridResult },
        ),
        homeAssistant = HomeAssistantActions(
            address = homeAddress,
            connect = { address, token ->
                if (token == "reject") {
                    "Invalid token."
                } else {
                    homeAddress.value = address
                    homeToken = token
                    null
                }
            },
            disconnect = {
                homeAddress.value = null
                homeToken = null
                null
            },
        ),
        moonlight = MoonlightActions(
            config = MutableStateFlow(GameHostConfig("10.0.0.5", name = "Desk")),
            paired = flowOf(false),
            pairing = pairing,
            moonlightInstalled = { true },
            setAddress = {},
            start = {},
            cancel = {},
            forget = {},
        ),
        youtube = YouTubeActions(
            status = flowOf(YouTubeStatus.NotSetUp),
            channels = channels,
            addChannel = { addError },
            removeChannel = { removedChannels += it },
            refresh = {},
            youtubeInstalled = { true },
            account = YouTubeAccountActions(
                clientSet = clientSet,
                saveClient = { _, _ -> null },
                clearClient = {},
                account = flowOf(YouTubeAccount(refreshToken = "SECRET-REFRESH", accountTitle = "Pat")),
                syncedCount = flowOf(3),
                signIn = signIn,
                start = {},
                cancel = {},
                syncNow = { SyncResult.Synced(3) },
                signOut = {},
            ),
        ),
    )

    private class FakeStatus(enabled: Boolean) : StatusControls {
        val state = MutableStateFlow(StatusSettings(enabled = enabled))
        override val settings: Flow<StatusSettings> = state
        override fun edit(transform: (StatusSettings) -> StatusSettings) = Unit
        override val indicators: Flow<List<Indicator>> = flowOf(emptyList())
        override val overlayGranted: Flow<Boolean> = flowOf(true)
        override val usageGranted: Flow<Boolean> = flowOf(true)
        override val receiverEnabled: Flow<Boolean> = flowOf(true)
        override fun enableReceiver(on: Boolean) = Unit
        override val doorbellCameraSet: Flow<Boolean> = flowOf(false)
        override fun setDoorbellCamera(url: String) = Unit
        override val launchableApps: Flow<List<Pair<String, String>>> = flowOf(emptyList())
    }

    private val registry = SettingsRegistry(integrationEntries())

    private fun context(client: String = "", status: StatusControls? = null) =
        EntryContext(OWNER_PROFILE, actions, settings, status, client, flowOf(OWNER_PROFILE))

    private fun entry(id: String) = registry.entry(id) ?: error("no entry $id")

    private fun read(id: String, ctx: EntryContext = context()): JsonElement = runBlocking { entry(id).read(ctx).first() }

    private fun act(id: String, action: String, args: JsonObject = JsonObject(emptyMap()), ctx: EntryContext = context()) =
        runBlocking { entry(id).actions.getValue(action)(ctx, args) }

    @Test
    fun plexCodeStateSerializesLink() {
        plexState.value = SignInState.ShowCode("AB12", 1234L)
        val state = read("plex.account").jsonObject.getValue("state").jsonObject
        assertEquals("code", state.getValue("step").jsonPrimitive.content)
        assertEquals("AB12", state.getValue("code").jsonPrimitive.content)
        assertEquals("https://plex.tv/link", state.getValue("link").jsonPrimitive.content)
        assertEquals(1234L, state.getValue("expiresAt").jsonPrimitive.content.toLong())
    }

    @Test
    fun plexPlayerUsesOwnerGatedDeviceToggle() = runBlocking {
        val player = entry("plex.builtInPlayer")
        assertEquals(Gate.AREA, player.gate)
        assertEquals(Scope.DEVICE, player.scope)
        assertEquals(JsonPrimitive(false), player.read(context()).first())
        val write = requireNotNull(player.write)
        assertTrue(write(context(), JsonPrimitive("true")) is WriteResult.Invalid)
        assertEquals(WriteResult.Ok, write(context(), JsonPrimitive(true)))
        assertEquals(JsonPrimitive(true), player.read(context()).first())
    }

    @Test
    fun plexChooseCallsAction() {
        plexState.value = SignInState.ChooseServer(listOf(ServerChoice("m1", "Den")))
        assertEquals(ActionResult.Ok(), act("plex.account", "choose", buildJsonObject { put("id", "m1") }))
        assertEquals("m1", chosen)
        assertTrue(act("plex.account", "choose") is ActionResult.Invalid)
    }

    @Test
    fun steamKeyReadIsBooleanOnly() {
        assertEquals(buildJsonObject { put("set", true) }, read("steam.apiKey"))
    }

    @Test
    fun steamKeyWriteErrorIsInvalid() = runBlocking {
        steamKeyResult = "A Steam Web API key is 32 letters and numbers."
        val result = entry("steam.apiKey").write!!(context(), JsonPrimitive("nope"))
        assertEquals(WriteResult.Invalid("A Steam Web API key is 32 letters and numbers."), result)
        steamKeyResult = null
        assertEquals(WriteResult.Ok, entry("steam.apiKey").write!!(context(), JsonPrimitive("good")))
    }

    @Test
    fun gridKeyRejectionIsInvalid() = runBlocking {
        gridResult = "SteamGridDB rejected that key."
        assertEquals(
            WriteResult.Invalid("SteamGridDB rejected that key."),
            entry("steamgrid.key").write!!(context(), JsonPrimitive("k")),
        )
        gridResult = null
        assertEquals(ActionResult.Ok(), act("steamgrid.key", "clear"))
        assertEquals(null, gridCalls.last())
        assertEquals(buildJsonObject { put("set", true); put("rejected", false) }, read("steamgrid.key"))
    }

    @Test
    fun moonlightPinStateSerializes() {
        pairing.value = PairingState.ShowPin("4821", "Desk")
        val json = read("moonlight.pairing").jsonObject
        val state = json.getValue("state").jsonObject
        assertEquals("pin", state.getValue("step").jsonPrimitive.content)
        assertEquals("4821", state.getValue("pin").jsonPrimitive.content)
        assertEquals("Desk", state.getValue("host").jsonPrimitive.content)
        assertEquals(true, json.getValue("installed").jsonPrimitive.content.toBoolean())
    }

    @Test
    fun youtubeClientReadHasNoSecret() {
        val text = read("youtube.client").toString() + read("youtube.account").toString()
        assertEquals(buildJsonObject { put("set", true) }, read("youtube.client"))
        assertFalse(text.contains("SECRET-REFRESH"))
        assertFalse(text.contains("refreshToken"))
        assertTrue(text.contains("Pat"))
    }

    @Test
    fun youtubeAddChannelErrorIsInvalid() {
        addError = "That channel is already added."
        assertEquals(
            ActionResult.Invalid("That channel is already added."),
            act("youtube.channels", "add", buildJsonObject { put("text", "x") }),
        )
        addError = null
        assertEquals(ActionResult.Ok(), act("youtube.channels", "add", buildJsonObject { put("text", "x") }))
    }

    @Test
    fun weatherSetUsesThisPhonesLastSearch() {
        val a = context("phone-a")
        val b = context("phone-b")
        act("weather.location", "search", buildJsonObject { put("query", "paris") }, a)
        act("weather.location", "search", buildJsonObject { put("query", "rome") }, b)
        act("weather.location", "set", buildJsonObject { put("index", 0) }, a)
        assertEquals("Paris", locations.last()?.name)
        act("weather.location", "set", buildJsonObject { put("index", 0) }, b)
        assertEquals("Rome", locations.last()?.name)
        assertTrue(act("weather.location", "set", buildJsonObject { put("index", 5) }, a) is ActionResult.Invalid)
        assertTrue(act("weather.location", "set", buildJsonObject { put("index", 0) }, context("stranger")) is ActionResult.Invalid)
        act("weather.location", "clear", ctx = a)
        assertEquals(null, locations.last())
    }

    @Test
    fun flowStepsFromTvAppearOnRead() {
        val seen = mutableListOf<String>()
        runBlocking {
            val flow = entry("plex.account").read(context())
            plexState.value = SignInState.RequestingCode
            seen += flow.first().jsonObject.getValue("state").jsonObject.getValue("step").jsonPrimitive.content
            plexState.value = SignInState.Failed("Nope")
            seen += flow.first().jsonObject.getValue("state").jsonObject.getValue("step").jsonPrimitive.content
            signIn.value = YouTubeSignInState.ShowCode("WXYZ", "https://google.com/device", 99L)
        }
        assertEquals(listOf("requesting", "failed"), seen)
        val code = read("youtube.account").jsonObject.getValue("state").jsonObject
        assertEquals("https://google.com/device", code.getValue("link").jsonPrimitive.content)
        assertEquals("WXYZ", code.getValue("code").jsonPrimitive.content)
    }

    @Test
    fun directHomeAssistantConnectionRequiresBothFieldsAndNeverReadsCredentials() = runBlocking {
        val connection = entry("homeAssistant.connection")
        assertEquals(Gate.AREA, connection.gate)
        assertEquals(Scope.DEVICE, connection.scope)
        assertEquals(Kind.Secret, connection.kind)
        val ctx = context()
        val write = requireNotNull(connection.write)
        val unset = buildJsonObject { put("set", false) }
        assertEquals(unset, connection.read(ctx).first())
        fun credentials(address: String, token: String) = buildJsonObject {
            put("address", address)
            put("token", token)
        }
        assertTrue(write(ctx, JsonPrimitive("token")) is WriteResult.Invalid)
        assertTrue(write(ctx, credentials(" ", "token")) is WriteResult.Invalid)
        assertTrue(write(ctx, credentials("https://ha.example", " ")) is WriteResult.Invalid)
        assertEquals(null, homeAddress.value)
        assertEquals(WriteResult.Ok, write(ctx, credentials(" https://ha.example ", " example-token ")))
        assertEquals("https://ha.example", homeAddress.value)
        assertEquals("example-token", homeToken)
        assertEquals(buildJsonObject { put("set", true) }, connection.read(ctx).first())
        assertEquals(WriteResult.Invalid("Invalid token."), write(ctx, credentials("https://different.example", "reject")))
        assertEquals("https://ha.example", homeAddress.value)
        assertEquals("example-token", homeToken)
        assertEquals(ActionResult.Ok(), connection.actions.getValue("clear")(ctx, JsonObject(emptyMap())))
        assertEquals(unset, connection.read(ctx).first())
        assertEquals(null, homeToken)
    }

    @Test
    fun receiverToggleNeverReadsToken() {
        val json = read("statusReceiver.enabled", context(status = FakeStatus(enabled = false))).jsonObject
        assertEquals(setOf("enabled", "needsStatusBar"), json.keys)
        assertEquals("true", json.getValue("needsStatusBar").jsonPrimitive.content)
        assertEquals(setOf("enabled", "needsStatusBar"), (read("statusReceiver.enabled", context(status = FakeStatus(true))) as JsonObject).keys)
    }

    @Test
    fun removeSyncedChannelIsInvalid() {
        val synced = "UC" + "s".repeat(22)
        channels.value = listOf(
            ChannelInfo(ChannelId("UC" + "a".repeat(22)), "Chan", null, null, false),
            ChannelInfo(ChannelId(synced), "Sub", null, null, false, synced = true),
        )
        val rows = read("youtube.channels").jsonArray.map { it.jsonObject }
        assertEquals(listOf("false", "true"), rows.map { it.getValue("synced").jsonPrimitive.content })
        assertEquals(
            ActionResult.Invalid(SYNCED_CHANNEL_PROMPT),
            act("youtube.channels", "remove", buildJsonObject { put("id", synced) }),
        )
        assertEquals(ActionResult.Stale, act("youtube.channels", "remove", buildJsonObject { put("id", "UC" + "z".repeat(22)) }))
        assertEquals(emptyList<String>(), removedChannels)
        assertEquals(ActionResult.Ok(), act("youtube.channels", "remove", buildJsonObject { put("id", "UC" + "a".repeat(22)) }))
        assertEquals(1, removedChannels.size)
    }

    @Test
    fun noReadSerializesAJsonArrayOfSecrets() {
        registry.entries.forEach { entry ->
            val text = read(entry.id, context(status = FakeStatus(true))).toString()
            assertFalse(entry.id, text.contains("SECRET"))
        }
        assertTrue(read("youtube.channels") is JsonArray)
    }
}
