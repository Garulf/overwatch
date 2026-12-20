package com.garulf.overwatch.profile

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.garulf.overwatch.settings.SecretKeys
import com.garulf.overwatch.settings.SettingsKeys
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProfileSessionTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val kid = Profile(ProfileId("p00000001"), "Test Kid", AvatarArt.SUN, AccentColor.GREEN, null, null)
    private val profiles = MutableStateFlow(listOf(OWNER_SEED, kid))

    @After
    fun cancelScope() = scope.cancel()

    private val store by lazy {
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "session.preferences_pb") })
    }

    private suspend fun storedActiveId() = store.data.first()[SessionKeys.ACTIVE_PROFILE_ID]

    private fun session() = ProfileSession(
        dataStore = store,
        profiles = profiles,
        scope = scope,
    )

    private suspend fun ProfileSession.awaitActive(id: ProfileId) = withTimeout(5_000) { active.first { it == id } }

    private suspend fun ProfileSession.awaitLocalViewer(id: ProfileId?) {
        withTimeout(5_000) { localViewer.first { it == id } }
    }

    @Test
    fun remoteSelectionResumesChosenPersonWithoutASecondPicker() = runBlocking {
        val session = session()
        session.requirePicker()
        session.markScreenOff(42)
        session.acceptSelection(kid.id)
        val restored = session()
        assertEquals(kid.id, restored.current())
        assertFalse(restored.settleWake(1) { it.screenOffAt != null })
    }

    @Test
    fun presenceRequiresWakeAndAnActualSelection() = runBlocking {
        val session = session()
        assertEquals(OWNER_PROFILE, session.current())
        assertFalse(session.settleWake(1) { false })
        withTimeout(5000) { session.managedReady.first { it } }
        assertNull(session.confirmed.value)
        session.confirmCurrent(OWNER_PROFILE)
        withTimeout(5000) { session.confirmed.first { it == OWNER_PROFILE } }
        session.markScreenOff(100)
        withTimeout(5000) { session.confirmed.first { it == null } }
        assertTrue(session.settleWake(1) { true })
        assertNull(session.confirmed.value)
        session.acceptSelection(kid.id)
        withTimeout(5000) { session.confirmed.first { it == kid.id } }
        profiles.value = listOf(OWNER_SEED)
        withTimeout(5000) { session.confirmed.first { it == null } }
        Unit
    }

    @Test
    fun singleOwnerCanWatchLocallyWithoutAdvertisingASelection() = runBlocking {
        profiles.value = listOf(OWNER_SEED)
        val session = session()
        assertEquals(OWNER_PROFILE, session.current())
        assertNull(session.localViewer.value)
        assertFalse(session.settleWake(1) { false })
        session.awaitLocalViewer(OWNER_PROFILE)
        assertNull(session.confirmed.value)
        assertNull(storedActiveId())

        session.markScreenOff(100)
        session.awaitLocalViewer(null)
        assertFalse(session.settleWake(1) { false })
        session.awaitLocalViewer(OWNER_PROFILE)
        session.requirePicker()
        session.awaitLocalViewer(null)
        session.pickCompleted()
        session.awaitLocalViewer(OWNER_PROFILE)

        profiles.value = listOf(OWNER_SEED.copy(pinHash = "set"))
        session.awaitLocalViewer(null)
        session.acceptSelection(OWNER_PROFILE)
        session.awaitLocalViewer(OWNER_PROFILE)
    }

    @Test
    fun localViewerNeverGuessesBetweenProfilesOrReplacesARemovedSelection() = runBlocking {
        profiles.value = listOf(OWNER_SEED)
        val session = session()
        session.settleWake(1) { false }
        session.awaitLocalViewer(OWNER_PROFILE)
        profiles.value = listOf(OWNER_SEED, kid)
        session.awaitLocalViewer(null)
        session.acceptSelection(OWNER_PROFILE)
        session.awaitLocalViewer(OWNER_PROFILE)
        session.setActive(kid.id)
        session.awaitLocalViewer(kid.id)
        profiles.value = listOf(OWNER_SEED)
        session.awaitActive(OWNER_PROFILE)
        session.awaitLocalViewer(null)
    }

    @Test
    fun storedSelectionAloneCannotAdvertiseAViewerOnRestart() = runBlocking {
        session().setActive(kid.id)
        val restored = session()
        assertEquals(kid.id, restored.current())
        assertNull(restored.confirmed.value)
        restored.settleWake(3) { false }
        withTimeout(5000) { restored.confirmed.first { it == kid.id } }
        restored.requirePicker()
        withTimeout(5000) { restored.confirmed.first { it == null } }
        Unit
    }

    @Test
    fun activeFallsBackToOwner() = runBlocking {
        val session = session()
        assertEquals(OWNER_PROFILE, session.current())
        session.setActive(kid.id)
        session.awaitActive(kid.id)
        assertEquals(kid.id, session.current())
    }

    @Test
    fun removedActiveFallsBackToOwner() = runBlocking {
        val session = session()
        session.setActive(kid.id)
        session.awaitActive(kid.id)
        profiles.value = listOf(OWNER_SEED)
        session.awaitActive(OWNER_PROFILE)
        assertEquals(OWNER_PROFILE, session.current())
    }

    @Test
    fun failuresRoundTripAndForget() = runBlocking {
        val session = session()
        session.setFailures(kid.id, PinFailures(5, 99))
        assertEquals(PinFailures(5, 99), session.failures(kid.id))
        session.forget(kid.id)
        assertNull(session.failures(kid.id))
    }

    @Test
    fun forgettingTheActiveProfileStoresTheOwner() = runBlocking {
        val session = session()
        session.setActive(kid.id)
        session.setFailures(kid.id, PinFailures(5, 99))
        session.awaitActive(kid.id)

        session.forget(kid.id)

        assertEquals(OWNER_PROFILE.value, storedActiveId())
        assertNull(session.failures(kid.id))
        session.awaitActive(OWNER_PROFILE)
        Unit
    }

    @Test
    fun forgettingAnotherProfileKeepsTheActiveOne() = runBlocking {
        val session = session()
        session.setActive(kid.id)
        session.awaitActive(kid.id)

        session.forget(ProfileId("p00000002"))

        assertEquals(kid.id.value, storedActiveId())
    }

    @Test
    fun screenOffKeepsFirstMark() = runBlocking {
        val session = session()
        session.markScreenOff(100)
        session.markScreenOff(200)
        assertEquals(100L, session.wakeMarks().screenOffAt)
    }

    @Test
    fun clearWakeMarksStoresBoot() = runBlocking {
        val session = session()
        session.markScreenOff(100)
        session.clearWakeMarks(bootCount = 7)
        assertEquals(WakeMarks(screenOffAt = null, bootCount = 7), session.wakeMarks())
    }

    @Test
    fun managedReturnRequiresPickingEvenAfterProcessRestart() = runBlocking {
        session().requirePicker()
        val recreated = session()
        assertTrue(recreated.settleWake(1) { false })
        assertTrue(recreated.settleWake(1) { false })
        recreated.pickCompleted()
        assertFalse(recreated.settleWake(1) { false })
    }

    @Test
    fun guestRetainsSelectionAndPinFailuresButHasNoViewerEvenAfterRestart() = runBlocking {
        val session = session()
        session.settleWake(1) { false }
        session.acceptSelection(kid.id)
        session.setFailures(kid.id, PinFailures(5, 99))
        withTimeout(5000) { session.confirmed.first { it == kid.id } }
        session.awaitLocalViewer(kid.id)

        session.startGuest()
        assertEquals(kid.id.value, storedActiveId())
        assertNull(session.personal.value)
        assertNull(session.localViewer.value)
        assertNull(session.confirmed.value)
        assertTrue(session.settleWake(1) { false })

        val restored = session()
        assertEquals(kid.id, restored.current())
        assertTrue(restored.settleWake(2) { false })
        assertEquals(PinFailures(5, 99), restored.failures(kid.id))
        assertNull(restored.personal.value)
        assertNull(restored.localViewer.value)
        assertNull(restored.confirmed.value)

        restored.setActive(OWNER_PROFILE)
        restored.awaitActive(OWNER_PROFILE)
        assertNull(restored.personal.value)
        restored.pickCompleted()
        withTimeout(5000) { restored.personal.first { it == OWNER_PROFILE } }
        restored.awaitLocalViewer(OWNER_PROFILE)
        assertFalse(restored.settleWake(2) { false })
    }

    @Test
    fun guestDoesNotConfirmAnImplicitOwnerAndManagedReturnRestoresAccess() = runBlocking {
        profiles.value = listOf(OWNER_SEED)
        val session = session()
        session.settleWake(1) { false }
        session.awaitLocalViewer(OWNER_PROFILE)
        session.startGuest()
        assertNull(storedActiveId())
        assertNull(session.localViewer.value)
        assertTrue(session.settleWake(1) { false })
        session.acceptSelection(OWNER_PROFILE)
        withTimeout(5000) { session.personal.first { it == OWNER_PROFILE } }
        assertFalse(session.settleWake(1) { false })
    }

    @Test
    fun kidsProfileStaysRestrictedAcrossRestartsAndForgettingErasesTheRules() = runBlocking {
        profiles.value = listOf(OWNER_SEED.copy(pinHash = "test"), kid)
        val session = session()
        session.editKids(kid.id) { KidsRules(packages = setOf("example")) }
        session.acceptSelection(kid.id)
        val restored = session()
        restored.clearWakeMarks(1)
        withTimeout(5000) { restored.child.first { it?.profile == kid.id } }
        assertNull(restored.personal.value)
        assertNull(restored.localViewer.value)
        assertNull(restored.confirmed.value)
        restored.forget(kid.id)
        assertNull(restored.kids(kid.id).first())
        assertFalse(restored.hasKids())
    }

    @Test
    fun sessionKeysNotBackedUp() {
        val session = listOf(SessionKeys.ACTIVE_PROFILE_ID, SessionKeys.SCREEN_OFF_AT, SessionKeys.BOOT_COUNT, SessionKeys.PIN_FAILURES_JSON, SessionKeys.PICKER_OWED, SessionKeys.GUEST_RETURN)
            .map { it.name }
        val backedUp = (SettingsKeys.all + SecretKeys.all).map { it.name }
        session.forEach { assertFalse(it, it in backedUp) }
    }
}
