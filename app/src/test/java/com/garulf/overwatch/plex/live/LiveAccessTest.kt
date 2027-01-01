package com.garulf.overwatch.plex.live

import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.SettingsLocks
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LiveAccessTest {
    private val owner = OWNER_SEED
    private val kid = OWNER_SEED.copy(id = ProfileId("p00000002"), name = "Test Kid")
    private val shared = SettingsLocks(liveViewers = setOf(kid.id))

    @Test
    fun nobodyHasLiveTvWhileItIsOff() {
        assertEquals(emptySet<ProfileId>(), peopleWithLiveTv(listOf(owner, kid), shared, on = false))
    }

    @Test
    fun othersNeedTheOwnersPermission() {
        assertEquals(setOf(owner.id), peopleWithLiveTv(listOf(owner, kid), SettingsLocks(), on = true))
        assertEquals(setOf(owner.id, kid.id), peopleWithLiveTv(listOf(owner, kid), shared, on = true))
    }

    @Test
    fun otherPermissionsGiveNoLiveTv() {
        val locks = SettingsLocks(locked = emptySet(), allowed = setOf(kid.id), cameraViewers = setOf(kid.id))
        assertEquals(setOf(owner.id), peopleWithLiveTv(listOf(owner, kid), locks, on = true))
    }

    @Test
    fun aRemovedPersonHasNoLiveTv() {
        assertEquals(setOf(owner.id), peopleWithLiveTv(listOf(owner), shared, on = true))
    }

    @Test
    fun aGrantLastsOnlyWhileTheMainUserRepeatsIt() = runTest {
        val grant = LiveGrant(backgroundScope)
        assertFalse(grant.allowed.value)
        grant.receive(true)
        advanceTimeBy(LIVE_GRANT_LEASE_MS - 1)
        grant.receive(true)
        advanceTimeBy(LIVE_GRANT_LEASE_MS - 1)
        assertTrue(grant.allowed.value)
        advanceTimeBy(2)
        runCurrent()
        assertFalse(grant.allowed.value)
    }

    @Test
    fun theMainUserCanTakeItBackAtOnce() = runTest {
        val grant = LiveGrant(backgroundScope)
        grant.receive(true)
        grant.receive(false)
        assertFalse(grant.allowed.value)
    }
}
