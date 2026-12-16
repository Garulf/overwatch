package com.garulf.overwatch.plex

import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.ProfileId
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first

sealed interface HomeUsersResult {
    data class Ok(val users: List<PlexHomeUser>) : HomeUsersResult
    data object NotSignedIn : HomeUsersResult
    data object Unreachable : HomeUsersResult
}

sealed interface LinkResult {
    data object Linked : LinkResult
    data object WrongPin : LinkResult
    data object NotSignedIn : LinkResult
    data object Unreachable : LinkResult
}

internal fun PlexHomeUser.requiresPin(managedSecondary: Boolean) = protected && (!admin || managedSecondary)

class PlexHomeLinker(
    private val account: Flow<PlexAccount?>,
    private val tv: PlexTvApi,
    private val saveTokens: suspend (ProfileId, PlexProfileTokens?) -> Unit,
    private val saveLink: suspend (ProfileId, PlexUserLink?) -> Unit,
) {
    suspend fun users(): HomeUsersResult {
        val token = accountToken() ?: return HomeUsersResult.NotSignedIn
        return try {
            HomeUsersResult.Ok(tv.homeUsers(token))
        } catch (e: PlexUnauthorizedException) {
            HomeUsersResult.NotSignedIn
        } catch (e: IOException) {
            HomeUsersResult.Unreachable
        }
    }

    suspend fun link(profile: ProfileId, user: PlexHomeUser, pin: String?): LinkResult {
        val current = account.first() ?: return LinkResult.NotSignedIn
        val tokens = try {
            if (user.admin) {
                if (user.requiresPin(current.managedSecondary)) {
                    if (pin.isNullOrBlank()) return LinkResult.WrongPin
                    tv.switchUser(current.secrets.accountToken, user.uuid, pin)
                }
                null
            } else {
                tokensFor(current, user, pin)
            }
        } catch (e: PlexPinRejectedException) {
            return LinkResult.WrongPin
        } catch (e: PlexUnauthorizedException) {
            return LinkResult.NotSignedIn
        } catch (e: IOException) {
            return LinkResult.Unreachable
        }
        saveTokens(profile, tokens)
        saveLink(profile, PlexUserLink(user.id, user.uuid, user.title, user.admin))
        return LinkResult.Linked
    }

    suspend fun unlink(profile: ProfileId) {
        saveTokens(profile, null)
        saveLink(profile, null)
    }

    private suspend fun accountToken(): String? = account.first()?.secrets?.accountToken

    private suspend fun tokensFor(current: PlexAccount, user: PlexHomeUser, pin: String?): PlexProfileTokens {
        val userToken = tv.switchUser(current.secrets.accountToken, user.uuid, pin)
        val resources = tv.resources(userToken)
        return PlexProfileTokens(user.uuid, userToken, serverAccessToken(resources, current.server.machineId))
    }
}
