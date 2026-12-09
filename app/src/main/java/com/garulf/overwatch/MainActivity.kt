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
import kotlinx.coroutines.flow.map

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
                    settings = { onOpenMenu -> Placeholder("Settings", onOpenMenu) },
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
