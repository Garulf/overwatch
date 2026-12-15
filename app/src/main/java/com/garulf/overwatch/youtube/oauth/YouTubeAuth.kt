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

private class CachedAccess(
    val client: GoogleOAuthClient,
    val refreshToken: String,
    val accessToken: String,
    val expiresAt: Long,
)

class YouTubeAuth(
    private val api: GoogleAuthApi,
    private val client: Flow<GoogleOAuthClient?>,
    private val accounts: Flow<Map<String, YouTubeAccount>>,
    private val updateAccounts: suspend ((Map<String, YouTubeAccount>) -> Map<String, YouTubeAccount>) -> Unit,
    private val clock: () -> Long,
    private val keepSharedGrant: () -> Boolean = { false },
) {
    private val lock = Mutex()
    private val cache = HashMap<String, CachedAccess>()

    suspend fun accessToken(profile: ProfileId): AccessResult = lock.withLock {
        // A paired TV can replace a stored grant outside the local sign-in lock.
        repeat(2) {
            val account = accounts.first()[profile.value] ?: return@withLock AccessResult.NotSignedIn
            val refreshToken = account.refreshToken ?: return@withLock AccessResult.NeedsSignIn
            val oauthClient = client.first() ?: return@withLock AccessResult.NoClient
            val cached = cache[profile.value]
            if (cached?.client == oauthClient && cached.refreshToken == refreshToken && clock() < cached.expiresAt) {
                return@withLock AccessResult.Ok(cached.accessToken)
            }
            val result = api.refresh(oauthClient, refreshToken)
            if (client.first() != oauthClient || accounts.first()[profile.value]?.refreshToken != refreshToken) return@repeat
            when (result) {
                is TokenRefresh.Ok -> {
                    remember(profile, oauthClient, refreshToken, result.grant)
                    return@withLock AccessResult.Ok(result.grant.accessToken)
                }
                TokenRefresh.Revoked -> {
                    cache.remove(profile.value)
                    updateAccounts { all ->
                        val current = all[profile.value]
                        if (current?.refreshToken == refreshToken) all + (profile.value to current.copy(refreshToken = null))
                        else all
                    }
                    if (accounts.first()[profile.value]?.needsSignIn == true) return@withLock AccessResult.NeedsSignIn
                }
            }
        }
        AccessResult.NotSignedIn
    }

    suspend fun invalidate(profile: ProfileId) {
        lock.withLock { cache.remove(profile.value) }
    }

    suspend fun signedIn(profile: ProfileId, grant: AccessGrant, title: String?) {
        val refreshToken = requireNotNull(grant.refreshToken) { "A sign-in needs a refresh token" }
        val previous = lock.withLock {
            val old = accounts.first()[profile.value]?.refreshToken
            updateAccounts { it + (profile.value to YouTubeAccount(refreshToken, title, clock())) }
            client.first()?.let { remember(profile, it, refreshToken, grant) }
            old
        }
        if (previous != null && previous != refreshToken && !keepSharedGrant()) revoke(previous)
    }

    suspend fun forget(profile: ProfileId): String? = lock.withLock {
        cache.remove(profile.value)
        val refreshToken = accounts.first()[profile.value]?.refreshToken
        updateAccounts { it - profile.value }
        refreshToken
    }

    suspend fun signOut(profile: ProfileId) {
        val token = forget(profile) ?: return
        if (!keepSharedGrant()) revoke(token)
    }

    suspend fun recordSync(profile: ProfileId, at: Long) {
        updateAccounts { all -> all[profile.value]?.let { all + (profile.value to it.copy(lastSyncAt = at)) } ?: all }
    }

    private fun remember(profile: ProfileId, client: GoogleOAuthClient, refreshToken: String, grant: AccessGrant) {
        cache[profile.value] = CachedAccess(client, refreshToken, grant.accessToken, clock() + grant.expiresInSeconds * 1000 - EXPIRY_MARGIN_MS)
    }

    suspend fun revoke(token: String) {
        try {
            api.revoke(token)
        } catch (e: IOException) {
            Log.d(TAG, "Could not revoke a YouTube sign-in (${e::class.java.simpleName})")
        }
    }
}
