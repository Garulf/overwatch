package com.garulf.overwatch.stream

import android.app.Application
import android.view.InputDevice
import android.view.KeyEvent
import com.limelight.binding.input.KeyboardTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowInputDevice

private const val VIRTUAL_KEYBOARD = -1
private const val AZERTY_KEYBOARD = 7

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, shadows = [AzertyInputDevice::class])
class KeyboardTranslatorTest {
    @Before
    fun reset() {
        AzertyInputDevice.layoutReads = 0
        AzertyInputDevice.requestedDevices.clear()
    }

    private fun windowsKey(letter: Char) = (0x8000 or letter.code).toShort()

    @Test
    fun layoutsAreNotReadUntilAKeyNeedsThem() {
        val keyboard = KeyboardTranslator()
        keyboard.onInputDeviceAdded(AZERTY_KEYBOARD)
        keyboard.onInputDeviceChanged(AZERTY_KEYBOARD)
        assertEquals(0, AzertyInputDevice.layoutReads)
    }

    @Test
    fun theVirtualKeyboardIsIgnored() {
        val keyboard = KeyboardTranslator()
        keyboard.onInputDeviceAdded(VIRTUAL_KEYBOARD)
        keyboard.onInputDeviceChanged(VIRTUAL_KEYBOARD)
        assertFalse(VIRTUAL_KEYBOARD in AzertyInputDevice.requestedDevices)
        assertEquals(windowsKey('A'), keyboard.translate(KeyEvent.KEYCODE_A, VIRTUAL_KEYBOARD))
        assertFalse(keyboard.hasNormalizedMapping(KeyEvent.KEYCODE_A, VIRTUAL_KEYBOARD))
    }

    @Test
    fun keysAreTranslatedByTheirPlaceOnAQwertyKeyboard() {
        val keyboard = KeyboardTranslator()
        assertEquals(windowsKey('Q'), keyboard.translate(KeyEvent.KEYCODE_A, AZERTY_KEYBOARD))
        assertEquals(windowsKey('A'), keyboard.translate(KeyEvent.KEYCODE_Q, AZERTY_KEYBOARD))
        assertTrue(keyboard.hasNormalizedMapping(KeyEvent.KEYCODE_A, AZERTY_KEYBOARD))
        assertFalse(keyboard.hasNormalizedMapping(KeyEvent.KEYCODE_F1, AZERTY_KEYBOARD))
    }

    @Test
    fun aLayoutIsReadOnceUntilTheKeyboardChanges() {
        val keyboard = KeyboardTranslator()
        keyboard.translate(KeyEvent.KEYCODE_A, AZERTY_KEYBOARD)
        val firstRead = AzertyInputDevice.layoutReads
        keyboard.translate(KeyEvent.KEYCODE_Q, AZERTY_KEYBOARD)
        assertEquals(firstRead, AzertyInputDevice.layoutReads)
        keyboard.onInputDeviceChanged(AZERTY_KEYBOARD)
        keyboard.translate(KeyEvent.KEYCODE_A, AZERTY_KEYBOARD)
        assertEquals(2 * firstRead, AzertyInputDevice.layoutReads)
    }

    @Test
    fun aRemovedKeyboardIsNoLongerNormalized() {
        val keyboard = KeyboardTranslator()
        keyboard.onInputDeviceRemoved(AZERTY_KEYBOARD)
        assertFalse(keyboard.hasNormalizedMapping(KeyEvent.KEYCODE_A, AZERTY_KEYBOARD))
    }
}

@Implements(InputDevice::class)
class AzertyInputDevice : ShadowInputDevice() {
    @Implementation
    fun getKeyboardType(): Int = InputDevice.KEYBOARD_TYPE_ALPHABETIC

    @Implementation
    fun getKeyCodeForKeyLocation(locationKeyCode: Int): Int {
        layoutReads++
        return when (locationKeyCode) {
            KeyEvent.KEYCODE_A -> KeyEvent.KEYCODE_Q
            KeyEvent.KEYCODE_Q -> KeyEvent.KEYCODE_A
            else -> KeyEvent.KEYCODE_UNKNOWN
        }
    }

    companion object {
        var layoutReads = 0
        val requestedDevices = mutableListOf<Int>()

        @JvmStatic
        @Implementation
        fun getDeviceIds(): IntArray = intArrayOf(VIRTUAL_KEYBOARD, AZERTY_KEYBOARD)

        @JvmStatic
        @Implementation
        fun getDevice(id: Int): InputDevice {
            requestedDevices += id
            return makeInputDeviceNamed("Keyboard $id")
        }
    }
}
