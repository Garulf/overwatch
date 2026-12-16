package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.PlexSecrets
import java.io.IOException
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlexHomeLinkerTest {
    private val machineId = "0123456789abcdef0123456789abcdef01234567"
    private val person = ProfileId("p00000001")
    private val admin = PlexHomeUser(1001, "test-uuid-1", "Test Owner", admin = true)
    private val kid = PlexHomeUser(1002, "test-uuid-2", "Test Kid", restricted = true, protected = true)
    private val account = PlexAccount(
        PlexServerConfig(machineId, "Test Server", emptyList(), null),
        PlexSecrets("test-account-token", "test-server-token"),
    )

    private class FakeTv : PlexTvApi {
        var users = emptyList<PlexHomeUser>()
        var failure: Exception? = null
        var resources = emptyList<PlexResource>()
        val switches = mutableListOf<Triple<String, String, String?>>()
        val resourceTokens = mutableListOf<String>()

        override suspend fun createPin() = error("unused")
        override suspend fun pollPin(id: Long) = error("unused")
        override suspend fun resources(accountToken: String): List<PlexResource> {
            resourceTokens += accountToken
            return resources
        }
        override suspend fun homeUsers(accountToken: String): List<PlexHomeUser> {
            failure?.let { throw it }
            return users
        }
        override suspend fun switchUser(accountToken: String, uuid: String, pin: String?): String {
            switches += Triple(accountToken, uuid, pin)
            failure?.let { throw it }
            return "test-user-token"
        }
    }

    private class Saved {
        val tokens = mutableListOf<Pair<ProfileId, PlexProfileTokens?>>()
        val links = mutableListOf<Pair<ProfileId, PlexUserLink?>>()
    }

    private val tv = FakeTv()
    private val saved = Saved()

    private fun linker(signedIn: PlexAccount? = account) = PlexHomeLinker(
        account = flowOf(signedIn),
        tv = tv,
        saveTokens = { id, tokens -> saved.tokens += id to tokens },
        saveLink = { id, link -> saved.links += id to link },
    )

    private fun homeUserResources() = listOf(
        PlexResource(
            provides = "server", owned = false, accessToken = "test-server-token-2", clientIdentifier = machineId,
        ),
    )

    @Test
    fun adminLinkStoresNoTokens() = runTest {
        assertEquals(LinkResult.Linked, linker().link(person, admin, null))
        assertEquals(listOf<Pair<ProfileId, PlexProfileTokens?>>(person to null), saved.tokens)
        assertEquals(listOf<Pair<ProfileId, PlexUserLink?>>(person to PlexUserLink(1001, "test-uuid-1", "Test Owner", true)), saved.links)
        assertTrue(tv.switches.isEmpty())
    }

    @Test
    fun separateAndroidUserMustVerifyAProtectedAdminBeforeLinking() = runTest {
        val home = linker(account.copy(managedSecondary = true))
        val protectedAdmin = admin.copy(protected = true)
        assertEquals(LinkResult.WrongPin, home.link(OWNER_PROFILE, protectedAdmin, null))
        assertTrue(tv.switches.isEmpty())
        tv.failure = PlexPinRejectedException()
        assertEquals(LinkResult.WrongPin, home.link(OWNER_PROFILE, protectedAdmin, "0000"))
        assertTrue(saved.links.isEmpty())
        assertTrue(saved.tokens.isEmpty())
        tv.failure = null
        assertEquals(LinkResult.Linked, home.link(OWNER_PROFILE, protectedAdmin, "1234"))
        assertEquals(Triple("test-account-token", admin.uuid, "1234"), tv.switches.last())
        assertEquals(admin.uuid, saved.links.single().second?.uuid)
        assertNull(saved.tokens.single().second)
    }

    @Test
    fun homeUserLinkStoresTokens() = runTest {
        tv.resources = homeUserResources()
        assertEquals(LinkResult.Linked, linker().link(person, kid, "1234"))
        assertEquals(listOf(Triple("test-account-token", "test-uuid-2", "1234" as String?)), tv.switches)
        assertEquals(listOf("test-user-token"), tv.resourceTokens)
        assertEquals(
            listOf<Pair<ProfileId, PlexProfileTokens?>>(
                person to PlexProfileTokens("test-uuid-2", "test-user-token", "test-server-token-2"),
            ),
            saved.tokens,
        )
        assertEquals(PlexUserLink(1002, "test-uuid-2", "Test Kid", false), saved.links.single().second)
    }

    @Test
    fun wrongPin() = runTest {
        tv.failure = PlexPinRejectedException()
        assertEquals(LinkResult.WrongPin, linker().link(person, kid, "0000"))
        assertTrue(saved.tokens.isEmpty())
        assertTrue(saved.links.isEmpty())
    }

    @Test
    fun unreachable() = runTest {
        tv.failure = IOException("down")
        assertEquals(LinkResult.Unreachable, linker().link(person, kid, "1234"))
        assertEquals(HomeUsersResult.Unreachable, linker().users())
        assertTrue(saved.links.isEmpty())
    }

    @Test
    fun notSignedIn() = runTest {
        assertEquals(LinkResult.NotSignedIn, linker(signedIn = null).link(person, kid, "1234"))
        assertEquals(HomeUsersResult.NotSignedIn, linker(signedIn = null).users())
        tv.failure = PlexUnauthorizedException()
        assertEquals(HomeUsersResult.NotSignedIn, linker().users())
        assertEquals(LinkResult.NotSignedIn, linker().link(person, kid, null))
        assertTrue(saved.links.isEmpty())
    }

    @Test
    fun usersReturnsList() = runTest {
        tv.users = listOf(admin, kid)
        assertEquals(HomeUsersResult.Ok(listOf(admin, kid)), linker().users())
    }

    @Test
    fun unlinkClears() = runTest {
        linker().unlink(person)
        assertEquals(listOf<Pair<ProfileId, PlexProfileTokens?>>(person to null), saved.tokens)
        assertNull(saved.links.single().second)
    }
}
