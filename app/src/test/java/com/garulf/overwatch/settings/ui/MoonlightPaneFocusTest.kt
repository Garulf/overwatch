package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.PairingState
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class MoonlightPaneFocusTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val paired = MutableStateFlow(false)
    private val pairing = MutableStateFlow<PairingState>(PairingState.Idle)
    private var cancels = 0
    private var opened: Pair<Setting, String>? = null

    private val owner = object : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this)
        override val lifecycle get() = registry
    }

    private val actions = MoonlightActions(
        config = MutableStateFlow(GameHostConfig("192.168.1.20", name = "testhost")),
        paired = paired,
        pairing = pairing,
        moonlightInstalled = { true },
        setAddress = {},
        start = { pairing.value = PairingState.ShowPin("4821", "testhost") },
        cancel = { cancels++; pairing.value = PairingState.Idle },
        forget = {},
    )

    private fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.RESUMED }
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(
                    LocalLifecycleOwner provides owner,
                    LocalOpenSetting provides { setting, from -> opened = setting to from },
                ) { MoonlightIntegration(actions) }
            }
        }
        compose.onNodeWithText("Moonlight").performClick()
        compose.waitForIdle()
    }

    @Test
    fun controllersOpensDeviceSettingsAndComesBackToMoonlight() {
        render()
        compose.onNodeWithText("Controllers").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(Setting.CONTROLLERS to "Moonlight", opened)
        assertEquals(SettingsCategory.DEVICE, Setting.CONTROLLERS.category)
    }

    @Test
    fun stopWhilePairingCancels() {
        render()
        compose.onNodeWithText("Pair this TV").performClick()
        compose.waitForIdle()
        val before = cancels
        compose.runOnUiThread { owner.registry.currentState = Lifecycle.State.CREATED }
        compose.waitForIdle()
        assertEquals(before + 1, cancels)
    }

    @Test
    fun successHandsFocusToForgetPairing() {
        render()
        compose.onNodeWithText("Pair this TV").performClick()
        compose.waitForIdle()
        compose.runOnUiThread {
            paired.value = true
            pairing.value = PairingState.Paired("testhost")
        }
        compose.waitForIdle()
        compose.onNodeWithText("Forget pairing").assertIsFocused()
    }

    @Test
    fun forgetHandsFocusBackToPairThisTv() {
        paired.value = true
        render()
        compose.onNodeWithText("Forget pairing").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Forget").performClick()
        compose.waitForIdle()
        compose.runOnUiThread { paired.value = false }
        compose.waitForIdle()
        compose.onNodeWithText("Pair this TV").assertIsFocused()
    }
}
