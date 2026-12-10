package com.garulf.overwatch.gamestream

import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PairingCryptoTest {
    private val salt = "000102030405060708090a0b0c0d0e0f".hexToBytes()
    private val key = aesKey(salt, "1234", sha256 = true)

    @Test
    fun aesKeyGoldenVector() {
        assertEquals("bad0b4f7cae08eb7c1b5acc763a8ed25", key.toHex())
    }

    @Test
    fun aesEcbGoldenVector() {
        val plain = "00112233445566778899aabbccddeeff".hexToBytes()
        assertEquals("278b359fe2e2eabe7cb7f282929f1ee9", aesEcbEncrypt(key, plain).toHex())
    }

    @Test
    fun zeroPadsToBlock() {
        assertEquals(32, aesEcbEncrypt(key, ByteArray(20) { 7 }).size)
    }

    @Test
    fun decryptInvertsEncrypt() {
        val plain = ByteArray(32) { it.toByte() }
        assertArrayEquals(plain, aesEcbDecrypt(key, aesEcbEncrypt(key, plain)))
    }

    @Test
    fun shortInputComesBackZeroPadded() {
        val plain = ByteArray(20) { 9 }
        assertArrayEquals(plain + ByteArray(12), aesEcbDecrypt(key, aesEcbEncrypt(key, plain)))
    }

    @Test
    fun sha1KeyIsSixteenBytesAndDiffersFromSha256() {
        val sha1Key = aesKey(salt, "1234", sha256 = false)
        assertEquals(16, sha1Key.size)
        assertFalse(sha1Key.contentEquals(key))
    }

    @Test
    fun hashLengthFollowsAlgorithm() {
        assertEquals(32, pairingHash(true, byteArrayOf(1), byteArrayOf(2)).size)
        assertEquals(20, pairingHash(false, byteArrayOf(1), byteArrayOf(2)).size)
    }

    @Test
    fun signThenVerify() {
        val held = HeldCertificate.Builder().rsa2048().build()
        val data = "payload".toByteArray()
        val signature = signSha256(held.keyPair.private, data)
        assertTrue(verifySha256(held.certificate, data, signature))
        assertFalse(verifySha256(held.certificate, "other".toByteArray(), signature))
    }

    @Test
    fun certificateSignatureIsTheTrailingBitString() {
        val issuer = HeldCertificate.Builder().rsa2048().build()
        val leaf = HeldCertificate.Builder().rsa2048().signedBy(issuer).build()
        val signature = leaf.certificate.signatureBytes()
        assertEquals(256, signature.size)
        val java = java.security.Signature.getInstance("SHA256withRSA")
        java.initVerify(issuer.certificate.publicKey)
        java.update(leaf.certificate.tbsCertificate)
        assertTrue(java.verify(signature))
    }

    @Test
    fun hexRoundTrip() {
        val bytes = byteArrayOf(0, 1, 127, -1, -128, 16)
        assertEquals("00017fff8010", bytes.toHex())
        assertArrayEquals(bytes, "00017fff8010".hexToBytes())
        assertArrayEquals(bytes, "00017FFF8010".hexToBytes())
    }

    @Test
    fun hexToBytesRejectsNonHexCharacters() {
        listOf("zz", "0g", "+1", "-1", " 1").forEach { bad ->
            org.junit.Assert.assertThrows(bad, IllegalArgumentException::class.java) { bad.hexToBytes() }
        }
        assertArrayEquals(byteArrayOf(0xAB.toByte()), "aB".hexToBytes())
    }
}
