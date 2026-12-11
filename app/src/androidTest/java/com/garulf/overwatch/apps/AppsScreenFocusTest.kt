package com.garulf.overwatch.apps

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.assertIsFocused
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.data.AppPref
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test

class AppsScreenFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private fun app(name: String) = LaunchableApp("com.example.$name", "$name.Main", name, isLeanback = true)

    private val apps = MutableStateFlow<List<LaunchableApp>?>(listOf(app("Alpha"), app("Bravo"), app("Charlie")))
    private val prefs = MutableStateFlow<List<AppPref>>(emptyList())

    private fun show(onOpenMenu: () -> Unit = {}) {
        val viewModel = AppsViewModel(
            apps = apps,
            launchStats = flowOf(emptyList()),
            appPrefs = prefs,
            storedOrder = flowOf(AppOrder.A_TO_Z),
            saveOrder = {},
            savePrefs = { changed -> prefs.value = prefs.value.filter { old -> changed.none { it.packageName == old.packageName } } + changed },
            launchApp = { LaunchResult.Started },
            profileId = "owner",
        )
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.setContent {
            AppsScreen(viewModel, ImageLoader.Builder(context).build(), overlayOpen = false, onOpenMenu = onOpenMenu)
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @Test
    fun focusStaysOnATileWhenTheFocusedAppDisappears() {
        show()
        rule.onNodeWithText("Alpha").assertIsFocused()
        rule.runOnIdle { apps.value = listOf(app("Bravo"), app("Charlie")) }
        rule.waitForIdle()
        rule.onNodeWithText("Bravo").assertIsFocused()
    }

    @Test
    fun leftOnMostUsedPillMovesToAToZInsteadOfOpeningTheMenu() {
        var menuOpened = false
        show(onOpenMenu = { menuOpened = true })
        press(Key.DirectionUp)
        rule.onNodeWithText("A TO Z").assertIsFocused()
        press(Key.DirectionRight)
        rule.onNodeWithText("MOST USED").assertIsFocused()
        press(Key.DirectionLeft)
        rule.onNodeWithText("A TO Z").assertIsFocused()
        check(!menuOpened)
    }
}
