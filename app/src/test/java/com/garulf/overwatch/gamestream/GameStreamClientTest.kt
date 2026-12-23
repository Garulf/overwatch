package com.garulf.overwatch.gamestream

import com.garulf.overwatch.backup.dataStore
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class GameStreamClientTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val http = OkHttpClient.Builder()
        .connectTimeout(2, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun fixture(name: String) =
        checkNotNull(javaClass.getResource("/gamestream/$name")) { "missing $name" }.readText()

    private val pairingStore by lazy { PairingStore(dataStore(folder.root, "pairing"), { identity }) }

    private fun client(uuid: String = "uuid-1") = GameStreamClient({ http }, pairingStore, newUuid = { uuid })

    @Test
    fun theHttpClientIsBuiltOnFirstUseNotOnConstruction() = runBlocking {
        var built = 0
        val client = GameStreamClient({ built++; http }, pairingStore)
        assertEquals(0, built)
        repeat(2) { server.enqueue(MockResponse().setBody(fixture("serverinfo-free.xml"))) }
        client.serverInfo(host())
        client.serverInfo(host())
        assertEquals(1, built)
    }

    private fun host(httpPort: Int = server.port, httpsPort: Int = server.port) =
        GameHostConfig(InetAddress.getLoopbackAddress().hostAddress, "testhost", httpPort = httpPort, httpsPort = httpsPort)

    private fun startTls(serverCert: HeldCertificate) {
        val handshake = HandshakeCertificates.Builder()
            .heldCertificate(serverCert)
            .addTrustedCertificate(identity.certificate)
            .build()
        server.useHttps(handshake.sslSocketFactory(), false)
        server.requireClientAuth()
    }

    @Test
    fun serverInfoOverHttpHasUniqueIdAndUuid() = runBlocking {
        server.enqueue(MockResponse().setBody(fixture("serverinfo-free.xml")))
        server.start()
        val info = client().serverInfo(host())
        assertEquals("testhost", info.hostname)
        val request = server.takeRequest()
        assertEquals("/serverinfo", request.requestUrl!!.encodedPath)
        assertEquals("uuid-1", request.requestUrl!!.queryParameter("uuid"))
        assertEquals(pairingStore.uniqueId(), request.requestUrl!!.queryParameter("uniqueid"))
        assertEquals(null, request.handshake)
    }

    @Test
    fun appListUsesClientCertAndPinnedServer() = runBlocking {
        val serverCert = HeldCertificate.Builder().commonName("testhost").build()
        startTls(serverCert)
        server.enqueue(MockResponse().setBody(fixture("applist.xml")))
        val pairing = Pairing("11111111-2222-3333-4444-555555555555", serverCert.certificatePem())
        val apps = client().appList(host(), pairing)
        assertEquals(4, apps.size)
        val request = server.takeRequest()
        assertEquals("/applist", request.requestUrl!!.encodedPath)
        assertNotNull(request.handshake)
    }

    @Test
    fun cancelGoesToThePinnedHost() = runBlocking {
        val serverCert = HeldCertificate.Builder().commonName("testhost").build()
        startTls(serverCert)
        server.enqueue(MockResponse().setBody("""<root status_code="200"><cancel>1</cancel></root>"""))
        val pairing = Pairing("11111111-2222-3333-4444-555555555555", serverCert.certificatePem())
        assertTrue(client().cancel(host(), pairing))
        val request = server.takeRequest()
        assertEquals("/cancel", request.requestUrl!!.encodedPath)
        assertNotNull(request.handshake)
    }

    private suspend fun startApp(verb: String, response: MockResponse): LaunchAnswer {
        val serverCert = HeldCertificate.Builder().commonName("testhost").build()
        startTls(serverCert)
        server.enqueue(response)
        val client = GameStreamClient({ http }, pairingStore, resumeReadSeconds = 1)
        val pairing = Pairing("11111111-2222-3333-4444-555555555555", serverCert.certificatePem())
        return client.launch(host(), pairing, verb, emptyList())
    }

    @Test
    fun resumeGivesUpOnASilentHost() = runBlocking {
        try {
            withTimeout(10_000) { startApp("resume", MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)) }
            fail("expected SocketTimeoutException")
        } catch (_: SocketTimeoutException) {
        }
    }

    @Test
    fun launchWaitsLongerThanResume() = runBlocking {
        val answer = MockResponse()
            .setHeadersDelay(1_500, TimeUnit.MILLISECONDS)
            .setBody("""<root status_code="200"><gamesession>1</gamesession></root>""")
        assertTrue(startApp("launch", answer).started)
    }

    @Test
    fun unpinnedServerCertRejected() = runBlocking {
        val serverCert = HeldCertificate.Builder().commonName("testhost").build()
        val other = HeldCertificate.Builder().commonName("testhost").build()
        startTls(serverCert)
        server.enqueue(MockResponse().setBody(fixture("applist.xml")))
        val pairing = Pairing("11111111-2222-3333-4444-555555555555", other.certificatePem())
        try {
            client().appList(host(), pairing)
            fail("expected SSLException")
        } catch (_: SSLException) {
        }
        assertNull(server.takeRequest(300, TimeUnit.MILLISECONDS))
    }

    private val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 1, 2, 3)

    private suspend fun appAssetFrom(response: MockResponse): ByteArray {
        val serverCert = HeldCertificate.Builder().commonName("testhost").build()
        startTls(serverCert)
        server.enqueue(response)
        return client().appAsset(host(), Pairing("11111111-2222-3333-4444-555555555555", serverCert.certificatePem()), "1")
    }

    @Test
    fun appAssetReturnsPngBytes() = runBlocking {
        val bytes = appAssetFrom(MockResponse().setBody(okio.Buffer().write(pngBytes)))
        assertTrue(bytes contentEquals pngBytes)
    }

    @Test
    fun appAsset404IsAnIOException() = runBlocking {
        try {
            appAssetFrom(MockResponse().setResponseCode(404).setBody("<html>not found</html>"))
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }

    @Test
    fun appAssetWithoutImageSignatureIsAnIOException() = runBlocking {
        try {
            appAssetFrom(MockResponse().setBody("<root status_code=\"404\"/>"))
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }

    @Test
    fun keyManagerOffersTheIdentityWhateverTheServerAsksFor() {
        val manager = fixedAliasKeyManager(identity.held())
        val stranger = javax.security.auth.x500.X500Principal("CN=somebody else")
        val alias = manager.chooseClientAlias(arrayOf("RSA"), arrayOf(stranger), null)
        assertNotNull(alias)
        assertEquals(identity.certificate, manager.getCertificateChain(alias).single())
        assertNotNull(manager.getPrivateKey(alias))
    }

    @Test
    fun hostnameMismatchAcceptedWhenPinned() = runBlocking {
        val serverCert = HeldCertificate.Builder().commonName("testhost").build()
        startTls(serverCert)
        server.enqueue(MockResponse().setBody(fixture("serverinfo-busy.xml")))
        val pairing = Pairing("11111111-2222-3333-4444-555555555555", serverCert.certificatePem())
        val info = client().serverInfo(host(), pairing)
        assertEquals("2", info.currentGame)
    }

    @Test
    fun pairParamsAndDeviceName() = runBlocking {
        server.enqueue(MockResponse().setBody("""<root status_code="200"><paired>1</paired></root>"""))
        server.start()
        val response = client().pair(host(), listOf("phrase" to "getservercert", "salt" to "AB"))
        assertTrue(response.paired)
        val query = server.takeRequest().requestUrl!!
        assertEquals("/pair", query.encodedPath)
        assertEquals("Overwatch", query.queryParameter("devicename"))
        assertEquals("1", query.queryParameter("updateState"))
        assertEquals("uuid-1", query.queryParameter("uuid"))
        assertNotNull(query.queryParameter("uniqueid"))
        val names = (0 until query.querySize).map { query.queryParameterName(it) }
        assertTrue(names.indexOf("phrase") < names.indexOf("salt"))
    }

    @Test
    fun unreachableIsIOException() = runBlocking {
        server.start()
        val port = server.port
        server.shutdown()
        try {
            client().serverInfo(host(httpPort = port))
            fail("expected IOException")
        } catch (_: IOException) {
        }
    }

    @Test
    fun cancelAbortsPendingPair() = runBlocking {
        ServerSocket(0).use { silent ->
            val closed = java.util.concurrent.CountDownLatch(1)
            val accepted = java.util.concurrent.CountDownLatch(1)
            val reader = Thread {
                silent.accept().use { socket ->
                    val input = socket.getInputStream()
                    val buffer = ByteArray(4096)
                    var seen = ""
                    while (!seen.contains("\r\n\r\n")) seen += String(buffer, 0, input.read(buffer))
                    accepted.countDown()
                    while (input.read(buffer) != -1) Unit
                    closed.countDown()
                }
            }.apply { isDaemon = true; start() }
            val call = async(Dispatchers.IO, start = CoroutineStart.UNDISPATCHED) {
                client().pair(host(httpPort = silent.localPort), listOf("phrase" to "getservercert"), waitForPin = true)
            }
            assertTrue(withContext(Dispatchers.IO) { accepted.await(2, TimeUnit.SECONDS) })
            val started = System.nanoTime()
            call.cancel()
            withTimeout(1000) { call.join() }
            assertTrue(call.isCancelled)
            assertTrue("server did not see the close", closed.await(1, TimeUnit.SECONDS))
            assertTrue(System.nanoTime() - started < TimeUnit.SECONDS.toNanos(1))
            reader.join(1000)
        }
    }

    private companion object {
        val identity: ClientIdentity by lazy { newClientIdentity(System.currentTimeMillis()) }
    }
}
