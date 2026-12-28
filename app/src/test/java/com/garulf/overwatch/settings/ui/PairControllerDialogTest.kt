package com.garulf.overwatch.settings.ui

import android.app.Application
import android.view.View
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.controllers.NearbyDevice
import com.garulf.overwatch.controllers.PairAttempt
import com.garulf.overwatch.controllers.PairPhase
import com.garulf.overwatch.controllers.PairingMode
import com.garulf.overwatch.controllers.PairingState
import com.garulf.overwatch.home.AccessoryKind
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PairControllerDialogTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val pad = NearbyDevice("A", "DualSense Wireless Controller", AccessoryKind.CONTROLLER)
    private val unnamed = NearbyDevice("B", "", AccessoryKind.OTHER)
    private val buds = NearbyDevice("C", "Buds", AccessoryKind.HEADPHONES)

    private var state by mutableStateOf(PairingState(searching = true))
    private val calls = mutableListOf<String>()

    private fun render(initial: PairingState, mode: PairingMode = PairingMode.PICK) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        state = initial
        compose.setContent {
            OverwatchTheme {
                PairControllerContent(
                    state,
                    PairControllerActions(
                        pair = { calls += "pair ${it.address}" },
                        search = { calls += "search" },
                        openAndroidPairing = { calls += "android pairing" },
                        openAndroidSettings = { calls += "android settings" },
                        close = { calls += "close" },
                    ),
                    mode,
                )
            }
        }
        compose.waitForIdle()
    }

    private fun attempt(phase: PairPhase, device: NearbyDevice = pad) = PairingState(attempt = PairAttempt(device, phase))

    private fun press(label: String) {
        compose.onNodeWithText(label).performClick()
        compose.waitForIdle()
    }

    @Test
    fun aFoundControllerTakesFocusAndPairs() {
        render(PairingState(searching = true))
        compose.onNodeWithText("Looking for controllers...").assertExists()
        state = state.copy(devices = listOf(buds, pad))
        compose.waitForIdle()
        compose.onNodeWithText(pad.name).assertIsFocused()
        press(pad.name)
        assertEquals(listOf("pair A"), calls)
    }

    @Test
    fun otherNamedDevicesShowOnlyOnRequest() {
        render(PairingState(devices = listOf(unnamed, buds, pad), searching = true))
        compose.onNodeWithText("Buds").assertDoesNotExist()
        press("Show all devices")
        compose.onNodeWithText("Buds").assertExists()
        compose.onNodeWithText("Bluetooth device").assertDoesNotExist()
    }

    @Test
    fun searchAgainWaitsForTheRunningSearch() {
        render(PairingState(searching = true))
        press("Search again")
        assertEquals(emptyList<String>(), calls)
        state = PairingState()
        compose.waitForIdle()
        compose.onNodeWithText("No controllers found").assertExists()
        press("Search again")
        assertEquals(listOf("search"), calls)
    }

    @Test
    fun aNewControllerThatDoesNotConnectCanFinishInAndroidPairing() {
        render(attempt(PairPhase.WAITING))
        press("Open Android pairing")
        assertEquals(listOf("android pairing"), calls)
    }

    @Test
    fun aKnownControllerThatDoesNotConnectIsForgottenInAndroidSettings() {
        render(attempt(PairPhase.WAITING, pad.copy(known = true)))
        compose.onNodeWithText("Open Android pairing").assertDoesNotExist()
        press("Open Android settings")
        assertEquals(listOf("android settings"), calls)
    }

    @Test
    fun connectingHandsFocusToDone() {
        render(attempt(PairPhase.CONNECTING))
        compose.onNodeWithText("Back to search").assertIsFocused()
        state = attempt(PairPhase.CONNECTED)
        compose.waitForIdle()
        compose.onNodeWithText("Done").assertIsFocused()
        press("Done")
        assertEquals(listOf("close"), calls)
    }

    @Test
    fun aFailedAttemptCanBeRetried() {
        render(attempt(PairPhase.FAILED))
        press("Try again")
        assertEquals(listOf("pair A"), calls)
    }

    @Test
    fun reclaimingStillLetsAnUnknownControllerBePicked() {
        render(PairingState(devices = listOf(pad), searching = true), PairingMode.RECLAIM)
        compose.onNodeWithText("Use a controller here").assertExists()
        press(pad.name)
        assertEquals(listOf("pair A"), calls)
    }

    @Test
    fun bluetoothOffPointsToAndroidSettings() {
        render(PairingState(bluetoothOn = false))
        press("Open Android settings")
        assertEquals(listOf("android settings"), calls)
    }
}
