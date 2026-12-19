package com.garulf.overwatch.web

import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

private const val TAG = "OwnerUnlocks"

internal class OwnerUnlocks(
    private val pins: PinChecker,
    private val ownerHasPin: suspend () -> Boolean,
    private val clock: () -> Long,
    private val idleMs: Long = 600_000,
) {
    private val lastActivity = ConcurrentHashMap<String, Long>()

    suspend fun unlock(phoneId: String, pin: String): PinCheck {
        val result = pins.check(OWNER_SEED.id, pin)
        if (result is PinCheck.Ok && ownerHasPin()) lastActivity[phoneId] = clock()
        return result
    }

    suspend fun isUnlocked(phoneId: String): Boolean = !ownerHasPin() || hasPinUnlock(phoneId)

    fun hasPinUnlock(phoneId: String): Boolean {
        val now = clock()
        val kept = lastActivity.computeIfPresent(phoneId) { _, last -> if (now - last <= idleMs) now else null }
        return kept != null
    }

    fun lockOn(changes: Flow<Unit>, scope: CoroutineScope): Job = scope.launch {
        changes
            .catch { Log.w(TAG, "Watching the owner PIN failed", it) }
            .collect { lockAll() }
    }

    fun lockAll() {
        lastActivity.clear()
    }

    fun lock(phoneId: String) {
        lastActivity.remove(phoneId)
    }
}
