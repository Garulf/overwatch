package com.garulf.overwatch.stream

private const val MICROSOFT = 0x045e

/** Xbox One S, Elite Series 2 and Series pads, by the product ids they use over Bluetooth. */
private val BLUETOOTH_PADS = setOf(0x02e0, 0x02fd, 0x0b05, 0x0b13, 0x0b20, 0x0b22)

private const val REPORT_ID = 3
private const val BOTH_MOTORS = 3
private const val FULL_STRENGTH = 100
private const val PULSE_10MS = 255

/** 24 pulses of 2.55 s, so a pad that never hears another change stops after about a minute. */
private const val EXTRA_PULSES = 23

internal fun isBluetoothXboxPad(vendorId: Int, productId: Int) = vendorId == MICROSOFT && productId in BLUETOOTH_PADS

/** The rumble report Linux's hid-microsoft driver sends, as the hex text Android's Bluetooth service takes. */
internal fun xboxRumbleReport(level: RumbleLevel): String {
    val bytes = listOf(REPORT_ID, BOTH_MOTORS, 0, 0, strength(level.low), strength(level.high), PULSE_10MS, 0, EXTRA_PULSES)
    return bytes.joinToString("") { "%02x".format(it) }
}

private fun strength(amplitude: Int) = (amplitude * FULL_STRENGTH + 254) / 255
