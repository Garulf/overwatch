package com.garulf.overwatch.plex

import com.garulf.overwatch.settings.PlexSecrets
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class ServerChoice(val machineId: String, val name: String)

sealed interface SignInState {
    data object Idle : SignInState
    data object RequestingCode : SignInState
    data class ShowCode(val code: String, val expiresAt: Long) : SignInState
    data object FindingServer : SignInState
    data class ChooseServer(val servers: List<ServerChoice>) : SignInState
    data class Connected(val serverName: String) : SignInState
    data class Failed(val message: String) : SignInState
}

const val PLEX_LINK_PROMPT = "Go to plex.tv/link on your phone or computer and enter this code"
const val PLEX_NETWORK_ERROR = "Couldn't reach plex.tv. Check the network and try again."
const val PLEX_NO_SERVER = "No Plex server found on this account."
const val PLEX_SERVER_UNREACHABLE = "Found your server but couldn't connect to it from this TV."

class PlexSignIn(
    private val tv: PlexTvApi,
    private val prober: ConnectionProber,
    private val save: suspend (PlexServerConfig, PlexSecrets) -> Unit,
    private val clock: () -> Long,
    private val scope: CoroutineScope,
    private val pollMs: Long = 2_000,
) {
    private val mutableState = MutableStateFlow<SignInState>(SignInState.Idle)
    val state: StateFlow<SignInState> = mutableState

    private var job: Job? = null
    private var choice: CompletableDeferred<String>? = null

    fun start() {
        job?.cancel()
        mutableState.value = SignInState.RequestingCode
        job = scope.launch { run() }
    }

    fun cancel() {
        job?.cancel()
        job = null
        choice = null
        mutableState.value = SignInState.Idle
    }

    fun choose(machineId: String) {
        choice?.complete(machineId)
    }

    private fun fail(message: String) {
        mutableState.value = SignInState.Failed(message)
    }

    private suspend fun run() {
        val token = try {
            awaitAccountToken()
        } catch (e: PlexUnauthorizedException) {
            return fail(PLEX_NETWORK_ERROR)
        } catch (e: IOException) {
            return fail(PLEX_NETWORK_ERROR)
        }
        mutableState.value = SignInState.FindingServer
        val owned = try {
            ownedServers(tv.resources(token))
        } catch (e: IOException) {
            return fail(PLEX_NETWORK_ERROR)
        }
        val resource = pickServer(owned) ?: return fail(PLEX_NO_SERVER)
        mutableState.value = SignInState.FindingServer
        connect(resource, token)
    }

    private suspend fun awaitAccountToken(): String {
        var pin = showNewCode()
        while (true) {
            delay(pollMs)
            if (clock() >= pin.expiresAt) {
                pin = showNewCode()
                continue
            }
            val token = try {
                tv.pollPin(pin.id).authToken
            } catch (e: PlexUnauthorizedException) {
                throw e
            } catch (e: IOException) {
                null
            }
            if (token != null) return token
        }
    }

    private suspend fun showNewCode(): PlexPin {
        val pin = tv.createPin()
        mutableState.value = SignInState.ShowCode(pin.code, pin.expiresAt)
        return pin
    }

    private suspend fun pickServer(owned: List<PlexResource>): PlexResource? {
        if (owned.size <= 1) return owned.firstOrNull()
        val pending = CompletableDeferred<String>()
        choice = pending
        mutableState.value = SignInState.ChooseServer(owned.map { ServerChoice(it.clientIdentifier, it.name) })
        val machineId = pending.await()
        choice = null
        return owned.firstOrNull { it.clientIdentifier == machineId }
    }

    private suspend fun connect(resource: PlexResource, accountToken: String) {
        val uri = prober.firstReachable(connectionCandidates(resource), resource.clientIdentifier)
            ?: return fail(PLEX_SERVER_UNREACHABLE)
        try {
            save(resource.toServerConfig(uri), PlexSecrets(accountToken, resource.accessToken ?: accountToken))
        } catch (e: IOException) {
            return fail(PLEX_SERVER_UNREACHABLE)
        }
        mutableState.value = SignInState.Connected(resource.name)
    }
}
