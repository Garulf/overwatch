package com.garulf.overwatch.home

import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RemoteStatusTest {
    private val dpad = InputDevice.SOURCE_KEYBOARD or InputDevice.SOURCE_DPAD
    private val buttons = InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC

    @Test
    fun recognizesOnnRemoteEvenWithJoystickSource() {
        assertTrue(isTvRemote("Onn-Remote Keyboard", dpad or InputDevice.SOURCE_JOYSTICK, buttons))
        assertTrue(isTvRemote("TV Remote", dpad, buttons))
    }

    @Test
    fun virtualRemotesDoNotMaskDisconnections() {
        assertFalse(isTvRemote("virtual-remote", dpad or InputDevice.SOURCE_GAMEPAD, buttons))
        assertFalse(isTvRemote("Virtual Remote", dpad, buttons))
    }

    @Test
    fun keyboardGamepadAndVolumeKeysAreNotRemotes() {
        assertFalse(isTvRemote("Keyboard", dpad, InputDevice.KEYBOARD_TYPE_ALPHABETIC))
        assertFalse(isTvRemote("Controller", dpad or InputDevice.SOURCE_GAMEPAD, buttons))
        assertFalse(isTvRemote("Controller", dpad or InputDevice.SOURCE_JOYSTICK, buttons))
        assertFalse(isTvRemote("gpio-keys", InputDevice.SOURCE_KEYBOARD, buttons))
    }

    @Test
    fun gaugeOnlyUsesReportedBatteryLevels() {
        assertNull(batteryPercent(Float.NaN))
        assertNull(batteryPercent(-1f))
        assertNull(batteryPercent(2f))
        assertEquals(0, batteryPercent(0f))
        assertEquals(74, batteryPercent(0.737f))
        assertEquals(100, batteryPercent(1f))
    }
}
