package com.garulf.overwatch.plex

import com.garulf.overwatch.settings.PlexSecrets
import java.io.IOException
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class PlexSignInTest {
    private val machineId = "0123456789abcdef0123456789abcdef01234567"
    private val lan = "http://192.168.1.10:32400"
    private val epoch = 1_800_000_000_000L
    private val lifetimeMs = 15 * 60_000L

    private class FakeTv(private val now: () -> Long, private val lifetimeMs: Long) : PlexTvApi {
        val codes = ArrayDeque(listOf("ABCD", "EFGH", "JKLM"))
        val polls = ArrayDeque<() -> String?>()
        var createCalls = 0
        var pollCalls = 0
        var createFailure: IOException? = null
        var resourcesFailure: IOException? = null
        var resources = emptyList<PlexResource>()

        override suspend fun createPin(): PlexPin {
            createCalls++
            createFailure?.let { throw it }
            return PlexPin(100L + createCalls, codes.removeFirst(), null, now() + lifetimeMs)
        }

        override suspend fun pollPin(id: Long): PlexPin {
            pollCalls++
            val token = polls.removeFirstOrNull()?.invoke()
            return PlexPin(id, "ABCD", token, now() + lifetimeMs)
        }

        override suspend fun homeUsers(accountToken: String): List<PlexHomeUser> = error("unused")
        override suspend fun switchUser(accountToken: String, uuid: String, pin: String?): String = error("unused")
        override suspend fun resources(accountToken: String): List<PlexResource> {
            resourcesFailure?.let { throw it }
            return resources
        }
    }

    private class Harness(
        val tv: FakeTv,
        val signIn: PlexSignIn,
        val states: MutableList<SignInState>,
        val saved: MutableList<Pair<PlexServerConfig, PlexSecrets>>,
    )

    private fun resource(id: String = machineId, name: String = "Test Server") = PlexResource(
        name = name, provides = "server", owned = true, accessToken = "test-server-token", clientIdentifier = id,
        connections = listOf(PlexConnection("http", "192.168.1.10", 32400, lan, local = true)),
    )

    private fun TestScope.harness(reachable: Boolean = true): Harness {
        val clock = { epoch + testScheduler.currentTime }
        val tv = FakeTv(clock, lifetimeMs).apply { resources = listOf(resource()) }
        val saved = mutableListOf<Pair<PlexServerConfig, PlexSecrets>>()
        val signIn = PlexSignIn(
            tv = tv,
            prober = ConnectionProber({ uri -> if (reachable && uri == lan) machineId else null }),
            save = { config, secrets -> saved += config to secrets },
            clock = clock,
            scope = backgroundScope,
            pollMs = 2_000,
        )
        val states = mutableListOf<SignInState>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { signIn.state.collect { states += it } }
        return Harness(tv, signIn, states, saved)
    }

    @Test
    fun showsCodeThenConnects() = runTest {
        val h = harness()
        h.tv.polls += listOf({ null }, { null }, { "test-account-token" })
        h.signIn.start()
        advanceTimeBy(7_000)
        runCurrent()
        assertEquals(
            listOf(
                SignInState.Idle,
                SignInState.RequestingCode,
                SignInState.ShowCode("ABCD", epoch + lifetimeMs),
                SignInState.FindingServer,
                SignInState.Connected("Test Server"),
            ),
            h.states,
        )
        val (config, secrets) = h.saved.single()
        assertEquals(machineId, config.machineId)
        assertEquals(lan, config.preferredUri)
        assertEquals(PlexSecrets("test-account-token", "test-server-token"), secrets)
    }

    @Test
    fun expiredPinRequestsNewCode() = runTest {
        val h = harness()
        h.signIn.start()
        advanceTimeBy(lifetimeMs + 3_000)
        runCurrent()
        assertEquals(2, h.tv.createCalls)
        val codes = h.states.filterIsInstance<SignInState.ShowCode>().map { it.code }
        assertEquals(listOf("ABCD", "EFGH"), codes)
    }

    @Test
    fun cancelStopsPolling() = runTest {
        val h = harness()
        h.signIn.start()
        advanceTimeBy(5_000)
        runCurrent()
        h.signIn.cancel()
        val before = h.tv.pollCalls
        advanceTimeBy(60_000)
        runCurrent()
        assertEquals(before, h.tv.pollCalls)
        assertEquals(SignInState.Idle, h.signIn.state.value)
    }

    @Test
    fun nothingSavedWithoutReachableServer() = runTest {
        val h = harness(reachable = false)
        h.tv.polls += { "test-account-token" }
        h.signIn.start()
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(SignInState.Failed(PLEX_SERVER_UNREACHABLE), h.signIn.state.value)
        assertEquals("Found your server but couldn't connect to it from this TV.", PLEX_SERVER_UNREACHABLE)
        assertTrue(h.saved.isEmpty())
    }

    @Test
    fun twoServersAskToChoose() = runTest {
        val h = harness()
        h.tv.resources = listOf(resource(name = "Test Server"), resource(id = "other", name = "Other"))
        h.tv.polls += { "test-account-token" }
        h.signIn.start()
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(
            SignInState.ChooseServer(listOf(ServerChoice(machineId, "Test Server"), ServerChoice("other", "Other"))),
            h.signIn.state.value,
        )
        assertTrue(h.saved.isEmpty())
        h.signIn.choose(machineId)
        runCurrent()
        assertEquals(SignInState.Connected("Test Server"), h.signIn.state.value)
        assertEquals(machineId, h.saved.single().first.machineId)
    }

    @Test
    fun noOwnedServerFails() = runTest {
        val h = harness()
        h.tv.resources = listOf(resource().copy(owned = false))
        h.tv.polls += { "test-account-token" }
        h.signIn.start()
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(SignInState.Failed("No Plex server found on this account."), h.signIn.state.value)
        assertTrue(h.saved.isEmpty())
    }

    @Test
    fun networkErrorBeforeTokenFails() = runTest {
        val h = harness()
        h.tv.createFailure = IOException("down")
        h.signIn.start()
        runCurrent()
        assertEquals(
            SignInState.Failed("Couldn't reach plex.tv. Check the network and try again."),
            h.signIn.state.value,
        )
    }

    @Test
    fun resourcesFailureFails() = runTest {
        val h = harness()
        h.tv.resourcesFailure = IOException("down")
        h.tv.polls += { "test-account-token" }
        h.signIn.start()
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(SignInState.Failed(PLEX_NETWORK_ERROR), h.signIn.state.value)
    }

    @Test
    fun pollErrorRetries() = runTest {
        val h = harness()
        h.tv.polls += listOf({ throw IOException("blip") }, { "test-account-token" })
        h.signIn.start()
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(SignInState.Connected("Test Server"), h.signIn.state.value)
    }

    @Test
    fun unauthorizedPollFails() = runTest {
        val h = harness()
        h.tv.polls += { throw PlexUnauthorizedException() }
        h.signIn.start()
        advanceTimeBy(3_000)
        runCurrent()
        assertEquals(SignInState.Failed(PLEX_NETWORK_ERROR), h.signIn.state.value)
    }
}
