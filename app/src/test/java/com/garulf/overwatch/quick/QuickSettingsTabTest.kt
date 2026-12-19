package com.garulf.overwatch.quick

import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.ha.HaClient
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaSession
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.home.ConnectedAccessory
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.QuickTab
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.weather.WeatherState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class QuickSettingsTabTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var order by mutableStateOf(emptyList<String>())
    private val scenes = mutableListOf<String>()
    private val launched = mutableListOf<String?>()
    private val volumes = mutableListOf<Int>()
    private val uiSounds = mutableListOf<Boolean>()
    private var deviceSettingsOpened = 0
    private var lockedTaps = 0
    private var launcherSettingsOpened = 0

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun show(
        state: QuickSystemState,
        initialTab: QuickTab = QuickTab.QUICK_SETTINGS,
        focusConnections: Boolean = false,
        session: HaSession? = null,
        canChooseScenes: Boolean = true,
    ) {
        val shell = ShellViewModel(flowOf(false))
        compose.setContent {
            ShellScreen(viewModel = shell, home = {}, apps = {}, settings = {}, search = {}, power = {}, quickAccess = { tab ->
                QuickAccessPanel(
                    initialTab = tab,
                    focusConnections = focusConnections,
                    homeAssistant = session,
                    pins = QuickPins(order, { order = it }, canChooseScenes) { scenes += it },
                    weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                    lowEffects = false,
                    onLowEffects = {},
                    onOpenSettings = {},
                    onLaunchSettings = { intent: Intent -> launched += intent.action },
                    system = state,
                    systemActions = QuickSystemActions(
                        setVolume = { volumes += it },
                        setUiSounds = { uiSounds += it },
                        openLauncherSettings = { launcherSettingsOpened++ },
                        openDeviceSettings = { deviceSettingsOpened++ },
                        onOwnerLocked = { lockedTaps++ },
                    ),
                )
            })
        }
        compose.runOnIdle { shell.dispatch(ShellEvent.OpenQuickAccess(initialTab)) }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun editorPinsMovesCancelsAndUnpinsWithoutRunningTheControls() {
        show(QuickSystemState(availableLinks = emptySet()))
        compose.onNodeWithText("Edit Quick Access").performScrollTo().performClick()
        compose.onNodeWithText("Launcher sounds").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Launcher sounds").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Low effects").assertIsFocused()
        press(Key.DirectionCenter)
        val first = QuickToggle.LAUNCHER_SOUNDS.name
        val second = QuickToggle.LOW_EFFECTS.name
        assertEquals(listOf(first, second), order)
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        compose.onNodeWithText("Low effects").assertIsFocused()
        press(Key.Back)
        assertEquals(listOf(first, second), order)
        press(Key.DirectionCenter)
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        assertEquals(listOf(second, first), order)
        press(Key.DirectionRight)
        assertEquals(listOf(first), order)
        press(Key.Back)
        compose.onNodeWithText("Edit Quick Access").assertIsFocused()
        assertEquals(emptyList<Boolean>(), uiSounds)
        compose.onNodeWithText("Launcher sounds").performScrollTo().performClick()
        assertEquals(listOf(false), uiSounds)
    }

    @Test
    fun pinsTakeFocusAndKeepDeviceAndAppearanceLocks() {
        order = listOf(SystemLink.DISPLAY.name, QuickToggle.LAUNCHER_SOUNDS.name)
        show(QuickSystemState(ownerLocked = true, appearanceLocked = true), focusConnections = true)
        compose.onNodeWithText("Display").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        compose.onNodeWithText("Launcher sounds").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithText("Edit Quick Access").performScrollTo().performClick()
        compose.onNodeWithText("Done").assertDoesNotExist()
        assertEquals(3, lockedTaps)
        assertEquals(emptyList<Boolean>(), uiSounds)
        assertEquals(emptyList<String?>(), launched)
    }

    @Test
    fun editListsAvailableScenesWithoutChangingFavoritesAndRunsOnlyOnExplicitActivation() {
        val movie = HaEntity("scene.movie", "Film time", "Den", HaKind.SCENE)
        val lamp = HaEntity("light.desk", "Desk", "Office", HaKind.LIGHT)
        val items = listOf(lamp, movie, movie.copy(id = "scene.gone", name = "Gone", available = false))
        val api = object : HaClient {
            override val address = "https://ha.example"
            override suspend fun load() = items
            override suspend fun execute(entity: HaEntity, level: Int?) = error("Unexpected request")
        }
        val session = HaSession(api, compose.activity.lifecycleScope, listOf(lamp.id), items)
        show(QuickSystemState(), session = session)
        compose.onNodeWithText("Edit Quick Access").performScrollTo().performClick()
        compose.onNodeWithText("Gone").assertDoesNotExist()
        compose.onNodeWithText("Desk").assertDoesNotExist()
        compose.onNodeWithText(movie.name).performScrollTo().performClick()
        val key = session.shortcuts(session.state.value).first { it.label == movie.name }.key
        assertEquals(listOf(SCENE_PREFIX + key), order)
        assertEquals(listOf(lamp.id), session.pins)
        assertEquals(emptyList<String>(), scenes)
        press(Key.Back)
        compose.onNodeWithText(movie.name).performScrollTo().performClick()
        assertEquals(listOf(key), scenes)
        session.close()
    }

    @Test
    fun staleSceneIsInertAndCanBeRemovedWithNoConnection() {
        order = listOf(SCENE_PREFIX + java.util.UUID.randomUUID())
        show(QuickSystemState(), canChooseScenes = false)
        compose.onNodeWithText("Unavailable").performClick()
        assertEquals(emptyList<String>(), scenes)
        compose.onNodeWithText("Edit Quick Access").performScrollTo().performClick()
        compose.onNodeWithText("Home Assistant scene").assertIsFocused()
        press(Key.DirectionRight)
        assertEquals(emptyList<String>(), order)
    }

    @Test
    fun localStoragePreservesOrderWithoutRepeatingPins() {
        val preferences = compose.activity.getSharedPreferences("quick-test", Context.MODE_PRIVATE)
        val scene = SCENE_PREFIX + java.util.UUID.randomUUID()
        val pin = SystemLink.ACCESSORIES.name
        QuickPinStore(preferences).save(listOf(scene, pin, scene))
        assertEquals(listOf(scene, pin), QuickPinStore(preferences).read())
    }

    @Test
    fun volumeIsFocusedFirstAndStepsWithLeftAndRight() {
        show(QuickSystemState(volume = VolumeLevel(5, 15)))
        compose.onNodeWithContentDescription("Volume").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        press(Key.DirectionLeft)
        assertEquals(listOf(6, 7, 6), volumes)
        compose.onNodeWithContentDescription("Volume").assertIsFocused()
    }

    @Test
    fun enterFromTheBellAndReturnToTheRailWithoutChangingVolume() {
        show(QuickSystemState(volume = VolumeLevel(5, 15)), initialTab = QuickTab.NOTIFICATIONS)
        press(Key.DirectionDown)
        compose.onNodeWithContentDescription("Quick settings").assertIsFocused()
        press(Key.DirectionRight)
        compose.onNodeWithContentDescription("Volume").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Sound output").assertIsFocused()
        press(Key.DirectionLeft)
        compose.onNodeWithContentDescription("Quick settings").assertIsFocused()
        assertEquals(emptyList<Int>(), volumes)
    }

    @Test
    fun volumeStopsAtTheTop() {
        show(QuickSystemState(volume = VolumeLevel(15, 15)))
        press(Key.DirectionRight)
        assertEquals(emptyList<Int>(), volumes)
    }

    @Test
    fun unsupportedShortcutsAreHiddenAndDeviceSettingsShowsTheBattery() {
        show(QuickSystemState(availableLinks = setOf(SystemLink.SOUND, SystemLink.NETWORK, SystemLink.ALL_SETTINGS),
            remote = RemoteStatus(true, 87)))
        compose.onNodeWithText("Screensaver").assertDoesNotExist()
        compose.onNodeWithText("Accessories").assertDoesNotExist()
        compose.onNodeWithText("Remote 87%").assertExists()
        compose.onNodeWithText("Device settings").performClick()
        compose.waitForIdle()
        assertEquals(1, deviceSettingsOpened)
        assertEquals(0, lockedTaps)
    }

    @Test
    fun guestCannotUseTheDeviceSettingsFallback() {
        show(QuickSystemState(availableLinks = emptySet(), ownerLocked = true))
        compose.onNodeWithText("Device settings").performClick()
        compose.waitForIdle()
        assertEquals(0, deviceSettingsOpened)
        assertEquals(1, lockedTaps)
    }

    @Test
    fun ownerOpensAndroidSettings() {
        show(QuickSystemState())
        compose.onNodeWithText("Screensaver").performClick()
        compose.waitForIdle()
        assertEquals(listOf(Settings.ACTION_DREAM_SETTINGS), launched)
        assertEquals(0, lockedTaps)
    }

    @Test
    fun guestIsStoppedAtOwnerOnlyRows() {
        show(QuickSystemState(ownerLocked = true))
        compose.onNodeWithText("All Android settings").performClick()
        compose.waitForIdle()
        assertEquals(emptyList<String?>(), launched)
        assertEquals(1, lockedTaps)
    }

    @Test
    fun guestCanStillUseLauncherRows() {
        show(QuickSystemState(ownerLocked = true, uiSounds = true))
        compose.onNodeWithText("Launcher sounds").performClick()
        compose.onNodeWithText(LAUNCHER_SETTINGS_LABEL).performClick()
        compose.waitForIdle()
        assertEquals(listOf(false), uiSounds)
        assertEquals(1, launcherSettingsOpened)
        assertEquals(0, lockedTaps)
    }

    @Test
    fun lockedAppearanceKeepsLauncherSoundsAsTheOwnerSetThem() {
        show(QuickSystemState(appearanceLocked = true, uiSounds = true))
        compose.onNodeWithText("Launcher sounds").performClick()
        compose.waitForIdle()
        assertEquals(emptyList<Boolean>(), uiSounds)
        assertEquals(1, lockedTaps)
    }

    @Test
    fun remoteShortcutTargetsConnectionsAsDevicesLoad() {
        val devices = MutableStateFlow(emptyList<ConnectedAccessory>())
        show(QuickSystemState(volume = VolumeLevel(5, 15), devices = devices, availableLinks = emptySet()), focusConnections = true)
        compose.onNodeWithText("Device settings").assertIsFocused()
        compose.runOnIdle { devices.value = listOf(ConnectedAccessory("TV remote", AccessoryKind.REMOTE, 74, active = true)) }
        compose.onNodeWithText("Device settings").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("TV remote").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, deviceSettingsOpened)
        assertEquals(emptyList<Int>(), volumes)
    }

    @Test
    fun remoteShortcutPreservesOwnerGateOnNativeAccessoriesScreen() {
        val devices = flowOf(listOf(ConnectedAccessory("Gamepad", AccessoryKind.CONTROLLER)))
        show(QuickSystemState(ownerLocked = true, devices = devices), focusConnections = true)
        compose.onNodeWithText("Accessories").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithText("Gamepad").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, lockedTaps)
        assertEquals(0, deviceSettingsOpened)
        assertEquals(emptyList<String>(), launched)
    }

    @Test
    fun guestCanScrollConnectedDevicesAndSeeBatteryUpdatesWithoutOpeningSettings() {
        val remote = ConnectedAccessory("Living room remote", AccessoryKind.REMOTE, 41, active = true)
        val headset = ConnectedAccessory("Headset", AccessoryKind.HEADPHONES)
        val devices = MutableStateFlow(listOf(remote, headset))
        show(QuickSystemState(ownerLocked = true, remote = RemoteStatus(true, 41), devices = devices))
        compose.onNodeWithText("Remote 41%").assertDoesNotExist()
        compose.onNodeWithText("41%").assertExists()
        compose.onNodeWithText("Active").assertExists()
        compose.onNodeWithContentDescription("Headphones").assertExists()
        repeat(6) { press(Key.DirectionDown) }
        compose.onNodeWithText("Living room remote").assertIsFocused()
        compose.runOnIdle { devices.value = listOf(remote.copy(batteryPercent = 40)) }
        compose.onNodeWithText("Headset").assertDoesNotExist()
        compose.onNodeWithText("40%").assertExists()
        compose.onNodeWithText("Living room remote").assertIsFocused()
        press(Key.DirectionDown)
        compose.onNodeWithText("Accessories").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, lockedTaps)
        assertEquals(emptyList<String>(), launched)
    }

    @Test
    fun connectionRowsShowLiveStatus() {
        show(QuickSystemState(network = NetworkKind.WIFI, remote = RemoteStatus(connected = true, batteryPercent = 80)))
        compose.onNodeWithText("Wi-Fi").assertExists()
        compose.onNodeWithText("Remote 80%").assertExists()
    }
}
