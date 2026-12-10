package com.garulf.overwatch.gamestream

import com.garulf.overwatch.backup.dataStore
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.tls.HeldCertificate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.ServerSocket

class GameStreamPairingTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val host = GameHostConfig("192.168.1.20", "testhost")
    private val steps = listOf("getservercert", "clientchallenge", "serverchallengeresp", "clientpairingsecret", "pairchallenge")

    private fun pairing(fake: GameStreamApi) = GameStreamPairing(fake, { identity })

    private fun pair(fake: FakePairingHost, pin: String = "1234") = runBlocking { pairing(fake).pair(host, pin) }

    @Test
    fun pairsWithRightPin() {
        val fake = FakePairingHost()
        val result = pair(fake) as PairResult.Paired
        assertEquals(FakePairingHost.UNIQUE_ID, result.pairing.hostUniqueId)
        assertEquals(fake.serverPem, result.pairing.serverCertPem)
        assertEquals("testhost", result.info.hostname)
    }

    @Test
    fun stepOrderAndTransport() {
        val fake = FakePairingHost()
        pair(fake)
        assertEquals(steps, fake.calls.map { it.step })
        assertEquals(listOf(false, false, false, false, true), fake.calls.map { it.https })
        assertEquals(fake.serverPem, fake.httpsPairing?.serverCertPem)
        assertEquals(FakePairingHost.UNIQUE_ID, fake.httpsPairing?.hostUniqueId)
    }

    @Test
    fun wrongPinGivesWrongPin() {
        val fake = FakePairingHost(pin = "9999")
        assertEquals(PairResult.WrongPin, pair(fake))
        assertFalse(fake.calls.any { it.step == "clientpairingsecret" })
    }

    @Test
    fun wrongClientProofFails() {
        val fake = FakePairingHost()
        val tampering = object : GameStreamApi by fake {
            override suspend fun pair(host: GameHostConfig, params: List<Pair<String, String>>, httpsWith: Pairing?, waitForPin: Boolean) =
                fake.pair(host, params.map { (name, value) -> name to if (name == "serverchallengeresp") flipFirstByte(value) else value }, httpsWith, waitForPin)
        }
        assertEquals(PairResult.Failed("clientpairingsecret"), runBlocking { pairing(tampering).pair(host, "1234") })
    }

    private fun flipFirstByte(hex: String) = "%02x".format(hex.substring(0, 2).toInt(16) xor 0xFF) + hex.substring(2)

    @Test
    fun pairChallengeUsesTheHttpsPortFromServerInfo() {
        val fake = FakePairingHost(httpsPort = 47990)
        assertTrue(pair(fake) is PairResult.Paired)
        assertEquals(47990, fake.hostsByStep.getValue("pairchallenge").httpsPort)
        assertEquals(47984, fake.hostsByStep.getValue("getservercert").httpsPort)
    }

    @Test
    fun badServerSignatureFails() {
        val fake = FakePairingHost(signingCert = HeldCertificate.Builder().rsa2048().build(), serverCert = otherCert)
        assertEquals(PairResult.Failed("signature"), pair(fake))
    }

    @Test
    fun emptyPlaincertIsAlreadyInProgress() {
        val fake = FakePairingHost(emptyPlaincert = true)
        assertEquals(PairResult.AlreadyInProgress, pair(fake))
        assertEquals(listOf("getservercert"), fake.calls.map { it.step })
    }

    @Test
    fun sha1ForOldServer() {
        val fake = FakePairingHost(appVersion = "6.0.0")
        assertTrue(pair(fake) is PairResult.Paired)
    }

    @Test
    fun unreachableBeforePairing() {
        val fake = FakePairingHost(reachable = false)
        assertEquals(PairResult.Unreachable, pair(fake))
        assertTrue(fake.calls.isEmpty())
    }

    @Test
    fun rejectedStepNamesTheStep() {
        val api = object : GameStreamApi by FakePairingHost() {
            override suspend fun pair(host: GameHostConfig, params: List<Pair<String, String>>, httpsWith: Pairing?, waitForPin: Boolean) =
                PairResponse(false, emptyMap())
        }
        assertEquals(PairResult.Failed("getservercert"), runBlocking { GameStreamPairing(api, { identity }).pair(host, "1234") })
    }

    @Test
    fun neverCallsUnpair() {
        val fakes = listOf(
            FakePairingHost(), FakePairingHost(pin = "9999"), FakePairingHost(emptyPlaincert = true),
            FakePairingHost(appVersion = "6.0.0"), FakePairingHost(signingCert = otherCert, serverCert = otherCert2),
        )
        fakes.forEach { pair(it) }
        assertTrue(fakes.flatMap { it.calls }.none { it.step.contains("unpair") })
    }

    @Test
    fun cryptoAndNetworkStayOffTheCallingThread() {
        val fake = FakePairingHost()
        pair(fake)
        assertTrue(fake.calls.all { it.thread.startsWith("DefaultDispatcher-worker") })
    }

    @Test
    fun cancelDuringPinWaitPropagates() = runBlocking {
        val hold = CompletableDeferred<Unit>()
        val fake = FakePairingHost(holdAtPinWait = hold)
        var produced: PairResult? = null
        val job = async(Dispatchers.Default) { pairing(fake).pair(host, "1234").also { produced = it } }
        withTimeout(5000) { fake.enteredPinWait.await() }
        job.cancel()
        withTimeout(1000) { job.join() }
        assertTrue(job.isCancelled)
        assertEquals(null, produced)
        assertEquals(listOf("getservercert"), fake.calls.map { it.step })
    }

    @Test
    fun cancelAbortsTheBlockedRequestThroughRealClient() = runBlocking {
        ServerSocket(0).use { silent ->
            val closed = java.util.concurrent.CountDownLatch(1)
            val accepted = java.util.concurrent.CountDownLatch(1)
            Thread {
                silent.accept().use { socket ->
                    accepted.countDown()
                    val input = socket.getInputStream()
                    val buffer = ByteArray(4096)
                    while (input.read(buffer) != -1) Unit
                    closed.countDown()
                }
            }.apply { isDaemon = true; start() }
            val store = PairingStore(dataStore(folder.root, "pairing"), { identity })
            val client = GameStreamClient({ OkHttpClient.Builder().connectTimeout(2, TimeUnit.SECONDS).build() }, store)
            val target = GameHostConfig("localhost", "testhost", httpPort = silent.localPort)
            val api = object : GameStreamApi by client {
                override suspend fun serverInfo(host: GameHostConfig, pairing: Pairing?) = FakePairingHost().serverInfo(host, pairing)
            }
            val job = async(Dispatchers.Default, start = CoroutineStart.UNDISPATCHED) {
                GameStreamPairing(api, { identity }).pair(target, "1234")
            }
            assertTrue(accepted.await(5, TimeUnit.SECONDS))
            delay(100)
            job.cancel()
            withTimeout(1000) { job.join() }
            assertTrue(job.isCancelled)
            assertTrue("server did not see the close", closed.await(1, TimeUnit.SECONDS))
        }
    }

    @Test
    fun pinIsFourDigits() {
        val random = SecureRandom()
        repeat(1000) { assertTrue(newPin(random).matches(Regex("\\d{4}"))) }
    }

    private companion object {
        val identity: ClientIdentity by lazy { newClientIdentity(System.currentTimeMillis()) }
        val otherCert: HeldCertificate by lazy { HeldCertificate.Builder().rsa2048().build() }
        val otherCert2: HeldCertificate by lazy { HeldCertificate.Builder().rsa2048().build() }
    }
}
