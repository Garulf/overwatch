package com.garulf.overwatch

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.shell.MenuItem
import kotlinx.coroutines.launch
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.home.HomeScreen
import com.garulf.overwatch.home.HomeViewModel
import com.garulf.overwatch.search.SearchScreen
import com.garulf.overwatch.search.SearchViewModel
import com.garulf.overwatch.shell.ComingLater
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
import com.garulf.overwatch.profile.DEFAULT_PROFILE
import com.garulf.overwatch.quick.launchSettings
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.settings.ui.SettingsActions
import com.garulf.overwatch.settings.ui.SettingsScreen

class MainActivity : ComponentActivity() {
    private val container get() = (application as OverwatchApp).container

    private val viewModel: ShellViewModel by viewModels {
        ShellViewModel.Factory(container.settingsStore.settings.map { it.lowEffects })
    }

    private val appsViewModel: AppsViewModel by viewModels { container.appsViewModelFactory() }

    private val searchViewModel: SearchViewModel by viewModels { container.searchViewModelFactory() }

    private val homeViewModel: HomeViewModel by viewModels { container.homeViewModelFactory() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() = viewModel.dispatch(ShellEvent.Back)
            },
        )
        setContent {
            OverwatchTheme {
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
                            initialTab = tab,
                            weather = weather,
                            lowEffects = lowEffects,
                            onLowEffects = { enabled -> lifecycleScope.launch { container.settingsStore.setLowEffects(enabled) } },
                            onOpenSettings = { viewModel.dispatch(ShellEvent.Choose(MenuItem.SETTINGS)) },
                        )
                    },
                    search = { SearchScreen(viewModel = searchViewModel, imageLoader = container.imageLoader) },
                    power = { Placeholder("Power") },
                )
            }
        }
    }

    @Composable
    private fun SettingsHost(onOpenMenu: () -> Unit) {
        val settings by container.settingsStore.settings.collectAsStateWithLifecycle(initialValue = null)
        val hiddenApps by remember { hiddenAppsFlow() }.collectAsStateWithLifecycle(emptyList())
        val current = settings ?: return
        val actions = remember(onOpenMenu) {
            SettingsActions(
                setUnit = { unit -> lifecycleScope.launch { container.settingsStore.setUnit(unit) } },
                setLocation = { place -> lifecycleScope.launch { container.settingsStore.setLocation(place) } },
                setLowEffects = { on -> lifecycleScope.launch { container.settingsStore.setLowEffects(on) } },
                searchPlaces = container.weatherClient::searchPlaces,
                unhide = ::unhide,
                launchSettings = { intent -> launchSettings(intent) },
                openMenu = onOpenMenu,
            )
        }
        SettingsScreen(current, hiddenApps, container.imageLoader, actions)
    }

    private fun hiddenAppsFlow(): Flow<List<HiddenApp>> = combine(
        container.database.appPrefDao().observe(DEFAULT_PROFILE.value),
        container.appRepository.apps,
    ) { prefs, apps ->
        val byPackage = apps.orEmpty().associateBy { it.packageName }
        prefs.filter { it.hidden }.map { HiddenApp(it.packageName, byPackage[it.packageName]) }
            .sortedBy { it.label.lowercase() }
    }

    private fun unhide(entry: HiddenApp) {
        val dao = container.database.appPrefDao()
        lifecycleScope.launch {
            val prefs = dao.observe(DEFAULT_PROFILE.value).first()
            dao.upsertAll(setHidden(prefs, entry.packageName, hidden = false, DEFAULT_PROFILE.value))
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

@Composable
private fun Placeholder(title: String, onOpenMenu: (() -> Unit)? = null) =
    ComingLater(title, "Coming soon.", onOpenMenu)
