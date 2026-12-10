package com.garulf.overwatch.gamestream

import java.security.MessageDigest
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

private const val BLOCK = 16
private const val AES_KEY_BYTES = 16
private const val DER_LONG_FORM = 0x80
private const val DER_LENGTH_MASK = 0x7F
private const val BYTE_MASK = 0xFF
private const val HEX_RADIX = 16
private const val NIBBLE_BITS = 4

private fun digest(sha256: Boolean) = MessageDigest.getInstance(if (sha256) "SHA-256" else "SHA-1")

fun pairingHash(sha256: Boolean, vararg parts: ByteArray): ByteArray =
    digest(sha256).also { md -> parts.forEach(md::update) }.digest()

fun aesKey(salt: ByteArray, pin: String, sha256: Boolean): ByteArray =
    pairingHash(sha256, salt, pin.toByteArray(Charsets.UTF_8)).copyOf(AES_KEY_BYTES)

private fun ecb(mode: Int, key: ByteArray, data: ByteArray): ByteArray =
    Cipher.getInstance("AES/ECB/NoPadding").run {
        init(mode, SecretKeySpec(key, "AES"))
        doFinal(data)
    }

fun aesEcbEncrypt(key: ByteArray, data: ByteArray): ByteArray {
    val padded = data.copyOf((data.size + BLOCK - 1) / BLOCK * BLOCK)
    return ecb(Cipher.ENCRYPT_MODE, key, padded)
}

fun aesEcbDecrypt(key: ByteArray, data: ByteArray): ByteArray = ecb(Cipher.DECRYPT_MODE, key, data)

fun signSha256(key: PrivateKey, data: ByteArray): ByteArray =
    Signature.getInstance("SHA256withRSA").run {
        initSign(key)
        update(data)
        sign()
    }

fun verifySha256(cert: X509Certificate, data: ByteArray, signature: ByteArray): Boolean =
    Signature.getInstance("SHA256withRSA").run {
        initVerify(cert.publicKey)
        update(data)
        verify(signature)
    }

fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it.toInt() and BYTE_MASK) }

fun String.hexToBytes(): ByteArray {
    require(length % 2 == 0) { "odd-length hex" }
    val digits = map { Character.digit(it, HEX_RADIX) }
    require(digits.none { it < 0 }) { "non-hex character" }
    return ByteArray(length / 2) { (digits[it * 2].shl(NIBBLE_BITS) or digits[it * 2 + 1]).toByte() }
}

/** The signature value of the certificate itself, which the pairing hash mixes in. Java exposes no accessor for it. */
fun X509Certificate.signatureBytes(): ByteArray {
    val der = encoded
    val outer = DerElement.read(der, 0)
    val signatureElement = generateSequence(outer.contentStart) { DerElement.read(der, it).end }.drop(2).first()
        .let { DerElement.read(der, it) }
    val unusedBitsByte = 1
    return der.copyOfRange(signatureElement.contentStart + unusedBitsByte, signatureElement.end)
}

private class DerElement(val contentStart: Int, val end: Int) {
    companion object {
        fun read(der: ByteArray, offset: Int): DerElement {
            val first = der[offset + 1].toInt() and BYTE_MASK
            if (first and DER_LONG_FORM == 0) return DerElement(offset + 2, offset + 2 + first)
            val lengthBytes = first and DER_LENGTH_MASK
            var length = 0
            repeat(lengthBytes) { length = length.shl(8) or (der[offset + 2 + it].toInt() and BYTE_MASK) }
            val start = offset + 2 + lengthBytes
            return DerElement(start, start + length)
        }
    }
}
