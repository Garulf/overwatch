package com.garulf.overwatch.youtube.oauth

import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class YouTubeSignInTest {
    private val kid = ProfileId("p00000001")
    private val epoch = 1_800_000_000_000L
    private val client = GoogleOAuthClient("test-client-id", "test-client-secret")
    private val grant = AccessGrant("test-access", 3600, "test-refresh")

    private class Harness(
        val api: FakeGoogleAuth,
        val clientFlow: MutableStateFlow<GoogleOAuthClient?>,
        val signIn: YouTubeSignIn,
        val states: MutableList<YouTubeSignInState>,
        val saved: MutableList<Triple<ProfileId, AccessGrant, String?>>,
        var title: suspend (String) -> String?,
    )

    private fun code(n: Int, expiresIn: Long = 1800, interval: Long = 5) =
        DeviceCode("device-$n", "CODE-000$n", "https://www.google.com/device", expiresIn, interval)

    private fun TestScope.harness(vararg codes: DeviceCode = arrayOf(code(1), code(2), code(3))): Harness {
        val api = FakeGoogleAuth().apply {
            this.codes += codes
            now = { testScheduler.currentTime }
        }
        val clientFlow = MutableStateFlow<GoogleOAuthClient?>(client)
        val saved = mutableListOf<Triple<ProfileId, AccessGrant, String?>>()
        lateinit var h: Harness
        val signIn = YouTubeSignIn(
            api = api,
            client = clientFlow,
            channelTitle = { token -> h.title(token) },
            onSignedIn = { profile, g, title -> saved += Triple(profile, g, title) },
            clock = { epoch + testScheduler.currentTime },
            scope = backgroundScope,
        )
        val states = mutableListOf<YouTubeSignInState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { signIn.state.collect { states += it } }
        h = Harness(api, clientFlow, signIn, states, saved, { "Test Channel" })
        return h
    }

    private fun TestScope.run(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun showsCodeThenSignsInTheProfileItStartedFor() = runTest {
        val h = harness()
        h.api.polls += listOf(DevicePoll.Pending, DevicePoll.Pending, DevicePoll.Granted(grant))
        h.signIn.start(kid)
        run(16_000)
        assertEquals(
            listOf(
                YouTubeSignInState.Idle,
                YouTubeSignInState.RequestingCode,
                YouTubeSignInState.ShowCode("CODE-0001", "https://www.google.com/device", epoch + 1_800_000),
                YouTubeSignInState.Finishing,
                YouTubeSignInState.SignedIn("Test Channel"),
            ),
            h.states,
        )
        assertEquals(listOf(Triple(kid, grant, "Test Channel")), h.saved)
    }

    @Test
    fun pollsAtTheIntervalGoogleGives() = runTest {
        val h = harness(code(1, interval = 7))
        h.signIn.start(kid)
        run(22_000)
        assertEquals(listOf(7_000L, 14_000L, 21_000L), h.api.pollTimes)
    }

    @Test
    fun slowDownAddsFiveSeconds() = runTest {
        val h = harness()
        h.api.polls += listOf(DevicePoll.SlowDown, DevicePoll.Pending, DevicePoll.SlowDown)
        h.signIn.start(kid)
        run(50_000)
        assertEquals(listOf(5_000L, 15_000L, 25_000L, 40_000L), h.api.pollTimes)
    }

    @Test
    fun expiredCodeIsReplacedWithANewOne() = runTest {
        val h = harness()
        h.api.polls += listOf(DevicePoll.Expired)
        h.signIn.start(kid)
        run(6_000)
        assertEquals(2, h.api.codeRequests)
        assertEquals(listOf("CODE-0001", "CODE-0002"), h.states.filterIsInstance<YouTubeSignInState.ShowCode>().map { it.userCode })
    }

    @Test
    fun codePastItsLifetimeIsReplacedWithoutAsking() = runTest {
        val h = harness(code(1, expiresIn = 12), code(2))
        h.signIn.start(kid)
        run(16_000)
        assertEquals(listOf(5_000L, 10_000L), h.api.pollTimes)
        assertEquals("CODE-0002", (h.states.last() as YouTubeSignInState.ShowCode).userCode)
    }

    @Test
    fun accessDeniedFails() = runTest {
        val h = harness()
        h.api.polls += listOf(DevicePoll.Denied)
        h.signIn.start(kid)
        run(30_000)
        assertEquals(YouTubeSignInState.Failed(YOUTUBE_SIGN_IN_DENIED), h.states.last())
        assertEquals(1, h.api.pollTimes.size)
        assertTrue(h.saved.isEmpty())
    }

    @Test
    fun withoutAClientNothingIsRequested() = runTest {
        val h = harness()
        h.clientFlow.value = null
        h.signIn.start(kid)
        run(1_000)
        assertEquals(YouTubeSignInState.Failed(YOUTUBE_NO_CLIENT), h.states.last())
        assertEquals(0, h.api.codeRequests)
    }

    @Test
    fun rejectedClientFails() = runTest {
        val h = harness()
        h.api.rejectClient = true
        h.signIn.start(kid)
        run(1_000)
        assertEquals(YouTubeSignInState.Failed(YOUTUBE_CLIENT_REJECTED), h.states.last())
    }

    @Test
    fun networkFailureForTheCodeFails() = runTest {
        val h = harness(*emptyArray())
        h.signIn.start(kid)
        run(1_000)
        assertEquals(YouTubeSignInState.Failed(YOUTUBE_NETWORK_ERROR), h.states.last())
    }

    @Test
    fun networkFailureWhilePollingKeepsPolling() = runTest {
        val h = harness()
        h.api.failPollsWithIo = 2
        h.api.polls += listOf(DevicePoll.Granted(grant))
        h.signIn.start(kid)
        run(16_000)
        assertEquals(YouTubeSignInState.SignedIn("Test Channel"), h.states.last())
    }

    @Test
    fun grantWithoutARefreshTokenFails() = runTest {
        val h = harness()
        h.api.polls += listOf(DevicePoll.Granted(grant.copy(refreshToken = null)))
        h.signIn.start(kid)
        run(6_000)
        assertEquals(YouTubeSignInState.Failed(YOUTUBE_NO_LASTING_ACCESS), h.states.last())
        assertTrue(h.saved.isEmpty())
    }

    @Test
    fun titleLookupFailureStillSignsIn() = runTest {
        val h = harness()
        h.title = { throw IOException("down") }
        h.api.polls += listOf(DevicePoll.Granted(grant))
        h.signIn.start(kid)
        run(6_000)
        assertEquals(YouTubeSignInState.SignedIn(null), h.states.last())
        assertEquals(listOf(Triple(kid, grant, null as String?)), h.saved)
    }

    @Test
    fun cancelStopsPolling() = runTest {
        val h = harness()
        h.signIn.start(kid)
        run(6_000)
        h.signIn.cancel()
        run(60_000)
        assertEquals(1, h.api.pollTimes.size)
        assertEquals(YouTubeSignInState.Idle, h.states.last())
    }
}
