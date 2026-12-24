package com.garulf.overwatch.stream

import android.os.CombinedVibration
import android.os.SystemClock
import android.os.VibrationEffect
import android.view.InputDevice

private const val RUMBLE_MS = 60_000L
private const val RUMBLE_INTERVAL_MS = 100L

/**
 * Passes on what the PC wants controllers to feel, no faster than [RumbleThrottle] allows. [direct] skips Android's
 * input service and returns false for controllers it can't reach. Those go through [vibrate] when [RumbleTiming] says so.
 */
internal class ControllerRumble(
    private val vibrate: (slot: Int, level: RumbleLevel) -> Unit,
    private val after: (delayMs: Long, block: () -> Unit) -> Unit,
    private val now: () -> Long = SystemClock::uptimeMillis,
    private val direct: (slot: Int, level: RumbleLevel, onFailed: () -> Unit) -> Boolean = { _, _, _ -> false },
) {
    private val throttle = RumbleThrottle(RUMBLE_INTERVAL_MS)
    private val timing = RumbleTiming(vibrate, after, now)

    var enabled = true

    fun request(slot: Int, level: RumbleLevel) {
        if (!enabled) return
        when (val step = throttle.request(slot, level, now())) {
            is RumbleStep.Apply -> send(slot, step.level, timing::submit)
            is RumbleStep.Wait -> after(step.delayMs) { release(slot) }
            RumbleStep.Ignore -> Unit
        }
    }

    fun inputArrived(eventTimeMs: Long) = timing.inputArrived(eventTimeMs)

    fun stop() = (throttle.stopAll() + timing.clear()).distinct().forEach { send(it, RumbleLevel.OFF, vibrate) }

    private fun release(slot: Int) {
        throttle.release(slot, now())?.let { send(slot, it, timing::submit) }
    }

    private fun send(slot: Int, level: RumbleLevel, throughAndroid: (Int, RumbleLevel) -> Unit) {
        if (!direct(slot, level) { throughAndroid(slot, level) }) throughAndroid(slot, level)
    }
}

internal fun InputDevice.vibrate(level: RumbleLevel) {
    val vibrators = vibratorManager
    if (level.off) {
        vibrators.cancel()
        return
    }
    val ids = vibrators.vibratorIds
    if (ids.isEmpty()) return
    val combined = if (ids.size >= 2) {
        CombinedVibration.startParallel().apply {
            if (level.low > 0) addVibrator(ids[0], oneShot(level.low))
            if (level.high > 0) addVibrator(ids[1], oneShot(level.high))
        }.combine()
    } else {
        CombinedVibration.createParallel(oneShot(maxOf(level.low, level.high)))
    }
    vibrators.vibrate(combined)
}

private fun oneShot(amplitude: Int) = VibrationEffect.createOneShot(RUMBLE_MS, amplitude)
