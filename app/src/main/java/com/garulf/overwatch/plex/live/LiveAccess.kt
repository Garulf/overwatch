package com.garulf.overwatch.plex.live

import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.SettingsLocks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

internal const val LIVE_GRANT_LEASE_MS = 12_000L

internal fun peopleWithLiveTv(profiles: List<Profile>, locks: SettingsLocks, on: Boolean): Set<ProfileId> {
    if (!on) return emptySet()
    return profiles.map { it.id }.filter { it.isOwner || it in locks.liveViewers }.toSet()
}

/** The main user's answer for a linked Android user. It runs out when the main user stops repeating it. */
internal class LiveGrant(private val scope: CoroutineScope) {
    private val granted = MutableStateFlow(false)
    private var lease: Job? = null
    val allowed: StateFlow<Boolean> = granted.asStateFlow()

    @Synchronized fun receive(allowed: Boolean) {
        if (!allowed) return drop()
        lease?.cancel()
        granted.value = true
        lease = scope.launch {
            delay(LIVE_GRANT_LEASE_MS)
            drop()
        }
    }

    @Synchronized fun drop() {
        lease?.cancel()
        lease = null
        granted.value = false
    }
}
