package com.garulf.overwatch.cameras

import java.io.IOException
import java.security.cert.CertificateException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.runBlocking
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class FrigateClientTest {
    private val frigate = FakeFrigate()
    private val address get() = frigateAddress(frigate.server.url("/").toString())
    private val account = FrigateAccount(TEST_USER, TEST_PHRASE)
    private var now = 0L

    @After
    fun tearDown() = frigate.server.shutdown()

    private fun session(fingerprint: String? = null): FrigateSession {
        val http = frigateHttp(address, fingerprint)
        return FrigateSession(address, http, LoginTokens(null, { now }) { logIn(http, address, account) })
    }

    private fun failure(block: suspend () -> Unit) =
        assertThrows(FrigateFailure::class.java) { runBlocking { block() } }.reason

    private fun secure(): HeldCertificate {
        val held = HeldCertificate.Builder().commonName("*").build()
        frigate.server.useHttps(HandshakeCertificates.Builder().heldCertificate(held).build().sslSocketFactory(), false)
        return held
    }

    @Test
    fun theLoginTokenComesFromTheCookieWhateverItsName() {
        frigate.role = "admin"
        val token = logIn(frigateHttp(address, null), address, account)
        assertEquals(frigate.accepted, token.value)
        assertEquals(86_400_000L, token.lifetimeMs)
        assertTrue(token.admin)
        assertFalse(token.toString().contains(token.value))
        assertFalse(account.toString().contains(TEST_PHRASE))
    }

    @Test
    fun loginProblemsSayWhatToDo() {
        val messages = listOf(401, 404, 429, 500).map { code ->
            frigate.loginCode = code
            failure { logIn(frigateHttp(address, null), address, account) }
        }
        assertEquals(4, messages.toSet().size)
        assertTrue("8971" in messages[1])
    }

    @Test
    fun camerasAreLimitedToTheOnesTheAccountMaySee() = runBlocking {
        assertEquals(listOf("porch", "shed"), session().cameras().map { it.id })
        assertEquals(1, frigate.logins.get())
    }

    @Test
    fun clipsAreOnlyAskedForVisibleCameras() = runBlocking {
        frigate.answers["/api/review"] = """[{"id":"1","camera":"attic","start_time":5},{"id":"2","camera":"porch","start_time":4}]"""
        val session = session()
        val clips = session.clips(session.cameras())
        assertEquals(listOf("2"), clips.map { it.id })
        val asked = frigate.seen.single { it.startsWith("/api/review") }
        assertTrue("cameras=porch" in asked && "shed" !in asked && "limit=20" in asked)
        assertTrue(session.clips(listOf(Camera("shed", "Shed", clips = false))).isEmpty())
        assertEquals(1, frigate.requests("/api/review"))
    }

    @Test
    fun rejectedTokenLogsInOnce() = runBlocking {
        val session = session()
        session.cameras()
        frigate.accepted = "restarted"
        session.cameras()
        assertEquals(2, frigate.logins.get())
        frigate.rejectAll = true
        repeat(3) { failure { session.cameras() } }
        assertEquals(2, frigate.logins.get())
        now += 61_000
        repeat(3) { failure { session.cameras() } }
        assertEquals(3, frigate.logins.get())
    }

    @Test
    fun aWrongPasswordIsNeverTriedAgain() {
        frigate.loginCode = 401
        val session = session()
        repeat(3) {
            failure { session.cameras() }
            now += 120_000
        }
        assertEquals(1, frigate.logins.get())
    }

    @Test
    fun aLostConnectionIsTriedAgainSoonerThanARefusedLogin() {
        var tries = 0
        var problem: IOException? = IOException("No network")
        fun tokens() = LoginTokens(null, { now }) {
            tries++
            problem?.let { throw it }
            FrigateToken("new", 86_400_000, false)
        }
        val lost = tokens()
        repeat(3) { failure { lost.current() } }
        assertEquals(1, tries)
        now += 5_000
        problem = null
        assertEquals("new", lost.current())
        problem = FrigateFailure("Busy")
        val refused = tokens()
        repeat(3) {
            failure { refused.current() }
            now += 15_000
        }
        assertEquals(3, tries)
    }

    @Test
    fun aBrokenHandshakeIsNotAChangedCertificate() {
        assertFalse(SSLHandshakeException("Connection closed").isCertificateProblem())
        assertTrue(SSLHandshakeException("Refused").apply { initCause(CertificateException()) }.isCertificateProblem())
    }

    @Test
    fun aTokenIsReplacedBeforeItEnds() = runBlocking {
        val session = session()
        session.cameras()
        now += 86_400_000 - 6 * 60_000
        session.cameras()
        assertEquals(1, frigate.logins.get())
        now += 2 * 60_000
        session.cameras()
        assertEquals(2, frigate.logins.get())
    }

    @Test
    fun aSelfSignedCertificateWorksOnlyOnceTrusted() = runBlocking {
        val held = secure()
        val error = assertThrows(IOException::class.java) { logIn(frigateHttp(address, null), address, account) }
        assertTrue(error.isCertificateProblem())
        val seen = seenFingerprint(address)
        assertEquals(held.certificate.fingerprint(), seen)
        assertEquals(0, frigate.logins.get())
        assertEquals(2, session(seen).cameras().size)
    }

    @Test
    fun aDifferentCertificateIsRefused() {
        secure()
        val other = HeldCertificate.Builder().commonName("*").build().certificate.fingerprint()
        assertNotEquals(other, seenFingerprint(address))
        assertTrue("certificate changed" in failure { session(other).cameras() })
        assertEquals(0, frigate.logins.get())
    }

    @Test
    fun anOldFrameFromADeadCameraDoesNotCount() = runBlocking {
        val picture = byteArrayOf(1, 2, 3)
        var offline = false
        frigate.other = {
            MockResponse().setBody(Buffer().write(picture)).apply { if (offline) setHeader("X-Frigate-Offline", "true") }
        }
        val session = session()
        assertArrayEquals(picture, session.still("porch", 270))
        assertTrue("/api/porch/latest.jpg?height=270" in frigate.seen)
        offline = true
        assertNull(session.still("porch", 270))
        assertEquals(setOf("shed"), session.deadCameras())
    }

    @Test
    fun clipAddressesCoverTheEventWithAMargin() {
        val session = session()
        val clip = Clip("a", "porch", 100.7, 120.2, true, "/clips/review/a.webp", emptyList())
        assertEquals("${address}vod/porch/start/95/end/125/master.m3u8", session.clipUrl(clip, 1_000))
        assertEquals("${address}vod/porch/start/95/end/122/master.m3u8", session.clipUrl(clip, 122))
        assertEquals("${address}vod/porch/start/95/end/140/master.m3u8", session.clipUrl(clip.copy(end = null), 140))
        assertEquals("${address}clips/review/a.webp", session.thumbUrl(clip))
    }

    @Test
    fun theLiveConnectionCarriesTheTokenAndOtherServersNever() {
        val opened = CountDownLatch(1)
        frigate.other = {
            MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    webSocket.close(1000, null)
                }
            })
        }
        val session = session()
        session.media.newWebSocket(
            session.liveRequest(LiveStream("Main", "porch main")),
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) = opened.countDown()
            },
        )
        assertTrue(opened.await(5, TimeUnit.SECONDS))
        assertTrue("/live/mse/api/ws?src=porch%20main" in frigate.seen)

        val stranger = FakeFrigate()
        try {
            session.media.newCall(Request.Builder().url(stranger.server.url("/x")).build()).execute().close()
            assertNull(stranger.server.takeRequest().getHeader("Authorization"))
        } finally {
            stranger.server.shutdown()
        }
    }
}
