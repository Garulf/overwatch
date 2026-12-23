package com.garulf.overwatch.stream

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.InputDeviceBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamControllersTest {
    private data class Sent(val slot: Int, val mask: Int, val buttons: Int)

    private val sent = mutableListOf<Sent>()
    private val arrived = mutableListOf<Pair<Int, Int>>()
    private val menuHolds = mutableListOf<Boolean>()
    private val sink = object : StreamSink {
        override fun controllerArrived(slot: Int, mask: Int, vendorId: Int, productId: Int, buttons: Int, rumble: Boolean) {
            arrived += slot to vendorId
        }

        override fun controller(slot: Int, mask: Int, state: PadState) {
            sent += Sent(slot, mask, state.allButtons)
        }

        override fun key(keyCode: Int, deviceId: Int, down: Boolean, modifiers: Int) = true

        override fun mouseMove(dx: Int, dy: Int) = Unit

        override fun mouseButton(button: Int, down: Boolean) = Unit

        override fun scroll(amount: Int) = Unit
    }
    private val input = StreamInput(sink) { menuHolds += it }.apply { rumble = false }

    @Test
    fun aControllerThatComesBackKeepsItsPlayerNumber() {
        press(pad(id = 11), KeyEvent.KEYCODE_BUTTON_A)
        input.deviceRemoved(11)
        assertEquals(Sent(slot = 0, mask = 0, buttons = 0), sent.last())
        press(pad(id = 12), KeyEvent.KEYCODE_BUTTON_A)
        assertEquals(Sent(slot = 0, mask = 1, buttons = A_FLAG), sent.last())
    }

    @Test
    fun theOtherPlayerIsLeftAlone() {
        press(pad(id = 11), KeyEvent.KEYCODE_BUTTON_A)
        press(pad(id = 12), KeyEvent.KEYCODE_BUTTON_B)
        input.deviceRemoved(11)
        assertEquals(Sent(slot = 0, mask = 2, buttons = 0), sent.last())
        press(pad(id = 13), KeyEvent.KEYCODE_BUTTON_X)
        assertEquals(Sent(slot = 0, mask = 3, buttons = X_FLAG), sent.last())
        assertEquals(12, input.deviceForSlot(1))
    }

    @Test
    fun losingAControllerDuringTheMenuComboCancelsTheHold() {
        val pad = pad(id = 11)
        press(pad, KeyEvent.KEYCODE_BUTTON_START)
        press(pad, KeyEvent.KEYCODE_BUTTON_SELECT)
        input.deviceRemoved(11)
        assertEquals(listOf(true, false), menuHolds)
    }

    @Test
    fun aDeviceThatNeverPlayedIsIgnored() {
        input.deviceRemoved(99)
        assertEquals(emptyList<Sent>(), sent)
    }

    @Test
    fun aNewConnectionHearsAboutEveryControllerAndWhatItHolds() {
        press(pad(id = 11), KeyEvent.KEYCODE_BUTTON_A)
        press(pad(id = 12), KeyEvent.KEYCODE_BUTTON_B)
        input.releaseAll()
        sent.clear()
        arrived.clear()
        input.announceControllers()
        assertEquals(listOf(0 to VENDOR, 1 to VENDOR), arrived)
        assertEquals(listOf(Sent(0, 3, 0), Sent(1, 3, 0)), sent)
    }

    @Test
    fun backOnAControllerIsItsSelectButton() {
        press(pad(id = 11), KeyEvent.KEYCODE_BACK)
        assertEquals(Sent(slot = 0, mask = 1, buttons = BACK_FLAG), sent.last())
    }

    private fun press(pad: InputDevice, keyCode: Int) {
        val event = KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keyCode, 0, 0, pad.id, 0)
        shadowOf(event).setDevice(pad)
        input.onKey(event)
    }

    private fun pad(id: Int): InputDevice {
        val inputs = ApplicationProvider.getApplicationContext<Context>().getSystemService(InputManager::class.java)
        val pad = InputDeviceBuilder.newBuilder().setId(id).setVendorId(VENDOR).setSources(InputDevice.SOURCE_GAMEPAD).build()
        shadowOf(inputs).addInputDevice(pad)
        return pad
    }

    private companion object {
        const val VENDOR = 0x045e
    }
}
