package com.garulf.overwatch.profile

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

const val PIN_ITERATIONS = 100_000

private const val SCHEME = "pbkdf2-sha256"
private const val SALT_BYTES = 16
private const val HASH_BYTES = 32
private val ITERATION_RANGE = 10_000..1_000_000

fun isPin(text: String): Boolean = text.length == 4 && text.all { it in '0'..'9' }

fun isPinHash(text: String): Boolean = ParsedHash.parse(text) != null

private class ParsedHash(val iterations: Int, val salt: ByteArray, val hash: ByteArray) {
    companion object {
        fun parse(text: String): ParsedHash? {
            val parts = text.split('$')
            if (parts.size != 4 || parts[0] != SCHEME) return null
            val iterations = parts[1].toIntOrNull()?.takeIf { it in ITERATION_RANGE } ?: return null
            val salt = decode(parts[2])?.takeIf { it.size == SALT_BYTES } ?: return null
            val hash = decode(parts[3])?.takeIf { it.size == HASH_BYTES } ?: return null
            return ParsedHash(iterations, salt, hash)
        }

        private fun decode(text: String): ByteArray? =
            try {
                Base64.getDecoder().decode(text)
            } catch (_: IllegalArgumentException) {
                null
            }
    }
}

class PinHasher(
    private val random: SecureRandom = SecureRandom(),
    private val iterations: Int = PIN_ITERATIONS,
) {
    fun hash(pin: String): String {
        require(isPin(pin)) { "A PIN is exactly 4 digits." }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        return encode(iterations, salt, derive(pin, salt, iterations))
    }

    fun verify(pin: String, stored: String): Boolean {
        val parsed = ParsedHash.parse(stored) ?: return false
        return MessageDigest.isEqual(derive(pin, parsed.salt, parsed.iterations), parsed.hash)
    }

    fun needsRehash(stored: String): Boolean = ParsedHash.parse(stored)?.iterations != iterations

    private fun derive(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, HASH_BYTES * 8)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun encode(iterations: Int, salt: ByteArray, hash: ByteArray): String {
        val base64 = Base64.getEncoder().withoutPadding()
        return "$SCHEME\$$iterations\$${base64.encodeToString(salt)}\$${base64.encodeToString(hash)}"
    }
}
