package com.garulf.overwatch.apps

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithTag
import com.garulf.overwatch.ui.footer.footerGlyphTag
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.WithFooter
import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.ui.AppsScreen
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shelf.LaunchResult
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class AppsScreenFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val apps = (1..14).map { LaunchableApp("pkg.$it", "$it.Main", "App %02d".format(it), isLeanback = true) }
    private val installedApps = MutableStateFlow<List<LaunchableApp>?>(apps)
    private lateinit var viewModel: AppsViewModel

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
    }

    private fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val stored = MutableStateFlow(AppOrder.A_TO_Z)
        viewModel = AppsViewModel(
            apps = installedApps,
            launchStats = flowOf(emptyList()),
            appPrefs = flowOf(emptyList()),
            storedOrder = stored,
            saveOrder = { stored.value = it },
            savePrefs = {},
            launchApp = { LaunchResult.Started },
            profileId = "owner",
        )
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent { OverwatchTheme { WithFooter { AppsScreen(viewModel, loader, overlayOpen = false, onOpenMenu = {}) } } }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun loadingAppsDoesNotShowTheEmptyStateOrTakeFocusFromTheFirstTile() {
        installedApps.value = null
        render()
        compose.onNodeWithText("No apps to show", substring = true).assertDoesNotExist()
        compose.runOnIdle { installedApps.value = apps }
        compose.onNodeWithText(apps.first().label).assertIsFocused()
    }

    @Test
    fun losingTheLastAppReturnsFocusToTheSelectedOrder() {
        installedApps.value = listOf(apps.first())
        render()
        compose.onNodeWithText("MOST USED").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText(apps.first().label).requestFocus()
        compose.runOnIdle { installedApps.value = emptyList() }
        compose.onNodeWithText("No apps to show", substring = true).assertExists()
        compose.onNodeWithText("MOST USED").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithText("A TO Z").assertIsFocused()
    }

    @Test
    fun focusingAnOrderPillSelectsIt() {
        render()
        compose.onNodeWithText("MOST USED").requestFocus()
        compose.waitForIdle()
        assertEquals(AppOrder.MOST_USED, viewModel.order.value)
        compose.onNodeWithText("MOST USED").assertIsSelected()
        press(Key.DirectionLeft)
        assertEquals(AppOrder.A_TO_Z, viewModel.order.value)
    }

    @Test
    fun upFromTheFirstRowReturnsToTheSelectedPill() {
        render()
        compose.onNodeWithText("MOST USED").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText(apps.first().label).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithText("MOST USED").assertIsFocused()
        assertEquals(AppOrder.MOST_USED, viewModel.order.value)
    }

    @Test
    fun downAndOkReturnToTheAppThatLeftTheGrid() {
        render()
        val app = compose.onNodeWithText(apps[1].label)
        app.requestFocus()
        for (key in listOf(Key.DirectionDown, Key.DirectionCenter)) {
            press(Key.DirectionUp)
            compose.onNodeWithText("A TO Z").assertIsFocused()
            press(key)
            app.assertIsFocused()
        }
    }

    @Test
    fun onlyAnAppTileOffersHoldOkOptions() {
        render()
        compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.OnLongClick))[0].requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText("SEARCH").assertExists()
        compose.onNodeWithText("LAUNCH").assertExists()
        compose.onNodeWithText("OPTIONS").assertExists()
        compose.onNodeWithTag(footerGlyphTag(FooterButton.HoldOk)).assertExists()

        compose.onNodeWithText("MOST USED").requestFocus()
        compose.waitForIdle()
        compose.onNodeWithText("OPTIONS").assertDoesNotExist()
        compose.onNodeWithText("BROWSE").assertExists()
    }
}
