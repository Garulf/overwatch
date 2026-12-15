package com.garulf.overwatch.profile

import android.util.Log
import com.garulf.overwatch.BuildConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface PinCheck {
    data object Ok : PinCheck
    data object Wrong : PinCheck
    data class Locked(val untilMs: Long) : PinCheck
}

private const val LOCK_AFTER_FAILURES = 5
private const val FIRST_LOCK_MS = 30_000L
private const val MAX_LOCK_MS = 900_000L
private const val MAX_DOUBLINGS = 5

fun lockoutMs(failures: Int): Long {
    if (failures < LOCK_AFTER_FAILURES) return 0
    val doublings = (failures - LOCK_AFTER_FAILURES).coerceAtMost(MAX_DOUBLINGS)
    return minOf(FIRST_LOCK_MS shl doublings, MAX_LOCK_MS)
}

const val WRONG_PIN_MESSAGE = "Wrong PIN."

fun lockMessage(untilMs: Long, nowMs: Long): String {
    val remainingMs = (untilMs - nowMs).coerceAtLeast(0)
    val wait = if (remainingMs < 60_000) "${ceilDiv(remainingMs, 1_000)} s" else "${ceilDiv(remainingMs, 60_000)} min"
    return "Too many tries. Try again in $wait."
}

private const val LOCK_TICK_MS = 1_000L

suspend fun countDownLock(untilMs: Long, clock: () -> Long, onTick: (message: String?) -> Boolean) {
    while (true) {
        delay(minOf(LOCK_TICK_MS, (untilMs - clock()).coerceAtLeast(1)))
        val left = untilMs - clock()
        val keepGoing = onTick(if (left > 0) lockMessage(untilMs, clock()) else null)
        if (!keepGoing || left <= 0) return
    }
}

private fun ceilDiv(value: Long, unit: Long) = (value + unit - 1) / unit

fun interface PinChecker {
    suspend fun check(profile: ProfileId, pin: String): PinCheck
}

class PinGate(
    private val hasher: PinHasher,
    private val session: ProfileSession,
    private val pinHashOf: suspend (ProfileId) -> String?,
    private val savePinHash: suspend (ProfileId, String) -> Unit,
    private val clock: () -> Long,
    private val compute: CoroutineDispatcher,
    private val rehash: (suspend (ProfileId, String, String) -> Unit)? = null,
) : PinChecker {
    private val lock = Mutex()

    override suspend fun check(profile: ProfileId, pin: String): PinCheck = lock.withLock { checkLocked(profile, pin) }

    private suspend fun checkLocked(profile: ProfileId, pin: String): PinCheck {
        val failures = session.failures(profile) ?: PinFailures(count = 0, lockedUntil = 0)
        val now = clock()
        val lockEnd = minOf(failures.lockedUntil, now + lockoutMs(failures.count))
        if (now < lockEnd) return PinCheck.Locked(lockEnd)

        val stored = pinHashOf(profile) ?: return PinCheck.Ok
        if (withContext(compute) { timedVerify(pin, stored) }) {
            session.setFailures(profile, null)
            if (hasher.needsRehash(stored)) {
                val hash = withContext(compute) { hasher.hash(pin) }
                if (rehash == null) savePinHash(profile, hash) else rehash.invoke(profile, stored, hash)
            }
            return PinCheck.Ok
        }
        return recordFailure(profile, failures.count + 1)
    }

    private fun timedVerify(pin: String, stored: String): Boolean {
        val start = System.nanoTime()
        val matches = hasher.verify(pin, stored)
        if (BuildConfig.DEBUG) Log.d("PinGate", "PIN check took ${(System.nanoTime() - start) / 1_000_000} ms")
        return matches
    }

    private suspend fun recordFailure(profile: ProfileId, count: Int): PinCheck {
        val lockMs = lockoutMs(count)
        val lockedUntil = clock() + lockMs
        session.setFailures(profile, PinFailures(count, lockedUntil))
        return if (lockMs > 0) PinCheck.Locked(lockedUntil) else PinCheck.Wrong
    }
}
