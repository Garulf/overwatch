package com.garulf.overwatch.youtube

import android.util.Log
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.youtube.api.YouTubeDataApi
import com.garulf.overwatch.youtube.api.YouTubeUnauthorizedException
import com.garulf.overwatch.youtube.oauth.AccessResult
import com.garulf.overwatch.youtube.oauth.YouTubeAccount
import com.garulf.overwatch.youtube.oauth.YouTubeAuth
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

private const val TAG = "YouTubeSubscriptionSync"
private const val ATTEMPTS = 2

sealed interface SyncResult {
    data object NotSignedIn : SyncResult
    data object NeedsSignIn : SyncResult
    data object NoClient : SyncResult
    data class Synced(val count: Int) : SyncResult
    data object Failed : SyncResult
}

class YouTubeSubscriptionSync(
    private val auth: YouTubeAuth,
    private val data: YouTubeDataApi,
    private val accounts: Flow<Map<String, YouTubeAccount>>,
    private val save: suspend (ProfileId, List<ChannelSeed>) -> Unit,
    private val clock: () -> Long,
) {
    suspend fun sync(profile: ProfileId): SyncResult =
        try {
            syncWithRetry(profile)
        } catch (e: IOException) {
            Log.d(TAG, "Could not sync YouTube subscriptions (${e::class.java.simpleName})")
            SyncResult.Failed
        }

    suspend fun syncAll(): Boolean {
        val signedIn = accounts.first().filterValues { !it.needsSignIn }.keys
        return signedIn.map { sync(ProfileId(it)) }.none { it == SyncResult.Failed }
    }

    private suspend fun syncWithRetry(profile: ProfileId): SyncResult {
        repeat(ATTEMPTS) {
            val token = when (val access = auth.accessToken(profile)) {
                is AccessResult.Ok -> access.token
                AccessResult.NotSignedIn -> return SyncResult.NotSignedIn
                AccessResult.NeedsSignIn -> return SyncResult.NeedsSignIn
                AccessResult.NoClient -> return SyncResult.NoClient
            }
            try {
                val seeds = data.subscriptions(token)
                save(profile, seeds)
                auth.recordSync(profile, clock())
                return SyncResult.Synced(seeds.size)
            } catch (e: YouTubeUnauthorizedException) {
                auth.invalidate(profile)
            }
        }
        return SyncResult.Failed
    }
}
