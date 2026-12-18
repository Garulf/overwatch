package com.garulf.overwatch.settings

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPermissionsTest {
    private val kid = OWNER_SEED.copy(id = ProfileId("p00000002"), name = "Kid")
    private val teen = OWNER_SEED.copy(id = ProfileId("p00000003"), name = "Teen")
    private val owner = OWNER_SEED.copy(pinHash = "hash")
    private val people = listOf(owner, kid, teen)

    @Test
    fun defaultsLockWhatTheOwnerPinGuardedBefore() {
        val access = settingsAccess(kid.id, people, SettingsLocks())
        assertEquals(
            setOf(SettingsArea.HOME_ROWS, SettingsArea.INTEGRATIONS, SettingsArea.BACKUP, SettingsArea.DEVICE, SettingsArea.SYSTEM),
            SettingsArea.entries.filter(access::isLocked).toSet(),
        )
    }

    @Test
    fun ownerCanChangeEverything() {
        val access = settingsAccess(OWNER_PROFILE, people, SettingsLocks(locked = SettingsArea.entries.toSet()))
        assertTrue(SettingsArea.entries.all(access::canChange))
    }

    @Test
    fun allowedPeopleChangeLockedAreasAndOthersDoNot() {
        val locks = SettingsLocks(locked = setOf(SettingsArea.DISPLAY, SettingsArea.APPEARANCE), allowed = setOf(teen.id))
        assertTrue(settingsAccess(teen.id, people, locks).canChange(SettingsArea.DISPLAY))
        assertFalse(settingsAccess(kid.id, people, locks).canChange(SettingsArea.DISPLAY))
        assertTrue(settingsAccess(kid.id, people, locks).canChange(SettingsArea.NOTIFICATIONS))
    }

    @Test
    fun nothingIsLockedWhileTheOwnerHasNoPin() {
        val locks = SettingsLocks(locked = SettingsArea.entries.toSet())
        val access = settingsAccess(kid.id, listOf(OWNER_SEED, kid), locks)
        assertTrue(SettingsArea.entries.all(access::canChange))
    }

    @Test
    fun noActivePersonIsTreatedAsAGuest() {
        assertTrue(settingsAccess(null, people, SettingsLocks()).isLocked(SettingsArea.DEVICE))
    }

    @Test
    fun lockedAreasRoundTripAndIgnoreUnknownNames() {
        val areas = setOf(SettingsArea.DISPLAY, SettingsArea.BACKUP)
        assertEquals(areas, decodeLockedAreas(encodeLockedAreas(areas)))
        assertEquals(emptySet<SettingsArea>(), decodeLockedAreas(encodeLockedAreas(emptySet())))
        assertEquals(setOf(SettingsArea.DISPLAY), decodeLockedAreas("DISPLAY,SOMETHING_NEW"))
        assertEquals(DEFAULT_LOCKED_AREAS, decodeLockedAreas(null))
    }
}
