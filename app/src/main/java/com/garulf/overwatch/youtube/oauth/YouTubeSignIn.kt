package com.garulf.overwatch.youtube.oauth

import android.util.Log
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

sealed interface YouTubeSignInState {
    data object Idle : YouTubeSignInState
    data object RequestingCode : YouTubeSignInState
    data class ShowCode(val userCode: String, val verificationUrl: String, val expiresAt: Long) : YouTubeSignInState
    data object Finishing : YouTubeSignInState
    data class SignedIn(val accountTitle: String?) : YouTubeSignInState
    data class Failed(val message: String) : YouTubeSignInState
}

const val YOUTUBE_NO_CLIENT = "Add the Google Cloud client first."
const val YOUTUBE_CLIENT_REJECTED =
    "Google didn't accept the client. Check the client ID and secret, and that its type is TVs and Limited Input devices."
const val YOUTUBE_NETWORK_ERROR = "Couldn't reach Google. Check the network and try again."
const val YOUTUBE_SIGN_IN_DENIED = "Sign-in was declined."
const val YOUTUBE_NO_LASTING_ACCESS = "Google didn't grant lasting access. Try again."
const val YOUTUBE_SAVE_FAILED = "Couldn't save the sign-in on this TV. Try again."

private const val TAG = "YouTubeSignIn"
private const val SLOW_DOWN_STEP_MS = 5_000L

private class SignInFailed(val userMessage: String) : Exception()

class YouTubeSignIn(
    private val api: GoogleAuthApi,
    private val client: Flow<GoogleOAuthClient?>,
    private val channelTitle: suspend (String) -> String?,
    private val onSignedIn: suspend (ProfileId, AccessGrant, String?) -> Unit,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
) {
    private val mutableState = MutableStateFlow<YouTubeSignInState>(YouTubeSignInState.Idle)
    val state: StateFlow<YouTubeSignInState> = mutableState

    private var job: Job? = null

    fun start(profile: ProfileId) {
        job?.cancel()
        mutableState.value = YouTubeSignInState.RequestingCode
        job = scope.launch {
            try {
                run(profile)
            } catch (e: SignInFailed) {
                mutableState.value = YouTubeSignInState.Failed(e.userMessage)
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        mutableState.value = YouTubeSignInState.Idle
    }

    private suspend fun run(profile: ProfileId) {
        val oauthClient = client.first() ?: throw SignInFailed(YOUTUBE_NO_CLIENT)
        val grant = awaitGrant(oauthClient)
        if (grant.refreshToken == null) throw SignInFailed(YOUTUBE_NO_LASTING_ACCESS)
        mutableState.value = YouTubeSignInState.Finishing
        val title = titleOrNull(grant.accessToken)
        try {
            onSignedIn(profile, grant, title)
        } catch (e: IOException) {
            throw SignInFailed(YOUTUBE_SAVE_FAILED)
        }
        mutableState.value = YouTubeSignInState.SignedIn(title)
    }

    private suspend fun awaitGrant(oauthClient: GoogleOAuthClient): AccessGrant {
        var code = showNewCode(oauthClient)
        var intervalMs = code.intervalMs
        while (true) {
            delay(intervalMs)
            if (clock() >= code.expiresAt) {
                code = showNewCode(oauthClient)
                intervalMs = code.intervalMs
                continue
            }
            when (val result = pollOrPending(oauthClient, code.deviceCode)) {
                DevicePoll.Pending -> Unit
                DevicePoll.SlowDown -> intervalMs += SLOW_DOWN_STEP_MS
                DevicePoll.Denied -> throw SignInFailed(YOUTUBE_SIGN_IN_DENIED)
                DevicePoll.Expired -> {
                    code = showNewCode(oauthClient)
                    intervalMs = code.intervalMs
                }
                is DevicePoll.Granted -> return result.grant
            }
        }
    }

    private class ShownCode(val deviceCode: String, val expiresAt: Long, val intervalMs: Long)

    private suspend fun showNewCode(oauthClient: GoogleOAuthClient): ShownCode {
        val code = try {
            api.requestCode(oauthClient)
        } catch (e: GoogleClientRejectedException) {
            throw SignInFailed(YOUTUBE_CLIENT_REJECTED)
        } catch (e: IOException) {
            throw SignInFailed(YOUTUBE_NETWORK_ERROR)
        }
        val expiresAt = clock() + code.expiresInSeconds * 1000
        mutableState.value = YouTubeSignInState.ShowCode(code.userCode, code.verificationUrl, expiresAt)
        return ShownCode(code.deviceCode, expiresAt, code.intervalSeconds * 1000)
    }

    private suspend fun pollOrPending(oauthClient: GoogleOAuthClient, deviceCode: String): DevicePoll =
        try {
            api.poll(oauthClient, deviceCode)
        } catch (e: GoogleClientRejectedException) {
            throw SignInFailed(YOUTUBE_CLIENT_REJECTED)
        } catch (e: IOException) {
            Log.d(TAG, "Polling Google failed (${e::class.java.simpleName})")
            DevicePoll.Pending
        }

    private suspend fun titleOrNull(accessToken: String): String? =
        try {
            channelTitle(accessToken)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.d(TAG, "Could not read the channel title (${e::class.java.simpleName})")
            null
        }
}
