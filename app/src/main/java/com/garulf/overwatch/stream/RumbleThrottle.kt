package com.garulf.overwatch.stream

/** Motor strengths as vibrator amplitudes, 0 for off or 1 to 255. */
data class RumbleLevel(val low: Int, val high: Int) {
    val off get() = low == 0 && high == 0

    companion object {
        val OFF = RumbleLevel(0, 0)

        fun of(lowMotor: Short, highMotor: Short) = RumbleLevel(amplitude(lowMotor), amplitude(highMotor))

        private fun amplitude(motor: Short): Int {
            val strength = motor.toInt() and 0xFFFF
            return if (strength == 0) 0 else (strength shr 8).coerceIn(1, 255)
        }
    }
}

sealed interface RumbleStep {
    data class Apply(val level: RumbleLevel) : RumbleStep

    /** Call [RumbleThrottle.release] after [delayMs]. */
    data class Wait(val delayMs: Long) : RumbleStep

    data object Ignore : RumbleStep
}

/**
 * Limits how often a controller's vibrator changes. On Android 14 every vibrate or cancel on an
 * input device races the system's input thread and can crash the whole TV, so fewer calls means
 * fewer chances to hit it.
 */
class RumbleThrottle(private val minIntervalMs: Long) {
    private class Motor(var applied: RumbleLevel = RumbleLevel.OFF, var appliedAt: Long? = null, var waiting: RumbleLevel? = null)

    private val motors = HashMap<Int, Motor>()

    fun request(slot: Int, level: RumbleLevel, nowMs: Long): RumbleStep {
        val motor = motors.getOrPut(slot) { Motor() }
        if (level == motor.applied) {
            motor.waiting = null
            return RumbleStep.Ignore
        }
        val waitMs = motor.appliedAt?.let { it + minIntervalMs - nowMs } ?: 0L
        if (waitMs <= 0) {
            motor.settle(level, nowMs)
            return RumbleStep.Apply(level)
        }
        val alreadyWaiting = motor.waiting != null
        motor.waiting = level
        return if (alreadyWaiting) RumbleStep.Ignore else RumbleStep.Wait(waitMs)
    }

    fun release(slot: Int, nowMs: Long): RumbleLevel? {
        val motor = motors[slot] ?: return null
        val level = motor.waiting ?: return null
        motor.settle(level, nowMs)
        return level
    }

    /** Forgets every motor. Returns the slots that still vibrate, which have to be turned off now. */
    fun stopAll(): List<Int> {
        val vibrating = motors.filterValues { !it.applied.off }.keys.toList()
        motors.clear()
        return vibrating
    }

    private fun Motor.settle(level: RumbleLevel, nowMs: Long) {
        applied = level
        appliedAt = nowMs
        waiting = null
    }
}
