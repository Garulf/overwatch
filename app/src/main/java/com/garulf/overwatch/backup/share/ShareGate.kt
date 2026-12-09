package com.garulf.overwatch.backup.share

import java.security.MessageDigest
import kotlin.random.Random

fun newShareCode(random: Random): String = random.nextInt(1_000_000).toString().padStart(6, '0')

enum class GateResult { OK, WRONG, LOCKED }

class ShareGate(private val code: String, private val maxWrong: Int = 5) {
    private var wrong = 0

    @Synchronized
    fun check(attempt: String): GateResult {
        if (wrong >= maxWrong) return GateResult.LOCKED
        val matches = MessageDigest.isEqual(attempt.toByteArray(), code.toByteArray())
        if (matches) return GateResult.OK
        wrong++
        return GateResult.WRONG
    }
}
