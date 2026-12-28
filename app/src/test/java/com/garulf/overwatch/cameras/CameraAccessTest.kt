package com.garulf.overwatch.cameras

import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CameraAccessTest {
    private val owner = OWNER_SEED.copy(pinHash = "hash")
    private val kid = OWNER_SEED.copy(id = ProfileId("p00000002"), name = "Test Kid")
    private val shared = SettingsLocks(cameraViewers = setOf(kid.id))
    private val grant = CameraGrant("https://192.168.1.10:8971/", "AA:BB", "first")

    private fun session(token: String = "token"): FrigateSession {
        val address = frigateAddress("http://192.168.1.10:8971")
        return FrigateSession(address, frigateHttp(address, null), object : FrigateTokens {
            override fun current() = token
            override fun renew(rejected: String): String? = null
        })
    }

    @Test
    fun onlyTheOwnerHasAccessUntilTheyShareIt() {
        assertEquals(setOf(owner.id), peopleWithCameras(listOf(owner, kid), SettingsLocks()))
        assertEquals(setOf(owner.id, kid.id), peopleWithCameras(listOf(owner, kid), shared))
    }

    @Test
    fun changingLockedSettingsGivesNoCameras() {
        val locks = SettingsLocks(locked = emptySet<SettingsArea>(), allowed = setOf(kid.id))
        assertEquals(setOf(owner.id), peopleWithCameras(listOf(owner, kid), locks))
    }

    @Test
    fun nobodyHasAccessWithoutAnOwnerPin() {
        val people = listOf(owner.copy(pinHash = null), kid.copy(pinHash = "hash"))
        assertTrue(peopleWithCameras(people, shared).isEmpty())
    }

    @Test
    fun aRemovedPersonHasNoAccess() {
        assertEquals(setOf(owner.id), peopleWithCameras(listOf(owner), shared))
    }

    @Test
    fun revokedWhileOpen() = runTest {
        val viewer = MutableStateFlow<ProfileId?>(null)
        val people = MutableStateFlow(listOf(owner, kid))
        val locks = MutableStateFlow(shared)
        val connection = MutableStateFlow<FrigateSession?>(session())
        val allowed = combine(people, locks, ::peopleWithCameras)
        val access = CameraAccess(connection, mainUserAccess(viewer, allowed), backgroundScope)
        runCurrent()
        assertNull(access.current.value)

        viewer.value = kid.id
        runCurrent()
        assertSame(connection.value, access.current.value)
        locks.value = SettingsLocks()
        runCurrent()
        assertNull(access.current.value)

        viewer.value = owner.id
        runCurrent()
        assertNotNull(access.current.value)
        people.value = listOf(owner.copy(pinHash = null), kid)
        runCurrent()
        assertNull(access.current.value)

        people.value = listOf(owner, kid)
        runCurrent()
        assertNotNull(access.current.value)
        viewer.value = null
        runCurrent()
        assertNull(access.current.value)

        viewer.value = owner.id
        connection.value = null
        runCurrent()
        assertNull(access.current.value)
    }

    @Test
    fun theBridgeKnowsWhileCamerasAreOpen() = runTest {
        val access = CameraAccess(MutableStateFlow(null), MutableStateFlow(true), backgroundScope)
        val page = launch { access.whileOpen { awaitCancellation() } }
        runCurrent()
        assertTrue(access.inUse)
        page.cancel()
        runCurrent()
        assertFalse(access.inUse)
    }

    @Test
    fun aRepeatedGrantKeepsTheSameSession() = runTest {
        val granted = GrantedCameras(backgroundScope)
        granted.receive(grant)
        val first = granted.session.value
        assertNotNull(first)
        granted.receive(grant.copy())
        assertSame(first, granted.session.value)
        granted.receive(grant.copy(token = "second", overview = mapOf("porch" to "porch_sub")))
        assertSame(first, granted.session.value)
        assertEquals(mapOf("porch" to "porch_sub"), first!!.overview.value)
        granted.receive(grant.copy(fingerprint = "CC:DD"))
        assertNotSame(first, granted.session.value)
    }

    @Test
    fun aGrantEndsWithoutNewPollsOrWhenThePollBringsNone() = runTest {
        val granted = GrantedCameras(backgroundScope)
        granted.receive(grant)
        repeat(3) {
            advanceTimeBy(8_000)
            granted.receive(grant)
        }
        advanceTimeBy(11_000)
        assertNotNull(granted.session.value)
        advanceTimeBy(2_000)
        assertNull(granted.session.value)

        granted.receive(grant, inUse = true)
        advanceTimeBy(5_001)
        assertNull(granted.session.value)
        granted.receive(grant)
        granted.receive(null)
        assertNull(granted.session.value)
    }
}
