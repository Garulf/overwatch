package com.garulf.overwatch.stream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XboxRumbleTest {
    @Test
    fun `the strong motor comes first and full strength is 100`() {
        assertEquals("030300006400ff0017", xboxRumbleReport(RumbleLevel(low = 255, high = 0)))
        assertEquals("030300000064ff0017", xboxRumbleReport(RumbleLevel(low = 0, high = 255)))
    }

    @Test
    fun `the faintest rumble is not rounded away`() {
        assertEquals("030300000101ff0017", xboxRumbleReport(RumbleLevel(1, 1)))
    }

    @Test
    fun `off stops both motors`() {
        assertEquals("030300000000ff0017", xboxRumbleReport(RumbleLevel.OFF))
    }

    @Test
    fun `only Xbox pads on Bluetooth are recognized`() {
        assertTrue(isBluetoothXboxPad(0x045e, 0x0b13))
        assertFalse("wired", isBluetoothXboxPad(0x045e, 0x0b12))
        assertFalse("DualSense", isBluetoothXboxPad(0x054c, 0x0ce6))
    }
}
