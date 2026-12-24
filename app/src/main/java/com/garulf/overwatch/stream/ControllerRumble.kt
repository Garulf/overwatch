package com.garulf.overwatch.stream

import android.os.CombinedVibration
import android.os.SystemClock
import android.os.VibrationEffect
import android.view.InputDevice

private const val RUMBLE_MS = 60_000L
private const val RUMBLE_INTERVAL_MS = 100L

/** Passes on what the PC wants controllers to feel, no faster than [RumbleThrottle] allows and when [RumbleTiming] says so. */
internal class ControllerRumble(
    private val vibrate: (slot: Int, level: RumbleLevel) -> Unit,
    private val after: (delayMs: Long, block: () -> Unit) -> Unit,
    private val now: () -> Long = SystemClock::uptimeMillis,
) {
    private val throttle = RumbleThrottle(RUMBLE_INTERVAL_MS)
    private val timing = RumbleTiming(vibrate, after, now)

    var enabled = true

    fun request(slot: Int, level: RumbleLevel) {
        if (!enabled) return
        when (val step = throttle.request(slot, level, now())) {
            is RumbleStep.Apply -> timing.submit(slot, step.level)
            is RumbleStep.Wait -> after(step.delayMs) { release(slot) }
            RumbleStep.Ignore -> Unit
        }
    }

    fun inputArrived(eventTimeMs: Long) = timing.inputArrived(eventTimeMs)

    fun stop() = (throttle.stopAll() + timing.clear()).distinct().forEach { vibrate(it, RumbleLevel.OFF) }

    private fun release(slot: Int) {
        throttle.release(slot, now())?.let { timing.submit(slot, it) }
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
