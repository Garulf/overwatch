package com.garulf.overwatch

import android.content.Intent
import android.os.Bundle
import android.os.PowerManager
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.games.ui.GamesViewModel
import com.garulf.overwatch.home.MessageBar
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.next.apps.NextAppsScreen
import com.garulf.overwatch.next.games.NextAndroidGamePage
import com.garulf.overwatch.next.games.NextGamePage
import com.garulf.overwatch.next.games.NextGamesScreen
import com.garulf.overwatch.next.stage.AccentStage
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.accent
import com.garulf.overwatch.next.live.NextLiveScreen
import com.garulf.overwatch.next.music.NextMusicScreen
import com.garulf.overwatch.next.youtube.NextYouTubeScreen
import com.garulf.overwatch.power.PowerMenu
import com.garulf.overwatch.quick.DeviceVolume
import com.garulf.overwatch.quick.OWNER_ONLY_MESSAGE
import com.garulf.overwatch.quick.LauncherRequest
import com.garulf.overwatch.quick.RemoteShortcut
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.KeyPresses
import com.garulf.overwatch.remote.LauncherRemote
import com.garulf.overwatch.remote.PAUSED_MESSAGE
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteKey
import com.garulf.overwatch.remote.runDeviceAction
import com.garulf.overwatch.remote.shellEvent
import com.garulf.overwatch.remote.sendAudioCommand
import com.garulf.overwatch.quick.QuickAccessHost
import com.garulf.overwatch.quick.QuickAccessRoutes
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.settings.settingsAccess
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.NightDialog
import com.garulf.overwatch.shell.Overlay
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.NoticeToastHost
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.OpenResult
import com.garulf.overwatch.notify.message
import com.garulf.overwatch.notify.openUnlistedApp
import com.garulf.overwatch.shelf.PackageManagerIntentStarter
import com.garulf.overwatch.youtube.ui.YouTubeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.garulf.overwatch.update.isSystemUser
import com.garulf.overwatch.update.InstallOutcome
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.home.HomeScreen
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.next.details.NextDetailsPage
import com.garulf.overwatch.next.details.NextSeasonPage
import com.garulf.overwatch.next.details.NextShowPage
import com.garulf.overwatch.next.home.HomeLive
import com.garulf.overwatch.next.home.NextHomeScreen
import com.garulf.overwatch.next.library.NextLibraryScreen
import com.garulf.overwatch.next.search.NextSearchScreen
import com.garulf.overwatch.next.weather.NextWeatherScreen
import com.garulf.overwatch.web.PhoneRemote
import com.garulf.overwatch.web.phoneLibrary
import com.garulf.overwatch.search.SearchResult
import com.garulf.overwatch.search.SearchViewModel
import com.garulf.overwatch.watchlater.LocalWatchLater
import com.garulf.overwatch.watchlater.rememberWatchLaterActions
import com.garulf.overwatch.search.SearchScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.garulf.overwatch.games.ui.AndroidGamePage
import com.garulf.overwatch.games.ui.AndroidGameViewModel
import com.garulf.overwatch.games.ui.GamePage
import com.garulf.overwatch.games.ui.GameViewModel
import com.garulf.overwatch.games.ui.GamesScreen
import com.garulf.overwatch.apps.ui.LocalAppBanners
import com.garulf.overwatch.games.ui.LocalArtwork
import com.garulf.overwatch.games.ui.LocalTileOptions
import com.garulf.overwatch.games.ui.TileOptions
import com.garulf.overwatch.games.ui.TileOptionsHost
import com.garulf.overwatch.youtube.ui.YouTubeScreen
import com.garulf.overwatch.cameras.ui.CamerasPage
import com.garulf.overwatch.household.ui.HouseholdScreen
import com.garulf.overwatch.household.ui.HouseholdViewModel
import com.garulf.overwatch.next.household.NextHouseholdScreen
import com.garulf.overwatch.next.section.RailPage
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.plex.live.LiveHomeViewModel
import com.garulf.overwatch.plex.live.player.LiveList
import com.garulf.overwatch.plex.live.player.LivePreview
import com.garulf.overwatch.plex.live.player.ON_NOW_CHANNELS
import com.garulf.overwatch.plex.live.player.LiveTurn
import com.garulf.overwatch.plex.live.player.startLivePlayer
import com.garulf.overwatch.plex.ui.DetailsPage
import com.garulf.overwatch.plex.ui.DetailsViewModel
import com.garulf.overwatch.plex.ui.SeasonPage
import com.garulf.overwatch.plex.ui.SeasonViewModel
import com.garulf.overwatch.plex.ui.ShowPage
import com.garulf.overwatch.plex.ui.ShowViewModel
import com.garulf.overwatch.plex.ui.LibraryScreen
import com.garulf.overwatch.plex.ui.LibraryViewModel
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.shell.PageStores
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.Section
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.SettingsHooks
import com.garulf.overwatch.settings.ui.LocalMainUserLock
import com.garulf.overwatch.settings.ui.LocalPairedTvs
import com.garulf.overwatch.settings.ui.LocalPhoneAccess
import com.garulf.overwatch.settings.ui.LocalRemoteControls
import com.garulf.overwatch.settings.ui.PhoneAccessControls
import com.garulf.overwatch.web.WebControl
import com.garulf.overwatch.settings.settingsActions
import com.garulf.overwatch.backup.tvRestoreAccess
import com.garulf.overwatch.settings.ui.settingsCategoryFor
import com.garulf.overwatch.settings.hiddenApps
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.lightMode
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ha.LocalHomeAssistant
import com.garulf.overwatch.status.LocalStatusRuntime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.switchedMessage
import com.garulf.overwatch.shell.ValueChangeEffect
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
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.settings.ui.SettingsCategory
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.garulf.overwatch.profile.ui.AfterPick
import com.garulf.overwatch.profile.ui.GuestScreen
import com.garulf.overwatch.profile.ui.LocalLockClock
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.PickerViewModel
import com.garulf.overwatch.profile.ui.ProfilePicker
import com.garulf.overwatch.profile.ui.UserSwitchSplash
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.ModalSound
import com.garulf.overwatch.ui.sound.uiSoundKeys
import com.garulf.overwatch.ui.LocalProfilePickerOpen
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.content.ActivityNotFoundException
import android.util.Log
import com.garulf.overwatch.ui.modal.LocalModalTracker
import com.garulf.overwatch.ui.modal.ModalTracker
import com.garulf.overwatch.update.ui.UpdateReadyPrompt

class MainActivity : ComponentActivity() {
    private val container get() = (application as OverwatchApp).container

    private val viewModel: ShellViewModel by viewModels {
        ShellViewModel.Factory(container.settingsStore.settings.map { it.lowEffects })
    }

    private val profileStores: ProfileStores by viewModels()

    private val pickerViewModel: PickerViewModel by viewModels { container.pickerViewModelFactory() }
    private val userSwitch get() = container.managedUsers.transition

    /** Set when the picker finishes with ADD_PERSON; Settings > Profiles reads it to start adding a person. */
    internal var pendingAddPerson by mutableStateOf(false)

    private val settingsMessage by lazy { TransientMessage(lifecycleScope) }
    private val deviceVolume by lazy { DeviceVolume(this) }

    private var pendingSettingsCategory by mutableStateOf<SettingsCategory?>(null)

    private var switcherProfile by mutableStateOf<ProfileId?>(null)
    private var settingsRequests by mutableIntStateOf(0)

    private val pageStores = PageStores()
    private val tileOptions = TileOptions()

    private var fullyDrawnReported = false

    private val modalTracker = ModalTracker()
    private val remotePresses = KeyPresses()
    private val remote by lazy {
        LauncherRemote(
            controls = container.remoteControls,
            allowed = {
                hasWindowFocus() && container.profileSession.personal.value != null &&
                    !modalTracker.anyOpen && userSwitch.state.value == null &&
                    pickerViewModel.state.value is PickerState.Hidden && viewModel.state.value.section != Section.SETTINGS
            },
            sendKey = { super.dispatchKeyEvent(it) },
            runAction = ::runRemoteAction,
            onPauseBindings = { settingsMessage.replace(PAUSED_MESSAGE) },
        )
    }

    private val mainUser by lazy { isSystemUser(this) }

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
            repeatOnLifecycle(Lifecycle.State.STARTED) { userSwitch.monitor() }
        }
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
            repeatOnLifecycle(Lifecycle.State.STARTED) { container.launcherRequests.requests.collect(::handleLauncherRequest) }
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
        if (mainUser) {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.STARTED) {
                    container.profileSession.personal.map { it != null }.distinctUntilChanged().collectLatest { available ->
                        if (available) container.updates.confirm.collect(::startInstallConfirm)
                    }
                }
            }
        }
        setContent {
            val display by remember { container.settingsStore.settings.map { it.display } }
                .collectAsStateWithLifecycle(DisplaySettings())
            val secondaryCopy = remember { container.managedUsers.secondary }
            LauncherDisplay(display, light = lightMode(display, container.weatherRepository.state)) {
                OverwatchTheme {
                    CompositionLocalProvider(
                        LocalUiSounds provides container.uiSounds,
                        LocalStatusRuntime provides container.statusRuntime,
                        LocalHomeAssistant provides container.homeAssistant,
                        LocalPhoneAccess provides phoneAccessControls,
                        LocalRemoteControls provides container.remoteControls,
                        LocalPairedTvs provides container,
                        LocalMainUserLock provides secondaryCopy,
                        LocalModalTracker provides modalTracker,
                    ) {
                        Box(Modifier.fillMaxSize().uiSoundKeys(), propagateMinConstraints = true) {
                            val switching = userSwitch.state.collectAsStateWithLifecycle().value != null
                            Root(switching)
                            if (switching) {
                                val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
                                CompositionLocalProvider(LocalLowEffects provides lowEffects) {
                                    UserSwitchSplash()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Root(switchingUser: Boolean) {
        val pickerState by pickerViewModel.state.collectAsStateWithLifecycle()
        val personal by container.profileSession.personal.collectAsStateWithLifecycle()
        val child by container.profileSession.child.collectAsStateWithLifecycle()
        child?.let { selected ->
            LaunchedEffect(selected.profile) {
                onProfileChanged()
                profileStores.clearProfiles()
                reportFullyDrawnOnce()
                pickerViewModel.homeReady()
            }
            key(selected.profile) {
                CompositionLocalProvider(LocalLockClock provides container.lockClock) {
                    com.garulf.overwatch.profile.ui.KidsScreen(container, selected)
                }
            }
            return
        }
        if (personal == null && pickerState == PickerState.Hidden && child == null) {
            val selected by container.profileSession.active.collectAsStateWithLifecycle()
            LaunchedEffect(selected) {
                val id = selected ?: return@LaunchedEffect
                if (container.profileSession.kids(id).first() != null &&
                    container.settingsStore.profiles.first().none { it.id == OWNER_SEED.id && it.hasPin }
                ) pickerViewModel.open(dismissible = false)
            }
        }
        if (pickerState == PickerState.Guest) {
            LaunchedEffect(Unit) {
                onProfileChanged()
                profileStores.clearProfiles()
                pendingSettingsCategory = null
                pendingAddPerson = false
                reportFullyDrawnOnce()
            }
            val apps by container.appRepository.apps.collectAsStateWithLifecycle()
            val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalLowEffects provides lowEffects) {
                GuestScreen(apps, remember { PackageManagerIntentStarter(this) }, pickerViewModel::endGuest)
            }
            return
        }
        val profile = personal
        val pickerOpen = switchingUser || pickerState !is PickerState.Hidden
        if (profile == null) {
            Box(Modifier.fillMaxSize().background(if (interfaceStyle() == InterfaceStyle.NEXT) LocalNextTokens.current.room else OverwatchColors.Background))
        } else {
            val arrival by userSwitch.arrival.collectAsStateWithLifecycle()
            ValueChangeEffect(profile, ::onProfileChanged)
            ValueChangeEffect(arrival, ::resetShell)
            val profiles by container.settingsStore.profiles.collectAsStateWithLifecycle(emptyList())
            val locks by container.settingsStore.locks.collectAsStateWithLifecycle(SettingsLocks())
            val person = profiles.firstOrNull { it.id == profile } ?: OWNER_SEED
            val gridEnabled by container.gridEnabled.collectAsStateWithLifecycle(false)
            CompositionLocalProvider(LocalAccent provides LocalNextTokens.current.accent(person.accent.color)) {
                key(profile.value, arrival) {
                    val rows by remember(profile) { container.homeRows.observe(profile) }
                        .collectAsStateWithLifecycle(initialValue = null)
                    val layout = rows?.layout
                    val camerasOpen = container.cameraAccess.current.collectAsState().value != null
                    val musicOpen = container.music.session.collectAsState().value != null && interfaceStyle() == InterfaceStyle.NEXT
                    val liveOpen = container.liveAllowed.collectAsState().value && interfaceStyle() == InterfaceStyle.NEXT
                    var started by androidx.compose.runtime.saveable.rememberSaveable(profile.value) { mutableStateOf(false) }
                    LaunchedEffect(layout != null, pickerOpen) {
                        if (!started && !pickerOpen && layout != null) {
                            started = true
                            if (layout.landing != MenuItem.HOME && viewModel.state.value == com.garulf.overwatch.shell.ShellState()) {
                                viewModel.dispatch(ShellEvent.Choose(layout.landing))
                            }
                        }
                    }
                    val permissions = settingsAccess(profile, profiles, locks)
                    val editor = if (layout != null && permissions.canChange(com.garulf.overwatch.settings.SettingsArea.HOME_ROWS)) {
                        com.garulf.overwatch.home.band.HomeEditor(layout) { change ->
                            lifecycleScope.launch {
                                if (container.profileSession.personal.value != profile) return@launch
                                try {
                                    container.homeRows.update(profile, change)
                                    settingsMessage.replace("Home rows updated.")
                                } catch (_: java.io.IOException) {
                                    settingsMessage.replace("Couldn't save Home rows.")
                                }
                            }
                        }
                    } else null
                    val mediaMenu = remember(profile) { com.garulf.overwatch.plex.ui.MediaMenu() }
                    val watchLater = remember(profile) { container.watchLater(profile) }
                    val artwork by remember(profile) { container.artworkStore.observe(profile) }
                        .collectAsStateWithLifecycle(emptyMap())
                    CompositionLocalProvider(
                        com.garulf.overwatch.home.band.LocalLayout provides
                            (layout ?: com.garulf.overwatch.home.band.PersonalLayout(hideSpoilers = true)).copy(
                                cameras = camerasOpen, music = musicOpen, liveTv = liveOpen,
                            ),
                        com.garulf.overwatch.plex.ui.LocalMediaMenu provides mediaMenu,
                        com.garulf.overwatch.home.band.LocalHomeEditor provides editor,
                        LocalTileOptions provides tileOptions,
                        LocalWatchLater provides rememberWatchLaterActions(watchLater, settingsMessage::replace),
                        LocalArtwork provides artwork,
                        LocalAppBanners provides if (gridEnabled) container.appBanners else null,
                        LocalViewModelStoreOwner provides profileStores.owner(profile),
                        LocalProfilePickerOpen provides pickerOpen,
                    ) {
                        DisposableEffect(profile) {
                            onDispose {
                                tileOptions.close()
                                profileStores.release(profile)
                            }
                        }
                        ProfileContent(profile, person, permissions, pickerOpen)
                    }
                }
                if (mainUser) UpdatePrompt(pickerOpen)
            }
        }
        if (pickerState !is PickerState.Hidden) {
            ModalSound()
            val pickerProfiles by pickerViewModel.profiles.collectAsStateWithLifecycle()
            val pickerActive by pickerViewModel.active.collectAsStateWithLifecycle()
            val activeRooms by container.pairedTvs.rooms.collectAsStateWithLifecycle()
            val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
            CompositionLocalProvider(LocalLockClock provides container.lockClock, LocalLowEffects provides lowEffects) {
                ProfilePicker(
                    state = pickerState,
                    profiles = pickerProfiles,
                    active = if (profile == null) null else pickerActive,
                    activeRooms = if (profile == null) emptyMap() else activeRooms,
                    canAdd = profile != null && pickerViewModel.canAdd,
                    needsPin = pickerViewModel::needsPin,
                    onPick = pickerViewModel::pick,
                    onAdd = pickerViewModel::addPerson,
                    onGuest = if (pickerViewModel.canStartGuest) pickerViewModel::startGuest else null,
                    onDigit = pickerViewModel::digit,
                    onDelete = pickerViewModel::deleteDigit,
                    onBack = pickerViewModel::back,
                    nextStage = { AccentStage(container.nextSceneLoader) },
                )
            }
        }
    }

    @Composable
    private fun UpdatePrompt(pickerOpen: Boolean) {
        val updates = container.updates
        val asking by updates.askToRestart.collectAsStateWithLifecycle()
        val shellState by viewModel.state.collectAsStateWithLifecycle()
        UpdateReadyPrompt(
            release = asking,
            overlayOpen = pickerOpen || shellState.overlay != null,
            onRestartNow = updates::restartNow,
            onLater = updates::declineRestart,
        )
    }

    private fun startInstallConfirm(request: InstallOutcome.NeedsUser) {
        try {
            startActivity(request.confirm)
        } catch (e: ActivityNotFoundException) {
            Log.w("Updates", "No activity confirms the install", e)
            container.updates.confirmUnavailable(request)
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
        WebControl.apply(this, container, container.phoneAccess.rowOpen.value)
        if (mainUser) container.appScope.launch { container.updates.recheckGate() }
    }

    override fun onStop() {
        if (!isChangingConfigurations) userSwitch.cancelDeparture()
        container.statusRuntime.homeVisible.value = false
        if (mainUser) container.appScope.launch { container.updates.recheckGate() }
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        container.playbackHost = this
        container.plexCompanion.resume(this)
        container.remoteControls.launcher = remote
        userSwitch.onResume()
        container.phoneAccess.appInFront = true
        lifecycleScope.launch(Dispatchers.IO) {
            container.managedUsers.restoreTvKeyboard()
            container.managedUsers.installSharedApps()
        }
        if (container.pairedTvs.lan.state.value.peers.isNotEmpty()) {
            com.garulf.overwatch.sync.PeerService.ensure(this)
        }
        container.notificationAccess.refresh()
        container.installAccess.refresh()
        container.statusRuntime.refreshAccess()
    }

    override fun onPause() {
        container.plexCompanion.pause(this)
        if (container.playbackHost === this) container.playbackHost = null
        if (container.remoteControls.launcher === remote) container.remoteControls.launcher = null
        remotePresses.clear()
        container.phoneAccess.appInFront = false
        super.onPause()
    }

    private val phoneAccessControls by lazy {
        PhoneAccessControls(container.phonePairings, container.phoneAccess.status) { rowOpen ->
            WebControl.apply(this, container, rowOpen)
        }
    }

    private fun onProfileChanged() {
        container.tonight.clear()
        resetShell()
    }

    private fun resetShell() {
        switcherProfile = null
        viewModel.dispatch(ShellEvent.ProfileSwitched)
        pageStores.retain(emptyList())
    }

    private fun reportFullyDrawnOnce() {
        if (fullyDrawnReported) return
        fullyDrawnReported = true
        reportFullyDrawn()
    }

    @Composable
    private fun ProfileContent(profile: ProfileId, person: Profile, access: SettingsAccess, pickerOpen: Boolean) {
        val shell = viewModel
        val openPage = remember(shell) { { page: Page -> shell.dispatch(ShellEvent.OpenPage(page)) } }
        if (!pickerOpen) {
            val search: SearchViewModel = viewModel(key = "search", factory = container.searchViewModelFactory(profile, openPage))
            DisposableEffect(profile, search) {
                val phone = container.phoneAccess
                lateinit var remote: PhoneRemote
                fun canBrowse() = phone.remote === remote && container.profileSession.personal.value == profile &&
                    container.profileSession.confirmed.value == profile && pickerViewModel.state.value == PickerState.Hidden &&
                    userSwitch.state.value == null
                fun active() = canBrowse() && phone.appInFront && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                fun blocked() = modalTracker.anyOpen || switcherProfile != null
                remote = PhoneRemote(
                    profile,
                    active = ::active,
                    blocked = ::blocked,
                    canBrowse = ::canBrowse,
                    library = container.phoneLibrary(profile) { active() && !blocked() && hasWindowFocus() },
                    field = { phone.textField },
                    press = ::pressPhoneButton,
                    playerPress = { phone.playerPress?.invoke(profile, it) == true },
                    search = search::phoneSearch,
                    open = { result ->
                        when (result) {
                            is SearchResult.App -> search.launch(result.app)
                            is SearchResult.Video -> search.play(result)
                            is SearchResult.Media -> search.open(result)
                            is SearchResult.Game -> search.open(result)
                        }
                    },
                )
                phone.remote = remote
                onDispose { if (phone.remote === remote) phone.remote = null }
            }
        }
        if (switcherProfile == profile && !pickerOpen) {
            com.garulf.overwatch.home.QuickSwitcher(
                viewModel(key = "home", factory = container.homeViewModelFactory(profile, openPage)),
                container.imageLoader,
                access,
            ) { switcherProfile = null }
        }
        val remote by container.accessories.remoteStatus.collectAsStateWithLifecycle(initialValue = null)
        val message by settingsMessage.text.collectAsStateWithLifecycle()
        val shellState by shell.state.collectAsStateWithLifecycle()
        val unseenNotices by container.notificationCenter.unseenCount.collectAsStateWithLifecycle()
        val showToasts by remember { container.settingsStore.settings.map { it.showToasts } }.collectAsStateWithLifecycle(true)
        val homeCovered by rememberUpdatedState(pickerOpen)
        val toastArrivals = remember { container.toastArrivals(snapshotFlow { homeCovered }) }
        val updatePending by container.updatePending.collectAsStateWithLifecycle(false)
        val cameras by container.cameraAccess.current.collectAsState()
        LaunchedEffect(cameras == null, shellState.section) {
            if (cameras == null && shellState.section == Section.CAMERAS) shell.dispatch(ShellEvent.HomeIntent)
        }
        val music = container.music.session.collectAsState().value != null && interfaceStyle() == InterfaceStyle.NEXT
        LaunchedEffect(music, shellState.section) {
            if (!music && shellState.section == Section.MUSIC) shell.dispatch(ShellEvent.HomeIntent)
        }
        val liveTv = container.liveAllowed.collectAsState().value && interfaceStyle() == InterfaceStyle.NEXT
        LaunchedEffect(liveTv, shellState.section) {
            if (!liveTv && shellState.section == Section.LIVE_TV) shell.dispatch(ShellEvent.HomeIntent)
        }
        LaunchedEffect(shellState.pages, shellState.searchOrigin) {
            pageStores.retain(shellState.pages + shellState.searchOrigin)
        }
        Box(Modifier.fillMaxSize()) {
            ShellScreen(
                viewModel = shell,
                menuPreview = { section ->
                    com.garulf.overwatch.shell.MenuPreview(section, viewModel(key = "home", factory = container.homeViewModelFactory(profile, openPage)))
                },
                home = { overlayOpen ->
                    val homeModel: HomeViewModel = viewModel(key = "home", factory = container.homeViewModelFactory(profile, openPage))
                    if (interfaceStyle() == InterfaceStyle.NEXT) {
                        NextHomeScreen(
                            viewModel = homeModel,
                            network = container.network,
                            remote = remote,
                            imageLoader = container.imageLoader,
                            sceneLoader = container.nextSceneLoader,
                            overlayOpen = overlayOpen,
                            onShellEvent = shell::dispatch,
                            profile = person,
                            onOpenProfiles = { openProfiles() },
                            onReady = pickerViewModel::homeReady,
                            onContentFocused = ::reportFullyDrawnOnce,
                            noticeCount = unseenNotices,
                            updatePending = updatePending,
                            onUpdate = { openSettingsCategory(SettingsCategory.SYSTEM) },
                            recentRequests = shell.recentRequests,
                            live = if (liveTv) rememberHomeLive(profile) else null,
                        )
                    } else HomeScreen(
                        viewModel = homeModel,
                        network = container.network,
                        remote = remote,
                        imageLoader = container.imageLoader,
                        backdropLoader = container.backdropArtLoader,
                        overlayOpen = overlayOpen,
                        onShellEvent = shell::dispatch,
                        profile = person,
                        onOpenProfiles = { openProfiles() },
                        onShelfReady = pickerViewModel::homeReady,
                        onShelfFocused = ::reportFullyDrawnOnce,
                        noticeCount = unseenNotices,
                        updatePending = updatePending,
                        onUpdate = { openSettingsCategory(SettingsCategory.SYSTEM) },
                        recentRequests = shell.recentRequests,
                    )
                },
                apps = { overlayOpen ->
                    val model: AppsViewModel = viewModel(key = "apps", factory = container.appsViewModelFactory(profile))
                    if (interfaceStyle() == InterfaceStyle.NEXT) {
                        NextAppsScreen(model, container.imageLoader, container.nextSceneLoader, overlayOpen, shell::dispatch)
                    } else AppsScreen(
                        viewModel = model,
                        overlayOpen = overlayOpen,
                        imageLoader = container.imageLoader,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                    )
                },
                settings = { onOpenMenu -> SettingsHost(profile, onOpenMenu) },
                quickAccess = { tab ->
                    if (tab == QuickTab.WEATHER && interfaceStyle() == InterfaceStyle.NEXT) {
                        val weather by container.weatherRepository.state.collectAsStateWithLifecycle()
                        NextWeatherScreen(weather, onOpenSettings = { openSettingsCategory(SettingsCategory.INTEGRATIONS) })
                    } else {
                        val routes = remember(profile) {
                            QuickAccessRoutes(
                                launchSettings = ::openSettings,
                                openSettings = ::openSettingsCategory,
                                openNotice = { openNotice(profile, it) },
                                onOwnerLocked = { settingsMessage.show(OWNER_ONLY_MESSAGE) },
                            )
                        }
                        QuickAccessHost(container, tab, access, deviceVolume, routes)
                    }
                },
                search = {
                    val model: SearchViewModel = viewModel(key = "search", factory = container.searchViewModelFactory(profile, openPage))
                    if (interfaceStyle() == InterfaceStyle.NEXT) {
                        NextSearchScreen(model, container.imageLoader, container.nextSceneLoader)
                    } else {
                        SearchScreen(model, container.imageLoader)
                    }
                },
                power = { PowerMenu(container.sleepTimer, profile) { shell.dispatch(ShellEvent.Back) } },
                noticeToast = { screenToastShowing ->
                    NoticeToastHost(
                        arrivals = toastArrivals,
                        enabled = showToasts,
                        screenToastShowing = screenToastShowing || message != null,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                },
                page = { page -> PageHost(profile, page) },
                library = { kind, overlayOpen ->
                    val model: LibraryViewModel = viewModel(
                        key = "library:${kind.name}",
                        factory = container.libraryViewModelFactory(profile, kind),
                    )
                    val signIn = { openSettingsCategory(SettingsCategory.INTEGRATIONS) }
                    val linkProfile = { openSettingsCategory(SettingsCategory.PROFILES) }
                    if (interfaceStyle() == InterfaceStyle.NEXT) {
                        NextLibraryScreen(
                            kind = kind,
                            viewModel = model,
                            imageLoader = container.imageLoader,
                            sceneLoader = container.nextSceneLoader,
                            overlayOpen = overlayOpen,
                            onShellEvent = shell::dispatch,
                            onOpenPage = openPage,
                            onSignIn = signIn,
                            onOpenSettings = linkProfile,
                        )
                    } else {
                        LibraryScreen(
                            kind = kind,
                            viewModel = model,
                            imageLoader = container.imageLoader,
                            overlayOpen = overlayOpen,
                            onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                            onOpenPage = openPage,
                            onSignIn = signIn,
                            onOpenSettings = linkProfile,
                        )
                    }
                },
                games = { overlayOpen ->
                    val model: GamesViewModel = viewModel(key = "games", factory = container.gamesViewModelFactory(profile))
                    val setUpSteam = { openSettingsCategory(SettingsCategory.INTEGRATIONS) }
                    if (interfaceStyle() == InterfaceStyle.NEXT) {
                        NextGamesScreen(model, container.imageLoader, container.nextSceneLoader, overlayOpen, shell::dispatch, openPage, setUpSteam)
                    } else GamesScreen(
                        viewModel = model,
                        imageLoader = container.imageLoader,
                        overlayOpen = overlayOpen,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                        onOpenPage = openPage,
                        onSetUpSteam = setUpSteam,
                    )
                },
                youtube = { overlayOpen ->
                    val model: YouTubeViewModel = viewModel(key = "youtube", factory = container.youtubeViewModelFactory(profile))
                    val addChannels = { openSettingsCategory(SettingsCategory.INTEGRATIONS) }
                    if (interfaceStyle() == InterfaceStyle.NEXT) {
                        NextYouTubeScreen(model, container.imageLoader, container.nextSceneLoader, overlayOpen, shell::dispatch, addChannels)
                    } else YouTubeScreen(
                        viewModel = model,
                        imageLoader = container.imageLoader,
                        overlayOpen = overlayOpen,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                        onAddChannels = addChannels,
                    )
                },
                household = { overlayOpen ->
                    val household: HouseholdViewModel = viewModel(key = "household", factory = container.householdViewModelFactory(profile))
                    if (interfaceStyle() == InterfaceStyle.NEXT) NextHouseholdScreen(
                        viewModel = household,
                        imageLoader = container.imageLoader,
                        shell = SectionShell(overlayOpen, shell::dispatch, container.nextSceneLoader),
                        onPickProfile = { id -> openProfiles(id) },
                    ) else HouseholdScreen(
                        viewModel = household,
                        imageLoader = container.imageLoader,
                        overlayOpen = overlayOpen,
                        onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) },
                        onPickProfile = { id -> openProfiles(id) },
                    )
                },
                music = { overlayOpen ->
                    if (music) NextMusicScreen(
                        viewModel = viewModel(key = "music", factory = container.musicViewModelFactory()),
                        imageLoader = container.imageLoader,
                        shell = SectionShell(overlayOpen, shell::dispatch, container.nextSceneLoader),
                        canOpenApp = remember { container.hasMusicApp },
                    )
                },
                liveTv = { overlayOpen ->
                    val previewScope = rememberCoroutineScope()
                    val preview = remember(profile) {
                        LivePreview(this@MainActivity, profile, previewScope, container.liveReleases) { container.tuneLive(profile, it) }
                    }
                    if (liveTv) NextLiveScreen(
                        viewModel = viewModel(key = "live", factory = container.liveViewModelFactory(profile)),
                        imageLoader = container.imageLoader,
                        shell = SectionShell(overlayOpen, shell::dispatch, container.nextSceneLoader),
                        onWatch = { channel, list ->
                            val turn = LiveTurn(profile, list, channel, preview.handOver(channel))
                            container.liveTurn = turn
                            if (!startLivePlayer()) turn.takeOpening()?.giveBack()
                        },
                        lastWatched = { container.liveTurn?.takeIf { it.profile == profile }?.channel?.id.also { container.liveTurn = null } },
                        preview = preview,
                    )
                },
                cameras = { overlayOpen ->
                    cameras?.let { session ->
                        if (interfaceStyle() == InterfaceStyle.NEXT) {
                            RailPage(MenuItem.CAMERAS, SectionShell(overlayOpen, shell::dispatch, container.nextSceneLoader)) {
                                CamerasPage(container.cameraAccess, session, focusElsewhere, modifier, onOpenMenu = openRail)
                            }
                        } else {
                            CamerasPage(container.cameraAccess, session, overlayOpen) { shell.dispatch(ShellEvent.OpenMenu) }
                        }
                    }
                },
                pickerOpen = pickerOpen,
                settingsBadge = updatePending,
                nightDialog = { item, dismiss ->
                    NightDialog(container, item, shellState.movieNight, access, dismiss) { event, feedback ->
                        if (shell.state.value.overlay.let { it == null || it == Overlay.Menu } && container.profileSession.personal.value == profile &&
                            pickerViewModel.state.value is PickerState.Hidden && userSwitch.state.value == null &&
                            lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                        ) {
                            shell.dispatch(event)
                            feedback?.let(settingsMessage::replace)
                        }
                        dismiss()
                    }
                },
                tileOptions = {
                    if (!pickerOpen) com.garulf.overwatch.plex.ui.MediaMenuHost(container, profile, openPage, settingsMessage::replace)
                    TileOptionsHost(container, profile, onSettings = { openSettingsCategory(SettingsCategory.INTEGRATIONS) })
                },
            )
            MessageBar(message, Modifier.align(Alignment.BottomEnd))
        }
    }

    @Composable
    private fun rememberHomeLive(profile: ProfileId): HomeLive {
        val model: LiveHomeViewModel = viewModel(key = "live-home", factory = container.liveHomeViewModelFactory(profile))
        return remember(profile, model) {
            HomeLive(
                model,
                watch = { channel, channels ->
                    container.liveTurn = LiveTurn(profile, LiveList(ON_NOW_CHANNELS, channels), channel)
                    startLivePlayer()
                },
                say = settingsMessage::replace,
            )
        }
    }

    @Composable
    private fun PageHost(profile: ProfileId, page: Page) {
        val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
        CompositionLocalProvider(LocalLowEffects provides lowEffects) { PageContent(profile, page) }
    }

    @Composable
    private fun PageContent(profile: ProfileId, page: Page) {
        val next = interfaceStyle() == InterfaceStyle.NEXT
        val openPage = { opened: Page -> viewModel.dispatch(ShellEvent.OpenPage(opened)) }
        when (page) {
            is Page.Details -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                val pageModel: DetailsViewModel = viewModel(factory = container.detailsViewModelFactory(profile, page.ratingKey))
                if (next) NextDetailsPage(pageModel, container.imageLoader, container.nextSceneLoader, openPage)
                else DetailsPage(pageModel, container.imageLoader, openPage)
            }
            is Page.Show -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                val pageModel: ShowViewModel = viewModel(factory = container.showViewModelFactory(profile, page.ratingKey))
                if (next) NextShowPage(pageModel, container.imageLoader, container.nextSceneLoader, openPage)
                else ShowPage(pageModel, container.imageLoader, openPage)
            }
            is Page.Season -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                val pageModel: SeasonViewModel = viewModel(factory = container.seasonViewModelFactory(profile, page.ratingKey))
                if (next) NextSeasonPage(pageModel, container.imageLoader, container.nextSceneLoader, openPage)
                else SeasonPage(pageModel, container.imageLoader, openPage)
            }
            is Page.Game -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                val pageModel: GameViewModel = viewModel(factory = container.gameViewModelFactory(profile, page.key))
                if (next) NextGamePage(pageModel, container.imageLoader, container.nextSceneLoader, openPage)
                else GamePage(pageModel, container.imageLoader, openPage)
            }
            is Page.AndroidGame -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                val pageModel: AndroidGameViewModel = viewModel(factory = container.androidGameViewModelFactory(profile, page.packageName))
                if (next) NextAndroidGamePage(pageModel, container.imageLoader, container.nextSceneLoader, openPage)
                else AndroidGamePage(pageModel, container.imageLoader)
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
        val hiddenApps by remember(profile) { container.hiddenApps(profile) }.collectAsStateWithLifecycle(emptyList())
        val current = settings ?: return
        val verifiedOwnerHash = remember(profile, requests, wakes) { mutableStateOf<String?>(null) }
        val actions = remember(profile, onOpenMenu, openAddOnStart, verifiedOwnerHash) {
            container.settingsActions(
                profile,
                SettingsHooks(
                    openSettings = ::openSettings,
                    openMenu = onOpenMenu,
                    showMessage = settingsMessage::show,
                    lanIp = { lanIpv4(this) },
                    openAddOnStart = openAddOnStart,
                    restartUi = ::recreate,
                    returnToPicker = if (container.managedUsers.secondary) ({ openProfiles() }) else null,
                ),
                container.backupManager.Imports { latest ->
                    latest.tvRestoreAccess(profile, container.profileSession.personal.value, verifiedOwnerHash.value)
                },
                lifecycleScope,
            )
        }
        if (interfaceStyle() == InterfaceStyle.NEXT) AccentStage(container.nextSceneLoader)
        key(requests) {
            SettingsScreen(current, hiddenApps, container.imageLoader, actions, initialCategory, ownerUnlock = verifiedOwnerHash)
        }
    }

    private fun openProfiles(focus: ProfileId? = null) {
        pickerViewModel.open(focus = focus)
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
            NoticeTarget.Doorbell -> container.statusRuntime.doorbell.tryEmit(false)
            NoticeTarget.Games -> viewModel.dispatch(ShellEvent.Choose(MenuItem.GAMES))
            NoticeTarget.Backup, NoticeTarget.SoftwareUpdates -> settingsCategoryFor(target)?.let(::openSettingsCategory)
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (userSwitch.state.value == null && intent.hasCategory(Intent.CATEGORY_HOME)) {
            switcherProfile = null
            tileOptions.close()
            viewModel.dispatch(ShellEvent.HomeIntent)
        }
    }

    private fun handleLauncherRequest(request: LauncherRequest) {
        if (pickerViewModel.state.value !is PickerState.Hidden || userSwitch.state.value != null) return
        val profile = container.profileSession.personal.value ?: return
        tileOptions.close()
        when (request) {
            LauncherRequest.Switcher -> if (!modalTracker.anyOpen) switcherProfile = profile
            LauncherRequest.QuickSettings -> viewModel.dispatch(ShellEvent.OpenQuickAccess(QuickTab.QUICK_SETTINGS))
            LauncherRequest.Menu -> if (!modalTracker.anyOpen) viewModel.dispatch(ShellEvent.OpenMenu)
            is RemoteShortcut -> if (!modalTracker.anyOpen) runRemoteAction(request.binding)
            is LauncherRequest.Settings -> openSettingsCategory(request.category)
            is LauncherRequest.OpenPage -> {
                switcherProfile = null
                viewModel.dispatch(ShellEvent.OpenPage(request.page))
            }
            is LauncherRequest.OpenNotice -> {
                container.notificationCenter.notices.value.firstOrNull { it.key == request.key }?.let { openNotice(profile, it) }
            }
        }
    }

    private fun pressPhoneButton(action: RemoteAction): Boolean {
        if (!hasWindowFocus() || getSystemService(PowerManager::class.java)?.isInteractive != true) return false
        if (action == RemoteAction.BACK) {
            onBackPressedDispatcher.onBackPressed()
            return true
        }
        action.shellEvent()?.let {
            viewModel.dispatch(it)
            return true
        }
        val code = action.keyCode ?: return sendAudioCommand(action)
        val now = SystemClock.uptimeMillis()
        val down = KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_DPAD)
        super.dispatchKeyEvent(down)
        super.dispatchKeyEvent(KeyEvent.changeAction(down, KeyEvent.ACTION_UP))
        return true
    }

    private fun runRemoteAction(binding: Binding) {
        val event = binding.action.shellEvent()
        when {
            event != null -> viewModel.dispatch(event)
            binding.action == RemoteAction.PROFILES -> openProfiles()
            else -> container.runDeviceAction(binding)
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (userSwitch.state.value != null) return true
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            container.accessories.onKey(event.device)
        }
        if (remotePresses.dispatch(event) { RemoteKey.from(event)?.let(remote::handler) }) return true
        remote.watchBack(event)
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_SEARCH -> true.also {
            val blocked = pickerViewModel.state.value !is PickerState.Hidden || container.profileSession.personal.value == null
            shellEventFor(keyCode, blocked)?.let(viewModel::dispatch)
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
