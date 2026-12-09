package com.garulf.overwatch.plex

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionProberTest {
    private val id = "0123456789abcdef0123456789abcdef01234567"
    private val localHttps = "https://local-https"
    private val localHttp = "http://local-http"
    private val remote = "https://remote"
    private val candidates = listOf(localHttps, localHttp, remote)

    private class Answer(val delayMs: Long, val machineId: String?)

    private fun probe(answers: Map<String, Answer>) = ServerProbe { uri ->
        val answer = answers.getValue(uri)
        delay(answer.delayMs)
        answer.machineId
    }

    @Test
    fun prefersLocalEvenIfRemoteAnswersFirst() = runTest {
        val prober = ConnectionProber(probe(mapOf(
            localHttps to Answer(500, id),
            localHttp to Answer(500, id),
            remote to Answer(10, id),
        )))
        assertEquals(localHttps, prober.firstReachable(candidates, id))
    }

    @Test
    fun returnsEarlyOnceHigherRankedHaveFinished() = runTest {
        val prober = ConnectionProber(probe(mapOf(
            localHttps to Answer(100, id),
            localHttp to Answer(2_000, id),
            remote to Answer(2_000, id),
        )))
        assertEquals(localHttps, prober.firstReachable(candidates, id))
        assertEquals(100, currentTime)
    }

    @Test
    fun fallsBackToHttpWhenHttpsFails() = runTest {
        val prober = ConnectionProber(probe(mapOf(
            localHttps to Answer(10, null),
            localHttp to Answer(50, id),
            remote to Answer(10, id),
        )))
        assertEquals(localHttp, prober.firstReachable(candidates, id))
    }

    @Test
    fun wrongMachineIdRejected() = runTest {
        val prober = ConnectionProber(probe(mapOf(
            localHttps to Answer(10, "ffffffffffffffffffffffffffffffffffffffff"),
            localHttp to Answer(10, null),
            remote to Answer(10, id),
        )))
        assertEquals(remote, prober.firstReachable(candidates, id))
    }

    @Test
    fun allFailGivesNull() = runTest {
        val prober = ConnectionProber(probe(candidates.associateWith { Answer(10, null) }))
        assertNull(prober.firstReachable(candidates, id))
    }

    @Test
    fun throwingProbeCountsAsFailure() = runTest {
        val prober = ConnectionProber(ServerProbe { uri -> if (uri == localHttps) error("boom") else id })
        assertEquals(localHttp, prober.firstReachable(candidates, id))
    }

    @Test
    fun timeoutCountsAsFailure() = runTest {
        val prober = ConnectionProber(probe(mapOf(
            localHttps to Answer(Long.MAX_VALUE, id),
            localHttp to Answer(100, id),
            remote to Answer(10, id),
        )))
        assertEquals(localHttp, prober.firstReachable(candidates, id))
        assertEquals(3_000, currentTime)
    }

    @Test
    fun httpProbeReadsMachineIdWithoutToken() = runTest {
        val server = MockWebServer()
        server.start()
        try {
            server.enqueue(MockResponse().setBody(checkNotNull(javaClass.getResource("/plex/identity.json")).readText()))
            val probe = HttpServerProbe(OkHttpClient()) { PlexHeaders("cid", "0.1.0", "14", "Test TV") }
            assertEquals(id, probe.identity(server.url("/").toString().trimEnd('/')))
            val request = server.takeRequest()
            assertEquals("/identity", request.requestUrl?.encodedPath)
            assertNull(request.getHeader("X-Plex-Token"))
        } finally {
            server.shutdown()
        }
    }
}
