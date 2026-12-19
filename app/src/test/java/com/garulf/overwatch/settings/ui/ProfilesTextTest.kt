package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import org.junit.Assert.assertEquals
import org.junit.Test

class ProfilesTextTest {
    private val hash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, null, null)

    @Test
    fun headerPerRole() {
        assertEquals("Owner \u00B7 owner, all settings unlocked", settingsHeader(OWNER_SEED, ownerHasPin = true))
        assertEquals("Test Person \u00B7 some settings need the owner's PIN", settingsHeader(person, ownerHasPin = true))
        assertEquals("Test Person", settingsHeader(person, ownerHasPin = false))
    }

    @Test
    fun rowSubtitles() {
        assertEquals("Owner \u00B7 No PIN", profileRowSubtitle(OWNER_SEED))
        assertEquals("Owner \u00B7 PIN on", profileRowSubtitle(OWNER_SEED.copy(pinHash = hash)))
        assertEquals("No PIN", profileRowSubtitle(person))
        assertEquals("PIN on", profileRowSubtitle(person.copy(pinHash = hash)))
    }

    @Test
    fun removePromptNamesPairedTvs() {
        assertEquals(
            "Their shelf, pins and links on this TV are deleted. Their accounts in other apps are untouched.",
            removePrompt("Mia", emptyList()),
        )
        assertEquals(
            "Mia is also removed from Bedroom and Den. Their shelf, pins and links on these TVs are deleted. " +
                "Offline TVs update when they reconnect. Their accounts in other apps are untouched.",
            removePrompt("Mia", listOf("Bedroom", "Den")),
        )
        assertEquals("Bedroom", tvList(listOf("Bedroom")))
        assertEquals("Bedroom and Den", tvList(listOf("Bedroom", "Den")))
        assertEquals("Bedroom, Den and Kitchen", tvList(listOf("Bedroom", "Den", "Kitchen")))
    }

    @Test
    fun plexUserValues() {
        assertEquals("Not linked", plexUserValue(person))
        assertEquals("Account owner", plexUserValue(person.copy(plexUser = PlexUserLink(1001, "test-uuid-1", "Test Owner", true))))
        assertEquals("Test Kid", plexUserValue(person.copy(plexUser = PlexUserLink(1002, "test-uuid-2", "Test Kid", false))))
    }
}
