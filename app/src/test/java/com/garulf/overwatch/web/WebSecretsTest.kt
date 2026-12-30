package com.garulf.overwatch.web

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.cameras.FrigateConnect
import com.garulf.overwatch.cameras.FrigateDetails
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.SignInState
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.FrigateActions
import com.garulf.overwatch.settings.ui.MusicActions
import com.garulf.overwatch.settings.ui.GridActions
import com.garulf.overwatch.settings.ui.HomeAssistantActions
import com.garulf.overwatch.settings.ui.PlexActions
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SteamActions
import com.garulf.overwatch.settings.ui.YouTubeAccountActions
import com.garulf.overwatch.settings.ui.YouTubeActions
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.web.registry.EntryContext
import com.garulf.overwatch.web.registry.StatusControls
import com.garulf.overwatch.web.registry.buildRegistry
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WebSecretsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val plexToken = "PLEXTOKEN123"
    private val steamKey = "STEAMKEY456"
    private val gridKey = "GRIDKEY321"
    private val youtubeSecret = "YTSECRET789"
    private val receiverToken = "RECEIVERTOKEN654"
    private val homeToken = "HACONTROL321"
    private val homeUrl = "https://ha.example"
    private val homeAddress = MutableStateFlow<String?>(null)
    private val musicUrl = "http://10.77.88.99:8095"
    private val musicUser = "MUSICUSER33"
    private val musicPassword = "MUSICPASS44"
    private val musicAddress = MutableStateFlow<String?>(null)
    private val frigateUrl = "https://10.44.55.66:8971"
    private val frigateUser = "FRIGATEUSER11"
    private val frigatePassword = "FRIGATEPASS22"
    private val frigateDetails = MutableStateFlow<FrigateDetails?>(null)
    private val doorbellUrl = "https://door.example/DOORBELLPATH33.m3u8"
    private val pinHash = "pbkdf2:PINHASH987"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pairings by lazy {
        val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "phones.preferences_pb") })
        PhonePairings(store, SecureRandom(), System::currentTimeMillis)
    }

    private val kid = Profile(ProfileId("kid"), "Kid", AvatarArt.ORBIT, AccentColor.GREEN, pinHash = pinHash, plexUser = null)
    private val profiles = MutableStateFlow(listOf(OWNER_SEED.copy(pinHash = pinHash), kid))
    private val settings = MutableStateFlow(LauncherSettings(null, TemperatureUnit.CELSIUS, lowEffects = false))
    private val held = mutableMapOf("plex" to plexToken, "steam" to steamKey, "grid" to gridKey, "youtube" to youtubeSecret)

    private class FakeStatus(val receiverToken: String) : StatusControls {
        private val state = MutableStateFlow(StatusSettings(enabled = true))
        override val settings: Flow<StatusSettings> = state
        override fun edit(transform: (StatusSettings) -> StatusSettings) {
            state.value = transform(state.value).normalized()
        }
        override val indicators: Flow<List<Indicator>> = MutableStateFlow(listOf(Indicator("door", "Back door", "lock", 0, "open")))
        override val overlayGranted: Flow<Boolean> = MutableStateFlow(true)
        override val usageGranted: Flow<Boolean> = MutableStateFlow(true)
        override val receiverEnabled: Flow<Boolean> = MutableStateFlow(true)
        override fun enableReceiver(on: Boolean) = Unit
        private val doorbellUrl = MutableStateFlow("")
        override val doorbellCameraSet: Flow<Boolean> = doorbellUrl.map { it.isNotEmpty() }
        override fun setDoorbellCamera(url: String) {
            doorbellUrl.value = url
        }
        override val launchableApps: Flow<List<Pair<String, String>>> = MutableStateFlow(listOf("tv.app" to "App"))
    }

    private val status = FakeStatus(receiverToken)

    private val actions = SettingsActions(
        setUnit = {},
        setLocation = {},
        setLowEffects = { on -> settings.update { it.copy(lowEffects = on) } },
        searchPlaces = { emptyList() },
        unhide = {},
        launchSettings = {},
        openMenu = {},
        plex = PlexActions(
            state = MutableStateFlow(SignInState.Connected("Den Plex")),
            status = MutableStateFlow(PlexStatus.Ready),
            serverName = flowOf("Den Plex"),
            start = {},
            cancel = {},
            choose = { held["plex"] = it },
            signOut = {},
        ),
        steam = SteamActions(
            status = MutableStateFlow(SteamStatus.Ready),
            keySet = flowOf(true),
            steamId = flowOf("76561198000000000"),
            saveKey = { key -> held["steam"] = key; null },
            saveSteamId = { null },
            clearKey = {},
        ),
        grid = GridActions(enabled = flowOf(true), rejected = flowOf(false), setKey = { key -> held["grid"] = key.orEmpty(); null }),
        homeAssistant = HomeAssistantActions(
            address = homeAddress,
            connect = { url, token ->
                held["home"] = token
                homeAddress.value = url
                null
            },
        ),
        music = MusicActions(
            address = musicAddress,
            connect = { url, _, password ->
                held["music"] = password
                musicAddress.value = url
                null
            },
        ),
        frigate = FrigateActions(
            details = frigateDetails,
            connect = { url, _, password, _ ->
                held["frigate"] = password
                frigateDetails.value = FrigateDetails(url, admin = false)
                FrigateConnect.Connected
            },
        ),
        youtube = YouTubeActions.Unavailable.copy(
            account = YouTubeAccountActions.Unavailable.copy(
                clientSet = flowOf(true),
                saveClient = { _, secret -> held["youtube"] = secret; null },
                account = flowOf(YouTubeAccount(refreshToken = youtubeSecret, accountTitle = "Family")),
            ),
        ),
        profiles = ProfilesActions.Unavailable.copy(profiles = profiles, active = OWNER_PROFILE),
    )

    private val server by lazy {
        val unlocks = OwnerUnlocks(
            pins = PinChecker { _, pin -> if (pin == "1234") PinCheck.Ok else PinCheck.Wrong },
            ownerHasPin = { true },
            clock = System::currentTimeMillis,
        )
        val active = MutableStateFlow(OWNER_PROFILE)
        val context = WebContext(
            tvName = { "Den" },
            activeProfile = active,
            profiles = profiles,
            contextFor = { person, client -> EntryContext(person, actions, settings, status, client, active) },
            exportBackup = { error("not in this test") },
            backupFileName = { "unused.json" },
            previewBackup = { _, _ -> DecodeResult.Invalid("unused") },
            importBackup = { _, _ -> ImportResult.Invalid("unused") },
        )
        val registry = buildRegistry({ flowOf(emptyList()) }, { _, _ -> }, { false }, {}, version = "1.0")
        WebControlServer(registry, pairings, WebGuard(pairings::verify) { null }, unlocks, context, { null }, scope)
    }

    @After
    fun tearDown() {
        server.stop()
        scope.cancel()
    }

    @Test
    fun stateAndEventsNeverCarrySecrets() {
        val http = WebHttp(server.start(0))
        val phoneToken = http.pair(pairings)
        val seen = mutableListOf<String>()

        fun fetchStates() = listOf("owner", "kid").forEach { person ->
            val reply = http.get("/api/state?person=$person")
            assertEquals(reply.body, 200, reply.code)
            seen += reply.body
        }

        fun writeEverything(round: Int) {
            seen += http.post("/api/set", """{"id":"appearance.lowEffects","value":${round % 2 == 0}}""").body
            seen += http.post("/api/set", """{"id":"steam.apiKey","value":"$steamKey"}""").body
            seen += http.post("/api/set", """{"id":"steamgrid.key","value":"$gridKey"}""").body
            val home = """{"address":"$homeUrl","token":"$homeToken"}"""
            seen += http.post("/api/set", """{"id":"homeAssistant.connection","value":$home}""").body
            val login = """{"address":"$frigateUrl","user":"$frigateUser","password":"$frigatePassword"}"""
            seen += http.post("/api/action", """{"id":"frigate.connection","action":"connect","args":$login}""").body
            val music = """{"address":"$musicUrl","user":"$musicUser","password":"$musicPassword"}"""
            seen += http.post("/api/action", """{"id":"music.connection","action":"connect","args":$music}""").body
            seen += http.post("/api/set", """{"id":"notifications.doorbellCamera","value":"$doorbellUrl"}""").body
            val client = """{"clientId":"123-abc.apps.googleusercontent.com","clientSecret":"$youtubeSecret"}"""
            seen += http.post("/api/set", """{"id":"youtube.client","value":$client}""").body
        }

        http.events("/api/events").use { events ->
            assertEquals(200, events.code)
            fetchStates()
            writeEverything(0)
            assertFalse(held.containsKey("home"))
            assertFalse(held.containsKey("frigate"))
            assertEquals(200, http.post("/api/unlock", """{"pin":"1234"}""").code)
            fetchStates()
            val until = System.currentTimeMillis() + 3_000
            var round = 1
            while (System.currentTimeMillis() < until) {
                writeEverything(round++)
                Thread.sleep(100)
            }
            val streamed = events.drainRaw()
            assertTrue("events seen: ${streamed.size}", streamed.size >= 2)
            seen += streamed
        }

        assertTrue(seen.size > 10)
        assertTrue(seen.any { it.contains("appearance.lowEffects") })
        assertEquals(steamKey, held["steam"])
        assertEquals(gridKey, held["grid"])
        assertEquals(homeToken, held["home"])
        assertEquals(frigatePassword, held["frigate"])
        assertEquals(musicPassword, held["music"])
        val secrets = listOf(
            plexToken, steamKey, gridKey, youtubeSecret, homeUrl, homeToken, frigateUrl, frigateUser, frigatePassword, doorbellUrl,
            musicUrl, musicUser, musicPassword,
            receiverToken, pinHash, phoneToken,
        )
        secrets.forEach { secret ->
            seen.forEach { payload -> assertFalse("$secret leaked in $payload", payload.contains(secret)) }
        }
    }
}
