package com.garulf.overwatch.youtube.oauth

import java.io.IOException

internal class FakeGoogleAuth : GoogleAuthApi {
    val codes = ArrayDeque<DeviceCode>()
    val polls = ArrayDeque<DevicePoll>()
    val refreshes = HashMap<String, TokenRefresh>()
    val refreshCalls = mutableListOf<String>()
    val revoked = mutableListOf<String>()
    val pollTimes = mutableListOf<Long>()
    var codeRequests = 0
    var now: () -> Long = { 0 }
    var failPollsWithIo = 0
    var rejectClient = false
    var refreshFailsWithIo = false
    var revokeFails = false

    override suspend fun requestCode(client: GoogleOAuthClient): DeviceCode {
        codeRequests++
        if (rejectClient) throw GoogleClientRejectedException()
        return codes.removeFirstOrNull() ?: throw IOException("no code queued")
    }

    override suspend fun poll(client: GoogleOAuthClient, deviceCode: String): DevicePoll {
        pollTimes += now()
        if (failPollsWithIo > 0) {
            failPollsWithIo--
            throw IOException("down")
        }
        return polls.removeFirstOrNull() ?: DevicePoll.Pending
    }

    override suspend fun refresh(client: GoogleOAuthClient, refreshToken: String): TokenRefresh {
        refreshCalls += refreshToken
        if (refreshFailsWithIo) throw IOException("down")
        return refreshes[refreshToken] ?: TokenRefresh.Ok(AccessGrant("access-for-$refreshToken", 3600, null))
    }

    override suspend fun revoke(token: String) {
        revoked += token
        if (revokeFails) throw IOException("down")
    }
}
