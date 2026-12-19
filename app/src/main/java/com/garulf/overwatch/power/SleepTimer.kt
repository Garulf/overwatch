package com.garulf.overwatch.power

import android.os.SystemClock
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val MINUTE_MS = 60_000L
internal const val EXTEND_MINUTES = 15

internal data class Countdown(val profile: ProfileId, val deadlineMs: Long, val minutesLeft: Long)

internal class SleepTimer(
    private val scope: CoroutineScope,
    private val viewer: StateFlow<ProfileId?>,
    private val power: PowerController,
    private val activeProfile: () -> ProfileId? = { viewer.value },
    private val elapsed: () -> Long = SystemClock::elapsedRealtime,
    private val onSleep: (ProfileId) -> Unit = {},
) {
    private val current = MutableStateFlow<Countdown?>(null)
    val countdown = current.asStateFlow()
    private var alarm: Job? = null

    init {
        scope.launch {
            viewer.collect { profile ->
                val timer = current.value ?: return@collect
                if (timer.profile != profile) clear()
            }
        }
    }

    fun unavailableReason(profile: ProfileId): String? = when {
        activeProfile() != profile -> "Sleep timer unavailable for this profile."
        !power.canSleep() -> SLEEP_SETUP_MESSAGE
        else -> null
    }

    fun start(profile: ProfileId, minutes: Int): Boolean {
        require(minutes > 0)
        return schedule(profile, elapsed() + minutes * MINUTE_MS)
    }

    fun extend(profile: ProfileId): Boolean {
        val timer = current.value?.takeIf { it.profile == profile } ?: return false
        return schedule(profile, timer.deadlineMs + EXTEND_MINUTES * MINUTE_MS)
    }

    fun cancel(profile: ProfileId) {
        if (current.value?.profile == profile) clear()
    }

    fun sleepNow(): SleepResult = power.sleep().also {
        if (it == SleepResult.Locked) clear()
    }

    private fun schedule(profile: ProfileId, deadline: Long): Boolean {
        if (unavailableReason(profile) != null) return false
        alarm?.cancel()
        alarm = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            while (true) {
                val left = deadline - elapsed()
                if (left <= 0) break
                val minutes = (left - 1) / MINUTE_MS + 1
                current.value = Countdown(profile, deadline, minutes)
                delay(left - (minutes - 1) * MINUTE_MS)
            }
            current.value = null
            if (activeProfile() == profile && power.sleep() == SleepResult.Locked) onSleep(profile)
        }
        return true
    }

    private fun clear() {
        alarm?.cancel()
        alarm = null
        current.value = null
    }
}
