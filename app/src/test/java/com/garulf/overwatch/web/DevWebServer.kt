package com.garulf.overwatch.web

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.backup.BackupEntry
import com.garulf.overwatch.backup.BackupFile
import com.garulf.overwatch.backup.CopyResult
import com.garulf.overwatch.backup.DecodeResult
import com.garulf.overwatch.backup.ImportResult
import com.garulf.overwatch.backup.LauncherSection
import com.garulf.overwatch.backup.share.FoundTv
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.PairingState
import com.garulf.overwatch.plex.PlexStatus
import com.garulf.overwatch.plex.SignInState
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.ui.BackupActions
import com.garulf.overwatch.settings.ui.CopyFromTvActions
import com.garulf.overwatch.settings.ui.GridActions
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.settings.ui.MoonlightActions
import com.garulf.overwatch.settings.ui.NotificationActions
import com.garulf.overwatch.settings.ui.PlexActions
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SteamActions
import com.garulf.overwatch.settings.ui.YouTubeAccountActions
import com.garulf.overwatch.settings.ui.YouTubeActions
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.status.Indicator
import com.garulf.overwatch.status.StatusSettings
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.web.registry.EntryContext
import com.garulf.overwatch.web.registry.StatusControls
import com.garulf.overwatch.web.registry.buildRegistry
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelInfo
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeSignInState
import java.io.File
import java.security.SecureRandom
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

private const val OWNER_PIN = "1234"
private const val FLAG_NO_PIN = "nopin"
private const val ENV_FLAGS = "OVERWATCH_DEV_WEB"
private const val ENV_DIR = "OVERWATCH_DEV_WEB_DIR"
private const val MINUTE_MS = 60_000L

/**
 * Runs the real web server on fakes so the phone page can be opened in a browser.
 * Start it with `OVERWATCH_DEV_WEB=1 ./gradlew :app:testDebugUnitTest --tests '*DevWebServerRun*'`.
 * It writes `info.json` (port and pairing code) into $OVERWATCH_DEV_WEB_DIR (default /tmp/overwatch-dev-web),
 * makes a fresh pairing code whenever a `newcode` file appears there, and stops when a `stop` file appears.
 * Flag `nopin` (the value of OVERWATCH_DEV_WEB, comma separated) leaves the owner without a PIN.
 */
internal class DevWebServer(private val flags: Set<String>, private val dir: File) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val ownerHasPin = FLAG_NO_PIN !in flags

    private val maya = Profile(ProfileId("maya"), "Maya", AvatarArt.AURORA, AccentColor.GREEN, pinHash = null, plexUser = null)
    private val sam = Profile(ProfileId("sam"), "Sam", AvatarArt.EMBER, AccentColor.ORANGE, pinHash = "dev-4321", plexUser = null)
    private val profiles = MutableStateFlow(
        listOf(OWNER_SEED.copy(pinHash = if (ownerHasPin) "dev-$OWNER_PIN" else null), maya, sam),
    )
    private val active = MutableStateFlow(OWNER_PROFILE)
    private val settings = MutableStateFlow(
        LauncherSettings(
            location = GeoLocation("Portland", "Oregon", "United States", 45.5, -122.6),
            unit = TemperatureUnit.FAHRENHEIT,
            lowEffects = false,
        ),
    )
    private val plexState = MutableStateFlow<SignInState>(SignInState.Idle)
    private val plexStatus = MutableStateFlow(PlexStatus.SignedOut)
    private val moonlightState = MutableStateFlow<PairingState>(PairingState.Idle)
    private val youtubeState = MutableStateFlow<YouTubeSignInState>(YouTubeSignInState.Idle)
    private val channels = MutableStateFlow(
        listOf(
            ChannelInfo(ChannelId("UC_x5XG1OV2P6uZZ5FSM9Ttw"), "Google for Developers", null, null, false, synced = true),
            ChannelInfo(ChannelId("UCsXVk37bltHxD1rDPwtNM8Q"), "Kurzgesagt", null, null, false),
        ),
    )

    private val store = PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(dir, "phones.preferences_pb") })
    private val pairings = PhonePairings(store, SecureRandom(), System::currentTimeMillis)

    private class FakeStatus : StatusControls {
        private val state = MutableStateFlow(StatusSettings(enabled = true))
        override val settings: Flow<StatusSettings> = state
        override fun edit(transform: (StatusSettings) -> StatusSettings) {
            state.value = transform(state.value).normalized()
        }
        override val indicators: Flow<List<Indicator>> = MutableStateFlow(
            listOf(
                Indicator("door", "Back door", "lock", 0, "Locked"),
                Indicator("washer", "Washer", "wash", 0, "Running", hideOnMedia = false),
                Indicator("garage", "Garage", "garage", 0, "Closed", showTitle = false),
            ),
        )
        override val overlayGranted: Flow<Boolean> = MutableStateFlow(true)
        override val usageGranted: Flow<Boolean> = MutableStateFlow(false)
        override val receiverEnabled: Flow<Boolean> = MutableStateFlow(false)
        override fun enableReceiver(on: Boolean) = Unit
        override val doorbellCameraSet: Flow<Boolean> = flowOf(false)
        override fun setDoorbellCamera(url: String) = Unit
        override val launchableApps: Flow<List<Pair<String, String>>> =
            MutableStateFlow(listOf("tv.plex" to "Plex", "tv.netflix" to "Netflix", "com.steam" to "Steam Link"))
    }

    private val sample = BackupFile(
        2, "2026-12-01T10:00:00Z", "Bedroom TV",
        LauncherSection(null, TemperatureUnit.CELSIUS, false, AppOrder.A_TO_Z),
        emptyList(),
    )

    private fun replaceProfile(id: ProfileId, change: (Profile) -> Profile) =
        profiles.update { people -> people.map { if (it.id == id) change(it) else it } }

    private val profileActions = ProfilesActions.Unavailable.copy(
        profiles = profiles,
        active = OWNER_PROFILE,
        add = { name ->
            val person = Profile(ProfileId(name.lowercase()), name, AvatarArt.ORBIT, AccentColor.BLUE, null, null)
            profiles.update { it + person }
            ProfileChange.Done(person)
        },
        rename = { id, name ->
            replaceProfile(id) { it.copy(name = name) }
            ProfileChange.Done(profiles.value.first { it.id == id })
        },
        setAvatar = { id, art -> replaceProfile(id) { it.copy(avatar = art) } },
        setAccent = { id, color -> replaceProfile(id) { it.copy(accent = color) } },
        setPin = { id, pin -> replaceProfile(id) { it.copy(pinHash = "dev-$pin") } },
        removePin = { id -> replaceProfile(id) { it.copy(pinHash = null) } },
        remove = { id -> profiles.update { people -> people.filter { it.id != id } } },
    )

    private val actions = SettingsActions(
        setUnit = { unit -> settings.update { it.copy(unit = unit) } },
        setLocation = { place -> settings.update { it.copy(location = place) } },
        setLowEffects = { on -> settings.update { it.copy(lowEffects = on) } },
        searchPlaces = { query -> listOf(GeoLocation(query.replaceFirstChar { it.uppercase() }, "Oregon", "United States", 45.0, -122.0)) },
        unhide = {},
        launchSettings = {},
        openMenu = {},
        backup = BackupActions(
            folderPath = "Documents/Overwatch",
            export = { "overwatch-2026-12-13.json" },
            list = {
                listOf(
                    BackupEntry("overwatch-2026-12-13.json", System.currentTimeMillis() - 3_600_000, 18_400),
                    BackupEntry("overwatch-2026-11-02.json", System.currentTimeMillis() - 40 * 86_400_000L, 17_900),
                )
            },
            preview = { DecodeResult.Ok(sample, previewId = "file") },
            import = { ImportResult.Applied("overwatch-before-import-1.json") },
            showMessage = {},
            copy = CopyFromTvActions(
                findTvs = { flowOf(listOf(FoundTv("bedroom", "Bedroom TV", "10.0.0.31", 8091, null))) },
                download = { _, _ -> CopyResult.Ok("{}") },
                preview = { DecodeResult.Ok(sample, previewId = "copy") },
                import = { ImportResult.Applied("overwatch-before-import-2.json") },
                showMessage = {},
            ),
        ),
        plex = PlexActions(
            state = plexState,
            status = plexStatus,
            serverName = flowOf(null),
            start = { plexState.value = SignInState.ShowCode("QX7P", System.currentTimeMillis() + 8 * MINUTE_MS) },
            cancel = { plexState.value = SignInState.Idle },
            choose = {},
            signOut = {},
            setBuiltInPlayer = { on -> settings.update { it.copy(builtInPlexPlayer = on) } },
            setLiveTv = { on -> settings.update { it.copy(liveTv = on) } },
            setLiveFree = { on -> settings.update { it.copy(liveFree = on) } },
            setLiveTuner = { on -> settings.update { it.copy(liveTuner = on) } },
            setLiveChangeOnRest = { on -> settings.update { it.copy(liveChangeOnRest = on) } },
        ),
        steam = SteamActions(
            status = MutableStateFlow(SteamStatus.Ready),
            keySet = flowOf(true),
            steamId = flowOf("76561198000000000"),
            saveKey = { null },
            saveSteamId = { null },
            clearKey = {},
        ),
        grid = GridActions(enabled = flowOf(true), rejected = flowOf(false)),
        moonlight = MoonlightActions(
            config = MutableStateFlow(GameHostConfig("10.0.0.80", "Den PC")),
            paired = flowOf(false),
            pairing = moonlightState,
            moonlightInstalled = { true },
            setAddress = {},
            start = { moonlightState.value = PairingState.ShowPin("4821", "Den PC") },
            cancel = { moonlightState.value = PairingState.Idle },
            forget = {},
        ),
        youtube = YouTubeActions.Unavailable.copy(
            channels = channels,
            removeChannel = { id -> channels.update { list -> list.filter { it.id != id } } },
            account = YouTubeAccountActions.Unavailable.copy(
                clientSet = flowOf(true),
                account = flowOf(YouTubeAccount(refreshToken = "dev", accountTitle = "Family")),
                syncedCount = flowOf(1),
                signIn = youtubeState,
            ),
        ),
        profiles = profileActions,
        setInterfaceStyle = { style -> settings.update { it.copy(display = it.display.copy(interfaceStyle = style)) } },
        setColorMode = { mode -> settings.update { it.copy(display = it.display.copy(colorMode = mode)) } },
        setFeaturedRow = { enabled -> settings.update { it.copy(display = it.display.copy(featuredRow = enabled)) } },
        setAutoUiScale = { on -> settings.update { it.copy(display = it.display.copy(autoUiScale = on)) } },
        setAutoScreenSize = { on -> settings.update { it.copy(display = it.display.copy(autoScreenSize = on)) } },
        setUiScale = { value -> settings.update { it.copy(display = it.display.copy(uiScale = value)) } },
        setScreenSize = { value -> settings.update { it.copy(display = it.display.copy(screenSize = value)) } },
        setUiSounds = { on -> settings.update { it.copy(uiSounds = on) } },
        setNavigationSounds = { on -> settings.update { it.copy(navigationSounds = on) } },
        notifications = NotificationActions(MutableStateFlow(true), {}, { on -> settings.update { it.copy(showToasts = on) } }, { _, _ -> }),
        setAppsOrder = { order -> settings.update { it.copy(appsOrder = order) } },
    )

    private val server by lazy {
        val unlocks = OwnerUnlocks(
            pins = PinChecker { _, pin -> if (pin == OWNER_PIN) PinCheck.Ok else PinCheck.Wrong },
            ownerHasPin = { ownerHasPin },
            clock = System::currentTimeMillis,
        )
        val status = FakeStatus()
        val context = WebContext(
            tvName = { "Living room" },
            activeProfile = active,
            profiles = profiles,
            contextFor = { person, client -> EntryContext(person, actions, settings, status, client, active) },
            exportBackup = { "{}" },
            backupFileName = { "overwatch-backup.json" },
            previewBackup = { _, _ -> DecodeResult.Ok(sample, previewId = "upload") },
            importBackup = { _, _ -> ImportResult.Applied("overwatch-before-import-3.json") },
        )
        val registry = buildRegistry(
            hiddenApps = { flowOf(listOf(HiddenApp("tv.example.news", null), HiddenApp("tv.example.radio", null))) },
            unhide = { _, _ -> },
            isAppInFront = { true },
            launch = {},
            version = "dev",
        )
        WebControlServer(
            registry, pairings, WebGuard(pairings::verify) { null }, unlocks, context, ::asset, scope,
            readFont = { font -> File("src/main/res/font/${font.file}").readBytes() },
        )
    }

    private fun asset(name: String): String? = File("src/main/assets/web/$name").takeIf { it.isFile }?.readText()

    private fun writeInfo(port: Int) {
        val code = pairings.offer().code
        File(dir, "info.json").writeText("""{"port":$port,"code":"$code"}""")
    }

    fun run() {
        dir.mkdirs()
        File(dir, "stop").delete()
        File(dir, "newcode").delete()
        runBlocking {
            pairings.redeem(pairings.offer().code, "Mozilla/5.0 (Linux; Android 14; Pixel 8) Chrome/120")
        }
        val port = server.start(0)
        writeInfo(port)
        while (!File(dir, "stop").exists()) {
            if (File(dir, "newcode").delete()) writeInfo(port)
            Thread.sleep(500)
        }
        server.stop()
        scope.cancel()
    }
}

class DevWebServerRun {
    @Test
    fun serve() {
        val flags = System.getenv(ENV_FLAGS)
        assumeTrue("Set $ENV_FLAGS to run the dev server", flags != null)
        val dir = File(System.getenv(ENV_DIR) ?: "/tmp/overwatch-dev-web")
        DevWebServer(flags.orEmpty().split(',').toSet(), dir).run()
    }
}
