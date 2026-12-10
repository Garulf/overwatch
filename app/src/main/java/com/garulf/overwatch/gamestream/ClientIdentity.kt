package com.garulf.overwatch.gamestream

import okhttp3.tls.HeldCertificate
import java.math.BigInteger
import java.security.KeyPair
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.concurrent.TimeUnit

private const val CLIENT_CN = "NVIDIA GameStream Client"
private const val VALID_YEARS = 20L
private const val SERIAL_BITS = 63

class ClientIdentity(val certificate: X509Certificate, val privateKey: PrivateKey) {
    fun held(): HeldCertificate = HeldCertificate(KeyPair(certificate.publicKey, privateKey), certificate)

    fun certificatePem(): String = held().certificatePem()

    fun privateKeyPem(): String = held().privateKeyPkcs8Pem()

    override fun toString() = "ClientIdentity(***)"

    companion object {
        fun fromPem(certificatePem: String, privateKeyPem: String): ClientIdentity {
            val held = HeldCertificate.decode(certificatePem + privateKeyPem)
            return ClientIdentity(held.certificate, held.keyPair.private)
        }
    }
}

fun newClientIdentity(nowMs: Long, random: SecureRandom = SecureRandom()): ClientIdentity {
    val held = HeldCertificate.Builder()
        .rsa2048()
        .commonName(CLIENT_CN)
        .validityInterval(nowMs, nowMs + TimeUnit.DAYS.toMillis(VALID_YEARS * 365))
        .serialNumber(BigInteger(SERIAL_BITS, random).add(BigInteger.ONE))
        .build()
    return ClientIdentity(held.certificate, held.keyPair.private)
}
