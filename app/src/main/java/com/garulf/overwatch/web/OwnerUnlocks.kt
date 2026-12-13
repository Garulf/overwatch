package com.garulf.overwatch.web

import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import java.util.concurrent.ConcurrentHashMap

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

    suspend fun isUnlocked(phoneId: String): Boolean {
        if (!ownerHasPin()) return true
        val now = clock()
        val kept = lastActivity.computeIfPresent(phoneId) { _, last -> if (now - last <= idleMs) now else null }
        return kept != null
    }

    fun lockAll() {
        lastActivity.clear()
    }

    fun lock(phoneId: String) {
        lastActivity.remove(phoneId)
    }
}
