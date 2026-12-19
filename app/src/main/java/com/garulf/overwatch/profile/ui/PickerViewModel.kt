package com.garulf.overwatch.profile.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.garulf.overwatch.profile.ManagedPicker
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.PinChecker
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.WRONG_PIN_MESSAGE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.profile.countDownLock
import com.garulf.overwatch.profile.lockMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class AfterPick { HOME, ADD_PERSON }

sealed interface PickerState {
    data object Hidden : PickerState
    data object StartingGuest : PickerState
    data object Guest : PickerState
    data class Choosing(val dismissible: Boolean, val focus: ProfileId?, val message: String? = null) : PickerState
    data class EnteringPin(
        val profile: Profile,
        val digits: Int,
        val message: String?,
        val busy: Boolean,
        val dismissible: Boolean,
        val then: AfterPick,
    ) : PickerState
    data class Switching(val target: ProfileId, val then: AfterPick) : PickerState
}


class PickerViewModel(
    profiles: Flow<List<Profile>>,
    active: Flow<ProfileId?>,
    private val pins: PinChecker,
    private val switchTo: suspend (ProfileId) -> Unit,
    private val wake: suspend () -> Boolean,
    private val pickCompleted: suspend () -> Unit = {},
    private val clock: () -> Long,
    private val readyTimeoutMs: Long = 800,
    private val managedPicker: ManagedPicker? = null,
    acceptedSelections: Flow<ProfileId> = emptyFlow(),
    private val switchAndroidUser: suspend (ProfileId) -> Boolean = { false },
    private val confirmCurrent: suspend (ProfileId) -> Unit = {},
    private val prepareGuest: (suspend () -> Unit)? = null,
    private val homeAvailable: () -> Boolean = { true },
) : ViewModel() {
    private val mutableState = MutableStateFlow<PickerState>(PickerState.Hidden)
    val state: StateFlow<PickerState> = mutableState

    private val remoteProfiles = MutableStateFlow<List<Profile>>(emptyList())
    private val remoteActive = MutableStateFlow<ProfileId?>(null)
    private var locked = emptySet<ProfileId>()
    val canAdd = managedPicker == null
    val canStartGuest = managedPicker == null && prepareGuest != null
    val profiles: StateFlow<List<Profile>> =
        if (canAdd) profiles.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList()) else remoteProfiles
    val active: StateFlow<ProfileId?> =
        if (canAdd) active.stateIn(viewModelScope, SharingStarted.Eagerly, null) else remoteActive

    fun needsPin(profile: Profile) = if (canAdd) profile.hasPin else profile.id in locked

    private val mutableAfterPick = MutableSharedFlow<AfterPick>(extraBufferCapacity = 1)
    val afterPick: SharedFlow<AfterPick> = mutableAfterPick

    private val mutableSwitched = MutableSharedFlow<ProfileId>(extraBufferCapacity = 1)
    val switched: SharedFlow<ProfileId> = mutableSwitched

    private val mutableWakePickerCount = MutableStateFlow(0)
    val wakePickerCount: StateFlow<Int> = mutableWakePickerCount

    private val buffer = StringBuilder()
    private var lockedProfile: ProfileId? = null
    private var lockedUntil = 0L
    private var ready = CompletableDeferred<Unit>()
    private var lockTicker: Job? = null

    init {
        viewModelScope.launch {
            acceptedSelections.collect {
                buffer.clear()
                mutableState.value = PickerState.Hidden
            }
        }
    }

    fun open(dismissible: Boolean = true, focus: ProfileId? = null) {
        if (mutableState.value != PickerState.Hidden) return
        buffer.clear()
        if (managedPicker == null) {
            mutableState.value = PickerState.Choosing(dismissible, focus)
            return
        }
        remoteProfiles.value = emptyList()
        val loading = PickerState.Choosing(true, null, "Loading profiles…")
        mutableState.value = loading
        viewModelScope.launch {
            try {
                val directory = managedPicker.directory()
                if (mutableState.value !== loading) return@launch
                val current = ProfileId(directory.current)
                check(directory.people.any { it.id == current.value })
                remoteActive.value = current
                locked = directory.people.filter { it.locked }.map { ProfileId(it.id) }.toSet()
                remoteProfiles.value = directory.people.map { it.displayProfile() }
                mutableState.value = PickerState.Choosing(true, current)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (mutableState.value === loading) {
                    mutableState.value = loading.copy(message = "Couldn’t load profiles. Press Back and try again.")
                }
            }
        }
    }

    fun pick(id: ProfileId) {
        val choosing = mutableState.value as? PickerState.Choosing ?: return
        val profile = profiles.value.firstOrNull { it.id == id } ?: return
        if (choosing.dismissible && id == active.value) {
            if (managedPicker == null && !profile.hasPin) viewModelScope.launch { confirmCurrent(id) }
            mutableState.value = PickerState.Hidden
            return
        }
        start(profile, AfterPick.HOME, choosing.dismissible)
    }

    fun startGuest() {
        val choosing = mutableState.value as? PickerState.Choosing ?: return
        val prepare = prepareGuest ?: return
        if (!canStartGuest) return
        mutableState.value = PickerState.StartingGuest
        viewModelScope.launch {
            try {
                prepare()
                mutableState.compareAndSet(PickerState.StartingGuest, PickerState.Guest)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableState.compareAndSet(
                    PickerState.StartingGuest,
                    choosing.copy(dismissible = false, message = "Couldn’t start Guest. Choose a profile or try again."),
                )
            }
        }
    }

    fun endGuest() {
        if (mutableState.value == PickerState.Guest) showWakePicker()
    }

    fun addPerson() {
        if (!canAdd) return
        val choosing = mutableState.value as? PickerState.Choosing ?: return
        val owner = profiles.value.firstOrNull { it.id.isOwner } ?: return
        start(owner, AfterPick.ADD_PERSON, choosing.dismissible)
    }

    fun digit(d: Int) {
        val entering = mutableState.value as? PickerState.EnteringPin ?: return
        if (entering.busy || d !in 0..9 || isLocked(entering.profile.id) || buffer.length >= PIN_LENGTH) return
        buffer.append(d)
        mutableState.value = entering.copy(digits = buffer.length, message = null, busy = buffer.length == PIN_LENGTH)
        if (buffer.length == PIN_LENGTH) check(entering.profile, buffer.toString())
    }

    fun deleteDigit() {
        val entering = mutableState.value as? PickerState.EnteringPin ?: return
        if (entering.busy || buffer.isEmpty()) return
        buffer.setLength(buffer.length - 1)
        mutableState.value = entering.copy(digits = buffer.length)
    }

    fun back() {
        when (val current = mutableState.value) {
            is PickerState.EnteringPin ->
                if (!current.busy) {
                    buffer.clear()
                    mutableState.value = PickerState.Choosing(current.dismissible, current.profile.id)
                }
            is PickerState.Choosing -> if (current.dismissible) mutableState.value = PickerState.Hidden
            else -> Unit
        }
    }

    fun homeReady() {
        if (mutableState.value is PickerState.Switching) ready.complete(Unit)
    }

    fun checkWake() {
        viewModelScope.launch {
            if (wake()) {
                when (mutableState.value) {
                    PickerState.StartingGuest, PickerState.Guest -> Unit
                    else -> showWakePicker()
                }
            }
        }
    }

    private fun showWakePicker() {
        buffer.clear()
        mutableState.value = PickerState.Choosing(dismissible = false, focus = active.value)
        mutableWakePickerCount.value++
    }

    private fun isLocked(profile: ProfileId) = lockedProfile == profile && clock() < lockedUntil

    private fun start(profile: Profile, then: AfterPick, dismissible: Boolean) {
        buffer.clear()
        if (lockedProfile != profile.id) lockedUntil = 0L
        if (needsPin(profile)) {
            val message = if (isLocked(profile.id)) lockMessage(lockedUntil, clock()) else null
            mutableState.value = PickerState.EnteringPin(profile, 0, message, false, dismissible, then)
            if (message != null) startLockTicker(profile.id, lockedUntil)
        } else {
            proceed(profile.id, then)
        }
    }

    private fun check(profile: Profile, pin: String) {
        val entering = mutableState.value as? PickerState.EnteringPin ?: return
        viewModelScope.launch {
            val result = if (managedPicker == null) pins.check(profile.id, pin)
                else selectManaged(profile.id, pin) ?: return@launch
            if (mutableState.value !== entering) return@launch
            buffer.clear()
            when (result) {
                PinCheck.Ok -> if (managedPicker == null) proceed(profile.id, entering.then)
                    else mutableState.value = PickerState.Hidden
                PinCheck.Wrong -> mutableState.value = entering.copy(digits = 0, message = WRONG_PIN_MESSAGE, busy = false)
                is PinCheck.Locked -> {
                    lockedProfile = profile.id
                    lockedUntil = result.untilMs
                    mutableState.value = entering.copy(digits = 0, message = lockMessage(result.untilMs, clock()), busy = false)
                    startLockTicker(profile.id, result.untilMs)
                }
            }
        }
    }

    private fun startLockTicker(profile: ProfileId, untilMs: Long) {
        lockTicker?.cancel()
        lockTicker = viewModelScope.launch { tickLock(profile, untilMs) }
    }

    private suspend fun tickLock(profile: ProfileId, untilMs: Long) {
        countDownLock(untilMs, clock) { message ->
            val entering = mutableState.value as? PickerState.EnteringPin
            val stillOpen = entering != null && !entering.busy && entering.profile.id == profile
            if (stillOpen) mutableState.value = entering.copy(message = message)
            stillOpen
        }
    }

    private suspend fun selectManaged(target: ProfileId, pin: String): PinCheck? {
        try {
            return checkNotNull(managedPicker).select(target, pin)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            mutableState.value = PickerState.Choosing(true, target, "Couldn’t switch profiles. Try again.")
            return null
        }
    }

    private fun proceed(target: ProfileId, then: AfterPick) {
        if (target == active.value) {
            if (managedPicker == null) viewModelScope.launch { confirmCurrent(target) }
            finish(then)
            return
        }
        ready = CompletableDeferred()
        mutableState.value = PickerState.Switching(target, then)
        viewModelScope.launch {
            if (managedPicker != null) {
                val result = selectManaged(target, "") ?: return@launch
                mutableState.value = if (result == PinCheck.Ok) PickerState.Hidden
                    else PickerState.Choosing(true, target, "Profile changed. Reopen the picker and try again.")
                return@launch
            }
            try {
                if (switchAndroidUser(target)) {
                    mutableState.value = PickerState.Choosing(false, target)
                    return@launch
                }
                switchTo(target)
                mutableSwitched.tryEmit(target)
                if (homeAvailable()) withTimeoutOrNull(readyTimeoutMs) { ready.await() }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                android.util.Log.w("ProfilePicker", "Profile switch failed", e)
                mutableState.value = PickerState.Choosing(false, target, "Couldn’t switch profiles. Try again or choose another person.")
                return@launch
            }
            if (mutableState.value is PickerState.Switching) finish(then)
        }
    }

    private fun finish(then: AfterPick) {
        mutableState.value = PickerState.Hidden
        viewModelScope.launch { pickCompleted() }
        if (then == AfterPick.ADD_PERSON) mutableAfterPick.tryEmit(then)
    }

    class Factory(private val create: () -> PickerViewModel) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
    }
}
