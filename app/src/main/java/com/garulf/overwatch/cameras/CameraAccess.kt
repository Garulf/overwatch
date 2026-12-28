package com.garulf.overwatch.cameras

import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.SettingsLocks
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val GRANT_LEASE_MS = 12_000L
private const val OPEN_GRANT_LEASE_MS = 5_000L

internal fun peopleWithCameras(profiles: List<Profile>, locks: SettingsLocks): Set<ProfileId> {
    if (profiles.none { it.id.isOwner && it.hasPin }) return emptySet()
    return profiles.map { it.id }.filter { it.isOwner || it in locks.cameraViewers }.toSet()
}

internal fun mainUserAccess(viewer: Flow<ProfileId?>, people: Flow<Set<ProfileId>>): Flow<Boolean> =
    combine(viewer, people) { person, allowed -> person != null && person in allowed }

internal class CameraAccess(session: Flow<FrigateSession?>, allowed: Flow<Boolean>, scope: CoroutineScope) {
    val current: StateFlow<FrigateSession?> =
        combine(session, allowed) { source, yes -> source.takeIf { yes } }.stateIn(scope, SharingStarted.Eagerly, null)

    private val open = MutableStateFlow(0)
    val inUse get() = open.value > 0
    var lastViewed: String? = null

    suspend fun <T> whileOpen(block: suspend () -> T): T {
        open.update { it + 1 }
        try {
            return block()
        } finally {
            open.update { it - 1 }
        }
    }
}

private class GrantTokens(@Volatile var token: String) : FrigateTokens {
    @Volatile var rejected: String? = null
        private set

    override fun current() = token

    override fun renew(rejected: String): String? {
        val newer = token.takeIf { it != rejected }
        if (newer == null) this.rejected = rejected
        return newer
    }
}

internal class GrantedCameras(private val scope: CoroutineScope) {
    private var source: Pair<String, String?>? = null
    private var tokens: GrantTokens? = null
    private var lease: Job? = null
    private val granted = MutableStateFlow<FrigateSession?>(null)
    val session = granted.asStateFlow()

    @Synchronized fun rejected(): String? = tokens?.let { held -> held.rejected?.takeIf { it == held.token } }

    @Synchronized fun receive(grant: CameraGrant?, inUse: Boolean = false) {
        if (grant == null) return drop()
        lease?.cancel()
        lease = scope.launch {
            delay(if (inUse) OPEN_GRANT_LEASE_MS else GRANT_LEASE_MS)
            drop()
        }
        val held = tokens
        if (held != null && source == grant.address to grant.fingerprint) {
            held.token = grant.token
            granted.value?.overview?.value = grant.overview
            return
        }
        val address = try {
            frigateAddress(grant.address)
        } catch (_: FrigateFailure) {
            return drop()
        }
        val fresh = GrantTokens(grant.token)
        source = grant.address to grant.fingerprint
        tokens = fresh
        granted.value = FrigateSession(address, frigateHttp(address, grant.fingerprint), fresh, grant.overview)
    }

    @Synchronized fun drop() {
        lease?.cancel()
        lease = null
        source = null
        tokens = null
        granted.value = null
    }
}
