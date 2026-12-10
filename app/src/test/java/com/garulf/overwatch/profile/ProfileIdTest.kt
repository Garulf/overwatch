package com.garulf.overwatch.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileIdTest {
    @Test
    fun ownerIdIsOwner() {
        assertEquals("owner", OWNER_PROFILE.value)
        assertTrue(OWNER_PROFILE.isOwner)
        assertFalse(ProfileId("p00000001").isOwner)
    }
}
