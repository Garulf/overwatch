package com.garulf.overwatch.profile.ui

import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.ManagedPicker
import com.garulf.overwatch.profile.PickerDirectory
import com.garulf.overwatch.profile.PickerPerson
import com.garulf.overwatch.profile.authorizeSelection
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PickerViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val scope = TestScope(dispatcher)

    private val hash = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"
    private val owner = profile(OWNER_PROFILE, "Owner", pin = false)
    private val person = profile(ProfileId("p00000001"), "Test Person", pin = false)
    private val kid = profile(ProfileId("p00000002"), "Test Kid", pin = true)

    private val profiles = MutableStateFlow(listOf(owner, person, kid))
    private val active = MutableStateFlow<ProfileId?>(OWNER_PROFILE)
    private var now = 1_000_000L
    private var clockReads = 0
    private var wakeAnswer = false

    private val checks = mutableListOf<Pair<ProfileId, String>>()
    private var checkResult: suspend () -> PinCheck = { PinCheck.Ok }
    private val pins = PinChecker { id, pin ->
        checks += id to pin
        checkResult()
    }

    private val switched = mutableListOf<ProfileId>()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun profile(id: ProfileId, name: String, pin: Boolean) =
        Profile(id, name, AvatarArt.ORBIT, AccentColor.BLUE, if (pin) hash else null, null)

    private fun viewModel(
        readyTimeoutMs: Long = 800,
        managed: ManagedPicker? = null,
        prepareGuest: (suspend () -> Unit)? = {},
        homeAvailable: () -> Boolean = { true },
        androidSwitch: suspend (ProfileId) -> Boolean = { false },
    ) = PickerViewModel(
        managedPicker = managed,
        prepareGuest = prepareGuest,
        homeAvailable = homeAvailable,
        switchAndroidUser = androidSwitch,
        profiles = profiles,
        active = active,
        pins = pins,
        switchTo = { switched += it },
        wake = { wakeAnswer },
        clock = { clockReads++; now },
        readyTimeoutMs = readyTimeoutMs,
    ).also { scope.runCurrent() }

    private fun PickerViewModel.settle() = scope.runCurrent()

    private fun PickerViewModel.enter(vararg digits: Int) {
        digits.forEach { digit(it); settle() }
    }

    private inner class Remote : ManagedPicker {
        val selected = mutableListOf<ProfileId>()
        var unavailable = false

        override suspend fun directory(): PickerDirectory {
            check(!unavailable)
            return PickerDirectory(person.id.value, profiles.value.map(::PickerPerson))
        }

        override suspend fun select(id: ProfileId, pin: String): PinCheck {
            check(!unavailable)
            return authorizeSelection(person.id, profiles.value.single { it.id == id }, pin, pins) {
                selected += id
            }
        }
    }

    @Test
    fun guestWaitsForTheLockAndSurvivesReturningFromAnApp() {
        val saved = CompletableDeferred<Unit>()
        val vm = viewModel(prepareGuest = { saved.await() }) { error("Guest must stay local") }
        vm.open()
        vm.startGuest()
        vm.back()
        vm.pick(person.id)
        vm.settle()
        assertEquals(PickerState.StartingGuest, vm.state.value)
        saved.complete(Unit)
        vm.settle()
        wakeAnswer = true
        vm.checkWake()
        vm.addPerson()
        vm.pick(person.id)
        vm.open()
        vm.settle()
        assertEquals(PickerState.Guest, vm.state.value)
        assertTrue(switched.isEmpty())
        assertTrue(checks.isEmpty())
    }

    @Test
    fun endingGuestCannotDismissOrSkipThePreviousPersonsPin() {
        active.value = kid.id
        val vm = viewModel()
        vm.open()
        vm.startGuest()
        vm.settle()
        vm.endGuest()
        vm.back()
        assertEquals(PickerState.Choosing(false, kid.id), vm.state.value)
        vm.pick(kid.id)
        checkResult = { PinCheck.Wrong }
        vm.enter(0, 0, 0, 0)
        assertTrue(vm.state.value is PickerState.EnteringPin)
        vm.back()
        vm.back()
        assertEquals(PickerState.Choosing(false, kid.id), vm.state.value)
        vm.pick(kid.id)
        checkResult = { PinCheck.Ok }
        vm.enter(1, 2, 3, 4)
        assertEquals(PickerState.Hidden, vm.state.value)
        assertEquals(listOf(kid.id to "0000", kid.id to "1234"), checks)
        assertTrue(switched.isEmpty())
    }

    @Test
    fun leavingGuestForAnotherPersonDoesNotWaitForTheGatedHome() {
        val vm = viewModel(homeAvailable = { false })
        vm.open()
        vm.startGuest()
        vm.settle()
        vm.endGuest()
        vm.pick(person.id)
        vm.settle()
        assertEquals(listOf(person.id), switched)
        assertEquals(PickerState.Hidden, vm.state.value)
    }

    @Test
    fun aFailedGuestLockKeepsThePickerUp() {
        val vm = viewModel(prepareGuest = { error("Storage unavailable") })
        vm.open()
        vm.startGuest()
        vm.settle()
        vm.back()
        val state = vm.state.value as PickerState.Choosing
        assertFalse(state.dismissible)
        assertTrue(state.message!!.contains("Guest"))
    }

    @Test
    fun guestIsUnavailableInSecondaryUsers() {
        val vm = viewModel(managed = Remote())
        vm.open()
        vm.settle()
        assertFalse(vm.canStartGuest)
        vm.startGuest()
        vm.settle()
        assertEquals(PickerState.Choosing(true, person.id), vm.state.value)
        assertFalse(viewModel(prepareGuest = null).canStartGuest)
    }

    @Test
    fun secondaryPickerStaysInPlaceOnOpenBackAndReselection() {
        val remote = Remote()
        val vm = viewModel(managed = remote)
        vm.open()
        vm.settle()
        assertEquals(PickerState.Choosing(true, person.id), vm.state.value)
        assertEquals(person.id, vm.active.value)
        assertEquals(profiles.value.map { it.id }, vm.profiles.value.map { it.id })
        assertTrue(vm.profiles.value.all { it.pinHash == null && it.plexUser == null })
        assertTrue(vm.needsPin(vm.profiles.value.single { it.id == kid.id }))
        assertFalse(vm.canAdd)
        vm.back()
        assertEquals(PickerState.Hidden, vm.state.value)
        vm.open()
        vm.settle()
        vm.pick(person.id)
        vm.settle()
        assertEquals(PickerState.Hidden, vm.state.value)
        assertTrue(remote.selected.isEmpty())
        assertTrue(switched.isEmpty())
    }

    @Test
    fun secondaryPickerRequestsOwnerOnlyAfterSelection() {
        val remote = Remote()
        val vm = viewModel(managed = remote)
        vm.open()
        vm.settle()
        vm.pick(owner.id)
        vm.settle()
        assertEquals(listOf(owner.id), remote.selected)
        assertTrue(switched.isEmpty())
        assertEquals(PickerState.Hidden, vm.state.value)
    }

    @Test
    fun secondaryPickerHonorsPrimaryPinBeforeDirectSwitch() {
        val remote = Remote()
        val vm = viewModel(managed = remote)
        vm.open()
        vm.settle()
        vm.pick(kid.id)
        checkResult = { PinCheck.Wrong }
        vm.enter(1, 2, 3, 4)
        assertTrue(vm.state.value is PickerState.EnteringPin)
        assertTrue(remote.selected.isEmpty())
        checkResult = { PinCheck.Ok }
        vm.enter(4, 3, 2, 1)
        assertEquals(listOf(kid.id), remote.selected)
        assertEquals(PickerState.Hidden, vm.state.value)
        assertTrue(switched.isEmpty())
    }

    @Test
    fun secondaryPickerCannotUseStalePinlessTileOrFallbackToLocalOwner() {
        val remote = Remote()
        val vm = viewModel(managed = remote)
        vm.open()
        vm.settle()
        profiles.value = listOf(owner.copy(pinHash = hash), person)
        vm.pick(owner.id)
        vm.settle()
        assertTrue(remote.selected.isEmpty())
        vm.back()
        remote.unavailable = true
        vm.open()
        vm.settle()
        assertTrue(vm.profiles.value.isEmpty())
        vm.back()
        assertEquals(PickerState.Hidden, vm.state.value)
        assertTrue(switched.isEmpty())
    }

    @Test
    fun backDuringDirectoryLoadDoesNotReopenPicker() {
        val vm = viewModel(managed = Remote())
        vm.open()
        vm.back()
        vm.settle()
        assertEquals(PickerState.Hidden, vm.state.value)
        assertTrue(vm.profiles.value.isEmpty())
    }

    @Test
    fun managedSwitchRequiresPinAndLeavesPrimaryAtLockedPicker() {
        val requests = mutableListOf<ProfileId>()
        val vm = viewModel { requests += it; true }
        vm.open()
        vm.pick(kid.id)
        checkResult = { PinCheck.Wrong }
        vm.enter(1, 2, 3, 4)
        assertTrue(requests.isEmpty())
        checkResult = { PinCheck.Ok }
        vm.enter(4, 3, 2, 1)
        assertEquals(listOf(kid.id), requests)
        assertTrue(switched.isEmpty())
        vm.back()
        assertEquals(PickerState.Choosing(false, kid.id), vm.state.value)
    }

    @Test
    fun failedManagedSwitchDoesNotFallBackToSharedApps() {
        val vm = viewModel { error("Android user unavailable") }
        vm.open()
        vm.pick(person.id)
        vm.settle()
        vm.back()
        val state = vm.state.value as PickerState.Choosing
        assertFalse(state.dismissible)
        assertEquals(person.id, state.focus)
        assertTrue(state.message!!.contains("switch"))
        assertTrue(switched.isEmpty())
    }

    @Test
    fun pickWithoutPinSwitches() {
        val vm = viewModel()
        vm.open()
        vm.pick(person.id)
        vm.settle()
        assertEquals(listOf(person.id), switched)
        assertEquals(PickerState.Switching(person.id, AfterPick.HOME), vm.state.value)
        assertTrue(checks.isEmpty())
    }

    @Test
    fun pickWithPinAsksPin() {
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.settle()
        assertEquals(PickerState.EnteringPin(kid, 0, null, false, true, AfterPick.HOME), vm.state.value)
        assertTrue(switched.isEmpty())
    }

    @Test
    fun fourthDigitChecks() {
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(1, 2, 3)
        assertTrue(checks.isEmpty())
        assertEquals(3, (vm.state.value as PickerState.EnteringPin).digits)
        vm.enter(4)
        assertEquals(listOf(kid.id to "1234"), checks)
        assertEquals(PickerState.Switching(kid.id, AfterPick.HOME), vm.state.value)
        assertEquals(listOf(kid.id), switched)
    }

    @Test
    fun wrongPinShowsMessageAndClears() {
        checkResult = { PinCheck.Wrong }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(0, 0, 0, 0)
        val state = vm.state.value as PickerState.EnteringPin
        assertEquals("Wrong PIN.", state.message)
        assertEquals(0, state.digits)
        assertFalse(state.busy)
        assertTrue(switched.isEmpty())
    }

    @Test
    fun lockedShowsLockMessage() {
        checkResult = { PinCheck.Locked(now + 30_000) }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(0, 0, 0, 0)
        val state = vm.state.value as PickerState.EnteringPin
        assertEquals("Too many tries. Try again in 30 s.", state.message)
        assertEquals(0, state.digits)
        vm.enter(1)
        assertEquals(0, (vm.state.value as PickerState.EnteringPin).digits)
        now += 30_000
        vm.enter(1)
        assertEquals(1, (vm.state.value as PickerState.EnteringPin).digits)
    }

    @Test
    fun lockMessageCountsDownAndClearsAtExpiry() {
        checkResult = { PinCheck.Locked(now + 30_000) }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(0, 0, 0, 0)
        fun message() = (vm.state.value as PickerState.EnteringPin).message
        assertEquals("Too many tries. Try again in 30 s.", message())
        repeat(3) { tickOneSecond() }
        assertEquals("Too many tries. Try again in 27 s.", message())
        repeat(26) { tickOneSecond() }
        assertEquals("Too many tries. Try again in 1 s.", message())
        tickOneSecond()
        assertEquals(null, message())
        vm.enter(1)
        assertEquals(1, (vm.state.value as PickerState.EnteringPin).digits)
    }

    @Test
    fun lockTickerStopsWhenPadClosed() {
        checkResult = { PinCheck.Locked(now + 30_000) }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(0, 0, 0, 0)
        vm.back()
        val readsAtClose = clockReads
        repeat(31) { tickOneSecond() }
        assertEquals(PickerState.Choosing(true, kid.id), vm.state.value)
        assertTrue("ticker read the clock after close: ${clockReads - readsAtClose}", clockReads - readsAtClose <= 2)
    }

    @Test
    fun reopeningALockedPadShowsTheLockAndCountsDown() {
        checkResult = { PinCheck.Locked(now + 30_000) }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(0, 0, 0, 0)
        vm.back()
        repeat(5) { tickOneSecond() }
        vm.pick(kid.id)
        fun message() = (vm.state.value as PickerState.EnteringPin).message
        assertEquals("Too many tries. Try again in 25 s.", message())
        repeat(3) { tickOneSecond() }
        assertEquals("Too many tries. Try again in 22 s.", message())
        repeat(22) { tickOneSecond() }
        assertEquals(null, message())
    }

    private fun tickOneSecond() {
        now += 1_000
        scope.advanceTimeBy(1_000)
        scope.runCurrent()
    }

    @Test
    fun digitsIgnoredWhileChecking() {
        val gate = CompletableDeferred<PinCheck>()
        checkResult = { gate.await() }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(1, 2, 3, 4)
        assertTrue((vm.state.value as PickerState.EnteringPin).busy)
        vm.enter(5)
        gate.complete(PinCheck.Wrong)
        vm.settle()
        assertEquals(0, (vm.state.value as PickerState.EnteringPin).digits)
        checkResult = { PinCheck.Wrong }
        vm.enter(1, 2, 3, 4)
        assertEquals(listOf("1234", "1234"), checks.map { it.second })
    }

    @Test
    fun deleteDigitRemovesTheLastOne() {
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(1, 2, 3)
        vm.deleteDigit()
        vm.settle()
        assertEquals(2, (vm.state.value as PickerState.EnteringPin).digits)
        vm.enter(9, 8)
        assertEquals("1298", checks.single().second)
    }

    @Test
    fun digitsNeverInState() {
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(1, 2, 3)
        val text = vm.state.value.toString()
        assertFalse(text, text.contains("123"))
        assertFalse(text, text.contains("1, 2"))
    }

    @Test
    fun pickActiveJustCloses() {
        active.value = kid.id
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.settle()
        assertEquals(PickerState.Hidden, vm.state.value)
        assertTrue(checks.isEmpty())
        assertTrue(switched.isEmpty())
    }

    @Test
    fun wakeAsksPinEvenForActive() {
        active.value = kid.id
        val vm = viewModel()
        vm.open(dismissible = false, focus = kid.id)
        vm.pick(kid.id)
        vm.settle()
        assertEquals(PickerState.EnteringPin(kid, 0, null, false, false, AfterPick.HOME), vm.state.value)
    }

    @Test
    fun pickActiveAfterWakeHidesAtOnce() {
        active.value = kid.id
        val vm = viewModel()
        vm.open(dismissible = false, focus = kid.id)
        vm.pick(kid.id)
        vm.enter(1, 2, 3, 4)
        assertEquals(PickerState.Hidden, vm.state.value)
        assertTrue(switched.isEmpty())
    }

    @Test
    fun backClosesOnlyWhenDismissible() {
        val vm = viewModel()
        vm.open(dismissible = false)
        vm.back()
        vm.settle()
        assertEquals(PickerState.Choosing(false, null), vm.state.value)
        val dismissible = viewModel()
        dismissible.open(dismissible = true)
        dismissible.back()
        dismissible.settle()
        assertEquals(PickerState.Hidden, dismissible.state.value)
    }

    @Test
    fun backFromPinReturnsToChoosing() {
        val vm = viewModel()
        vm.open(dismissible = false, focus = kid.id)
        vm.pick(kid.id)
        vm.enter(1, 2)
        vm.back()
        vm.settle()
        assertEquals(PickerState.Choosing(false, kid.id), vm.state.value)
        vm.pick(kid.id)
        vm.enter(5, 6, 7, 8)
        assertEquals("5678", checks.single().second)
    }

    @Test
    fun switchingClosesOnReady() {
        val vm = viewModel()
        vm.open()
        vm.pick(person.id)
        vm.settle()
        assertTrue(vm.state.value is PickerState.Switching)
        vm.homeReady()
        vm.settle()
        assertEquals(PickerState.Hidden, vm.state.value)
    }

    @Test
    fun switchingClosesAfterTimeout() {
        val vm = viewModel(readyTimeoutMs = 800)
        vm.open()
        vm.pick(person.id)
        vm.settle()
        scope.advanceTimeBy(799)
        scope.runCurrent()
        assertTrue(vm.state.value is PickerState.Switching)
        scope.advanceTimeBy(1)
        scope.runCurrent()
        assertEquals(PickerState.Hidden, vm.state.value)
    }

    @Test
    fun secondPickWhileSwitchingIgnored() {
        val vm = viewModel()
        vm.open()
        vm.pick(person.id)
        vm.settle()
        vm.pick(kid.id)
        vm.settle()
        assertEquals(listOf(person.id), switched)
        assertEquals(PickerState.Switching(person.id, AfterPick.HOME), vm.state.value)
    }

    @Test
    fun addPersonGoesThroughOwnerThenEmits() {
        val ownerWithPin = owner.copy(pinHash = hash)
        profiles.value = listOf(ownerWithPin, person, kid)
        active.value = person.id
        val vm = viewModel()
        val emitted = mutableListOf<AfterPick>()
        scope.backgroundScope.launch { vm.afterPick.collect { emitted += it } }
        scope.runCurrent()
        vm.open()
        vm.addPerson()
        vm.settle()
        assertEquals(PickerState.EnteringPin(ownerWithPin, 0, null, false, true, AfterPick.ADD_PERSON), vm.state.value)
        vm.enter(1, 2, 3, 4)
        assertEquals(listOf(OWNER_PROFILE), switched)
        assertTrue(emitted.isEmpty())
        vm.homeReady()
        vm.settle()
        assertEquals(PickerState.Hidden, vm.state.value)
        assertEquals(listOf(AfterPick.ADD_PERSON), emitted)
    }

    @Test
    fun addPersonAsActiveOwnerEmitsAfterPin() {
        val ownerWithPin = owner.copy(pinHash = hash)
        profiles.value = listOf(ownerWithPin, person, kid)
        val vm = viewModel()
        val emitted = mutableListOf<AfterPick>()
        scope.backgroundScope.launch { vm.afterPick.collect { emitted += it } }
        scope.runCurrent()
        vm.open()
        vm.addPerson()
        vm.enter(1, 2, 3, 4)
        assertEquals(PickerState.Hidden, vm.state.value)
        assertTrue(switched.isEmpty())
        assertEquals(listOf(AfterPick.ADD_PERSON), emitted)
    }

    @Test
    fun wakeOpensUndismissible() {
        wakeAnswer = true
        val vm = viewModel()
        vm.checkWake()
        vm.settle()
        assertEquals(PickerState.Choosing(false, OWNER_PROFILE), vm.state.value)
    }

    @Test
    fun wakeFalseLeavesTheStateAlone() {
        val vm = viewModel()
        vm.checkWake()
        vm.settle()
        assertEquals(PickerState.Hidden, vm.state.value)
        vm.open(dismissible = true, focus = person.id)
        vm.checkWake()
        vm.settle()
        assertEquals(PickerState.Choosing(true, person.id), vm.state.value)
    }

    @Test
    fun wakeMakesAnAvatarOpenedPickerUndismissible() {
        val vm = viewModel()
        vm.open(dismissible = true, focus = person.id)
        wakeAnswer = true
        vm.checkWake()
        vm.settle()
        assertEquals(PickerState.Choosing(false, OWNER_PROFILE), vm.state.value)
        vm.back()
        assertEquals(PickerState.Choosing(false, OWNER_PROFILE), vm.state.value)
    }

    @Test
    fun wakeReplacesAnOpenPinPad() {
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(1, 2)
        wakeAnswer = true
        vm.checkWake()
        vm.settle()
        assertEquals(PickerState.Choosing(false, OWNER_PROFILE), vm.state.value)
        assertTrue(checks.isEmpty())
    }

    @Test
    fun wakeDuringSwitchingKeepsThePickerOpenAfterTheSwitch() {
        val vm = viewModel()
        vm.open()
        vm.pick(person.id)
        vm.settle()
        assertTrue(vm.state.value is PickerState.Switching)
        wakeAnswer = true
        vm.checkWake()
        vm.settle()
        assertEquals(PickerState.Choosing(false, OWNER_PROFILE), vm.state.value)
        scope.advanceTimeBy(1_000)
        scope.runCurrent()
        assertEquals(PickerState.Choosing(false, OWNER_PROFILE), vm.state.value)
        assertEquals(listOf(person.id), switched)
    }

    @Test
    fun wakeShowsCountedForTheSettingsLock() {
        val vm = viewModel()
        assertEquals(0, vm.wakePickerCount.value)
        wakeAnswer = true
        vm.checkWake()
        vm.settle()
        assertEquals(1, vm.wakePickerCount.value)
        vm.checkWake()
        vm.settle()
        assertEquals(2, vm.wakePickerCount.value)
    }

    @Test
    fun openNeverMakesAnUndismissiblePickerDismissible() {
        wakeAnswer = true
        val vm = viewModel()
        vm.checkWake()
        vm.settle()
        vm.open()
        assertEquals(PickerState.Choosing(false, OWNER_PROFILE), vm.state.value)
        vm.pick(kid.id)
        vm.open()
        assertTrue(vm.state.value is PickerState.EnteringPin)
    }

    @Test
    fun switchedEmitsTheTargetAfterTheSwitch() {
        val vm = viewModel()
        val seen = mutableListOf<ProfileId>()
        scope.backgroundScope.launch { vm.switched.collect { seen += it } }
        scope.runCurrent()
        vm.open()
        vm.pick(person.id)
        vm.settle()
        assertEquals(listOf(person.id), seen)
    }

    @Test
    fun lockOnOneProfileDoesNotBlockAnother() {
        val pinPerson = person.copy(pinHash = hash)
        profiles.value = listOf(owner.copy(pinHash = hash), pinPerson, kid)
        checkResult = { if (checks.last().first == kid.id) PinCheck.Locked(now + 60_000) else PinCheck.Wrong }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(0, 0, 0, 0)
        assertTrue((vm.state.value as PickerState.EnteringPin).message!!.startsWith("Too many tries"))
        vm.back()
        vm.pick(pinPerson.id)
        vm.enter(1, 2, 3, 4)
        assertEquals(pinPerson.id to "1234", checks.last())
        assertEquals("Wrong PIN.", (vm.state.value as PickerState.EnteringPin).message)
        vm.back()
        vm.addPerson()
        vm.enter(1, 2, 3, 4)
        assertEquals(OWNER_PROFILE to "1234", checks.last())
    }

    @Test
    fun lockStillHoldsWhenTheSameProfileIsPickedAgain() {
        checkResult = { PinCheck.Locked(now + 60_000) }
        val vm = viewModel()
        vm.open()
        vm.pick(kid.id)
        vm.enter(0, 0, 0, 0)
        vm.back()
        vm.pick(kid.id)
        vm.enter(1)
        assertEquals(0, (vm.state.value as PickerState.EnteringPin).digits)
    }
}
