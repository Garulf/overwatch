package com.garulf.overwatch.household.ui

import androidx.compose.ui.graphics.toArgb
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Test

class HouseholdPresenceColorTest {
    @Test
    fun barColoursFollowPresence() {
        assertEquals(0xFF59BF40.toInt(), presenceColor(HouseholdPresence.LIVE).toArgb())
        assertEquals(0xFF4CB4FF.toInt(), presenceColor(HouseholdPresence.ONLINE).toArgb())
        assertEquals(0xFF67707B.toInt(), presenceColor(HouseholdPresence.OFFLINE).toArgb())
    }

    @Test
    fun offlineStatusTextIsLighterThanItsBar() {
        assertEquals(0xFF8B929A.toInt(), presenceTextColor(HouseholdPresence.OFFLINE).toArgb())
        assertEquals(presenceColor(HouseholdPresence.LIVE), presenceTextColor(HouseholdPresence.LIVE))
        assertEquals(presenceColor(HouseholdPresence.ONLINE), presenceTextColor(HouseholdPresence.ONLINE))
    }

    @Test
    fun nameColoursFollowPresence() {
        assertEquals(0xFFC2FFB3.toInt(), presenceNameColor(HouseholdPresence.LIVE).toArgb())
        assertEquals(0xFFB3DFFF.toInt(), presenceNameColor(HouseholdPresence.ONLINE).toArgb())
        assertEquals(0xFFB8BCBF.toInt(), presenceNameColor(HouseholdPresence.OFFLINE).toArgb())
    }

    @Test
    fun statusTagIsPerProfile() {
        assertEquals("household-status-abc", householdStatusTag(ProfileId("abc")))
    }
}
