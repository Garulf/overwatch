package com.garulf.overwatch.shell

import android.app.Application
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.garulf.overwatch.quick.QuickAccessPanel
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.ManualFrames
import com.garulf.overwatch.ui.sound.SoundSettings
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.ui.sound.UiSounds
import com.garulf.overwatch.ui.sound.uiSoundKeys
import com.garulf.overwatch.weather.WeatherState
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ShellSoundsWiringTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shell = ShellViewModel(flowOf(false))
    private val played = mutableListOf<UiSound>()
    private val frames = ManualFrames()
    private val sounds = UiSounds(player = { played += it }, settings = { SoundSettings() }, afterFrames = frames::schedule)

    @Before
    fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            CompositionLocalProvider(LocalUiSounds provides sounds) {
                Box(Modifier.fillMaxSize().uiSoundKeys()) {
                    ShellScreen(
                        viewModel = shell,
                        home = {},
                        apps = {},
                        settings = {},
                        quickAccess = { tab ->
                            QuickAccessPanel(
                                initialTab = tab,
                                weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                                lowEffects = false,
                                onLowEffects = {},
                                onOpenSettings = {},
                                onLaunchSettings = {},
                            )
                        },
                        search = {},
                        power = {},
                    )
                }
            }
        }
        settle()
    }

    private fun settle(): List<UiSound> {
        compose.waitForIdle()
        frames.pass()
        compose.waitForIdle()
        frames.pass()
        return played.toList().also { played.clear() }
    }

    private fun dispatch(event: ShellEvent): List<UiSound> {
        compose.runOnIdle { shell.dispatch(event) }
        return settle()
    }

    @Test
    fun shellChangesPlayTheirSounds() {
        assertEquals(listOf(UiSound.OPEN_SIDE_MENU), dispatch(ShellEvent.OpenMenu))
        assertEquals(listOf(UiSound.CLOSE_SIDE_MENU), dispatch(ShellEvent.Back))
        assertEquals(listOf(UiSound.INTO_GAME_DETAIL), dispatch(ShellEvent.OpenPage(Page.Game("g"))))
        assertEquals(listOf(UiSound.OUT_OF_GAME_DETAIL), dispatch(ShellEvent.Back))
    }

    @Test
    fun theHomeButtonAndAProfileSwitchResetSilently() {
        dispatch(ShellEvent.OpenPage(Page.Game("g")))
        dispatch(ShellEvent.OpenMenu)
        assertEquals(emptyList<UiSound>(), dispatch(ShellEvent.HomeIntent))
        dispatch(ShellEvent.OpenPage(Page.Game("g")))
        assertEquals(emptyList<UiSound>(), dispatch(ShellEvent.ProfileSwitched))
    }

    @Test
    fun quickAccessTabsChangeWithTheTabSound() {
        assertEquals(listOf(UiSound.OPEN_SIDE_MENU), dispatch(ShellEvent.OpenQuickAccess(QuickTab.NOTIFICATIONS)))
        compose.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        settle()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        assertEquals(listOf(UiSound.CHANGE_TABS), settle())
    }
}
