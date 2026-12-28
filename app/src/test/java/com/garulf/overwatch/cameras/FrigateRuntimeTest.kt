package com.garulf.overwatch.cameras

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.sync.ManagedPoll
import com.garulf.overwatch.sync.ManagedView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class FrigateRuntimeTest {
    private val frigate = FakeFrigate()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            transform(data.value).also { data.value = it }
    }
    private val person = ProfileId("p00000002")
    private val people = setOf(person)
    private var now = 0L

    private fun runtime() = FrigateRuntime(scope, store) { now }
    private fun address() = frigate.server.url("/").toString()

    @After
    fun tearDown() {
        scope.cancel()
        frigate.server.shutdown()
    }

    private suspend fun FrigateRuntime.connected() = apply {
        assertEquals(FrigateConnect.Connected, connect(address(), TEST_USER, TEST_PHRASE))
    }

    private suspend fun awaitGrant(runtime: FrigateRuntime, rejected: String? = null, accept: (CameraGrant) -> Boolean = { true }) =
        withTimeout(5_000) {
            var grant = runtime.grantFor(person, people, rejected)
            while (grant == null || !accept(grant)) {
                delay(20)
                grant = runtime.grantFor(person, people, rejected)
            }
            grant
        }

    @Test
    fun theConnectionSurvivesARestart() = runBlocking {
        frigate.role = "admin"
        runtime().connected()
        val next = runtime()
        val session = withTimeout(5_000) { next.session.first { it != null }!! }
        assertEquals(2, session.cameras().size)
        assertTrue(withTimeout(5_000) { next.details.first { it != null }!! }.admin)
        next.disconnect()
        assertTrue(store.data.value.asMap().isEmpty())
        assertNull(withTimeout(5_000) { next.session.first { it == null } })
    }

    @Test
    fun aFailedConnectKeepsTheOldConnection() = runBlocking {
        val runtime = runtime().connected()
        val saved = store.data.value
        assertTrue(runtime.connect(address(), TEST_USER, "wrong") is FrigateConnect.Failed)
        assertTrue(runtime.connect("http://192.168.1.10:5000", TEST_USER, TEST_PHRASE) is FrigateConnect.Failed)
        assertEquals(saved, store.data.value)
        assertNotNull(runtime.grantFor(person, people))
    }

    @Test
    fun aSelfSignedServerIsOnlyUsedAfterTrust() = runBlocking {
        val held = HeldCertificate.Builder().commonName("*").build()
        frigate.server.useHttps(HandshakeCertificates.Builder().heldCertificate(held).build().sslSocketFactory(), false)
        val runtime = runtime()
        val answer = runtime.connect(address(), TEST_USER, TEST_PHRASE) as FrigateConnect.Untrusted
        assertEquals(held.certificate.fingerprint(), answer.fingerprint)
        assertEquals(0, frigate.logins.get())
        assertTrue(store.data.value.asMap().isEmpty())
        assertEquals(FrigateConnect.Connected, runtime.connect(address(), TEST_USER, TEST_PHRASE, answer.fingerprint))
        assertEquals(answer.fingerprint, runtime.grantFor(person, people)?.fingerprint)
    }

    @Test
    fun onlyAllowedPeopleGetAGrantAndItHoldsNoPassword() = runBlocking {
        val runtime = runtime().connected()
        assertNull(runtime.grantFor(person, emptySet()))
        val grant = runtime.grantFor(person, people)
        val reply = Json.encodeToString(ManagedView(cameras = grant))
        assertTrue(frigate.accepted!! in reply)
        assertFalse(TEST_PHRASE in reply)
        assertFalse("\"user\"" in reply)
        assertFalse(frigate.accepted!! in ManagedView(cameras = grant).toString())
        assertEquals(grant, Json.decodeFromString<ManagedView>(reply).cameras)
        assertNull(Json.decodeFromString<ManagedView>("{\"enabled\":true}").cameras)
        assertNull(Json.decodeFromString<ManagedPoll>("{\"ready\":true,\"outgoing\":[]}").rejectedCameraToken)
    }

    @Test
    fun aRejectedGrantIsReplacedByANewLogin() = runBlocking {
        val runtime = runtime().connected()
        val old = runtime.grantFor(person, people)!!
        val fresh = awaitGrant(runtime, old.token) { it.token != old.token }
        assertNotEquals(old.token, fresh.token)
        assertEquals(2, frigate.logins.get())
        assertEquals(fresh.token, runtime.grantFor(person, people, old.token)?.token)
        assertEquals(2, frigate.logins.get())
    }

    @Test
    fun aGrantWaitsForTheFirstLoginAfterARestart() = runBlocking {
        runtime().connected()
        val next = runtime()
        withTimeout(5_000) { next.session.first { it != null } }
        assertNull(next.grantFor(person, people))
        val grant = awaitGrant(next)
        assertEquals(frigate.accepted, grant.token)
        assertEquals(2, frigate.logins.get())
    }

    @Test
    fun choosingAStreamKeepsTheSession() = runBlocking {
        val runtime = runtime().connected()
        val session = withTimeout(5_000) { runtime.session.first { it != null }!! }
        runtime.setOverview("porch", "porch_sub")
        assertSame(session, runtime.session.value)
        assertEquals(mapOf("porch" to "porch_sub"), session.overview.value)
        assertEquals(mapOf("porch" to "porch_sub"), runtime.grantFor(person, people)?.overview)
    }
}
