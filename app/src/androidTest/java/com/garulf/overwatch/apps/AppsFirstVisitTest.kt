package com.garulf.overwatch.apps

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.runtime.Composable
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import androidx.compose.foundation.focusable
import androidx.compose.ui.Modifier
import androidx.tv.material3.Text
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test

class AppsFirstVisitTest {
    @get:Rule
    val rule = createComposeRule()

    @Composable
    private fun Stub(label: String) = Text(label, Modifier.focusable())

    @Test
    fun menuToAppsBeforeTheListLoadsDoesNotCrash() {
        val apps = MutableStateFlow<List<LaunchableApp>?>(null)
        val appsViewModel = AppsViewModel(
            apps = apps,
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            storedOrder = flowOf(AppOrder.A_TO_Z),
            saveOrder = {},
            savePrefs = {},
            launchApp = { LaunchResult.Started },
            profileId = "owner",
        )
        val shell = ShellViewModel(flowOf(false))
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val imageLoader = ImageLoader.Builder(context).build()
        rule.setContent {
            ShellScreen(
                viewModel = shell,
                home = { Stub("home-content") },
                apps = { overlayOpen ->
                    AppsScreen(appsViewModel, imageLoader, overlayOpen, onOpenMenu = { shell.dispatch(ShellEvent.OpenMenu) })
                },
                settings = { Stub("settings-content") },
                quickAccess = { Stub("quick") },
                search = { Stub("search") },
                power = { Stub("power") },
            )
        }
        rule.runOnIdle { shell.dispatch(ShellEvent.OpenMenu) }
        rule.waitForIdle()
        rule.runOnIdle { shell.dispatch(ShellEvent.Choose(MenuItem.APPS)) }
        rule.waitForIdle()

        apps.value = listOf(LaunchableApp("com.example.alpha", "Alpha.Main", "Alpha", isLeanback = true))
        rule.waitForIdle()
        rule.onNodeWithText("Alpha").assertIsFocused()
        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithText("Alpha").assertIsFocused()
    }
}
