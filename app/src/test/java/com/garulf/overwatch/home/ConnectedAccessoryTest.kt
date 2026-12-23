package com.garulf.overwatch.home

import android.bluetooth.BluetoothClass.Device
import android.view.InputDevice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConnectedAccessoryTest {
    private val onn = PhysicalInput(4, "Onn-Remote Keyboard", AccessoryKind.REMOTE, null)
    private val spare = PhysicalInput(5, "TV Remote", AccessoryKind.REMOTE, 72)
    private val pad = PhysicalInput(7, "Gamepad", AccessoryKind.CONTROLLER, 23)
    private val remote = AccessoryInfo("A", "Onn-Remote", null, AccessoryKind.REMOTE, true, true)
    private val other = AccessoryInfo("B", "TV Remote", "Spare", AccessoryKind.REMOTE, true, true)
    private val headphones = AccessoryInfo("C", "Buds", null, AccessoryKind.HEADPHONES, true, false)

    @Test
    fun lastPhysicalRemoteWinsUntilItDisconnects() {
        val inputs = listOf(pad, onn, spare)
        assertNull(inputs.activeRemote(null))
        assertEquals(spare, inputs.activeRemote(5))
        assertEquals(onn, inputs.activeRemote(4))
        assertEquals(onn, listOf(pad, onn).activeRemote(5))
        assertNull(listOf(pad).activeRemote(7))
    }

    @Test
    fun matchedRemoteUsesItsOwnLevelAndNativeInputTakesPriority() {
        val matches = matchAccessories(listOf(onn, spare), listOf(other, remote))
        val levels = mapOf("A" to 81, "B" to 77)
        val devices = matches.displayDevices(5, levels)
        assertEquals(listOf("Onn-Remote", "Spare"), devices.map { it.name })
        assertEquals(listOf(81, 72), devices.map { it.batteryPercent })
        assertEquals(listOf(false, true), devices.map { it.active })
        assertEquals(listOf(true, false), matches.displayDevices(4, levels).map { it.active })
    }

    @Test
    fun sameNameDevicesAreDistinctWithoutAssigningTheWrongRemote() {
        val duplicate = remote.copy(address = "D")
        val matches = matchAccessories(listOf(onn), listOf(duplicate, remote))
        assertTrue(matches.all { it.input == null })
        val devices = matches.displayDevices(4, mapOf("A" to 34, "D" to 15))
        assertEquals(listOf("Onn-Remote 1", "Onn-Remote 2"), devices.map { it.name })
        assertEquals(listOf(34, 15), devices.map { it.batteryPercent })
        assertFalse(devices.any { it.active })
        assertNull(matchAccessories(listOf(onn, onn.copy(id = 8)), listOf(remote)).single().input)
    }

    @Test
    fun aSecondPairedRemoteDoesNotHideTheConnectedOne() {
        val offline = remote.copy(address = "D", connected = false)
        val matches = matchAccessories(listOf(onn), listOf(offline, remote))
        assertEquals(AccessoryMatch(remote, onn), matches.single())
        assertTrue(matchAccessories(listOf(onn), listOf(offline, offline.copy(address = "E"))).isEmpty())
    }

    @Test
    fun includesClassicInputOnlyWhileAttachedAndDeduplicatesAudioProfiles() {
        val classic = AccessoryInfo("D", "Gamepad", null, AccessoryKind.OTHER, false, false)
        val devices = matchAccessories(listOf(pad), listOf(classic, headphones, headphones, other.copy(connected = false)))
            .displayDevices(null, emptyMap())
        assertEquals(listOf(AccessoryKind.CONTROLLER, AccessoryKind.HEADPHONES), devices.map { it.kind })
        assertEquals(listOf(23, null), devices.map { it.batteryPercent })
        assertTrue(matchAccessories(emptyList(), listOf(classic)).isEmpty())
        assertTrue(matchAccessories(listOf(pad), listOf(classic.copy(inferFromInput = false))).isEmpty())
        assertTrue(matchAccessories(listOf(pad), emptyList()).isEmpty())
    }

    @Test
    fun usesDeviceTypeForAudioAndKeyboardIcons() {
        assertEquals(AccessoryKind.SPEAKER, accessoryKind(Device.AUDIO_VIDEO_LOUDSPEAKER, "Stereo", true))
        assertEquals(AccessoryKind.HEADPHONES, accessoryKind(null, "Earbuds", true))
        assertEquals(AccessoryKind.MOUSE, accessoryKind(Device.PERIPHERAL_POINTING, "Mouse", false))
        assertEquals(AccessoryKind.OTHER, accessoryKind(null, "Unknown", false))
        assertEquals(AccessoryKind.CONTROLLER, accessoryKind(0x0508, "8BitDo SN30 Pro", false))
        assertEquals(AccessoryKind.KEYBOARD, inputKind("Keys", InputDevice.SOURCE_KEYBOARD, InputDevice.KEYBOARD_TYPE_ALPHABETIC))
        assertEquals(AccessoryKind.CONTROLLER, inputKind("Pad", InputDevice.SOURCE_GAMEPAD or InputDevice.SOURCE_DPAD, 0))
    }
}
