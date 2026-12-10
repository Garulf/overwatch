package com.garulf.overwatch.profile

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.core.DataStore
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.settings.SettingsStore
import com.garulf.overwatch.settings.TemperatureUnit
import java.io.File
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileRepositoryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val erased = mutableListOf<ProfileId>()
    private val hasher = PinHasher(iterations = 10_000)

    @After
    fun tearDown() = scope.coroutineContext[Job]!!.cancel()

    private fun dataStore(name: String): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(produceFile = { File(folder.root, "$name.preferences_pb") })

    private val sessionStore by lazy { dataStore("session") }
    private val settingsStore by lazy { dataStore("settings") }
    private val settings by lazy { SettingsStore(settingsStore, TemperatureUnit.CELSIUS) }
    private val session by lazy { ProfileSession(sessionStore, settings.profiles, scope) }
    private val repository by lazy {
        ProfileRepository(settings, session, { erased += it; session.forget(it) }, hasher, Random(1), Dispatchers.Unconfined)
    }

    private suspend fun profiles() = repository.profiles.first()

    private suspend fun awaitActive(id: ProfileId) = withTimeout(5_000) { session.active.first { it == id } }

    private suspend fun storedActiveId() = sessionStore.data.first()[SessionKeys.ACTIVE_PROFILE_ID]

    private suspend fun addDone(name: String) = (repository.add(name) as ProfileChange.Done).profile

    @Test
    fun addCreatesEmptyProfile() = runBlocking {
        val added = addDone("Test Person")

        assertNotEquals(OWNER_PROFILE, added.id)
        assertEquals("Test Person", added.name)
        assertNull(added.pinHash)
        assertNull(added.plexUser)
        assertEquals(AvatarArt.SUN, added.avatar)
        assertEquals(AccentColor.ORANGE, added.accent)
        assertEquals(listOf(OWNER_PROFILE, added.id), profiles().map { it.id })
    }

    @Test
    fun addRejectsDuplicateAndLongNames() = runBlocking {
        addDone("Test Person")

        assertEquals(
            ProfileChange.Invalid("Someone on this TV already has that name."),
            repository.add("test person"),
        )
        assertEquals(ProfileChange.Invalid("That name is too long."), repository.add("x".repeat(21)))
        assertEquals(ProfileChange.Invalid("Enter a name."), repository.add("  "))
        assertEquals(2, profiles().size)
    }

    @Test
    fun addStopsAtSix() = runBlocking {
        repeat(5) { addDone("Person $it") }

        assertEquals(ProfileChange.Invalid("This TV has 6 people. Remove one first."), repository.add("One more"))
        assertEquals(6, profiles().size)
    }

    @Test
    fun renameChecksOthers() = runBlocking {
        val kid = addDone("Test Kid")

        assertEquals(
            ProfileChange.Invalid("Someone on this TV already has that name."),
            repository.rename(kid.id, "owner"),
        )
        assertEquals(ProfileChange.Done(kid.copy(name = "Test Kid")), repository.rename(kid.id, "  Test Kid "))
        val renamed = repository.rename(kid.id, "Kid Two") as ProfileChange.Done
        assertEquals("Kid Two", renamed.profile.name)
        assertEquals("Kid Two", profiles().last().name)
    }

    @Test
    fun setAvatarAndAccent() = runBlocking {
        val kid = addDone("Test Kid")

        repository.setAvatar(kid.id, AvatarArt.CITY)
        repository.setAccent(kid.id, AccentColor.PINK)

        val stored = profiles().last()
        assertEquals(AvatarArt.CITY, stored.avatar)
        assertEquals(AccentColor.PINK, stored.accent)
    }

    @Test
    fun setPinStoresHashNotPin() = runBlocking {
        val kid = addDone("Test Kid")

        repository.setPin(kid.id, "1234")

        val raw = settingsStore.data.first()[SettingsKeys.PROFILES_JSON]!!
        assertFalse(raw.contains("1234"))
        val hash = profiles().last().pinHash!!
        assertTrue(hasher.verify("1234", hash))
        assertFalse(hasher.verify("0000", hash))
    }

    @Test
    fun removePin() = runBlocking {
        val kid = addDone("Test Kid")
        repository.setPin(kid.id, "1234")

        repository.removePin(kid.id)

        assertNull(profiles().last().pinHash)
    }

    @Test
    fun removeErasesDataAndFallsBackToOwner() = runBlocking {
        val kid = addDone("Test Kid")
        repository.switchTo(kid.id)
        awaitActive(kid.id)

        assertTrue(repository.remove(kid.id))

        assertEquals(listOf(kid.id), erased)
        assertEquals(listOf(OWNER_PROFILE), profiles().map { it.id })
        awaitActive(OWNER_PROFILE)
        assertEquals(OWNER_PROFILE.value, storedActiveId())
    }

    @Test
    fun removingAnotherProfileKeepsTheActiveOne() = runBlocking {
        val kid = addDone("Test Kid")
        val other = addDone("Test Person")
        repository.switchTo(other.id)
        awaitActive(other.id)

        assertTrue(repository.remove(kid.id))

        assertEquals(other.id.value, storedActiveId())
        awaitActive(other.id)
        Unit
    }

    @Test
    fun ownerCannotBeRemoved() = runBlocking {
        assertFalse(repository.remove(OWNER_PROFILE))

        assertTrue(erased.isEmpty())
        assertEquals(listOf(OWNER_PROFILE), profiles().map { it.id })
    }

    @Test
    fun linkPlexUser() = runBlocking {
        val kid = addDone("Test Kid")
        val link = PlexUserLink(1002, "test-uuid-2", "Test Kid", admin = false)

        repository.linkPlexUser(kid.id, link)
        assertEquals(link, profiles().last().plexUser)

        repository.linkPlexUser(kid.id, null)
        assertNull(profiles().last().plexUser)
    }
}
