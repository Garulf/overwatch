package com.garulf.overwatch.youtube.oauth

import android.util.Log
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private const val TAG = "YouTubeAuth"
private const val EXPIRY_MARGIN_MS = 60_000L

sealed interface AccessResult {
    data class Ok(val token: String) : AccessResult {
        override fun toString(): String = "Ok(token=***)"
    }

    data object NoClient : AccessResult
    data object NotSignedIn : AccessResult
    data object NeedsSignIn : AccessResult
}

private class CachedAccess(val refreshToken: String, val accessToken: String, val expiresAt: Long)

class YouTubeAuth(
    private val api: GoogleAuthApi,
    private val client: Flow<GoogleOAuthClient?>,
    private val accounts: Flow<Map<String, YouTubeAccount>>,
    private val updateAccounts: suspend ((Map<String, YouTubeAccount>) -> Map<String, YouTubeAccount>) -> Unit,
    private val clock: () -> Long,
) {
    private val lock = Mutex()
    private val cache = HashMap<String, CachedAccess>()

    suspend fun accessToken(profile: ProfileId): AccessResult = lock.withLock {
        val account = accounts.first()[profile.value] ?: return@withLock AccessResult.NotSignedIn
        val refreshToken = account.refreshToken ?: return@withLock AccessResult.NeedsSignIn
        cache[profile.value]
            ?.takeIf { it.refreshToken == refreshToken && clock() < it.expiresAt }
            ?.let { return@withLock AccessResult.Ok(it.accessToken) }
        val oauthClient = client.first() ?: return@withLock AccessResult.NoClient
        when (val result = api.refresh(oauthClient, refreshToken)) {
            is TokenRefresh.Ok -> {
                remember(profile, refreshToken, result.grant)
                AccessResult.Ok(result.grant.accessToken)
            }
            TokenRefresh.Revoked -> {
                cache.remove(profile.value)
                updateAccounts { all -> all[profile.value]?.let { all + (profile.value to it.copy(refreshToken = null)) } ?: all }
                AccessResult.NeedsSignIn
            }
        }
    }

    suspend fun invalidate(profile: ProfileId) {
        lock.withLock { cache.remove(profile.value) }
    }

    suspend fun signedIn(profile: ProfileId, grant: AccessGrant, title: String?) {
        val refreshToken = requireNotNull(grant.refreshToken) { "A sign-in needs a refresh token" }
        val previous = lock.withLock {
            val old = accounts.first()[profile.value]?.refreshToken
            updateAccounts { it + (profile.value to YouTubeAccount(refreshToken, title, clock())) }
            remember(profile, refreshToken, grant)
            old
        }
        if (previous != null && previous != refreshToken) revoke(previous)
    }

    suspend fun forget(profile: ProfileId): String? = lock.withLock {
        cache.remove(profile.value)
        val refreshToken = accounts.first()[profile.value]?.refreshToken
        updateAccounts { it - profile.value }
        refreshToken
    }

    suspend fun signOut(profile: ProfileId) {
        forget(profile)?.let { revoke(it) }
    }

    suspend fun recordSync(profile: ProfileId, at: Long) {
        updateAccounts { all -> all[profile.value]?.let { all + (profile.value to it.copy(lastSyncAt = at)) } ?: all }
    }

    private fun remember(profile: ProfileId, refreshToken: String, grant: AccessGrant) {
        cache[profile.value] = CachedAccess(refreshToken, grant.accessToken, clock() + grant.expiresInSeconds * 1000 - EXPIRY_MARGIN_MS)
    }

    suspend fun revoke(token: String) {
        try {
            api.revoke(token)
        } catch (e: IOException) {
            Log.d(TAG, "Could not revoke a YouTube sign-in (${e::class.java.simpleName})")
        }
    }
}
