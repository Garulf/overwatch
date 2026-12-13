package com.garulf.overwatch.gamestream

import kotlinx.coroutines.CompletableDeferred
import okhttp3.tls.HeldCertificate
import okhttp3.tls.decodeCertificatePem
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

class FakePairingHost(
    private val pin: String = "1234",
    private val appVersion: String = "7.1.431.0",
    private val signingCert: HeldCertificate = HeldCertificate.Builder().rsa2048().build(),
    val serverCert: HeldCertificate = signingCert,
    private val reachable: Boolean = true,
    private val emptyPlaincert: Boolean = false,
    private val holdAtPinWait: CompletableDeferred<Unit>? = null,
    private val httpsPort: Int = 47984,
) : GameStreamApi {
    data class Call(val step: String, val https: Boolean, val thread: String)

    val calls = mutableListOf<Call>()
    var httpsPairing: Pairing? = null
    var enteredPinWait = CompletableDeferred<Unit>()
    val infoCalls = mutableListOf<String>()
    val hostsByStep = mutableMapOf<String, GameHostConfig>()

    private val sha256 = (appVersion.substringBefore('.').toInt()) >= 7
    private val random = SecureRandom()
    private lateinit var key: ByteArray
    private lateinit var clientCertPem: String
    private lateinit var clientChallenge: ByteArray
    private val serverChallenge = ByteArray(16).also { random.nextBytes(it) }
    private val serverSecret = ByteArray(16).also { random.nextBytes(it) }
    private lateinit var clientSignature: ByteArray
    private lateinit var clientProof: ByteArray

    val serverPem: String get() = serverCert.certificatePem()

    override suspend fun serverInfo(host: GameHostConfig, pairing: Pairing?): ServerInfo {
        if (!reachable) throw IOException("no route")
        return ServerInfo(
            hostname = "testhost", uniqueId = UNIQUE_ID, appVersion = appVersion, httpsPort = httpsPort,
            mac = "00:11:22:33:44:55", paired = false, currentGame = null,
        )
    }

    override suspend fun appList(host: GameHostConfig, pairing: Pairing): List<HostApp> = error("unused")

    override suspend fun appAsset(host: GameHostConfig, pairing: Pairing, appId: String): ByteArray = error("unused")

    override suspend fun cancel(host: GameHostConfig, pairing: Pairing): Boolean = error("unused")

    override suspend fun pair(
        host: GameHostConfig,
        params: List<Pair<String, String>>,
        httpsWith: Pairing?,
        waitForPin: Boolean,
    ): PairResponse {
        val values = params.toMap()
        val step = values["phrase"] ?: params.first().first
        calls += Call(step, httpsWith != null, Thread.currentThread().name)
        hostsByStep[step] = host
        if (httpsWith != null) httpsPairing = httpsWith
        return when (step) {
            "getservercert" -> getServerCert(values, waitForPin)
            "clientchallenge" -> clientChallengeStep(values.getValue("clientchallenge"))
            "serverchallengeresp" -> serverChallengeResponse(values.getValue("serverchallengeresp"))
            "clientpairingsecret" -> clientPairingSecret(values.getValue("clientpairingsecret"))
            "pairchallenge" -> reply(true)
            else -> error("unexpected step $step")
        }
    }

    private suspend fun getServerCert(values: Map<String, String>, waitForPin: Boolean): PairResponse {
        check(waitForPin) { "getservercert must wait for the PIN" }
        val salt = values.getValue("salt").hexToBytes()
        clientCertPem = String(values.getValue("clientcert").hexToBytes(), Charsets.UTF_8)
        clientSignature = clientCertPem.decodeCertificatePem().signature
        key = aesKey(salt, pin, sha256)
        enteredPinWait.complete(Unit)
        holdAtPinWait?.await()
        val plain = if (emptyPlaincert) "" else serverPem.toByteArray().toHex()
        return reply(true, "plaincert" to plain)
    }

    private fun clientChallengeStep(encrypted: String): PairResponse {
        clientChallenge = aesEcbDecrypt(key, encrypted.hexToBytes()).copyOf(16)
        val response = pairingHash(sha256, clientChallenge, serverCert.certificate.signature, serverSecret) + serverChallenge
        return reply(true, "challengeresponse" to aesEcbEncrypt(key, response).toHex())
    }

    private fun serverChallengeResponse(encrypted: String): PairResponse {
        clientProof = aesEcbDecrypt(key, encrypted.hexToBytes())
        val secret = serverSecret + signSha256(signingCert.keyPair.private, serverSecret)
        return reply(true, "pairingsecret" to secret.toHex())
    }

    private fun clientPairingSecret(hex: String): PairResponse {
        val bytes = hex.hexToBytes()
        val secret = bytes.copyOfRange(0, 16)
        val signed = verifySha256(clientCertPem.decodeCertificatePem(), secret, bytes.copyOfRange(16, bytes.size))
        val expectedProof = pairingHash(sha256, serverChallenge, clientSignature, secret)
        val proofMatches = MessageDigest.isEqual(clientProof.copyOf(expectedProof.size), expectedProof)
        return reply(signed && proofMatches)
    }

    private fun reply(paired: Boolean, vararg extra: Pair<String, String>) =
        PairResponse(paired, mapOf("paired" to if (paired) "1" else "0") + extra)

    companion object {
        const val UNIQUE_ID = "11111111-2222-3333-4444-555555555555"
    }
}
