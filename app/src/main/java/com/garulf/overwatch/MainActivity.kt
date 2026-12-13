package com.garulf.overwatch

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.garulf.overwatch.home.MessageBar
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.power.OverwatchAdminReceiver
import com.garulf.overwatch.power.PowerController
import com.garulf.overwatch.power.PowerMenu
import com.garulf.overwatch.quick.DeviceVolume
import com.garulf.overwatch.quick.OWNER_ONLY_MESSAGE
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.quick.QuickSystemActions
import com.garulf.overwatch.quick.QuickSystemState
import com.garulf.overwatch.quick.SystemLink
import com.garulf.overwatch.quick.ownerLocked
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.NoticeToastHost
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.OpenResult
import com.garulf.overwatch.notify.message
import com.garulf.overwatch.notify.openUnlistedApp
import com.garulf.overwatch.shelf.PackageManagerIntentStarter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.home.HomeScreen
import com.garulf.overwatch.search.SearchScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.garulf.overwatch.games.ui.GamePage
import com.garulf.overwatch.games.ui.GamesScreen
import com.garulf.overwatch.youtube.ui.YouTubeScreen
import com.garulf.overwatch.household.ui.HouseholdScreen
import com.garulf.overwatch.plex.ui.DetailsPage
import com.garulf.overwatch.plex.ui.ShowPage
import com.garulf.overwatch.plex.ui.LibraryScreen
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.PageStores
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.status.LocalStatusRuntime
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.remember
import com.garulf.overwatch.apps.setHidden
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.switchedMessage
import com.garulf.overwatch.shell.ProfileChangeEffect
import com.garulf.overwatch.shell.ProfileStores
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.color
import androidx.compose.foundation.background
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
import com.garulf.overwatch.quick.SETTINGS_UNAVAILABLE_MESSAGE
import com.garulf.overwatch.quick.launchSettings
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.settings.ui.BackupActions
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.backup.share.shareServiceName
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.CopyFromTvActions
import com.garulf.overwatch.settings.ui.ShareActions
import com.garulf.overwatch.settings.ui.ShareIdentity
import com.garulf.overwatch.settings.ui.YouTubeActions
import com.garulf.overwatch.settings.ui.YouTubeAccountActions
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.settings.ui.NotificationActions
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.PlexActions
import com.garulf.overwatch.settings.ui.ProfilesActions
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.settings.ui.MoonlightActions
import com.garulf.overwatch.settings.ui.GridActions
import com.garulf.overwatch.settings.ui.SteamActions
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.garulf.overwatch.settings.ui.AndroidProfileActions
import com.garulf.overwatch.profile.ui.AfterPick
import com.garulf.overwatch.profile.ui.LocalLockClock
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.PickerViewModel
import com.garulf.overwatch.profile.ui.ProfilePicker
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.ModalSound
import com.garulf.overwatch.ui.sound.uiSoundKeys
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private val container get() = (application as OverwatchApp).container

    private val viewModel: ShellViewModel by viewModels {
        ShellViewModel.Factory(container.settingsStore.settings.map { it.lowEffects })
    }

    private val profileStores: ProfileStores by viewModels()

    private val pickerViewModel: PickerViewModel by viewModels { container.pickerViewModelFactory() }

    /** Set when the picker finishes with ADD_PERSON; Settings > Profiles reads it to start adding a person. */
    internal var pendingAddPerson by mutableStateOf(false)

    private val settingsMessage by lazy { TransientMessage(lifecycleScope) }
    private val deviceVolume by lazy { DeviceVolume(this) }

    private val powerController by lazy {
        val dpm = getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(this, OverwatchAdminReceiver::class.java)
        PowerController(isAdminActive = { dpm.isAdminActive(admin) }, lockNow = { dpm.lockNow() })
    }

    private var pendingSettingsCategory by mutableStateOf<SettingsCategory?>(null)

    private var settingsRequests by mutableIntStateOf(0)

    private val pageStores = PageStores()

    private var fullyDrawnReported = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = viewModel.dispatch(ShellEvent.Back)
            },
        )
        // ShellScreen paints the whole window; the theme background would be one more full-screen fill per frame.
        window.setBackgroundDrawable(null)
        lifecycleScope.launch {
            pickerViewModel.afterPick.collect { after ->
                if (after == AfterPick.ADD_PERSON) {
                    pendingAddPerson = true
                    openSettingsCategory(SettingsCategory.PROFILES)
                }
            }
        }
        lifecycleScope.launch {
            pickerViewModel.switched.collect(::showSwitched)
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.screenWatch.screenOn.collect { pickerViewModel.checkWake() }
            }
        }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                container.settingsStore.settings.map { it.statusBar.enabled }.distinctUntilChanged()
                    .collect(container.statusRuntime::syncService)
            }
        }
        setContent {
            val display by remember { container.settingsStore.settings.map { it.display } }
                .collectAsStateWithLifecycle(DisplaySettings())
            LauncherDisplay(display) {
                OverwatchTheme {
                    CompositionLocalProvider(
                        LocalUiSounds provides container.uiSounds,
                        LocalStatusRuntime provides container.statusRuntime,
                    ) {
                        Box(Modifier.fillMaxSize().uiSoundKeys(), propagateMinConstraints = true) { Root() }
                    }
                }
            }
        }
    }

    @Composable
    private fun Root() {
        val active by container.profileSession.active.collectAsStateWithLifecycle()
        val profile = active
        if (profile == null) {
            Box(Modifier.fillMaxSize().background(OverwatchColors.Background))
        } else {
            ProfileChangeEffect(profile, ::onProfileChanged)
            val profiles by container.settingsStore.profiles.collectAsStateWithLifecycle(emptyList())
            val person = profiles.firstOrNull { it.id == profile } ?: OWNER_SEED
            val pickerState by pickerViewModel.state.collectAsStateWithLifecycle()
            val pickerProfiles by pickerViewModel.profiles.collectAsStateWithLifecycle()
            CompositionLocalProvider(
                LocalAccent provides person.accent.color,
                LocalLockClock provides container.lockClock,
            ) {
                key(profile.value) {
                    CompositionLocalProvider(
                        LocalViewModelStoreOwner provides profileStores.owner(profile),
                        LocalProfilePickerOpen provides (pickerState !is PickerState.Hidden),
                    ) {
                        DisposableEffect(profile) { onDispose { profileStores.release(profile) } }
                        ProfileContent(profile, person, ownerLocked(profile, profiles), pickerOpen = pickerState !is PickerState.Hidden)
                    }
                }
                if (pickerState !is PickerState.Hidden) {
                    ModalSound()
                    val pickerActive by pickerViewModel.active.collectAsStateWithLifecycle()
                    ProfilePicker(
                        state = pickerState,
                        profiles = pickerProfiles,
                        active = pickerActive,
                        canAdd = pickerViewModel.canAdd,
                        needsPin = pickerViewModel::needsPin,
                        onPick = pickerViewModel::pick,
                        onAdd = pickerViewModel::addPerson,
                        onDigit = pickerViewModel::digit,
                        onDelete = pickerViewModel::deleteDigit,
                        onBack = pickerViewModel::back,
                    )
                }
            }
        }
    }

    private fun showSwitched(id: ProfileId) {
        val name = pickerViewModel.profiles.value.firstOrNull { it.id == id }?.name ?: return
        settingsMessage.replace(switchedMessage(name))
    }

    override fun onStart() {
        super.onStart()
        container.statusRuntime.homeVisible.value = true
        pickerViewModel.checkWake()
    }

    override fun onStop() {
        container.statusRuntime.homeVisible.value = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        lifecycleScope.launch(Dispatchers.IO) { container.managedUsers.restoreTvKeyboard() }
        container.notificationAccess.refresh()
        container.statusRuntime.refreshAccess()
    }

    private fun onProfileChanged() {
        viewModel.dispatch(ShellEvent.ProfileSwitched)
        pageStores.retain(emptyList())
    }

    private fun onShelfReady() {
        if (fullyDrawnReported) return
        fullyDrawnReported = true
        reportFullyDrawn()
    }

    @Composable
    private fun ProfileContent(profile: ProfileId, person: Profile, systemLocked: Boolean, pickerOpen: Boolean) {
        val shell = viewModel
        val openPage = remember(shell) { { page: Page -> shell.dispatch(ShellEvent.OpenPage(page)) } }
        val openHousehold = remember(shell) { { shell.dispatch(ShellEvent.Choose(MenuItem.HOUSEHOLD)) } }
        val remote by container.accessories.remoteStatus.collectAsStateWithLifecycle(initialValue = null)
        val message by settingsMessage.text.collectAsStateWithLifecycle()
        val shellState by shell.state.collectAsStateWithLifecycle()
        val unseenNotices by container.notificationCenter.unseenCount.collectAsStateWithLifecycle()
        val showToasts by remember { container.settingsStore.settings.map { it.showToasts } }.collectAsStateWithLifecycle(true)
        LaunchedEffect(shellState.pages) { pageStores.retain(shellState.pages) }
        Box(Modifier.fillMaxSize()) {
            ShellScreen(
                viewModel = shell,
                home = { overlayOpen ->
                    HomeScreen(
                        viewModel = viewModel(key = "home", factory = container.homeViewModelFactory(profile, openPage, openHousehold)),
                        network = container.network,
                        remote = remote,
                        imageLoader = container.imageLoader,
                        backdropLoader = container.backdropArtLoader,
                        overlayOpen = overlayOpen,
                        onShellEvent = shell::dispatch,
                        profile = person,
                        onOpenProfiles = { openProfiles() },
                        onShelfReady = {
                            onShelfReady()
                            pickerViewModel.homeReady()
                        },
                        noticeCount = unseenNotices,
                    )
                },
                apps = { overlayOpen ->
                    AppsScreen(
                        viewModel = viewModel(key = "apps", factory = container.appsViewModelFactory(profile)),
                        overlayOpen = overlayOpen,
                        imageLoader = container.imageLoader,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                    )
                },
                settings = { onOpenMenu -> SettingsHost(profile, onOpenMenu) },
                quickAccess = { tab ->
                    val weather by container.weatherRepository.state.collectAsStateWithLifecycle()
                    val lowEffects by shell.lowEffects.collectAsStateWithLifecycle()
                    val notices by container.notificationCenter.notices.collectAsStateWithLifecycle()
                    val volume by deviceVolume.level.collectAsStateWithLifecycle(initialValue = remember { deviceVolume.read() })
                    val links = remember {
                        SystemLink.entries.filterTo(mutableSetOf()) { it.intent().resolveActivity(packageManager) != null }
                    }
                    val network by container.network.collectAsStateWithLifecycle()
                    val uiSounds by remember { container.settingsStore.settings.map { it.uiSounds } }.collectAsStateWithLifecycle(true)
                    val status by container.statusRuntime.settings.collectAsStateWithLifecycle()
                    val paused by container.statusRuntime.paused.collectAsStateWithLifecycle()
                    QuickAccessPanel(
                        onLaunchSettings = ::openSettings,
                        initialTab = tab,
                        focusConnections = tab == QuickTab.QUICK_SETTINGS,
                        weather = weather,
                        lowEffects = lowEffects,
                        onLowEffects = { enabled -> lifecycleScope.launch { container.settingsStore.setLowEffects(enabled) } },
                        onOpenSettings = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                        notices = notices,
                        onNotificationsOpened = { lifecycleScope.launch { container.notificationCenter.markAllSeen() } },
                        onOpenNotice = { openNotice(profile, it) },
                        system = QuickSystemState(
                            volume = volume,
                            network = network,
                            remote = remote,
                            devices = container.accessories.devices,
                            uiSounds = uiSounds,
                            ownerLocked = systemLocked,
                            availableLinks = links,
                            statusBarHidden = paused.takeIf { status.enabled },
                        ),
                        systemActions = QuickSystemActions(
                            setVolume = deviceVolume::set,
                            setStatusBarHidden = { container.statusRuntime.paused.value = it },
                            setUiSounds = { on -> lifecycleScope.launch { container.settingsStore.setUiSounds(on) } },
                            openLauncherSettings = { openSettingsCategory(SettingsCategory.PROFILES) },
                            openDeviceSettings = { openSettingsCategory(SettingsCategory.DEVICE) },
                            onOwnerLocked = { settingsMessage.show(OWNER_ONLY_MESSAGE) },
                        ),
                    )
                },
                search = {
                    SearchScreen(
                        viewModel = viewModel(key = "search", factory = container.searchViewModelFactory(profile, openPage)),
                        imageLoader = container.imageLoader,
                    )
                },
                power = { PowerMenu(powerController, onClose = { shell.dispatch(ShellEvent.Back) }) },
                noticeToast = { screenToastShowing ->
                    NoticeToastHost(
                        arrivals = container.notificationCenter.arrivals,
                        enabled = showToasts,
                        screenToastShowing = screenToastShowing || message != null,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                },
                page = { page -> PageHost(profile, page) },
                library = { kind, overlayOpen ->
                    LibraryScreen(
                        kind = kind,
                        viewModel = viewModel(
                            key = "library:${kind.name}",
                            factory = container.libraryViewModelFactory(profile, kind),
                        ),
                        imageLoader = container.imageLoader,
                        overlayOpen = overlayOpen,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                        onOpenPage = openPage,
                        onSignIn = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                        onOpenSettings = { openSettingsCategory(SettingsCategory.PROFILES) },
                    )
                },
                games = { overlayOpen ->
                    GamesScreen(
                        viewModel = viewModel(key = "games", factory = container.gamesViewModelFactory(profile)),
                        imageLoader = container.imageLoader,
                        overlayOpen = overlayOpen,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                        onOpenPage = openPage,
                        onSetUpSteam = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                    )
                },
                youtube = { overlayOpen ->
                    YouTubeScreen(
                        viewModel = viewModel(key = "youtube", factory = container.youtubeViewModelFactory(profile)),
                        imageLoader = container.imageLoader,
                        overlayOpen = overlayOpen,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                        onAddChannels = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                    )
                },
                household = { overlayOpen ->
                    HouseholdScreen(
                        viewModel = viewModel(key = "household", factory = container.householdViewModelFactory(profile)),
                        imageLoader = container.imageLoader,
                        overlayOpen = overlayOpen,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                        onPickProfile = { id -> openProfiles(id) },
                    )
                },
                pickerOpen = pickerOpen,
            )
            MessageBar(message, Modifier.align(Alignment.BottomEnd))
        }
    }

    @Composable
    private fun PageHost(profile: ProfileId, page: Page) {
        val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
        CompositionLocalProvider(LocalLowEffects provides lowEffects) { PageContent(profile, page) }
    }

    @Composable
    private fun PageContent(profile: ProfileId, page: Page) {
        when (page) {
            is Page.Details -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                DetailsPage(
                    viewModel = viewModel(factory = container.detailsViewModelFactory(profile, page.ratingKey)),
                    imageLoader = container.imageLoader,
                    onOpenPage = { viewModel.dispatch(ShellEvent.OpenPage(it)) },
                )
            }
            is Page.Show -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                ShowPage(
                    viewModel = viewModel(factory = container.showViewModelFactory(profile, page.ratingKey)),
                    imageLoader = container.imageLoader,
                    onOpenPage = { viewModel.dispatch(ShellEvent.OpenPage(it)) },
                )
            }
            is Page.Game -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                GamePage(
                    viewModel = viewModel(factory = container.gameViewModelFactory(profile, page.key)),
                    imageLoader = container.imageLoader,
                    onOpenPage = { viewModel.dispatch(ShellEvent.OpenPage(it)) },
                )
            }
        }
    }

    @Composable
    private fun SettingsHost(profile: ProfileId, onOpenMenu: () -> Unit) {
        val requests = settingsRequests
        val wakes by pickerViewModel.wakePickerCount.collectAsStateWithLifecycle()
        val initialCategory = remember(requests) { pendingSettingsCategory ?: SettingsCategory.PROFILES }
        val openAddOnStart = remember(requests) { pendingAddPerson }
        LaunchedEffect(requests) {
            pendingSettingsCategory = null
            pendingAddPerson = false
        }
        val settings by container.settingsStore.settings.collectAsStateWithLifecycle(initialValue = null)
        val hiddenApps by remember(profile) { hiddenAppsFlow(profile) }.collectAsStateWithLifecycle(emptyList())
        val current = settings ?: return
        val actions = remember(profile, onOpenMenu, openAddOnStart) {
            val share = ShareActions(
                lanIp = { lanIpv4(this@MainActivity) },
                exportText = container.backupManager::exportText,
                fileName = container.backupManager::exportFileName,
                preview = container.backupManager::preview,
                import = container.backupManager::importDecoded,
                showMessage = settingsMessage::show,
                addChannels = { container.youtubeRepository.addChannels(profile, it) },
                advertiser = container.shareAdvertiser,
                identity = {
                    withContext(Dispatchers.IO) { ShareIdentity(shareServiceName(container.deviceName()), container.shareIdentity.id()) }
                },
            )
            SettingsActions(
                setUnit = { unit -> lifecycleScope.launch { container.settingsStore.setUnit(unit) } },
                setLocation = { place -> lifecycleScope.launch { container.settingsStore.setLocation(place) } },
                setAutoUiScale = { on -> lifecycleScope.launch { container.settingsStore.setAutoUiScale(on) } },
                setAutoScreenSize = { on -> lifecycleScope.launch { container.settingsStore.setAutoScreenSize(on) } },
                setUiScale = { percent -> lifecycleScope.launch { container.settingsStore.setUiScale(percent) } },
                setScreenSize = { percent -> lifecycleScope.launch { container.settingsStore.setScreenSize(percent) } },
                setLowEffects = { on -> lifecycleScope.launch { container.settingsStore.setLowEffects(on) } },
                setUiSounds = { on -> lifecycleScope.launch { container.settingsStore.setUiSounds(on) } },
                setNavigationSounds = { on -> lifecycleScope.launch { container.settingsStore.setNavigationSounds(on) } },
                notifications = NotificationActions(
                    access = container.notificationAccess.enabled,
                    openAccess = { openSettings(container.notificationAccess.settingsIntent()) },
                    setShowToasts = { on -> lifecycleScope.launch { container.settingsStore.setShowToasts(on) } },
                    setFamily = { family, on -> lifecycleScope.launch { container.settingsStore.setNoticeFamily(family, on) } },
                ),
                searchPlaces = container.weatherClient::searchPlaces,
                unhide = { entry -> unhide(profile, entry) },
                launchSettings = ::openSettings,
                openMenu = onOpenMenu,
                plex = PlexActions(
                    state = container.plexSignIn.state,
                    status = container.plexRepository.status,
                    serverName = container.plexAccount.map { it?.server?.name },
                    start = container.plexSignIn::start,
                    cancel = container.plexSignIn::cancel,
                    choose = container.plexSignIn::choose,
                    signOut = container::signOutOfPlex,
                ),
                steam = SteamActions(
                    status = container.steamRepository.status(profile),
                    keySet = container.secretStore.steamApiKey.map { it != null },
                    steamId = container.settingsStore.settings.map { it.steamIds[profile.value] },
                    saveKey = { text -> container.saveSteamKey(profile, text) },
                    saveSteamId = { text -> container.saveSteamId(profile, text) },
                    clearKey = container::clearSteamKey,
                ),
                grid = GridActions(container.gridEnabled, container.steamGridDb.rejected, container::setGridKey),
                moonlight = MoonlightActions(
                    config = container.gameHost.config,
                    paired = container.pairingStore.pairing.map { it != null },
                    pairing = container.pairingFlow.state,
                    moonlightInstalled = { container.packageCheck.installed(MOONLIGHT_PACKAGE) },
                    setAddress = container::setGamingPcAddress,
                    start = container.pairingFlow::start,
                    cancel = container.pairingFlow::cancel,
                    forget = { container.pairingFlow.forget() },
                ),
                youtube = YouTubeActions(
                    status = container.youtubeRepository.status(profile),
                    channels = container.youtubeRepository.channels(profile),
                    addChannel = { text -> container.addYouTubeChannel(profile, text) },
                    removeChannel = { id -> container.removeYouTubeChannel(profile, id) },
                    refresh = { container.refreshYouTubeNow(profile) },
                    youtubeInstalled = { container.packageCheck.installed(YOUTUBE_TV_PACKAGE) },
                    share = share,
                    account = YouTubeAccountActions(
                        clientSet = container.secretStore.youtubeClient.map { it != null },
                        saveClient = container::saveYouTubeClient,
                        clearClient = container::clearYouTubeClient,
                        account = container.secretStore.youtubeAccounts.map { it[profile.value] },
                        syncedCount = container.settingsStore.settings.map { it.youtubeAccountChannels[profile.value].orEmpty().size },
                        signIn = container.youtubeSignIn.state,
                        start = { container.youtubeSignIn.start(profile) },
                        cancel = container.youtubeSignIn::cancel,
                        syncNow = { container.syncYouTubeNow(profile) },
                        signOut = { container.signOutOfYouTube(profile) },
                    ),
                ),
                profiles = profilesActions(profile, openAddOnStart),
                backup = BackupActions(
                    folderPath = container.backupManager.folderPath,
                    export = { includeSecrets -> container.backupManager.exportToFolder(includeSecrets).name },
                    list = container.backupManager::listBackups,
                    preview = container.backupManager::previewFile,
                    import = container.backupManager::importFile,
                    showMessage = settingsMessage::show,
                    share = share,
                    copy = CopyFromTvActions(
                        findTvs = { flow { emitAll(container.tvFinder.find(container.shareIdentity.id())) }.flowOn(Dispatchers.IO) },
                        download = container.copyFromTv::download,
                        preview = container.backupManager::preview,
                        import = container.backupManager::importDecoded,
                        showMessage = settingsMessage::show,
                    ),
                ),
            )
        }
        key(requests) {
            SettingsScreen(current, hiddenApps, container.imageLoader, actions, initialCategory, ownerLockGeneration = wakes)
        }
    }

    private fun openProfiles(focus: ProfileId? = null) {
        pickerViewModel.open(focus = focus)
    }

    private fun profilesActions(profile: ProfileId, openAddOnStart: Boolean): ProfilesActions {
        val repository = container.profileRepository
        val store = container.settingsStore
        val linker = container.plexHomeLinker
        val users = container.managedUsers
        return ProfilesActions(
            androidUsers = if (users.primary || users.linked.value.isNotEmpty()) AndroidProfileActions(
                linked = users.linked,
                create = { person ->
                    check(container.profileSession.current() == OWNER_SEED.id)
                    check(store.profiles.first().any { it.id == person.id })
                    users.create(person)
                },
                remove = { id ->
                    check(container.profileSession.current() == OWNER_SEED.id)
                    users.remove(id)
                },
                release = {
                    users.release()
                    recreate()
                },
            ) else null,
            returnToPicker = if (users.secondary) ({ openProfiles() }) else null,
            profiles = store.profiles,
            active = profile,
            add = repository::add,
            rename = repository::rename,
            setAvatar = { id, art -> lifecycleScope.launch { repository.setAvatar(id, art) } },
            setAccent = { id, color -> lifecycleScope.launch { repository.setAccent(id, color) } },
            setPin = repository::setPin,
            removePin = { id -> lifecycleScope.launch { repository.removePin(id) } },
            remove = { id -> lifecycleScope.launch { repository.remove(id) } },
            checkPin = container.pinGate::check,
            pickerRule = store.settings.map { it.pickerRule },
            setPickerRule = { rule -> lifecycleScope.launch { store.setPickerRule(rule) } },
            plexUsers = linker::users,
            linkPlex = linker::link,
            unlinkPlex = { id -> lifecycleScope.launch { linker.unlink(id) } },
            openAddOnStart = openAddOnStart,
        )
    }

    private fun hiddenAppsFlow(profile: ProfileId): Flow<List<HiddenApp>> = combine(
        container.database.appPrefDao().observe(profile.value),
        container.appRepository.apps,
    ) { prefs, apps ->
        val byPackage = apps.orEmpty().associateBy { it.packageName }
        prefs.filter { it.hidden }.map { HiddenApp(it.packageName, byPackage[it.packageName]) }
            .sortedBy { it.label.lowercase() }
    }

    private fun openSettingsCategory(category: SettingsCategory) {
        pendingSettingsCategory = category
        settingsRequests++
        viewModel.dispatch(ShellEvent.Choose(MenuItem.SETTINGS))
    }

    private fun openNotice(profile: ProfileId, notice: Notice) {
        when (val target = notice.target) {
            is NoticeTarget.SystemIntent -> openSystemNotice(target.key)
            is NoticeTarget.OpenApp -> openApp(profile, target.packageName)
            NoticeTarget.Games -> viewModel.dispatch(ShellEvent.Choose(MenuItem.GAMES))
            NoticeTarget.Backup -> openSettingsCategory(SettingsCategory.BACKUP)
        }
    }

    private fun openSystemNotice(key: String) {
        val result = container.systemNoticeActions.open(key, this)
        when (result) {
            OpenResult.OPENED -> viewModel.dispatch(ShellEvent.Back)
            OpenResult.GONE -> container.notificationCenter.onSystemRemoved(key)
            OpenResult.NO_ACTION -> Unit
        }
        result.message()?.let(settingsMessage::show)
    }

    private fun openApp(profile: ProfileId, packageName: String) {
        val app = container.appRepository.apps.value?.firstOrNull { it.packageName == packageName }
        if (app != null) {
            viewModel.dispatch(ShellEvent.Back)
            lifecycleScope.launch { container.appLauncher.launch(app, profile) }
            return
        }
        val failure = openUnlistedApp(PackageManagerIntentStarter(this), packageName)
        if (failure == null) viewModel.dispatch(ShellEvent.Back) else settingsMessage.show(failure)
    }

    private fun openSettings(intent: Intent) {
        if (!launchSettings(intent)) settingsMessage.show(SETTINGS_UNAVAILABLE_MESSAGE)
    }

    private fun unhide(profile: ProfileId, entry: HiddenApp) {
        val dao = container.database.appPrefDao()
        lifecycleScope.launch {
            val prefs = dao.observe(profile.value).first()
            dao.upsertAll(setHidden(prefs, entry.packageName, hidden = false, profile.value))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) viewModel.dispatch(ShellEvent.HomeIntent)
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            container.accessories.onKey(event.device)
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SEARCH -> true.also {
            shellEventFor(keyCode, pickerViewModel.state.value !is PickerState.Hidden)?.let(viewModel::dispatch)
        }
        else -> super.onKeyDown(keyCode, event)
    }
}

internal fun shellEventFor(keyCode: Int, pickerVisible: Boolean): ShellEvent? = when {
    pickerVisible -> null
    keyCode == KeyEvent.KEYCODE_MENU -> ShellEvent.OpenMenu
    keyCode == KeyEvent.KEYCODE_SEARCH -> ShellEvent.OpenSearch
    else -> null
}
