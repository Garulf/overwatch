package com.garulf.overwatch.next.section

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import com.garulf.overwatch.cameras.Camera
import com.garulf.overwatch.cameras.CameraPageState
import com.garulf.overwatch.cameras.Clip
import com.garulf.overwatch.cameras.TileState
import com.garulf.overwatch.cameras.ui.CamerasScreen
import com.garulf.overwatch.cameras.ui.TileLook
import com.garulf.overwatch.cameras.ui.cameraTileTag
import com.garulf.overwatch.cameras.ui.clipTag
import com.garulf.overwatch.household.ui.FakeHouseholdSources
import com.garulf.overwatch.household.ui.HouseholdViewModel
import com.garulf.overwatch.household.ui.householdCardTag
import com.garulf.overwatch.household.ui.householdKid
import com.garulf.overwatch.household.ui.householdOwner
import com.garulf.overwatch.household.ui.householdViewModel
import com.garulf.overwatch.next.household.NextHouseholdScreen
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.ui.nextRailTag
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RailPageTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val cameras = listOf("porch", "yard", "hall").map { Camera(it, it) }
    private var cameraState by mutableStateOf(CameraPageState(cameras, listOf(Clip("new", "porch", 1.0, 2.0, false, null, emptyList())), fresh = true))
    private val picked = mutableListOf<ProfileId>()
    private var household: HouseholdViewModel? = null

    @Before
    fun remote() = compose.activity.useRemoteInput()

    @After
    fun clear() = compose.runOnUiThread { household?.viewModelScope?.cancel() ?: Unit }

    @Test
    fun leavingTheRailReturnsToTheSameCamera() {
        showCameras()
        camera("porch").assertIsFocused()
        press(Key.DirectionRight)
        camera("yard").assertIsFocused()
        press(Key.DirectionLeft, times = 2)
        rail(MenuItem.CAMERAS).assertIsFocused()
        press(Key.DirectionRight)
        camera("porch").assertIsFocused()
    }

    @Test
    fun aClipThatExpiresLeavesTheRailAlone() {
        showCameras()
        press(Key.DirectionUp)
        compose.onNodeWithTag(clipTag("new")).assertIsFocused()
        press(Key.DirectionLeft)
        rail(MenuItem.CAMERAS).assertIsFocused()
        cameraState = cameraState.copy(clips = emptyList())
        settle()
        rail(MenuItem.CAMERAS).assertIsFocused()
        press(Key.DirectionRight)
        camera("porch").assertIsFocused()
    }

    @Test
    fun choosingSomeoneInTheHouseholdSwitchesToThem() {
        val model = householdViewModel(FakeHouseholdSources()).also { household = it }
        show { shell, images -> NextHouseholdScreen(model, images, shell) { picked += it } }
        person(householdOwner.id).assertIsFocused()
        compose.onNodeWithText("You").assertExists()
        press(Key.DirectionCenter)
        press(Key.DirectionRight)
        person(householdKid.id).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf(householdKid.id), picked)
        press(Key.DirectionLeft, times = 2)
        rail(MenuItem.HOUSEHOLD).assertIsFocused()
    }

    private fun showCameras() = show { shell, _ ->
        RailPage(MenuItem.CAMERAS, shell) {
            CamerasScreen(
                state = cameraState,
                overlayOpen = focusElsewhere,
                returnTo = null,
                clipAge = { "1h ago" },
                thumb = { _, _ -> },
                tile = { TileLook(TileState(live = true), { 0L }) },
                onOpenMenu = openRail,
                onOpenCamera = {},
                onOpenClip = {},
                modifier = modifier,
            )
        }
    }

    private fun show(page: @Composable (SectionShell, ImageLoader) -> Unit) {
        val images = ImageLoader.Builder(compose.activity).build()
        val shell = SectionShell(overlayOpen = false, onEvent = {}, NextSceneLoader(compose.activity, images, Dispatchers.Unconfined))
        compose.setContent { OverwatchTheme { WithInterfaceStyle(InterfaceStyle.NEXT) { page(shell, images) } } }
        settle()
    }

    private fun camera(id: String) = compose.onNodeWithTag(cameraTileTag(id))

    private fun person(id: ProfileId) = compose.onNodeWithTag(householdCardTag(id))

    private fun rail(section: MenuItem) = compose.onNodeWithTag(nextRailTag(section.name))

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }
}
