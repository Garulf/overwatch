package com.garulf.overwatch.stream

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.InputDeviceBuilder

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamKeysAndMouseTest {
    private data class Button(val number: Int, val down: Boolean)

    private val buttons = mutableListOf<Button>()
    private val padStates = mutableListOf<PadState>()
    private val sink = object : StreamSink {
        override fun controllerArrived(slot: Int, mask: Int, vendorId: Int, productId: Int, buttons: Int, rumble: Boolean) = Unit

        override fun controller(slot: Int, mask: Int, state: PadState) {
            padStates += state
        }

        override fun key(keyCode: Int, deviceId: Int, down: Boolean, modifiers: Int) = Unit

        override fun mouseMove(dx: Int, dy: Int) = Unit

        override fun mouseButton(button: Int, down: Boolean) {
            buttons += Button(button, down)
        }

        override fun scroll(amount: Int) = Unit
    }
    private val input = StreamInput(sink) {}
    private val mouse = device(id = 21) { setSources(InputDevice.SOURCE_MOUSE) }

    @Test
    fun theSideButtonsOfAMouseArePressedOnce() {
        listOf(InputDevice.SOURCE_MOUSE, InputDevice.SOURCE_MOUSE_RELATIVE).forEach { source ->
            listOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_FORWARD).forEach { keyCode ->
                assertTrue(key(mouse, keyCode, KeyEvent.ACTION_DOWN, source))
                assertTrue(key(mouse, keyCode, KeyEvent.ACTION_UP, source))
            }
        }
        assertEquals(emptyList<PadState>(), padStates)
        mouseButtons(MotionEvent.BUTTON_BACK)
        mouseButtons(0)
        assertEquals(listOf(Button(4, true), Button(4, false)), buttons)
    }

    private fun key(device: InputDevice, keyCode: Int, action: Int, source: Int): Boolean {
        val event = KeyEvent(0, 0, action, keyCode, 0, 0, device.id, 0, 0, source)
        shadowOf(event).setDevice(device)
        return input.onKey(event)
    }

    private fun mouseButtons(state: Int) {
        val pointer = arrayOf(MotionEvent.PointerProperties().apply { id = 0 })
        val coords = arrayOf(MotionEvent.PointerCoords())
        input.onMotion(
            MotionEvent.obtain(
                0, 0, MotionEvent.ACTION_MOVE, 1, pointer, coords, 0, state, 1f, 1f, mouse.id, 0, InputDevice.SOURCE_MOUSE_RELATIVE, 0,
            ),
        )
    }

    private fun device(id: Int, describe: InputDeviceBuilder.() -> Unit): InputDevice {
        val inputs = ApplicationProvider.getApplicationContext<Context>().getSystemService(InputManager::class.java)
        val device = InputDeviceBuilder.newBuilder().setId(id).apply(describe).build()
        shadowOf(inputs).addInputDevice(device)
        return device
    }
}
