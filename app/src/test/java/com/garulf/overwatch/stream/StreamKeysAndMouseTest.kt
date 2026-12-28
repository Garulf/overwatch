package com.garulf.overwatch.stream

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    private data class Key(val code: Int, val down: Boolean)

    private data class Button(val number: Int, val down: Boolean)

    private val keys = mutableListOf<Key>()
    private val buttons = mutableListOf<Button>()
    private val padStates = mutableListOf<PadState>()
    private val sink = object : StreamSink {
        override fun controllerArrived(slot: Int, mask: Int, vendorId: Int, productId: Int, buttons: Int, rumble: Boolean) = Unit

        override fun controller(slot: Int, mask: Int, state: PadState) {
            padStates += state
        }

        override fun key(keyCode: Int, deviceId: Int, down: Boolean, modifiers: Int): Boolean {
            if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) return false
            keys += Key(keyCode, down)
            return true
        }

        override fun mouseMove(dx: Int, dy: Int) = Unit

        override fun mouseButton(button: Int, down: Boolean) {
            buttons += Button(button, down)
        }

        override fun scroll(amount: Int) = Unit
    }
    private val input = StreamInput(sink, onMenuHold = {}, onLeave = {})
    private val keyboard = device(id = 31) {
        setSources(InputDevice.SOURCE_KEYBOARD).setKeyboardType(InputDevice.KEYBOARD_TYPE_ALPHABETIC)
    }
    private val mouse = device(id = 21) { setSources(InputDevice.SOURCE_MOUSE) }

    @Test
    fun keysThePcDoesNotKnowAreLeftToTheTv() {
        assertFalse(keyboardKey(KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.ACTION_DOWN))
        assertTrue(keyboardKey(KeyEvent.KEYCODE_W, KeyEvent.ACTION_DOWN))
        assertEquals(listOf(Key(KeyEvent.KEYCODE_W, true)), keys)
    }

    @Test
    fun openingTheMenuReleasesHeldKeys() {
        keyboardKey(KeyEvent.KEYCODE_W, KeyEvent.ACTION_DOWN)
        keyboardKey(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.ACTION_DOWN)
        keyboardKey(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.ACTION_UP)
        keys.clear()
        repeat(2) { input.releaseAll() }
        assertEquals(listOf(Key(KeyEvent.KEYCODE_W, false)), keys)
    }

    @Test
    fun aKeyboardThatGoesAwayReleasesItsKeys() {
        keyboardKey(KeyEvent.KEYCODE_W, KeyEvent.ACTION_DOWN)
        keys.clear()
        input.deviceRemoved(mouse.id)
        assertEquals(emptyList<Key>(), keys)
        input.deviceRemoved(keyboard.id)
        assertEquals(listOf(Key(KeyEvent.KEYCODE_W, false)), keys)
    }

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

    @Test
    fun everyMouseButtonHasItsOwnNumber() {
        listOf(
            MotionEvent.BUTTON_PRIMARY, MotionEvent.BUTTON_TERTIARY, MotionEvent.BUTTON_SECONDARY,
            MotionEvent.BUTTON_BACK, MotionEvent.BUTTON_FORWARD,
        ).forEach(::mouseButtons)
        val expected = listOf(
            Button(1, true), Button(1, false), Button(2, true), Button(2, false), Button(3, true),
            Button(3, false), Button(4, true), Button(4, false), Button(5, true),
        )
        assertEquals(expected, buttons)
    }

    @Test
    fun mouseButtonsAreSentOnlyWhenTheyChange() {
        val both = MotionEvent.BUTTON_PRIMARY or MotionEvent.BUTTON_SECONDARY
        repeat(3) { mouseButtons(both) }
        assertEquals(listOf(Button(1, true), Button(3, true)), buttons)
        buttons.clear()
        repeat(2) { input.releaseAll() }
        assertEquals(listOf(Button(1, false), Button(3, false)), buttons)
    }

    private fun keyboardKey(keyCode: Int, action: Int) = key(keyboard, keyCode, action, InputDevice.SOURCE_KEYBOARD)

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
