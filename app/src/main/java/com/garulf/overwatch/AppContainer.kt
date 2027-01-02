package com.garulf.overwatch

import com.garulf.overwatch.profile.trackKidsTime
import android.os.Handler
import android.os.SystemClock
import android.os.PowerManager
import android.os.UserManager
import com.garulf.overwatch.update.FeedCache
import com.garulf.overwatch.update.InstallAccess
import com.garulf.overwatch.update.OpenPlayers
import com.garulf.overwatch.update.PackageInstallerSessions
import com.garulf.overwatch.update.PackageSignerCheck
import com.garulf.overwatch.update.ReleaseFeed
import com.garulf.overwatch.update.RestartScreen
import com.garulf.overwatch.update.TvState
import com.garulf.overwatch.update.UpdateDownloader
import com.garulf.overwatch.update.UpdatePrefs
import com.garulf.overwatch.update.UpdateRepository
import com.garulf.overwatch.update.UpdateStore
import com.garulf.overwatch.update.UpdateTriggers
import com.garulf.overwatch.update.UpdateWorker
import android.os.Looper
import android.util.Log
import android.content.Context
import android.content.pm.PackageManager
import androidx.room.Room
import androidx.room.withTransaction
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import coil3.ImageLoader
import coil3.disk.DiskCache
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import com.garulf.overwatch.web.PhoneAccess
import com.garulf.overwatch.web.pairing.PhonePairings
import com.garulf.overwatch.activity.ActivityStore
import com.garulf.overwatch.activity.WatchTimer
import com.garulf.overwatch.apps.AppArtFetcher
import com.garulf.overwatch.apps.AppArtKeyer
import com.garulf.overwatch.apps.AppBanners
import com.garulf.overwatch.apps.AppRepository
import com.garulf.overwatch.apps.JsonAppListCache
import com.garulf.overwatch.apps.PackageManagerAppSource
import com.garulf.overwatch.apps.ui.AppsViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import com.garulf.overwatch.backup.BackupFolder
import com.garulf.overwatch.backup.BackupManager
import com.garulf.overwatch.backup.BackupService
import com.garulf.overwatch.backup.CopyFromTv
import com.garulf.overwatch.backup.copyFromTvClient
import com.garulf.overwatch.backup.share.NsdShareAdvertiser
import com.garulf.overwatch.backup.share.NsdTvFinder
import com.garulf.overwatch.backup.share.ShareAdvertiser
import com.garulf.overwatch.backup.share.TvFinder
import com.garulf.overwatch.backup.share.DeviceIdentity as ShareDeviceIdentity
import java.security.SecureRandom
import com.garulf.overwatch.data.OverwatchDatabase
import com.garulf.overwatch.games.GridKey
import com.garulf.overwatch.games.ArtworkStore
import com.garulf.overwatch.games.SteamGridDb
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.SteamGridArt
import com.garulf.overwatch.games.SteamGridFetcher
import com.garulf.overwatch.games.SteamGridKeyer
import com.garulf.overwatch.games.play.AndroidGameIntentStarter
import com.garulf.overwatch.games.GameLibrary
import com.garulf.overwatch.games.GameListsStore
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.nativeGames
import com.garulf.overwatch.games.RoomArtMatches
import com.garulf.overwatch.games.play.AndroidPackageCheck
import com.garulf.overwatch.games.ui.AndroidGameViewModel
import com.garulf.overwatch.games.ui.GameViewModel
import com.garulf.overwatch.games.ui.GamesViewModel
import com.garulf.overwatch.games.play.GameDefaultStore
import com.garulf.overwatch.games.play.GameLauncher
import com.garulf.overwatch.games.play.PackageCheck
import com.garulf.overwatch.games.play.RoomGameDefaultStore
import com.garulf.overwatch.gamestream.HostAppArtFetcher
import com.garulf.overwatch.gamestream.HostAppArtKeyer
import com.garulf.overwatch.gamestream.GameHostRepository
import com.garulf.overwatch.gamestream.HostState
import com.garulf.overwatch.gamestream.GameStreamPairing
import com.garulf.overwatch.gamestream.PairingFlow
import com.garulf.overwatch.gamestream.GameStreamApi
import com.garulf.overwatch.gamestream.GameStreamClient
import com.garulf.overwatch.gamestream.PairingStore
import com.garulf.overwatch.gamestream.UdpDatagramSender
import com.garulf.overwatch.gamestream.WakeOnLan
import com.garulf.overwatch.gamestream.newClientIdentity
import com.garulf.overwatch.cameras.CameraAccess
import com.garulf.overwatch.cameras.FrigateRuntime
import com.garulf.overwatch.music.MusicRuntime
import com.garulf.overwatch.music.MusicStarter
import com.garulf.overwatch.music.MusicViewModel
import com.garulf.overwatch.status.MUSIC_ASSISTANT
import com.garulf.overwatch.cameras.GrantedCameras
import com.garulf.overwatch.cameras.mainUserAccess
import com.garulf.overwatch.plex.live.FreeChannels
import com.garulf.overwatch.plex.live.LIVE_NOT_ALLOWED
import com.garulf.overwatch.plex.live.LIVE_NOT_LINKED
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveFailure
import com.garulf.overwatch.plex.live.LiveFavorites
import com.garulf.overwatch.plex.live.LiveGrant
import com.garulf.overwatch.plex.live.LiveGuide
import com.garulf.overwatch.plex.live.LiveHistory
import com.garulf.overwatch.plex.live.LiveHomeViewModel
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveStream
import com.garulf.overwatch.plex.live.LiveViewModel
import com.garulf.overwatch.plex.live.PhiladelphiaChannels
import com.garulf.overwatch.plex.live.TunerChannels
import com.garulf.overwatch.plex.live.liveOrigins
import com.garulf.overwatch.plex.live.peopleWithLiveTv
import com.garulf.overwatch.plex.live.player.LiveTurn
import com.garulf.overwatch.cameras.peopleWithCameras
import com.garulf.overwatch.ha.HomeAssistantRuntime
import com.garulf.overwatch.home.BackdropArtLoader
import com.garulf.overwatch.steam.SteamArtFetcher
import com.garulf.overwatch.steam.SteamArtKeyer
import com.garulf.overwatch.ui.art.DecodeSizeInterceptor
import com.garulf.overwatch.youtube.YouTubeThumbFetcher
import com.garulf.overwatch.youtube.YouTubeThumbKeyer
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.home.RecentStore
import com.garulf.overwatch.home.band.HomeRowsStore
import com.garulf.overwatch.home.themes.ThemedRows
import com.garulf.overwatch.home.themes.allMoviesFor
import com.garulf.overwatch.home.themes.chooseThemedRows
import com.garulf.overwatch.watchlater.WatchLater
import com.garulf.overwatch.watchlater.libraryId
import com.garulf.overwatch.watchlater.WatchLaterStore
import com.garulf.overwatch.gamestream.displayName
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.NotificationAccess
import com.garulf.overwatch.notify.hostNoticeId
import com.garulf.overwatch.notify.hostTransitionEvent
import com.garulf.overwatch.notify.packageNotices
import com.garulf.overwatch.notify.NotificationCenter
import com.garulf.overwatch.notify.SystemNoticeActions
import com.garulf.overwatch.notify.SystemNoticeBridge
import com.garulf.overwatch.home.networkStatus
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.home.AccessoryMonitor
import com.garulf.overwatch.household.HouseholdRepository
import com.garulf.overwatch.plex.refreshRecentForHome
import com.garulf.overwatch.household.LastLaunch
import com.garulf.overwatch.household.LaunchTitles
import com.garulf.overwatch.household.launchTitle
import com.garulf.overwatch.household.ui.HouseholdViewModel
import com.garulf.overwatch.plex.ConnectionProber
import com.garulf.overwatch.plex.HttpServerProbe
import com.garulf.overwatch.plex.ItemRefresh
import com.garulf.overwatch.plex.clearPlexForEveryProfile
import com.garulf.overwatch.plex.withDerivedServerToken
import com.garulf.overwatch.plex.PlexAccount
import com.garulf.overwatch.plex.PlexBrowser
import com.garulf.overwatch.plex.PlexArtGate
import com.garulf.overwatch.plex.ServerProbe
import com.garulf.overwatch.plex.LazyPlexTv
import com.garulf.overwatch.plex.PlexArtMapper
import com.garulf.overwatch.plex.plexApiDefaults
import com.garulf.overwatch.plex.plexImageClient
import com.garulf.overwatch.plex.PlexHeaders
import com.garulf.overwatch.plex.PlexHomeLinker
import com.garulf.overwatch.plex.HomeUsersResult
import com.garulf.overwatch.plex.PlexRefreshWorker
import com.garulf.overwatch.plex.PlexRepository
import com.garulf.overwatch.plex.PlexServerApi
import com.garulf.overwatch.plex.PlexServerClient
import com.garulf.overwatch.plex.PlexSignIn
import com.garulf.overwatch.plex.storePlexSignIn
import com.garulf.overwatch.plex.PlexTvClient
import com.garulf.overwatch.plex.RoomPlexCache
import com.garulf.overwatch.plex.play.AndroidUriStarter
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.plex.PlexViewer
import com.garulf.overwatch.plex.ui.DetailsViewModel
import com.garulf.overwatch.plex.ui.LibraryViewModel
import com.garulf.overwatch.plex.ui.SeasonViewModel
import com.garulf.overwatch.plex.ui.ShowViewModel
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.plex.companion.PlexCompanion
import com.garulf.overwatch.plex.player.BuiltInPlayer
import com.garulf.overwatch.plex.player.COMMERCIALS
import com.garulf.overwatch.plex.player.channelIntent
import com.garulf.overwatch.plex.player.commercials
import com.garulf.overwatch.plex.player.lineup
import com.garulf.overwatch.plex.player.playbackPreferences
import com.garulf.overwatch.plex.player.PlaybackSync
import com.garulf.overwatch.plex.player.startPlexPlayer
import com.garulf.overwatch.plex.player.startPlexShuffle
import com.garulf.overwatch.power.SleepTimer
import com.garulf.overwatch.power.powerController
import com.garulf.overwatch.plex.play.currentMachineId
import com.garulf.overwatch.plex.play.RoomPlayDefaultStore
import com.garulf.overwatch.profile.ManagedPickerClient
import com.garulf.overwatch.profile.ManagedUsers
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.PinGate
import com.garulf.overwatch.profile.PinHasher
import com.garulf.overwatch.profile.ProfileEraser
import com.garulf.overwatch.profile.ProfileRepository
import com.garulf.overwatch.profile.ProfileSession
import com.garulf.overwatch.profile.ScreenWatch
import com.garulf.overwatch.profile.shouldShowPicker
import com.garulf.overwatch.profile.ui.PickerViewModel
import com.garulf.overwatch.profile.RoomProfileEraser
import com.garulf.overwatch.remote.RemoteControls
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamRefreshWorker
import com.garulf.overwatch.steam.SteamRepository
import com.garulf.overwatch.steam.SteamStoreSearch
import com.garulf.overwatch.steam.SteamWebClient
import com.garulf.overwatch.youtube.ChannelFeed
import com.garulf.overwatch.youtube.ChannelId
import com.garulf.overwatch.youtube.ChannelSeed
import com.garulf.overwatch.settings.ui.ChannelEntryCheck
import com.garulf.overwatch.settings.ui.addResultMessage
import com.garulf.overwatch.settings.ui.checkChannelEntry
import com.garulf.overwatch.youtube.YouTubeFeedApi
import com.garulf.overwatch.youtube.YouTubeFeedClient
import com.garulf.overwatch.youtube.youtubeHttpClient
import com.garulf.overwatch.youtube.YouTubeRefreshWorker
import com.garulf.overwatch.youtube.YouTubeRepository
import com.garulf.overwatch.youtube.SyncResult
import com.garulf.overwatch.youtube.YouTubeSubscriptionSync
import com.garulf.overwatch.youtube.YouTubeSubscriptionsWorker
import com.garulf.overwatch.youtube.api.YouTubeDataClient
import com.garulf.overwatch.youtube.oauth.AccessResult
import com.garulf.overwatch.youtube.api.YouTubeUnauthorizedException
import com.garulf.overwatch.youtube.YouTubeVideo
import com.garulf.overwatch.youtube.oauth.GoogleDeviceAuth
import com.garulf.overwatch.youtube.oauth.GoogleOAuthClient
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeAuth
import com.garulf.overwatch.youtube.oauth.YouTubeSignIn
import com.garulf.overwatch.youtube.YouTubeListings
import com.garulf.overwatch.youtube.canReadTvListings
import com.garulf.overwatch.youtube.history.YouTubeHistory
import com.garulf.overwatch.youtube.history.YouTubePlaybackMonitor
import com.garulf.overwatch.youtube.history.RecentVideoStore
import com.garulf.overwatch.youtube.history.YouTubeWatchNext
import com.garulf.overwatch.youtube.history.queryYouTubeWatchNext
import com.garulf.overwatch.youtube.queryYouTubeChannels
import com.garulf.overwatch.youtube.queryYouTubePreviews
import com.garulf.overwatch.youtube.youTubeListingChanges
import com.garulf.overwatch.youtube.play.AndroidVideoStarter
import com.garulf.overwatch.youtube.play.VideoLauncher
import com.garulf.overwatch.ui.sound.AndroidSamplePool
import com.garulf.overwatch.ui.sound.SoundBank
import com.garulf.overwatch.ui.sound.SoundInstaller
import com.garulf.overwatch.ui.sound.SoundSettings
import com.garulf.overwatch.ui.sound.UiSounds
import com.garulf.overwatch.ui.sound.afterChoreographerFrames
import com.garulf.overwatch.youtube.ui.YouTubeViewModel
import com.garulf.overwatch.search.SearchViewModel
import com.garulf.overwatch.search.searchEpisodes
import com.garulf.overwatch.shelf.AppLauncher
import com.garulf.overwatch.shelf.PackageManagerIntentStarter
import com.garulf.overwatch.shelf.startedWithoutError
import com.garulf.overwatch.settings.DeviceIdentity
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.SecretStore
import com.garulf.overwatch.settings.SecretKeys
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.sync.HeldPeople
import com.garulf.overwatch.sync.PairedTvs
import com.garulf.overwatch.sync.SyncActivity
import com.garulf.overwatch.sync.ProtectedFile
import com.garulf.overwatch.sync.ProtectedPreferences
import com.garulf.overwatch.sync.data.SyncData
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.defaultUnitFor
import com.garulf.overwatch.settings.resetOnCorruption
import com.garulf.overwatch.weather.DataStoreForecastCache
import com.garulf.overwatch.weather.OpenMeteoClient
import com.garulf.overwatch.weather.WeatherClient
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.WeatherRefreshWorker
import com.garulf.overwatch.weather.WeatherRepository
import android.os.Build
import android.provider.Settings
import java.io.File
import java.io.IOException
import java.time.Instant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.time.ZoneId
import java.util.Locale
import kotlin.random.Random
import okio.Path.Companion.toOkioPath
import okhttp3.OkHttpClient
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.garulf.overwatch.update.awaitUncovered
import com.garulf.overwatch.update.isSystemUser
import com.garulf.overwatch.update.pending
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf

private val Context.settingsDataStore by preferencesDataStore(name = "settings", corruptionHandler = resetOnCorruption())
private val Context.secretsDataStore by preferencesDataStore(name = "secrets", corruptionHandler = resetOnCorruption())
private val Context.homeAssistantDataStore by preferencesDataStore(name = "home_assistant", corruptionHandler = resetOnCorruption())
private val Context.frigateDataStore by preferencesDataStore(name = "frigate", corruptionHandler = resetOnCorruption())
private val Context.musicDataStore by preferencesDataStore(name = "music", corruptionHandler = resetOnCorruption())
private val Context.deviceIdentityDataStore by preferencesDataStore(name = "device_identity", corruptionHandler = resetOnCorruption())
private val Context.plexStateDataStore by preferencesDataStore(name = "plex_state", corruptionHandler = resetOnCorruption())
private val Context.gameStreamPairingDataStore by preferencesDataStore(name = "gamestream_pairing", corruptionHandler = resetOnCorruption())
private val Context.profileSessionDataStore by preferencesDataStore(name = "profile_session", corruptionHandler = resetOnCorruption())
private val Context.weatherCacheDataStore by preferencesDataStore(name = "weather_cache", corruptionHandler = resetOnCorruption())
private val Context.phoneAccessDataStore by preferencesDataStore(name = "phone_access", corruptionHandler = resetOnCorruption())
private val Context.updatesDataStore by preferencesDataStore(name = "updates", corruptionHandler = resetOnCorruption())
private val Context.activityDataStore by preferencesDataStore(name = "activity", corruptionHandler = resetOnCorruption())
private val Context.libraryPreferences by preferencesDataStore(name = "library_preferences", corruptionHandler = resetOnCorruption())

private val PLEX_MACHINE_ID = stringPreferencesKey("plex_machine_id")

private const val ART_CACHE_BYTES = 32L * 1024 * 1024
private const val IMAGE_DISK_CACHE_BYTES = 128L * 1024 * 1024

class AppContainer(val context: Context) {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val appScope: CoroutineScope get() = applicationScope

    val appRepository = AppRepository(
        source = PackageManagerAppSource(context),
        scope = applicationScope,
        io = Dispatchers.IO,
        cache = JsonAppListCache(File(context.filesDir, "app_list.json")),
    )

    val database: OverwatchDatabase =
        Room.databaseBuilder(context, OverwatchDatabase::class.java, "overwatch.db").build()

    private val mainHandler = Handler(Looper.getMainLooper())

    private val soundInstaller by lazy { SoundInstaller(httpClient, File(context.filesDir, "sfx")) }

    private val soundBank by lazy { SoundBank(AndroidSamplePool(soundInstaller::file)) }

    val uiSounds: UiSounds by lazy {
        val settings = settingsStore.settings.map { SoundSettings(it.uiSounds, it.navigationSounds) }
        UiSounds(soundBank, settings, applicationScope, ::afterChoreographerFrames)
    }

    fun loadUiSounds() {
        applicationScope.launch(Dispatchers.IO) {
            soundInstaller.installEventually()
            soundBank.loadAll()
        }
    }

    private val launchSounds = LaunchSounds(
        play = { uiSounds.play(it) },
        isMainThread = { Looper.myLooper() == Looper.getMainLooper() },
        post = { mainHandler.post(it) },
    )
    val launcherRequests = com.garulf.overwatch.quick.LauncherRequests()
    val homeKeyConnected = MutableStateFlow(false)
    internal val remoteControls: RemoteControls by lazy {
        RemoteControls(
            context.getSharedPreferences("remote_buttons", Context.MODE_PRIVATE), appRepository.apps,
            profileSession.personal, managedUsers.secondary,
        ).also { controls ->
            applicationScope.launch { profileSession.personal.collect { controls.refresh() } }
        }
    }

    val notificationCenter = NotificationCenter(database.ownEventDao(), applicationScope, System::currentTimeMillis)

    val systemNoticeActions = SystemNoticeActions()

    val systemNoticeBridge = SystemNoticeBridge(notificationCenter, systemNoticeActions, context.packageName, ::installedAppLabel)

    val notificationAccess = NotificationAccess(context)
    val installAccess by lazy { InstallAccess(context) }

    val appLauncher = AppLauncher(
        starter = launchSounds.wrap(PackageManagerIntentStarter(context)),
        recorder = { profile, key, at ->
            saveActivity { recordLaunch(ProfileId(profile), key.removePrefix("app:"), at) }
            database.launchDao().recordLaunch(profile, key, at)
        },
        clock = Instant::now,
    )

    private val imageHttp by lazy {
        plexImageClient(current = { plexRepository.artTarget() }, identity = ::plexImageIdentity)
    }

    val imageLoader: ImageLoader = ImageLoader.Builder(context)
        .components {
            add(AppArtKeyer())
            add(AppArtFetcher.Factory(context))
            add(PlexArtGate({ plexRepository }, { deviceIdentity.plexClientId() }))
            add(PlexArtMapper { plexRepository.serverUri.value })
            add(DecodeSizeInterceptor())
            add(SteamGridKeyer())
            add(SteamGridFetcher { steamGridDb })
            add(SteamArtKeyer())
            add(SteamArtFetcher.Factory({ steamRepository }))
            add(HostAppArtKeyer())
            add(HostAppArtFetcher.Factory { hostId, appId -> gameHost.appArt(hostId, appId) })
            add(YouTubeThumbKeyer())
            add(YouTubeThumbFetcher.Factory())
            add(OkHttpNetworkFetcherFactory(callFactory = { imageHttp }))
        }
        .memoryCache { MemoryCache.Builder().maxSizeBytes(ART_CACHE_BYTES).build() }
        .diskCache {
            DiskCache.Builder()
                .directory(File(context.cacheDir, "image_cache").toOkioPath())
                .maxSizeBytes(IMAGE_DISK_CACHE_BYTES)
                .build()
        }
        .build()

    private fun plexImageIdentity(): Map<String, String> {
        val clientId = deviceIdentity.cachedPlexClientId ?: return emptyMap()
        return mapOf("X-Plex-Client-Identifier" to clientId, "X-Plex-Product" to "Overwatch")
    }

    private val profilePrefs = ProtectedPreferences(context.settingsDataStore, listOf(SettingsKeys.PROFILES_JSON))
    private val secretPrefs = ProtectedPreferences(context.secretsDataStore, SecretKeys.all)
    val settingsStore = SettingsStore(
        dataStore = profilePrefs,
        defaultUnit = defaultUnitFor(Locale.getDefault()),
    )

    val secretStore = SecretStore(secretPrefs)
    internal val homeAssistant by lazy { HomeAssistantRuntime.local(applicationScope, context.homeAssistantDataStore) }
    internal val frigate by lazy { FrigateRuntime.local(applicationScope, context.frigateDataStore) }
    internal val music by lazy { MusicRuntime.local(applicationScope, context.musicDataStore) }
    private val musicApp by lazy { launchSounds.wrap(PackageManagerIntentStarter(context)) }
    internal val hasMusicApp get() = context.packageManager.getLeanbackLaunchIntentForPackage(MUSIC_ASSISTANT) != null
    internal val grantedCameras by lazy { GrantedCameras(applicationScope) }
    internal val cameraPeople: StateFlow<Set<ProfileId>> by lazy {
        combine(settingsStore.profiles, settingsStore.locks, ::peopleWithCameras)
            .stateIn(applicationScope, SharingStarted.Eagerly, emptySet())
    }
    internal val cameraAccess by lazy {
        if (managedUsers.secondary) {
            CameraAccess(grantedCameras.session, mediaViewer.map { it != null }, applicationScope)
        } else {
            CameraAccess(frigate.session, mainUserAccess(mediaViewer, cameraPeople), applicationScope)
        }
    }
    internal val liveGrant by lazy { LiveGrant(applicationScope) }
    internal val livePeople: StateFlow<Set<ProfileId>> by lazy {
        settingsStore.settings.map { peopleWithLiveTv(it.profiles, it.locks, it.liveTv) }
            .stateIn(applicationScope, SharingStarted.Eagerly, emptySet())
    }

    /** Whether the person watching now may use Live TV and is signed in to Plex. Linked Android users only know what the main user told them. */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    internal val liveAllowed: StateFlow<Boolean> by lazy {
        val allowed = if (managedUsers.secondary) {
            combine(liveGrant.allowed, mediaViewer) { granted, viewer -> granted && viewer != null }
        } else {
            mainUserAccess(mediaViewer, livePeople)
        }
        val signedIn = mediaViewer.flatMapLatest { person -> person?.let(plexRepository::viewer) ?: flowOf(null) }.map { it != null }
        combine(allowed, signedIn) { may, can -> may && can }.stateIn(applicationScope, SharingStarted.Eagerly, false)
    }
    private val syncPrefs by lazy { context.getSharedPreferences("paired_tv_state", Context.MODE_PRIVATE) }
    internal fun hasUsedPeerSync() = syncPrefs.getBoolean("used", false)

    internal suspend fun markPeerSyncUsed() {
        if (!hasUsedPeerSync()) {
            profilePrefs.updateData { it }
            secretPrefs.updateData { it }
            check(syncPrefs.edit().putBoolean("used", true).commit())
        }
    }

    internal val syncData: SyncData by lazy {
        SyncData(
            settingsStore, secretStore, database.appPrefDao(), playDefaults, artworkStore, watchLaterStore,
            database.launchDao(), recentVideos, ProtectedFile(context, "sync-revisions"), plexTv, googleAuth, youtubeData, remoteControls,
            updates = updateStore, held = HeldPeople(ProtectedFile(context, "held")),
        )
    }

    internal val syncActivity = SyncActivity(applicationScope)
    internal val pairedTvs: PairedTvs by lazy { PairedTvs(this) }

    val managedUsers by lazy { ManagedUsers(context) }

    val profileSession = ProfileSession(context.profileSessionDataStore, settingsStore.profiles, applicationScope)

    init { profileSession.trackKidsTime(context, applicationScope) }

    val statusRuntime = com.garulf.overwatch.status.StatusRuntime(
        context, settingsStore, appRepository, applicationScope,
        syncing = syncActivity.visible,
        profile = combine(profileSession.personal, settingsStore.profiles) { id, profiles ->
            id?.let { profiles.firstOrNull { it.id == id } ?: com.garulf.overwatch.profile.OWNER_SEED }
        },
    )

    val screenWatch = ScreenWatch(profileSession::markScreenOff, applicationScope, System::currentTimeMillis)

    private val wakeLock = Mutex()

    fun bootCount(): Int = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)

    suspend fun checkWake(): Boolean = wakeLock.withLock {
        val boots = bootCount()
        val rule = settingsStore.settings.first().pickerRule
        val profileCount = settingsStore.profiles.first().size
        profileSession.settleWake(boots) { marks ->
            shouldShowPicker(rule, profileCount, marks, boots, System.currentTimeMillis())
        }
    }

    val lockClock: () -> Long = System::currentTimeMillis

    fun pickerViewModelFactory() = PickerViewModel.Factory {
        PickerViewModel(
            profiles = settingsStore.profiles,
            active = profileSession.active,
            managedPicker = if (managedUsers.secondary) ManagedPickerClient(context) else null,
            acceptedSelections = profileSession.acceptedSelections,
            confirmCurrent = profileSession::confirmCurrent,
            prepareGuest = if (isSystemUser(context)) profileSession::startGuest else null,
            pins = pinGate,
            switchTo = profileRepository::switchTo,
            switchAndroidUser = { managedUsers.switchIfLinked(it, profileSession) },
            wake = ::checkWake,
            pickCompleted = profileSession::pickCompleted,
            homeAvailable = { profileSession.personal.value != null },
            clock = lockClock,
        )
    }

    val pinHasher = PinHasher()

    val pinGate = PinGate(
        hasher = pinHasher,
        session = profileSession,
        pinHashOf = { id -> settingsStore.profiles.first().firstOrNull { it.id == id }?.pinHash },
        savePinHash = { id, hash ->
            settingsStore.updateProfiles { list -> list.map { if (it.id == id) it.copy(pinHash = hash) else it } }
        },
        clock = lockClock,
        compute = Dispatchers.Default,
        rehash = { id, previous, hash -> syncData.rehashPin(id, previous, hash) },
    )

    val profileRepository by lazy {
        ProfileRepository(settingsStore, profileSession, profileEraser, pinHasher, Random.Default, Dispatchers.Default)
    }

    val deviceIdentity = DeviceIdentity(context.deviceIdentityDataStore)

    private val cachedDeviceName by lazy {
        Settings.Global.getString(context.contentResolver, Settings.Global.DEVICE_NAME)?.takeIf { it.isNotBlank() }
            ?: Build.MODEL?.takeIf { it.isNotBlank() }
            ?: "tv"
    }

    val deviceName: () -> String = { cachedDeviceName }

    val shareIdentity by lazy { ShareDeviceIdentity(File(context.noBackupFilesDir, "device_id"), SecureRandom()) }

    val shareAdvertiser: ShareAdvertiser by lazy { NsdShareAdvertiser(context) }

    val tvFinder: TvFinder by lazy { NsdTvFinder(context) }

    private val copyHttpClient by lazy { copyFromTvClient() }

    val copyFromTv by lazy { CopyFromTv(http = { copyHttpClient }) }

    val backupManager by lazy {
        BackupManager(
            profileImportAllowed = { managedUsers.linked.value.isEmpty() && !managedUsers.secondary },
            mainUserLock = { managedUsers.secondary },
            service = BackupService(
                settingsStore, secretStore, database.appPrefDao(), playDefaults, profileEraser, deviceName, Instant::now, artMatches,
                remotes = if (managedUsers.secondary) null else remoteControls,
            ),
            folder = BackupFolder(
                dir = context.getExternalFilesDir("backups") ?: File(context.filesDir, "backups"),
                clock = Instant::now,
                zone = ZoneId.systemDefault(),
            ),
            deviceName = deviceName,
            notices = notificationCenter,
        )
    }

    val playDefaults: PlayDefaultStore by lazy { RoomPlayDefaultStore(database.playDefaultDao()) }

    private val httpClient by lazy { OkHttpClient() }

    internal val updateStore by lazy { UpdateStore(context.updatesDataStore) }

    val updatePrefs: StateFlow<UpdatePrefs> by lazy {
        updateStore.prefs.stateIn(applicationScope, SharingStarted.Eagerly, UpdatePrefs())
    }

    @Volatile
    var plexRefreshPostponed = false

    val openPlayers = OpenPlayers(
        onFirstOpened = {
            if (isSystemUser(context)) applicationScope.launch { updates.pauseBackgroundDownload() }
        },
        onAllClosed = {
            if (isSystemUser(context)) applicationScope.launch { updates.recheckGate() }
            if (plexRefreshPostponed) PlexRefreshWorker.refreshNow(context)
        },
    )

    private val power by lazy { requireNotNull(context.getSystemService(PowerManager::class.java)) }
    private val users by lazy { requireNotNull(context.getSystemService(UserManager::class.java)) }

    fun tvState() = TvState(power.isInteractive, users.isUserForeground, statusRuntime.homeVisible.value, openPlayers.any)

    val updates: UpdateRepository by lazy {
        val updateCache = File(context.cacheDir, "update")
        UpdateRepository(
            feed = ReleaseFeed(httpClient, FeedCache(File(updateCache, "feed"))),
            downloader = UpdateDownloader(httpClient, File(updateCache, "builds"), PackageSignerCheck(context)),
            sessions = PackageInstallerSessions(context),
            store = updateStore,
            tv = ::tvState,
            notices = notificationCenter,
            clock = System::currentTimeMillis,
            installedCode = BuildConfig.VERSION_CODE,
            scope = applicationScope,
            installAccess = { installAccess.run { refresh(); granted.value } },
            showRestartScreen = RestartScreen(
                context,
                canShow = { power.isInteractive && users.isUserForeground && phoneAccess.appInFront },
            )::show,
            retryGateLater = { UpdateWorker.retryGateLater(context) },
        )
    }

    /** The badge's source; secondary users never see it, as the updater only runs in the owner's profile. */
    val updatePending: Flow<Boolean> by lazy {
        if (isSystemUser(context)) updates.state.map { it.pending }.distinctUntilChanged() else flowOf(false)
    }

    fun toastArrivals(homeCovered: Flow<Boolean>): Flow<Notice> {
        if (!isSystemUser(context)) return notificationCenter.arrivals
        val updated = updates.updatedToasts {
            screenWatch.awaitScreenOn { power.isInteractive }
            awaitUncovered(homeCovered)
        }
        return merge(notificationCenter.arrivals, updated.mapNotNull(notificationCenter::toastOf))
    }

    private val updateTriggers by lazy { UpdateTriggers(context, updates, applicationScope) }

    val weatherClient: WeatherClient = object : WeatherClient {
        private val delegate by lazy { OpenMeteoClient(httpClient, clock = System::currentTimeMillis) }

        override suspend fun forecast(location: GeoLocation, unit: TemperatureUnit) = delegate.forecast(location, unit)

        override suspend fun searchPlaces(query: String) = delegate.searchPlaces(query)
    }

    val weatherRepository = WeatherRepository(
        client = weatherClient,
        settings = settingsStore,
        cache = DataStoreForecastCache(context.weatherCacheDataStore),
        clock = System::currentTimeMillis,
        scope = applicationScope,
    )

    private val plexAccountSource: Flow<PlexAccount?> by lazy {
        combine(settingsStore.settings, secretStore.plex, settingsStore.profiles, secretStore.plexProfileTokens) { settings, secrets, profiles, tokens ->
            val server = settings.plexServer
            if (server != null && secrets != null) {
                PlexAccount(
                    server, secrets,
                    links = profiles.mapNotNull { p -> p.plexUser?.let { p.id.value to it } }.toMap(),
                    profileTokens = tokens,
                    managedSecondary = managedUsers.secondary,
                )
            } else null
        }
    }

    val plexAccount: StateFlow<PlexAccount?> by lazy {
        plexAccountSource.stateIn(applicationScope, SharingStarted.Lazily, null)
    }

    private val plexHttp by lazy {
        OkHttpClient.Builder().plexApiDefaults().build()
    }

    private val plexHeaders: suspend () -> PlexHeaders = {
        PlexHeaders(
            clientId = deviceIdentity.plexClientId(),
            version = BuildConfig.VERSION_NAME,
            platformVersion = Build.VERSION.RELEASE ?: "",
            device = Build.MODEL ?: "tv",
        )
    }

    val plexTv by lazy { PlexTvClient(plexHttp, plexHeaders, clock = System::currentTimeMillis) }

    val plexHomeLinker by lazy {
        PlexHomeLinker(
            account = plexAccountSource,
            tv = LazyPlexTv { plexTv },
            saveTokens = { id, tokens ->
                secretStore.updatePlexProfileTokens { if (tokens == null) it - id.value else it + (id.value to tokens) }
            },
            saveLink = profileRepository::linkPlexUser,
        )
    }

    private val lazyServerProbe = object : ServerProbe {
        private val probe by lazy { HttpServerProbe(plexHttp, plexHeaders) }
        override suspend fun identity(baseUri: String) = probe.identity(baseUri)
    }

    val plexRepository by lazy {
        PlexRepository(
            account = plexAccountSource,
            serverFor = { uri, token -> PlexServerClient(plexHttp, uri, token, plexHeaders) },
            tv = LazyPlexTv { plexTv },
            prober = ConnectionProber(lazyServerProbe),
            cache = RoomPlexCache(database.plexDao()),
            saveServer = settingsStore::setPlexServer,
            saveProfileServerToken = { id, userToken, serverToken ->
                secretStore.updatePlexProfileTokens { all -> withDerivedServerToken(all, id.value, userToken, serverToken) }
            },
            clock = System::currentTimeMillis,
            scope = applicationScope,
            io = Dispatchers.IO,
            loadMachineId = { context.plexStateDataStore.data.first()[PLEX_MACHINE_ID] },
            saveMachineId = { id -> context.plexStateDataStore.edit { it[PLEX_MACHINE_ID] = id } },
            onServerChanged = { clearPlexForEveryProfile(database.playDefaultDao(), database.launchDao(), secretStore) },
        )
    }

    private val steamHttp by lazy {
        OkHttpClient.Builder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val steamApi by lazy { SteamWebClient(httpClient = { steamHttp }) }

    private val steamStoreSearch by lazy { SteamStoreSearch(httpClient = { steamHttp }) }

    val steamRepository by lazy {
        SteamRepository(
            key = secretStore.steamApiKey,
            steamIds = settingsStore.settings.map { it.steamIds }.distinctUntilChanged(),
            api = steamApi,
            dao = database.steamDao(),
            clock = System::currentTimeMillis,
            scope = applicationScope,
            io = Dispatchers.IO,
        )
    }

    val launchTitles by lazy {
        val plexDao = database.plexDao()
        val steamDao = database.steamDao()
        val youtubeDao = database.youtubeDao()
        LaunchTitles(
            appLabel = ::installedAppLabel,
            plexTitle = { plexDao.titleOf(it)?.launchTitle() },
            steamName = { id, appId -> steamDao.gameName(id.value, appId) },
            videoTitle = youtubeDao::videoTitle,
        )
    }

    private fun launchableAppLabel(packageName: String): String? {
        val packageManager = context.packageManager
        val launchable = packageManager.getLeanbackLaunchIntentForPackage(packageName) != null ||
            packageManager.getLaunchIntentForPackage(packageName) != null
        return if (launchable) installedAppLabel(packageName) else null
    }

    private fun installedAppLabel(packageName: String): String? = try {
        context.packageManager.getApplicationInfo(packageName, 0).loadLabel(context.packageManager).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        null
    }

    val householdRepository by lazy {
        HouseholdRepository(
            profiles = settingsStore.profiles,
            active = profileSession.active.filterNotNull(),
            steamIds = settingsStore.settings.map { it.steamIds }.distinctUntilChanged(),
            plexSessions = plexRepository::sessions,
            plexConfigured = plexAccountSource.map { it != null }.distinctUntilChanged(),
            adminUserId = {
                (plexHomeLinker.users() as? HomeUsersResult.Ok)?.users?.firstOrNull { it.admin }?.id
            },
            presence = steamRepository::presence,
            steamConfigured = secretStore.steamApiKey.map { it != null }.distinctUntilChanged(),
            lastLaunch = { id ->
                database.launchDao().latest(id.value)?.let { LastLaunch(launchTitles.of(id, it.itemKey), it.lastLaunchedAt) }
            },
            io = Dispatchers.IO,
        )
    }

    internal val youtubeListings by lazy {
        YouTubeListings(
            context.libraryPreferences, context::canReadTvListings,
            channels = context::queryYouTubeChannels,
            changes = context.youTubeListingChanges("channel", "preview_program"),
            query = context::queryYouTubePreviews,
        )
    }
    internal val youtubeWatchNext by lazy {
        YouTubeWatchNext(
            context.libraryPreferences, context::canReadTvListings,
            changes = context.youTubeListingChanges("watch_next_program"),
            query = context::queryYouTubeWatchNext,
        )
    }
    private val recentVideos by lazy { RecentVideoStore(context.libraryPreferences, youtubeHistory) }
    internal val youtubeHistory by lazy {
        YouTubeHistory(File(context.noBackupFilesDir, "youtube-history"), applicationScope)
    }
    internal val mediaViewer by lazy {
        if (managedUsers.secondary) {
            combine(profileSession.active, profileSession.managedReady) { active, ready ->
                active.takeIf { ready }
            }.stateIn(applicationScope, SharingStarted.Eagerly, null)
        } else profileSession.localViewer
    }

    private fun activeMediaProfile(): ProfileId? {
        val users = context.getSystemService(UserManager::class.java) ?: return null
        val power = context.getSystemService(PowerManager::class.java) ?: return null
        return mediaViewer.value?.takeIf { users.isUserForeground && users.isUserUnlocked && power.isInteractive }
    }

    internal val activityStore by lazy { ActivityStore(context.activityDataStore, ::activeMediaProfile) }

    internal val watchTimer by lazy {
        WatchTimer(SystemClock::uptimeMillis, { mediaViewer.value }) { profile, elapsed ->
            val end = System.currentTimeMillis()
            saveActivity { recordPlayback(profile, end, elapsed) }
        }
    }

    private fun saveActivity(write: suspend ActivityStore.() -> Unit) {
        applicationScope.launch(Dispatchers.IO) {
            try {
                activityStore.write()
            } catch (_: IOException) {
                Log.w("AppContainer", "Could not save local activity")
            }
        }
    }

    internal val sleepTimer by lazy {
        SleepTimer(applicationScope, mediaViewer, context.powerController(), ::activeMediaProfile) { profile ->
            if (builtInPlayer.current.value?.profile == profile) builtInPlayer.controls?.stop()
        }
    }

    private val youtubePlayback by lazy {
        YouTubePlaybackMonitor(
            context, applicationScope, youtubeHistory,
            activeProfile = ::activeMediaProfile,
            candidates = { profile ->
                youtubeListings.load(profile).allVideos + youtubeRepository.videos(profile).first().orEmpty()
            },
            lookup = ::lookupYouTubeVideo,
        )
    }

    private suspend fun lookupYouTubeVideo(profile: ProfileId, title: String, channel: String): List<YouTubeVideo> {
        val state = youtubeHistory.observe(profile)
        val initial = state.value
        if (!initial.enabled || !initial.lookupEnabled) return emptyList()
        repeat(2) {
            val token = youtubeAuth.accessToken(profile) as? AccessResult.Ok ?: return emptyList()
            if (state.value.generation != initial.generation || activeMediaProfile() != profile ||
                !notificationAccess.enabled.value || !notificationAccess.connected.value
            ) return emptyList()
            try {
                return youtubeData.lookupVideos(token.token, title, channel)
            } catch (_: YouTubeUnauthorizedException) {
                youtubeAuth.invalidate(profile)
            }
        }
        return emptyList()
    }

    internal suspend fun setYouTubeHistory(profile: ProfileId, enabled: Boolean) {
        if (!enabled) {
            youtubePlayback.stop()
            recentVideos.clear(profile)
            youtubeWatchNext.setEnabled(profile, false)
        }
        youtubeHistory.setEnabled(profile, enabled)
    }

    internal suspend fun clearYouTubeHistory(profile: ProfileId) {
        youtubePlayback.stop()
        youtubeWatchNext.setEnabled(profile, false)
        youtubeHistory.clear(profile)
        recentVideos.clear(profile)
    }

    private val youtubeHttp by lazy { youtubeHttpClient() }

    private val youtubeFeeds = object : YouTubeFeedApi {
        private val delegate by lazy { YouTubeFeedClient(youtubeHttp) }

        override suspend fun uploads(channel: ChannelId): ChannelFeed = delegate.uploads(channel)
    }

    val youtubeRepository by lazy {
        YouTubeRepository(
            channels = settingsStore.settings.map { it.youtubeChannels }.distinctUntilChanged(),
            updateChannels = settingsStore::updateYouTubeChannels,
            api = youtubeFeeds,
            dao = database.youtubeDao(),
            clock = System::currentTimeMillis,
            scope = applicationScope,
            io = Dispatchers.IO,
            accountChannels = settingsStore.settings.map { it.youtubeAccountChannels }.distinctUntilChanged(),
            setAccountChannels = settingsStore::setYouTubeAccountChannels,
        )
    }

    private val googleAuth by lazy { GoogleDeviceAuth(http = { youtubeHttp }) }

    private val youtubeData by lazy { YouTubeDataClient(http = { youtubeHttp }) }

    val youtubeAuth by lazy {
        YouTubeAuth(
            api = googleAuth,
            client = secretStore.youtubeClient,
            accounts = secretStore.youtubeAccounts,
            updateAccounts = secretStore::updateYouTubeAccounts,
            keepSharedGrant = ::hasUsedPeerSync,
            clock = System::currentTimeMillis,
        )
    }

    val youtubeSubscriptionSync by lazy {
        YouTubeSubscriptionSync(
            auth = youtubeAuth,
            data = youtubeData,
            accounts = secretStore.youtubeAccounts,
            save = youtubeRepository::replaceAccountChannels,
            clock = System::currentTimeMillis,
        )
    }

    val youtubeSignIn by lazy {
        YouTubeSignIn(
            api = googleAuth,
            client = secretStore.youtubeClient,
            channelTitle = youtubeData::myChannelTitle,
            onSignedIn = { profile, grant, title ->
                youtubeAuth.signedIn(profile, grant, title)
                launchYouTubeAction("sync YouTube subscriptions") { youtubeSubscriptionSync.sync(profile) }
            },
            clock = System::currentTimeMillis,
            scope = applicationScope,
        )
    }

    val profileEraser: ProfileEraser by lazy {
        RoomProfileEraser(
            transaction = { block -> database.withTransaction { block() } },
            appPrefs = database.appPrefDao(),
            launches = database.launchDao(),
            playDefaults = database.playDefaultDao(),
            plex = database.plexDao(),
            steam = database.steamDao(),
            settings = settingsStore,
            secrets = secretStore,
            session = profileSession,
            forgetActivity = activityStore::forget,
            forgetLibrary = { id ->
                if (hasUsedPeerSync()) {
                    syncData.forgetLibrary(id)
                } else {
                    watchLaterStore.forget(id)
                    recentVideos.forget(id)
                    artworkStore.forget(id)
                }
            },
            forgetGameLists = gameLists::forget,
            forgetHomeRows = homeRows::forget,
            forgetRecent = recentStore::forget,
            forgetRemoteButtons = remoteControls::forget,
            forgetYouTubeActivity = { profile ->
                youtubeHistory.remove(profile)
                youtubeListings.setEnabled(profile, false)
                youtubeWatchNext.setEnabled(profile, false)
            },
            forgetLive = ::forgetLive,
            pruneYouTube = youtubeRepository::pruneUnlisted,
            revokeYouTube = { token ->
                if (!hasUsedPeerSync()) launchYouTubeAction("revoke a YouTube sign-in") { youtubeAuth.revoke(token) }
            },
        )
    }

    private val gameStreamHttp by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
    }

    val pairingStore by lazy {
        PairingStore(context.gameStreamPairingDataStore, create = { newClientIdentity(System.currentTimeMillis()) })
    }

    val phonePairings by lazy { PhonePairings(context.phoneAccessDataStore, SecureRandom(), System::currentTimeMillis) }

    internal val phoneAccess by lazy { PhoneAccess(this) }

    val gameStreamApi: GameStreamApi by lazy { GameStreamClient(httpClient = { gameStreamHttp }, store = pairingStore) }

    val gameHost: GameHostRepository by lazy {
        GameHostRepository(
            config = settingsStore.settings.map { it.gameHost }.distinctUntilChanged(),
            pairing = pairingStore.pairing,
            api = gameStreamApi,
            dao = database.hostAppDao(),
            artDir = File(context.filesDir, "host_art"),
            wol = WakeOnLan(UdpDatagramSender()),
            updateHost = settingsStore::updateGameHost,
            clock = System::currentTimeMillis,
            scope = applicationScope,
            io = Dispatchers.IO,
            openPlayerCount = openPlayers.count,
            onPollChange = ::postHostChange,
        )
    }

    private fun postHostChange(previous: HostState, current: HostState) {
        val config = gameHost.config.value
        val name = config?.displayName()?.takeIf { it.isNotBlank() } ?: "Your PC"
        hostTransitionEvent(previous, current, name, hostNoticeId(config))?.let(notificationCenter::post)
    }

    val pairingFlow by lazy {
        PairingFlow(
            pairing = GameStreamPairing(gameStreamApi, pairingStore::identity),
            store = pairingStore,
            host = gameHost,
            updateHost = settingsStore::updateGameHost,
            scope = applicationScope,
        )
    }

    fun setGamingPcAddress(address: String) {
        applicationScope.launch {
            try {
                pairingFlow.setAddress(address)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("AppContainer", "Could not save the gaming PC address (${e::class.java.simpleName})")
            }
        }
    }

    private val artMatches by lazy { RoomArtMatches(database.hostAppSteamMatchDao(), steamStoreSearch, System::currentTimeMillis) }

    internal fun watchLater(profile: ProfileId) = WatchLater(
        profile, watchLaterStore, plexRepository, plexRepository.libraryViewer(profile), database.appPrefDao().observe(profile.value),
    )

    private fun themedRows(profile: ProfileId, saved: WatchLater): ThemedRows {
        val browser = PlexBrowser(plexRepository, profile, PlexKind.MOVIE, plexHandoff.builtIn)
        return ThemedRows(
            viewer = combine(plexRepository.viewer(profile), saved.state) { viewer, state ->
                viewer?.takeIf { it.libraryId() == state.libraryId }
            },
            builtInPlayer = plexHandoff.builtIn,
            choose = { viewer, request -> browseOnceConnected(viewer) { it.chooseThemedRows(request) } },
            all = { viewer, subject, library -> browseOnceConnected(viewer) { it.allMoviesFor(subject, library) } },
            play = { viewer, movies -> startChannel(browser, viewer, movies) },
            library = { plexRepository.library(PlexKind.MOVIE, profile).first().orEmpty() },
            mayBeStreaming = { tvState().mayBeStreaming },
        )
    }

    /** A call that has to find the server again holds up every other Plex call, so let a small one do that. */
    private suspend fun <T> browseOnceConnected(viewer: PlexViewer, block: suspend (PlexServerApi) -> T): T? =
        plexRepository.browse(viewer) { it.sections() }?.let { plexRepository.browse(viewer, block) }

    private suspend fun startChannel(browser: PlexBrowser, viewer: PlexViewer, movies: List<PlexItem>): Boolean {
        val collections = browser.collections(viewer) ?: return false
        val playSpots = context.playbackPreferences().getBoolean(COMMERCIALS, false)
        val lineup = browser.lineup(viewer, movies, collections.commercials(), playSpots) ?: return false
        if (lineup.programs.isEmpty()) return false
        if (mediaViewer.value != viewer.profile) return false
        return playbackHost?.run { startedWithoutError { startActivity(channelIntent(lineup, viewer, series = false)) } } == true
    }

    private val watchLaterStore by lazy { WatchLaterStore(context.libraryPreferences) }
    internal val artworkStore by lazy { ArtworkStore(context.libraryPreferences) }
    internal val recentStore by lazy { RecentStore(context.libraryPreferences) }
    internal val gameLists by lazy { GameListsStore(context.libraryPreferences) }
    internal val homeRows by lazy { HomeRowsStore(context.libraryPreferences) }
    internal val steamGridDb by lazy {
        SteamGridDb(secretStore.gridApiKey, File(context.cacheDir, "steamgriddb"), httpClient)
    }
    internal val appBanners by lazy {
        AppBanners(steamGridDb::cachedAppBanner) { title -> steamGridDb.url(SteamGridArt(title, GridKind.HEADER)) }
    }
    val gridEnabled = secretStore.gridApiKey.map { it != null }.distinctUntilChanged()

    val gameLibrary by lazy {
        GameLibrary(steamRepository, gameHost, artMatches = artMatches, gridEnabled = gridEnabled, lists = gameLists::observe)
    }

    val gameDefaults: GameDefaultStore by lazy { RoomGameDefaultStore(database.playDefaultDao()) }

    val packageCheck: PackageCheck by lazy { AndroidPackageCheck(context) }

    val gameLauncher by lazy {
        GameLauncher(
            host = gameHost,
            starter = launchSounds.wrap(AndroidGameIntentStarter(context)),
            recorder = database.launchDao()::recordLaunch,
            findGame = { key, profile -> gameLibrary.game(key, profile).first() },
            clock = Instant::now,
            streamClient = settingsStore.settings.map { it.streaming.client }.distinctUntilChanged(),
        )
    }

    val videoLauncher by lazy {
        VideoLauncher(
            starter = launchSounds.wrap(AndroidVideoStarter(context::startActivity)),
            elapsed = SystemClock::elapsedRealtime,
            onYouTubeStart = youtubePlayback::launched,
            stopTracking = youtubePlayback::stop,
            recordRecent = recentVideos::launched,
            recorder = database.launchDao()::recordLaunch,
            clock = Instant::now,
        )
    }

    internal val playbackSync = PlaybackSync(applicationScope)
    internal val tonight = com.garulf.overwatch.plex.player.TonightQueue()
    internal val builtInPlayer = BuiltInPlayer()
    internal val plexCompanion by lazy { PlexCompanion(this, ::activeMediaProfile) }
    internal var playbackHost: MainActivity? = null

    val plexHandoff by lazy {
        PlexHandoff(
            starter = launchSounds.wrap(AndroidUriStarter(context)),
            recorder = database.launchDao()::recordLaunch,
            machineId = { plexAccountSource.currentMachineId() },
            clock = Instant::now,
            builtIn = settingsStore.settings.map { it.builtInPlexPlayer }.distinctUntilChanged(),
            startBuiltIn = { item, option, profile, machine ->
                mediaViewer.value == profile && playbackHost?.startPlexPlayer(item, option, profile, machine) == true
            },
            awaitPlaybackSync = playbackSync::awaitStop,
            startShuffle = { episodes, profile, machine ->
                mediaViewer.value == profile && playbackHost?.startPlexShuffle(episodes, profile, machine) == true
            },
        )
    }

    val plexSignIn by lazy {
        PlexSignIn(
            tv = plexTv,
            prober = ConnectionProber(HttpServerProbe(plexHttp, plexHeaders)),
            save = { server, secrets ->
                storePlexSignIn(server, secrets, settingsStore::setPlexServer, secretStore::setPlex)
            },
            clock = System::currentTimeMillis,
            scope = applicationScope,
        )
    }

    fun saveSteamKey(profile: ProfileId, text: String): String? = com.garulf.overwatch.settings.ui.saveSteamKey(
        text = text,
        scope = applicationScope,
        store = { secretStore.setSteamApiKey(it) },
        refresh = { steamRepository.refresh(profile, 0) },
    )

    fun saveSteamId(profile: ProfileId, text: String): String? = com.garulf.overwatch.settings.ui.saveSteamId(
        text = text,
        scope = applicationScope,
        store = { settingsStore.setSteamId(profile, it) },
        refresh = { steamRepository.refresh(profile, 0) },
    )

    fun setGridKey(text: String?): String? {
        val key = text?.trim()
        if (key != null && (key.isEmpty() || key.any { it !in '!'..'~' })) return "Enter a SteamGridDB API key."
        applicationScope.launch {
            try {
                secretStore.setGridApiKey(key?.let(::GridKey))
                steamGridDb.rejected.value = false
                imageLoader.memoryCache?.clear()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("AppContainer", "Could not update the SteamGridDB key")
            }
        }
        return null
    }

    fun clearSteamKey() {
        applicationScope.launch {
            try {
                secretStore.setSteamApiKey(null)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("AppContainer", "Could not remove the Steam key (${e::class.java.simpleName})")
            }
        }
    }

    suspend fun addYouTubeChannel(profile: ProfileId, text: String): String? =
        when (val check = checkChannelEntry(text)) {
            is ChannelEntryCheck.Invalid -> check.message
            is ChannelEntryCheck.Valid -> addResultMessage(
                youtubeRepository.addChannels(profile, listOf(ChannelSeed(check.id, null))),
            )
        }

    fun removeYouTubeChannel(profile: ProfileId, id: ChannelId) {
        launchYouTubeAction("remove the YouTube channel") { youtubeRepository.removeChannel(profile, id) }
    }

    fun refreshYouTubeNow(profile: ProfileId) {
        launchYouTubeAction("refresh YouTube") { youtubeRepository.refresh(profile, 0) }
    }

    fun saveYouTubeClient(clientId: String, clientSecret: String): String? {
        val error = com.garulf.overwatch.settings.ui.checkClientId(clientId)
            ?: com.garulf.overwatch.settings.ui.checkClientSecret(clientSecret)
        if (error != null) return error
        launchYouTubeAction("save the Google Cloud client") {
            secretStore.setYouTubeClient(GoogleOAuthClient(clientId.trim(), clientSecret.trim()))
        }
        return null
    }

    fun clearYouTubeClient() {
        launchYouTubeAction("remove the Google Cloud client") { secretStore.setYouTubeClient(null) }
    }

    suspend fun syncYouTubeNow(profile: ProfileId): SyncResult = youtubeSubscriptionSync.sync(profile)

    fun signOutOfYouTube(profile: ProfileId) {
        launchYouTubeAction("sign out of YouTube") {
            if (hasUsedPeerSync()) {
                syncData.signOutYouTube(profile.value, false)
                youtubeAuth.invalidate(profile)
            } else {
                youtubeSubscriptionSync.signOut(profile)
            }
        }
    }

    internal suspend fun signOutYouTubeEverywhere(profile: ProfileId, expected: YouTubeAccount): String {
        val token = syncData.signOutYouTube(profile.value, true, expected)
            ?: return "Account changed. Check the current sign-in and try again."
        youtubeAuth.invalidate(profile)
        val lan = pairedTvs.lan.state.value
        val offline = lan.peers.filter { it.id !in lan.connected && profile.value in pairedTvs.state.value.links[it.id]?.plan?.links.orEmpty() }
        val pending = if (offline.isEmpty()) "Linked TVs will update on reconnect."
            else "Waiting for " + offline.joinToString { it.name } + "."
        try {
            if (!googleAuth.revokeSharedGrant(token)) {
                return "Removed here. Google no longer recognizes this sign-in. $pending"
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            return "Removed here. $pending Couldn't confirm revocation with Google."
        }
        return "Revoked with Google. $pending"
    }

    private fun launchYouTubeAction(what: String, action: suspend () -> Unit) {
        applicationScope.launch {
            try {
                action()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                Log.w("AppContainer", "Could not $what (${e::class.java.simpleName})")
            }
        }
    }

    fun signOutOfPlex() {
        applicationScope.launch {
            settingsStore.setPlexServer(null)
            secretStore.setPlex(null)
            plexRepository.signOut()
        }
    }

    val backdropArtLoader = BackdropArtLoader(context, imageLoader)
    val nextSceneLoader by lazy { NextSceneLoader(context, imageLoader) }

    val network by lazy { networkStatus(context, applicationScope) }
    internal val accessories by lazy { AccessoryMonitor(context, applicationScope) }

    fun startBackgroundWork() {
        plexCompanion.start()
        applicationScope.launch(Dispatchers.Default) {
            appRepository.watchPackages(context)
            postOwnEvents()
            followNoticeFamilies()
            youtubePlayback.start(
                combine(mediaViewer, notificationAccess.enabled, notificationAccess.connected) { viewer, allowed, connected ->
                    viewer.takeIf { allowed && connected }
                },
            )
            scheduleWorkers()
        }
        updateTriggers.start()
        pairedTvs.start()
        applicationScope.launch(Dispatchers.Main) {
            pairedTvs.media.messages.collect { message ->
                if (profileSession.personal.value != null) {
                    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    internal fun scheduleWorkers() = scheduleEach(
        context,
        listOf(
            { WeatherRefreshWorker.enqueue(it) },
            { PlexRefreshWorker.enqueue(it) },
            { SteamRefreshWorker.enqueue(it) },
            { YouTubeRefreshWorker.enqueue(it) },
            { YouTubeSubscriptionsWorker.enqueue(it) },
            { UpdateWorker.schedule(it, applicationScope, updateStore.prefs) },
        ),
    )

    private fun followNoticeFamilies() {
        applicationScope.launch {
            notificationCenter.followFamilies(settingsStore.settings.map { it.noticeFamilies }.distinctUntilChanged())
        }
    }

    private fun postOwnEvents() {
        applicationScope.launch {
            packageNotices(appRepository.packageEvents, ::launchableAppLabel).collect { notificationCenter.post(it) }
        }
    }

    fun appsViewModelFactory(profile: ProfileId) = AppsViewModel.Factory {
        val prefDao = database.appPrefDao()
        AppsViewModel(
            apps = appRepository.apps,
            launchStats = database.launchDao().observe(profile.value),
            appPrefs = prefDao.observe(profile.value),
            storedOrder = settingsStore.settings.map { it.appsOrder },
            saveOrder = { order -> if (!managedUsers.secondary) settingsStore.setAppsOrder(order) },
            savePrefs = prefDao::upsertAll,
            launchApp = { appLauncher.launch(it, profile) },
            profileId = profile.value,
        )
    }

    fun detailsViewModelFactory(profile: ProfileId, ratingKey: String) = DetailsViewModel.Factory {
        DetailsViewModel(ratingKey, profile, plexRepository, playDefaults, plexHandoff)
    }

    fun gameViewModelFactory(profile: ProfileId, key: String, menuOnly: Boolean = false) = GameViewModel.Factory {
        GameViewModel(
            key = key,
            menuOnly = menuOnly,
            profile = profile,
            launchStats = database.launchDao().observe(profile.value),
            library = gameLibrary,
            host = gameHost,
            defaults = gameDefaults,
            launcher = gameLauncher,
            packages = packageCheck,
            pairedHostId = pairingStore.pairing.map { it?.hostUniqueId },
            notices = notificationCenter,
        )
    }

    fun gamesViewModelFactory(profile: ProfileId) = GamesViewModel.Factory {
        GamesViewModel(
            profile = profile,
            library = gameLibrary,
            steam = steamRepository,
            host = gameHost,
            launcher = gameLauncher,
            pairedHostId = pairingStore.pairing.map { it?.hostUniqueId },
            notices = notificationCenter,
            installed = installedGames(profile).map { it.orEmpty() },
        )
    }

    fun androidGameViewModelFactory(profile: ProfileId, packageName: String) = AndroidGameViewModel.Factory {
        AndroidGameViewModel(packageName, installedGames(profile), launchApp = { appLauncher.launch(it, profile) })
    }

    private fun installedGames(profile: ProfileId): Flow<List<NativeGame>?> = combine(
        appRepository.apps,
        database.appPrefDao().observe(profile.value),
        database.launchDao().observe(profile.value),
    ) { apps, prefs, history -> apps?.let { nativeGames(it, prefs, history) } }

    fun householdViewModelFactory(profile: ProfileId) = HouseholdViewModel.Factory {
        HouseholdViewModel(profile = profile, repository = householdRepository)
    }

    internal fun musicViewModelFactory() = MusicViewModel.Factory {
        MusicViewModel(music.session, MusicStarter({ musicApp.start(MUSIC_ASSISTANT) }), music::choosePlayer, music::setOpenApp)
    }

    private val liveGuides = ConcurrentHashMap<ProfileId, LiveGuide>()

    /** What live channels [profile] has, shared by the Live TV page and its player. */
    internal fun liveGuide(profile: ProfileId): LiveGuide = liveGuides.getOrPut(profile) {
        LiveGuide(
            listOf(
                tunerChannels(profile),
                PhiladelphiaChannels(),
                FreeChannels(token = { plexAccountSource.first()?.accountTokenFor(profile) }, headers = plexHeaders),
            ),
            enabled = {
                val settings = settingsStore.settings.first()
                liveOrigins(settings.liveFree, settings.liveTuner)
            },
            account = { plexRepository.viewer(profile).first() },
            work = Dispatchers.Default,
        )
    }

    internal val liveReleases = LiveReleases(applicationScope)

    internal fun mayWatchLive(profile: ProfileId) = liveAllowed.value && mediaViewer.value == profile

    internal suspend fun tuneLive(profile: ProfileId, channel: LiveChannel): LiveStream =
        if (mayWatchLive(profile)) liveGuide(profile).tune(channel) else throw LiveFailure(LIVE_NOT_ALLOWED)

    private fun tunerChannels(profile: ProfileId) = TunerChannels(liveReleases, account = { plexRepository.viewer(profile).first() }) {
        val viewer = plexRepository.viewer(profile).first() ?: throw LiveFailure(LIVE_NOT_LINKED)
        plexRepository.browse(viewer) { it.liveTv() }
    }

    internal suspend fun tunerStatus(profile: ProfileId): String = try {
        tunerChannels(profile).status()
    } catch (problem: LiveFailure) {
        problem.reason
    }

    /** What the live player plays, and afterwards the channel it was left on. */
    internal var liveTurn: LiveTurn? = null

    private val liveFavorites = ConcurrentHashMap<ProfileId, LiveFavorites>()
    private val liveHistories = ConcurrentHashMap<ProfileId, LiveHistory>()

    /** Shared by Home, the Live TV page and the player, so that each sees what another changes. */
    internal fun liveFavorites(profile: ProfileId): LiveFavorites = liveFavorites.getOrPut(profile) {
        LiveFavorites(context.getSharedPreferences("live_favorites", Context.MODE_PRIVATE), profile)
    }

    internal fun liveHistory(profile: ProfileId): LiveHistory = liveHistories.getOrPut(profile) {
        LiveHistory(context.getSharedPreferences("live_history", Context.MODE_PRIVATE), profile)
    }

    private fun forgetLive(profile: ProfileId) {
        liveFavorites(profile).forget()
        liveHistory(profile).forget()
        liveGuides.remove(profile)
    }

    internal fun liveHomeViewModelFactory(profile: ProfileId) = LiveHomeViewModel.Factory {
        LiveHomeViewModel(liveGuide(profile), liveFavorites(profile), liveHistory(profile), liveAllowed)
    }

    internal fun liveViewModelFactory(profile: ProfileId) = LiveViewModel.Factory {
        LiveViewModel(
            liveGuide(profile),
            liveFavorites(profile),
            liveAllowed,
        )
    }

    fun youtubeViewModelFactory(profile: ProfileId) = YouTubeViewModel.Factory {
        YouTubeViewModel(
            profile = profile,
            library = youtubeRepository,
            launcher = videoLauncher,
            history = youtubeHistory.observe(profile),
            recommendations = youtubeListings.observe(profile),
            hasPlaybackAccess = { notificationAccess.enabled.value },
            watchNext = youtubeWatchNext.observe(profile),
        )
    }

    fun showViewModelFactory(profile: ProfileId, ratingKey: String) = ShowViewModel.Factory {
        ShowViewModel(ratingKey, profile, plexRepository, playDefaults, plexHandoff)
    }

    fun seasonViewModelFactory(profile: ProfileId, ratingKey: String) = SeasonViewModel.Factory {
        SeasonViewModel(ratingKey, profile, plexRepository, playDefaults, plexHandoff)
    }

    fun libraryViewModelFactory(profile: ProfileId, kind: PlexKind) = LibraryViewModel.Factory {
        LibraryViewModel(
            kind, profile, plexRepository, profileName = profileNameOf(profile),
            browser = PlexBrowser(plexRepository, profile, kind, plexHandoff.builtIn),
        )
    }

    private fun profileNameOf(profile: ProfileId): Flow<String> =
        settingsStore.profiles.map { list -> list.firstOrNull { it.id == profile }?.name.orEmpty() }.distinctUntilChanged()

    /** The paired host's uniqueId, else the awake host's: the folder cached host art lives under. */
    internal val cachedArtHostId: Flow<String?>
        get() = combine(pairingStore.pairing, gameHost.state) { pairing, state ->
            pairing?.hostUniqueId ?: (state as? HostState.Awake)?.info?.uniqueId
        }.distinctUntilChanged()

    fun searchViewModelFactory(profile: ProfileId, openPage: (Page) -> Unit) = SearchViewModel.Factory {
        SearchViewModel(
            apps = appRepository.apps,
            appPrefs = database.appPrefDao().observe(profile.value),
            launchStats = database.launchDao().observe(profile.value),
            movies = plexRepository.library(PlexKind.MOVIE, profile),
            shows = plexRepository.library(PlexKind.SHOW, profile),
            episodes = searchEpisodes(plexRepository, profile),
            games = gameLibrary.games(profile),
            hostId = cachedArtHostId,
            launchApp = { appLauncher.launch(it, profile) },
            openPage = openPage,
            videos = youtubeRepository.videos(profile),
            playVideo = { videoLauncher.play(it, profile) },
        )
    }

    fun homeViewModelFactory(profile: ProfileId, openPage: (Page) -> Unit = {}) = HomeViewModel.Factory {
        val saved = watchLater(profile)
        HomeViewModel(
            themed = themedRows(profile, saved),
            liveRow = combine(liveAllowed, settingsStore.settings) { allowed, settings ->
                allowed && settings.display.interfaceStyle == InterfaceStyle.NEXT
            },
            watchLater = saved.cards,
            movies = plexRepository.library(PlexKind.MOVIE, profile),
            shows = plexRepository.library(PlexKind.SHOW, profile),
            libraryAccess = saved.state.map { com.garulf.overwatch.home.band.LibraryAccess(it.libraryId, it.youtube) },
            openChannel = { id ->
                profileSession.personal.value == profile &&
                    AndroidVideoStarter(context::startActivity).start("https://www.youtube.com/channel/$id") != com.garulf.overwatch.youtube.play.VideoStart.NONE
            },
            canOpenSaved = saved::canOpen,
            apps = appRepository.apps,
            launchStats = database.launchDao().observe(profile.value),
            appPrefs = database.appPrefDao().observe(profile.value),
            weather = weatherRepository.state,
            lowEffects = settingsStore.settings.map { it.lowEffects },
            recentPortraits = settingsStore.settings.map { it.recentPortraits },
            homeRows = homeRows.observe(profile),
            preferences = recentStore.observe(profile),
            removeRecent = { recentStore.dismiss(profile, it) },
            resumePlex = { item ->
                profileSession.personal.value == profile &&
                    plexHandoff.resumeFromHome(item, profile) == com.garulf.overwatch.plex.play.HandoffResult.Started
            },
            launchApp = { appLauncher.launch(it, profile) },
            refreshWeather = { weatherRepository.refreshIfStale() },
            refreshApps = appRepository::refresh,
            appDiscoveryIssue = appRepository.discoveryIssue,
            loadDetail = { item -> (plexRepository.refreshItem(item.ratingKey, profile) as? ItemRefresh.Ok)?.detail },
            continueWatching = plexRepository.continueWatching(profile),
            refreshPlex = { force ->
                if (force) playbackSync.awaitStop()
                if (force) plexRepository.refreshContinue(profile, maxAgeMs = 0)
                else plexRepository.refreshContinue(profile)
                plexRepository.refreshLibraries(profile)
            },
            handoffStarted = plexHandoff::consumeStarted,
            games = gameLibrary.games(profile),
            refreshSteam = { force ->
                if (force) steamRepository.refresh(profile, maxAgeMs = 0)
                else steamRepository.refresh(profile)
            },
            gameStarted = gameLauncher::consumeStarted,
            hostId = cachedArtHostId,
            openPage = openPage,
            videos = youtubeRepository.videos(profile),
            refreshYouTube = { youtubeRepository.refresh(profile) },
            history = youtubeHistory.observe(profile),
            pairedVideos = recentVideos.observe(profile),
            resumeVideo = { video, position -> videoLauncher.play(video, profile, position) },
            recommendations = youtubeListings.observe(profile),
            playVideo = { videoLauncher.play(it, profile) },
            recent = plexRepository.recent(profile),
            unwatched = plexRepository.unwatched(profile),
            refreshRecent = { force ->
                if (force) playbackSync.awaitStop()
                plexRepository.refreshRecentForHome(profile, force)
            },
        )
    }
}

internal fun scheduleEach(context: Context, schedules: List<(Context) -> Unit>) {
    schedules.forEach { schedule ->
        try {
            schedule(context)
        } catch (e: IllegalStateException) {
            Log.w("AppContainer", "Could not schedule background work", e)
        }
    }
}
