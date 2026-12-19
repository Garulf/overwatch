package com.garulf.overwatch.profile

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.PickerViewModel
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class OwedPickerTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.GREEN, null, null)
    private val profiles = MutableStateFlow(listOf(OWNER_SEED, person))
    private val now = 100_000_000L
    private val boot = 1
    private val wakes = AtomicInteger()
    private val pickerJobs = mutableListOf<Job>()

    private val store: DataStore<Preferences> by lazy {
        PreferenceDataStoreFactory.create(scope = scope, produceFile = { File(folder.root, "session.preferences_pb") })
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(Dispatchers.Unconfined)
    }

    @After
    fun tearDown() {
        try {
            runBlocking {
                pickerJobs.forEach { it.cancelAndJoin() }
                scope.coroutineContext.job.cancelAndJoin()
            }
        } finally {
            Dispatchers.resetMain()
        }
    }

    private fun newSession() = ProfileSession(store, profiles, scope)

    private fun decide(marks: WakeMarks) = shouldShowPicker(PickerRule.AFTER_30_MIN, 2, marks, boot, now)

    private fun newPicker(session: ProfileSession) = PickerViewModel(
        profiles = profiles,
        active = session.active,
        pins = { _, _ -> PinCheck.Ok },
        switchTo = session::setActive,
        wake = { session.settleWake(boot, ::decide).also { wakes.incrementAndGet() } },
        pickCompleted = session::pickCompleted,
        clock = { now },
        readyTimeoutMs = 50,
    ).also { pickerJobs += it.viewModelScope.coroutineContext.job }

    private fun awaitState(vm: PickerViewModel, expected: PickerState) = runBlocking {
        withTimeout(5_000) { while (vm.state.value != expected) delay(10) }
    }

    private fun awaitWakes(count: Int) = runBlocking {
        withTimeout(5_000) { while (wakes.get() < count) delay(10) }
    }

    private fun awaitSwitching(vm: PickerViewModel) = runBlocking {
        withTimeout(5_000) { while (vm.state.value !is PickerState.Switching) delay(10) }
    }

    private fun awaitUndismissible(vm: PickerViewModel) = runBlocking {
        withTimeout(5_000) { while ((vm.state.value as? PickerState.Choosing)?.dismissible != false) delay(10) }
    }

    private suspend fun owedInStore() = store.data.first()[SessionKeys.PICKER_OWED] == true

    private fun awaitOwed(expected: Boolean) = runBlocking {
        withTimeout(5_000) { while (owedInStore() != expected) delay(10) }
    }

    @Test
    fun pickerIsOwedAgainAfterTheProcessDiesWhileItIsUp() {
        runBlocking {
            val before = newSession()
            before.setActive(person.id)
            before.markScreenOff(now - 31 * 60_000)
        }
        val firstRun = newPicker(newSession())
        firstRun.checkWake()
        awaitUndismissible(firstRun)

        val secondRun = newPicker(newSession())
        secondRun.checkWake()
        awaitUndismissible(secondRun)
    }

    @Test
    fun finishingAPickClearsTheOwedPicker() {
        runBlocking {
            val before = newSession()
            before.setActive(person.id)
            before.markScreenOff(now - 31 * 60_000)
        }
        val vm = newPicker(newSession())
        vm.checkWake()
        awaitUndismissible(vm)
        awaitOwed(true)

        vm.pick(OWNER_PROFILE)
        awaitSwitching(vm)
        vm.homeReady()
        awaitState(vm, PickerState.Hidden)
        awaitOwed(false)

        val afterPick = newPicker(newSession())
        afterPick.checkWake()
        awaitWakes(2)
        assertEquals(PickerState.Hidden, afterPick.state.value)
    }

    @Test
    fun pickingTheActiveProfileClearsTheOwedPicker() {
        runBlocking {
            val before = newSession()
            before.setActive(person.id)
            before.markScreenOff(now - 31 * 60_000)
        }
        val vm = newPicker(newSession())
        vm.checkWake()
        awaitUndismissible(vm)
        awaitOwed(true)

        vm.pick(person.id)
        awaitState(vm, PickerState.Hidden)
        awaitOwed(false)
    }

    @Test
    fun processDeathWithNoOwedPickerShowsNothing() {
        runBlocking {
            newSession().settleWake(boot, ::decide)
            assertFalse(newSession().settleWake(boot, ::decide))
            assertFalse(owedInStore())
        }
        val vm = newPicker(newSession())
        vm.checkWake()
        awaitWakes(1)
        assertEquals(PickerState.Hidden, vm.state.value)
    }

    @Test
    fun owedFlagSurvivesWhenTheWakeMarksAreGone() = runBlocking {
        newSession().apply { markScreenOff(now - 31 * 60_000) }
        assertTrue(newSession().settleWake(boot, ::decide))
        assertTrue(newSession().settleWake(boot, ::decide))
        newSession().pickCompleted()
        assertFalse(newSession().settleWake(boot, ::decide))
    }
}
