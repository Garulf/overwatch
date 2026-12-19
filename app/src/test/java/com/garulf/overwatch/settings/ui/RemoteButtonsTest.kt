package com.garulf.overwatch.settings.ui

import android.app.Application
import android.content.Context
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.ha.HaClient
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HomeAssistantRuntime
import com.garulf.overwatch.ha.LocalHomeAssistant
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.remote.Binding
import com.garulf.overwatch.remote.RemoteAction
import com.garulf.overwatch.remote.RemoteButton
import com.garulf.overwatch.remote.RemoteControls
import com.garulf.overwatch.remote.RemoteKey
import com.garulf.overwatch.remote.RemoteLayout
import com.garulf.overwatch.remote.RemoteModel
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class RemoteButtonsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val player = LaunchableApp("org.example.player", "PlayerActivity", "Test player", true)
    private val netflix = RemoteKey("onn", KeyEvent.KEYCODE_VIDEO_APP_1, 590)
    private val active = MutableStateFlow<ProfileId?>(OWNER_PROFILE)
    private val other = ProfileId("p00000002")
    private lateinit var controls: RemoteControls

    private fun row(label: String) = compose.onNode(hasText(label) and hasClickAction())

    private fun openEditor(
        layout: RemoteLayout = RemoteLayout(),
        home: HomeAssistantRuntime? = null,
        canChooseScenes: Boolean = true,
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        controls = RemoteControls(
            compose.activity.getSharedPreferences("remote", Context.MODE_PRIVATE),
            MutableStateFlow(listOf(player)),
            active = active,
        )
        layout.bindings.forEach { controls.assign(controls.editor.value, null, it) }
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(DisplaySettings()) {
                    CompositionLocalProvider(LocalRemoteControls provides controls, LocalHomeAssistant provides home) {
                        Column { RemoteButtonsRow(connected = true, canChooseScenes = canChooseScenes) {} }
                    }
                }
            }
        }
        row("Remote buttons").performClick()
        row("Remote model").assertIsFocused()
    }

    private fun switchTo(profile: ProfileId) {
        compose.runOnIdle {
            active.value = profile
            controls.refresh()
        }
        row("Remote model").assertDoesNotExist()
    }

    @Test
    fun personalChangesCanBeRestoredToTheOwnersBinding() {
        val shared = Binding(RemoteModel.ONN, RemoteButton.NETFLIX, netflix, RemoteAction.QUICK)
        openEditor(RemoteLayout().assign(shared))
        assertFalse(controls.editor.value.allowOverrides)
        row("Allow personal bindings").performClick()
        switchTo(other)
        row("Remote buttons").performClick()
        row("Allow personal bindings").assertDoesNotExist()
        row("Reset personal bindings").assertDoesNotExist()
        compose.onNode(hasText("Netflix") and hasText("Owner default")).performScrollTo().performClick()
        row("Use owner default").assertDoesNotExist()
        row("Restore default").assertDoesNotExist()
        row("Do nothing").performScrollTo().performClick()
        compose.onNode(hasText("Netflix") and hasText("Personal")).assertIsFocused()
        assertEquals(RemoteAction.NONE, controls.layout.resolve(netflix)?.action)
        row("Netflix").performClick()
        row("Use owner default").performScrollTo().performClick()
        compose.onNode(hasText("Netflix") and hasText("Owner default")).assertIsFocused()
        assertEquals(shared, controls.layout.resolve(netflix))
        row("Reset personal bindings").assertDoesNotExist()
    }

    @Test
    fun switchingProfilesOrRevokingPermissionEndsCapture() {
        openEditor()
        row("Netflix").performScrollTo().performClick()
        compose.onNodeWithText("Press Netflix on your remote").assertExists()
        switchTo(other)
        assertNull(controls.listening)
        row("Remote buttons").assertDoesNotExist()
        switchTo(OWNER_PROFILE)
        row("Remote buttons").performClick()
        row("Allow personal bindings").performClick()
        compose.waitForIdle()
        assertTrue(controls.editor.value.allowOverrides)
        switchTo(other)
        row("Remote buttons").performClick()
        row("Netflix").performScrollTo().performClick()
        compose.onNodeWithText("Press Netflix on your remote").assertExists()
        compose.runOnIdle {
            val before = controls.snapshot()
            controls.applySync(before, before.copy(allowOverrides = false))
        }
        row("Remote buttons").assertDoesNotExist()
        compose.onNodeWithText("Press Netflix on your remote").assertDoesNotExist()
        assertNull(controls.listening)
    }

    @Test
    fun changingTheModelUpdatesTheDiagramAndAvailableButtons() {
        openEditor()
        compose.onNodeWithContentDescription("onn. Google TV").assertExists()
        row("Free TV").assertExists()
        row("Channel up").assertExists()
        row("Paramount+").assertExists()

        row("Remote model").performClick()
        row("Chromecast with Google TV").performClick()
        row("Remote model").assertIsFocused()
        compose.onNodeWithContentDescription("Chromecast with Google TV").assertExists()
        row("Channel up").assertDoesNotExist()
        row("Free TV").assertDoesNotExist()
        row("Input").assertExists()
        row("Star").assertDoesNotExist()

        row("Remote model").performClick()
        row("Google TV Streamer").performClick()
        row("Input").assertDoesNotExist()
        row("Star").performScrollTo().requestFocus()
        compose.onNodeWithContentDescription("Google TV Streamer, Star").assertExists()
        assertEquals(RemoteModel.STREAMER, controls.layout.model)
    }

    private fun homeAssistant(): HomeAssistantRuntime {
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }
        val scene = HaEntity("scene.dim", "Dim the lights", "Den", HaKind.SCENE)
        val api = object : HaClient {
            override val address = "https://ha.example"
            override suspend fun load() = listOf(scene, scene.copy(id = "scene.gone", name = "Gone", available = false))
            override suspend fun execute(entity: HaEntity, level: Int?) = error("Editing must never run a scene")
        }
        val scope = compose.activity.lifecycleScope
        val runtime = HomeAssistantRuntime(scope, store) { _, _ -> api }
        compose.runOnIdle { scope.launch { runtime.connect(api.address, "test-value") } }
        return runtime
    }

    @Test
    fun lockedIntegrationsKeepScenesOutOfThePicker() {
        openEditor(home = homeAssistant(), canChooseScenes = false)
        row("Netflix").performScrollTo().performClick()
        compose.runOnIdle { controls.listening!!.invoke(netflix) }
        row("Launch app").assertExists()
        row("Home Assistant scene").assertDoesNotExist()
    }

    @Test
    fun learnAButtonForAnAvailableSceneAndRemoveIt() {
        openEditor(home = homeAssistant())
        row("Netflix").performScrollTo().performClick()
        compose.runOnIdle { controls.listening!!.invoke(netflix) }
        row("Home Assistant scene").performScrollTo().performClick()
        row("Gone").assertDoesNotExist()
        row("Dim the lights").performClick()
        compose.onNode(hasText("Netflix") and hasText("Dim the lights")).assertIsFocused()
        val binding = requireNotNull(controls.layout.resolve(netflix))
        assertEquals(RemoteAction.SCENE, binding.action)
        assertNull(binding.packageName)
        assertFalse(binding.toString().contains("scene.dim"))
        assertTrue(controls.snapshot().owner.isEmpty())
        row("Netflix").performClick()
        row("Remove scene shortcut").performScrollTo().performClick()
        assertNull(controls.layout.resolve(netflix))
    }

    @Test
    fun learnNetflixLaunchAnAppAndRestoreTheOriginalButton() {
        openEditor()
        row("Netflix").performScrollTo().requestFocus()
        compose.onNodeWithContentDescription("onn. Google TV, Netflix").assertExists()
        row("Netflix").performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("Press Netflix on your remote").assertExists()
        compose.runOnIdle { controls.listening!!.invoke(netflix) }
        row("Launch app").performClick()
        row(player.label).performClick()
        compose.onNode(hasText("Netflix") and hasText(player.label)).assertIsFocused()
        assertNull(controls.listening)
        assertEquals(
            Binding(RemoteModel.ONN, RemoteButton.NETFLIX, netflix, RemoteAction.OPEN_APP, player.packageName),
            controls.layout.resolve(netflix),
        )

        row("Netflix").performClick()
        row("Restore default").performScrollTo().performClick()
        compose.onNode(hasText("Netflix") and hasText("Default")).assertIsFocused()
        assertNull(controls.layout.resolve(netflix))
    }

    @Test
    fun resetRequiresConfirmationAndKeepsTheOtherRemote() {
        val first = Binding(RemoteModel.ONN, RemoteButton.NETFLIX, netflix, RemoteAction.QUICK)
        val other = first.copy(model = RemoteModel.STREAMER, key = netflix.copy(descriptor = "streamer"))
        val initial = RemoteLayout().assign(first).assign(other)
        openEditor(initial)
        row("Reset this remote").performScrollTo().performClick()
        row("Cancel").performClick()
        row("Reset this remote").assertIsFocused()
        assertEquals(initial, controls.layout)
        row("Reset this remote").performClick()
        row("Reset").performClick()
        row("Remote model").assertIsFocused()
        row("Reset this remote").assertDoesNotExist()
        assertEquals(listOf(other), controls.layout.bindings)
    }

    @Test
    fun backReturnsToTheDeviceRow() {
        openEditor()
        row("Remote model").performKeyInput { pressKey(Key.DirectionDown) }
        row("Custom bindings").assertIsFocused()
        compose.runOnIdle { ShadowDialog.getLatestDialog().onBackPressed() }
        row("Remote model").assertDoesNotExist()
        row("Remote buttons").assertIsFocused()
    }
}
