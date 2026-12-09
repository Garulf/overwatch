package com.garulf.overwatch.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class ProfileIdTest {
    @Test
    fun defaultProfileIsOwner() {
        assertEquals("owner", DEFAULT_PROFILE.value)
    }
}
