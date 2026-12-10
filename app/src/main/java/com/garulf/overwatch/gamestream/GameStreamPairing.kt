package com.garulf.overwatch.gamestream

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.tls.decodeCertificatePem
import java.io.IOException
import java.security.MessageDigest
import java.security.SecureRandom

sealed interface PairResult {
    data class Paired(val pairing: Pairing, val info: ServerInfo) : PairResult
    data object WrongPin : PairResult
    data object AlreadyInProgress : PairResult
    data object Unreachable : PairResult
    data class Failed(val step: String) : PairResult
}

private const val PIN_DIGITS = 4
private const val PIN_LIMIT = 10_000
private const val SHA256_MAJOR_VERSION = 7
private const val SALT_BYTES = 16
private const val CHALLENGE_BYTES = 16
private const val SECRET_BYTES = 16
private const val SHA256_BYTES = 32
private const val SHA1_BYTES = 20

private const val STEP_SERVER_CERT = "getservercert"
private const val STEP_CLIENT_CHALLENGE = "clientchallenge"
private const val STEP_SERVER_CHALLENGE_RESPONSE = "serverchallengeresp"
private const val STEP_CLIENT_SECRET = "clientpairingsecret"
private const val STEP_PAIR_CHALLENGE = "pairchallenge"
private const val STEP_SIGNATURE = "signature"

fun newPin(random: SecureRandom = SecureRandom()): String = random.nextInt(PIN_LIMIT).toString().padStart(PIN_DIGITS, '0')

private class StepFailed(val step: String) : Exception()

class GameStreamPairing(
    private val api: GameStreamApi,
    private val identity: suspend () -> ClientIdentity,
    private val random: SecureRandom = SecureRandom(),
) {
    suspend fun pair(host: GameHostConfig, pin: String): PairResult = withContext(Dispatchers.Default) {
        var step = "serverinfo"
        try {
            val info = io { api.serverInfo(host) }
            step = STEP_SERVER_CERT
            Session(host, pin, info, identity()).execute { step = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: StepFailed) {
            PairResult.Failed(e.step)
        } catch (e: GameStreamStatusException) {
            PairResult.Failed(step)
        } catch (e: GameStreamParseException) {
            PairResult.Failed(step)
        } catch (e: IOException) {
            PairResult.Unreachable
        } catch (e: Exception) {
            PairResult.Failed(step)
        }
    }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    private inner class Session(
        val host: GameHostConfig,
        val pin: String,
        val info: ServerInfo,
        val client: ClientIdentity,
    ) {
        val sha256 = info.majorVersion >= SHA256_MAJOR_VERSION
        val hashBytes = if (sha256) SHA256_BYTES else SHA1_BYTES
        val clientCertPem = client.certificatePem()

        suspend fun execute(onStep: (String) -> Unit): PairResult {
            val salt = randomBytes(SALT_BYTES)
            val key = aesKey(salt, pin, sha256)

            val serverPem = fetchServerCert(salt) ?: return PairResult.AlreadyInProgress
            val serverCert = serverPem.decodeCertificatePem()

            onStep(STEP_CLIENT_CHALLENGE)
            val challenge = randomBytes(CHALLENGE_BYTES)
            val challengeResponse = aesEcbDecrypt(
                key,
                send(STEP_CLIENT_CHALLENGE, STEP_CLIENT_CHALLENGE to aesEcbEncrypt(key, challenge).toHex())
                    .hex("challengeresponse", STEP_CLIENT_CHALLENGE),
            )
            if (challengeResponse.size < hashBytes + CHALLENGE_BYTES) throw StepFailed(STEP_CLIENT_CHALLENGE)
            val serverResponse = challengeResponse.copyOfRange(0, hashBytes)
            val serverChallenge = challengeResponse.copyOfRange(hashBytes, hashBytes + CHALLENGE_BYTES)

            onStep(STEP_SERVER_CHALLENGE_RESPONSE)
            val clientSecret = randomBytes(SECRET_BYTES)
            val proof = pairingHash(sha256, serverChallenge, client.certificate.signatureBytes(), clientSecret)
            val pairingSecret = send(
                STEP_SERVER_CHALLENGE_RESPONSE, STEP_SERVER_CHALLENGE_RESPONSE to aesEcbEncrypt(key, proof).toHex(),
            ).hex("pairingsecret", STEP_SERVER_CHALLENGE_RESPONSE)
            if (pairingSecret.size <= SECRET_BYTES) throw StepFailed(STEP_SERVER_CHALLENGE_RESPONSE)
            val serverSecret = pairingSecret.copyOfRange(0, SECRET_BYTES)
            val serverSignature = pairingSecret.copyOfRange(SECRET_BYTES, pairingSecret.size)
            if (!verifySha256(serverCert, serverSecret, serverSignature)) return PairResult.Failed(STEP_SIGNATURE)
            val expected = pairingHash(sha256, challenge, serverCert.signatureBytes(), serverSecret)
            if (!MessageDigest.isEqual(expected, serverResponse)) return PairResult.WrongPin

            onStep(STEP_CLIENT_SECRET)
            val signedSecret = clientSecret + signSha256(client.privateKey, clientSecret)
            send(STEP_CLIENT_SECRET, STEP_CLIENT_SECRET to signedSecret.toHex())

            onStep(STEP_PAIR_CHALLENGE)
            val pairing = Pairing(info.uniqueId, serverPem)
            val confirmed = io { api.pair(host.copy(httpsPort = info.httpsPort), listOf("phrase" to STEP_PAIR_CHALLENGE), httpsWith = pairing) }
            if (!confirmed.paired) throw StepFailed(STEP_PAIR_CHALLENGE)
            return PairResult.Paired(pairing, info)
        }

        suspend fun fetchServerCert(salt: ByteArray): String? {
            val response = io {
                api.pair(
                    host,
                    listOf("phrase" to STEP_SERVER_CERT, "salt" to salt.toHex(), "clientcert" to clientCertPem.toByteArray().toHex()),
                    waitForPin = true,
                )
            }
            if (!response.paired) throw StepFailed(STEP_SERVER_CERT)
            val plaincert = response.fields["plaincert"].orEmpty()
            return plaincert.takeIf { it.isNotEmpty() }?.hexToBytes()?.toString(Charsets.UTF_8)
        }

        suspend fun send(step: String, param: Pair<String, String>): PairResponse {
            val response = io { api.pair(host, listOf(param)) }
            if (!response.paired) throw StepFailed(step)
            return response
        }

        fun PairResponse.hex(field: String, step: String): ByteArray =
            fields[field]?.takeIf { it.isNotEmpty() }?.hexToBytes() ?: throw StepFailed(step)

        fun randomBytes(size: Int) = ByteArray(size).also(random::nextBytes)
    }
}
