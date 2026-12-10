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
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.shell.MenuItem
import kotlinx.coroutines.launch
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.home.HomeScreen
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.search.SearchScreen
import com.garulf.overwatch.search.SearchViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import com.garulf.overwatch.games.ui.GamePage
import com.garulf.overwatch.games.ui.GamesScreen
import com.garulf.overwatch.youtube.ui.YouTubeScreen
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
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.remember
import com.garulf.overwatch.apps.setHidden
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.quick.SETTINGS_UNAVAILABLE_MESSAGE
import com.garulf.overwatch.quick.launchSettings
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.settings.ui.BackupActions
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.backup.share.lanIpv4
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.ShareActions
import com.garulf.overwatch.settings.ui.YouTubeActions
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import com.garulf.overwatch.settings.ui.SettingsScreen
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.PlexActions
import com.garulf.overwatch.games.play.MOONLIGHT_PACKAGE
import com.garulf.overwatch.settings.ui.MoonlightActions
import com.garulf.overwatch.settings.ui.SteamActions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class MainActivity : ComponentActivity() {
    private val container get() = (application as OverwatchApp).container

    private val viewModel: ShellViewModel by viewModels {
        ShellViewModel.Factory(container.settingsStore.settings.map { it.lowEffects })
    }

    private val appsViewModel: AppsViewModel by viewModels { container.appsViewModelFactory() }

    private val searchViewModel: SearchViewModel by viewModels {
        val shell = viewModel
        container.searchViewModelFactory(openPage = { shell.dispatch(ShellEvent.OpenPage(it)) })
    }

    private val settingsMessage by lazy { TransientMessage(lifecycleScope) }

    private val powerController by lazy {
        val dpm = getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(this, OverwatchAdminReceiver::class.java)
        PowerController(isAdminActive = { dpm.isAdminActive(admin) }, lockNow = { dpm.lockNow() })
    }

    private var pendingSettingsCategory by mutableStateOf<SettingsCategory?>(null)

    private val pageStores = PageStores()

    private val homeViewModel: HomeViewModel by viewModels {
        val shell = viewModel
        container.homeViewModelFactory(openPage = { shell.dispatch(ShellEvent.OpenPage(it)) })
    }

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
        setContent {
            OverwatchTheme {
                val message by settingsMessage.text.collectAsStateWithLifecycle()
                val shellState by viewModel.state.collectAsStateWithLifecycle()
                LaunchedEffect(shellState.pages) { pageStores.retain(shellState.pages) }
                Box(Modifier.fillMaxSize()) {
                    ShellScreen(
                        viewModel = viewModel,
                        home = { overlayOpen ->
                            HomeScreen(
                                viewModel = homeViewModel,
                                network = container.network,
                                imageLoader = container.imageLoader,
                                backdropLoader = container.backdropArtLoader,
                                overlayOpen = overlayOpen,
                                onShellEvent = viewModel::dispatch,
                            )
                        },
                        apps = { overlayOpen ->
                            AppsScreen(
                                viewModel = appsViewModel,
                                overlayOpen = overlayOpen,
                                imageLoader = container.imageLoader,
                                onOpenMenu = { viewModel.dispatch(ShellEvent.OpenMenu) },
                            )
                        },
                        settings = { onOpenMenu -> SettingsHost(onOpenMenu) },
                        quickAccess = { tab ->
                            val weather by container.weatherRepository.state.collectAsStateWithLifecycle()
                            val lowEffects by viewModel.lowEffects.collectAsStateWithLifecycle()
                            QuickAccessPanel(
                                onLaunchSettings = ::openSettings,
                                initialTab = tab,
                                weather = weather,
                                lowEffects = lowEffects,
                                onLowEffects = { enabled -> lifecycleScope.launch { container.settingsStore.setLowEffects(enabled) } },
                                onOpenSettings = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                            )
                        },
                        search = { SearchScreen(viewModel = searchViewModel, imageLoader = container.imageLoader) },
                        power = { PowerMenu(powerController, onClose = { viewModel.dispatch(ShellEvent.Back) }) },
                        page = { page -> PageHost(page) },
                        library = { kind, overlayOpen ->
                            LibraryScreen(
                                kind = kind,
                                viewModel = viewModel(
                                    key = "library:${kind.name}",
                                    factory = container.libraryViewModelFactory(kind),
                                ),
                                imageLoader = container.imageLoader,
                                overlayOpen = overlayOpen,
                                onOpenMenu = { viewModel.dispatch(ShellEvent.OpenMenu) },
                                onOpenPage = { viewModel.dispatch(ShellEvent.OpenPage(it)) },
                                onSignIn = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                            )
                        },
                        games = { overlayOpen ->
                            GamesScreen(
                                viewModel = viewModel(key = "games", factory = container.gamesViewModelFactory()),
                                imageLoader = container.imageLoader,
                                overlayOpen = overlayOpen,
                                onOpenMenu = { viewModel.dispatch(ShellEvent.OpenMenu) },
                                onOpenPage = { viewModel.dispatch(ShellEvent.OpenPage(it)) },
                                onSetUpSteam = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                            )
                        },
                        youtube = { overlayOpen ->
                            YouTubeScreen(
                                viewModel = viewModel(key = "youtube", factory = container.youtubeViewModelFactory()),
                                imageLoader = container.imageLoader,
                                overlayOpen = overlayOpen,
                                onOpenMenu = { viewModel.dispatch(ShellEvent.OpenMenu) },
                                onAddChannels = { openSettingsCategory(SettingsCategory.INTEGRATIONS) },
                            )
                        },
                    )
                    MessageBar(message, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
    }

    @Composable
    private fun PageHost(page: Page) {
        when (page) {
            is Page.Details -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                DetailsPage(
                    viewModel = viewModel(factory = container.detailsViewModelFactory(page.ratingKey)),
                    imageLoader = container.imageLoader,
                )
            }
            is Page.Show -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                ShowPage(
                    viewModel = viewModel(factory = container.showViewModelFactory(page.ratingKey)),
                    imageLoader = container.imageLoader,
                    onOpenPage = { viewModel.dispatch(ShellEvent.OpenPage(it)) },
                )
            }
            is Page.Game -> CompositionLocalProvider(LocalViewModelStoreOwner provides pageStores.owner(page)) {
                GamePage(
                    viewModel = viewModel(factory = container.gameViewModelFactory(page.key)),
                    imageLoader = container.imageLoader,
                )
            }
        }
    }

    @Composable
    private fun SettingsHost(onOpenMenu: () -> Unit) {
        val initialCategory = remember { pendingSettingsCategory ?: SettingsCategory.PROFILES }
        LaunchedEffect(Unit) { pendingSettingsCategory = null }
        val settings by container.settingsStore.settings.collectAsStateWithLifecycle(initialValue = null)
        val hiddenApps by remember { hiddenAppsFlow() }.collectAsStateWithLifecycle(emptyList())
        val current = settings ?: return
        val actions = remember(onOpenMenu) {
            val share = ShareActions(
                lanIp = { lanIpv4(this@MainActivity) },
                exportText = container.backupManager::exportText,
                fileName = container.backupManager::exportFileName,
                preview = container.backupManager::preview,
                import = container.backupManager::importDecoded,
                showMessage = settingsMessage::show,
                addChannels = { container.youtubeRepository.addChannels(OWNER_PROFILE, it) },
            )
            SettingsActions(
                setUnit = { unit -> lifecycleScope.launch { container.settingsStore.setUnit(unit) } },
                setLocation = { place -> lifecycleScope.launch { container.settingsStore.setLocation(place) } },
                setLowEffects = { on -> lifecycleScope.launch { container.settingsStore.setLowEffects(on) } },
                searchPlaces = container.weatherClient::searchPlaces,
                unhide = ::unhide,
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
                    status = container.steamRepository.status(OWNER_PROFILE),
                    keySet = container.secretStore.steamApiKey.map { it != null },
                    steamId = container.settingsStore.settings.map { it.steamIds[OWNER_PROFILE.value] },
                    saveKey = container::saveSteamKey,
                    saveSteamId = container::saveSteamId,
                    clearKey = container::clearSteamKey,
                ),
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
                    status = container.youtubeRepository.status(OWNER_PROFILE),
                    channels = container.youtubeRepository.channels(OWNER_PROFILE),
                    addChannel = container::addYouTubeChannel,
                    removeChannel = container::removeYouTubeChannel,
                    refresh = container::refreshYouTubeNow,
                    youtubeInstalled = { container.packageCheck.installed(YOUTUBE_TV_PACKAGE) },
                    share = share,
                ),
                backup = BackupActions(
                    folderPath = container.backupManager.folderPath,
                    export = { includeSecrets -> container.backupManager.exportToFolder(includeSecrets).name },
                    list = container.backupManager::listBackups,
                    preview = container.backupManager::previewFile,
                    import = container.backupManager::importFile,
                    showMessage = settingsMessage::show,
                    share = share,
                ),
            )
        }
        SettingsScreen(current, hiddenApps, container.imageLoader, actions, initialCategory)
    }

    private fun hiddenAppsFlow(): Flow<List<HiddenApp>> = combine(
        container.database.appPrefDao().observe(OWNER_PROFILE.value),
        container.appRepository.apps,
    ) { prefs, apps ->
        val byPackage = apps.orEmpty().associateBy { it.packageName }
        prefs.filter { it.hidden }.map { HiddenApp(it.packageName, byPackage[it.packageName]) }
            .sortedBy { it.label.lowercase() }
    }

    private fun openSettingsCategory(category: SettingsCategory) {
        pendingSettingsCategory = category
        viewModel.dispatch(ShellEvent.Choose(MenuItem.SETTINGS))
    }

    private fun openSettings(intent: Intent) {
        if (!launchSettings(intent)) settingsMessage.show(SETTINGS_UNAVAILABLE_MESSAGE)
    }

    private fun unhide(entry: HiddenApp) {
        val dao = container.database.appPrefDao()
        lifecycleScope.launch {
            val prefs = dao.observe(OWNER_PROFILE.value).first()
            dao.upsertAll(setHidden(prefs, entry.packageName, hidden = false, OWNER_PROFILE.value))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.hasCategory(Intent.CATEGORY_HOME)) viewModel.dispatch(ShellEvent.HomeIntent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean = when (keyCode) {
        KeyEvent.KEYCODE_MENU -> true.also { viewModel.dispatch(ShellEvent.OpenMenu) }
        KeyEvent.KEYCODE_SEARCH -> true.also { viewModel.dispatch(ShellEvent.OpenSearch) }
        else -> super.onKeyDown(keyCode, event)
    }
}
