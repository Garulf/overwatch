package com.garulf.overwatch.profile

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfileTest {
    private fun person(n: Int, name: String = "Person $n") = Profile(
        id = ProfileId("p%08d".format(n)),
        name = name,
        avatar = AvatarArt.SUN,
        accent = AccentColor.GREEN,
        pinHash = null,
        plexUser = null,
    )

    @Test
    fun ownerSeedValues() {
        assertEquals(OWNER_PROFILE, OWNER_SEED.id)
        assertEquals("Owner", OWNER_SEED.name)
        assertEquals(AvatarArt.ORBIT, OWNER_SEED.avatar)
        assertEquals(AccentColor.BLUE, OWNER_SEED.accent)
        assertFalse(OWNER_SEED.hasPin)
        assertNull(OWNER_SEED.plexUser)
    }

    @Test
    fun storedRoundTrip() {
        val profile = person(1, "Test Person").copy(
            pinHash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY",
            plexUser = PlexUserLink(1002, "test-uuid-2", "Test Kid", admin = false),
        )
        assertEquals(profile, profile.toStored().toProfile())
        assertTrue(profile.hasPin)
    }

    @Test
    fun unknownAvatarAndAccentFallBack() {
        val stored = StoredProfile(id = "p00000001", name = "Test Person", avatar = "PLAID", accent = "TEAL")
        val profile = stored.toProfile()!!
        assertEquals(AvatarArt.ORBIT, profile.avatar)
        assertEquals(AccentColor.BLUE, profile.accent)
    }

    @Test
    fun blankIdOrNameIsDropped() {
        assertNull(StoredProfile(id = " ", name = "Test Person", avatar = "SUN", accent = "BLUE").toProfile())
        assertNull(StoredProfile(id = "p00000001", name = "", avatar = "SUN", accent = "BLUE").toProfile())
    }

    @Test
    fun normalizeKeepsOwnerFirstAndDedups() {
        val owner = OWNER_SEED.copy(name = "Test Owner")
        val result = normalizeProfiles(listOf(person(1), owner, person(1, "Dupe"), person(2)))
        assertEquals(listOf(OWNER_PROFILE, person(1).id, person(2).id), result.map { it.id })
        assertEquals("Test Owner", result.first().name)
        assertEquals("Person 1", result[1].name)
    }

    @Test
    fun normalizeSeedsMissingOwner() {
        val result = normalizeProfiles(listOf(person(1)))
        assertEquals(OWNER_SEED, result.first())
        assertEquals(2, result.size)
        assertEquals(listOf(OWNER_SEED), normalizeProfiles(emptyList()))
    }

    @Test
    fun normalizeCapsAtSix() {
        val result = normalizeProfiles((1..9).map { person(it) })
        assertEquals(MAX_PROFILES, result.size)
        assertEquals(OWNER_PROFILE, result.first().id)
    }

    @Test
    fun nameChecks() {
        val others = listOf(OWNER_SEED, person(1, "Test Person"))
        assertEquals(NameCheck.Invalid("Enter a name."), checkName("  ", others))
        assertEquals(NameCheck.Invalid("That name is too long."), checkName("a".repeat(21), others))
        assertEquals(
            NameCheck.Invalid("Someone on this TV already has that name."),
            checkName("test person", others),
        )
        assertEquals(NameCheck.Ok("Sam"), checkName("  Sam ", others))
        assertEquals(NameCheck.Ok("a".repeat(20)), checkName("a".repeat(20), others))
    }

    @Test
    fun initials() {
        assertEquals("S", initialOf("sam"))
        assertEquals("\u00CB", initialOf("  \u00EBlla"))
        assertEquals("4", initialOf("42"))
        assertEquals("?", initialOf(""))
        assertEquals("?", initialOf(" - "))
    }

    @Test
    fun newIdAvoidsTaken() {
        val first = newProfileId(Random(7), emptySet())
        val next = newProfileId(Random(7), setOf(first.value))
        assertTrue(Regex("^p[0-9a-f]{8}$").matches(first.value))
        assertTrue(Regex("^p[0-9a-f]{8}$").matches(next.value))
        assertTrue(first != next)
    }

    @Test
    fun profileToStringHidesPinHash() {
        val hash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
        val profile = person(1).copy(pinHash = hash)
        assertTrue(profile.toString().contains("pinHash=***"))
        assertFalse(profile.toString().contains("pbkdf2"))
        assertTrue(profile.toStored().toString().contains("pinHash=***"))
        assertFalse(profile.toStored().toString().contains("pbkdf2"))
    }
}
