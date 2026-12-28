package com.garulf.overwatch.cameras

import android.os.SystemClock
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.sync.ProtectedPreferences
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val frigateConnectionKey = stringPreferencesKey("frigate_connection")

@Serializable
private data class Connection(
    val address: String,
    val user: String,
    val password: String,
    val fingerprint: String? = null,
    val admin: Boolean = false,
    val overview: Map<String, String> = emptyMap(),
) {
    override fun toString() = "Connection(***)"
}

@Serializable
internal data class CameraGrant(
    val address: String,
    val fingerprint: String?,
    val token: String,
    val overview: Map<String, String> = emptyMap(),
) {
    override fun toString() = "CameraGrant(***)"
}

internal data class FrigateDetails(val address: String, val admin: Boolean, val overview: Map<String, String> = emptyMap())

internal sealed interface FrigateConnect {
    data object Connected : FrigateConnect
    data class Untrusted(val fingerprint: String) : FrigateConnect
    data class Failed(val reason: String) : FrigateConnect
}

internal class FrigateRuntime(
    private val scope: CoroutineScope,
    private val store: DataStore<Preferences>,
    private val clock: () -> Long,
) {
    companion object {
        fun local(scope: CoroutineScope, store: DataStore<Preferences>) = FrigateRuntime(
            scope, ProtectedPreferences(store, listOf(frigateConnectionKey)), SystemClock::elapsedRealtime,
        )
    }

    private class Live(val connection: Connection, val tokens: LoginTokens, val session: FrigateSession)

    private val changes = Mutex()
    private val current = MutableStateFlow<Live?>(null)
    private var login: Job? = null
    val session: StateFlow<FrigateSession?> =
        current.map { it?.session }.stateIn(scope, SharingStarted.Eagerly, null)
    val details: StateFlow<FrigateDetails?> = current.map { live ->
        live?.connection?.let { FrigateDetails(it.address, it.admin, it.overview) }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private val ready = scope.async(Dispatchers.IO) {
        try {
            store.data.first()[frigateConnectionKey]?.let { saved ->
                current.value = live(Json.decodeFromString(Connection.serializer(), saved), null)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            current.value = null
        }
    }

    private fun live(connection: Connection, token: FrigateToken?): Live {
        val address = frigateAddress(connection.address)
        val http = frigateHttp(address, connection.fingerprint)
        val account = FrigateAccount(connection.user, connection.password)
        val tokens = LoginTokens(token, clock) { logIn(http, address, account) }
        return Live(connection, tokens, FrigateSession(address, http, tokens, connection.overview))
    }

    suspend fun connect(address: String, user: String, password: String, trusted: String? = null): FrigateConnect = change {
        try {
            val url = frigateAddress(address)
            val saved = current.value?.connection?.takeIf { it.address == url.toString() }
            val fingerprint = (trusted ?: saved?.fingerprint).takeIf { url.isHttps }
            val account = FrigateAccount(user.trim(), password)
            val token = try {
                logIn(frigateHttp(url, fingerprint), url, account)
            } catch (e: IOException) {
                val seen = if (e.isCertificateProblem()) seenFingerprint(url) else null
                return@change FrigateConnect.Untrusted(seen ?: throw e)
            }
            val connection = Connection(
                url.toString(), account.user, account.password, fingerprint, token.admin, saved?.overview.orEmpty(),
            )
            val next = live(connection, token)
            next.session.cameras()
            save(connection)
            current.value = next
            FrigateConnect.Connected
        } catch (e: IOException) {
            FrigateConnect.Failed(frigateFailure(e).reason)
        }
    }

    suspend fun disconnect() = change {
        store.edit { it.remove(frigateConnectionKey) }
        current.value = null
    }

    suspend fun setOverview(camera: String, stream: String) = change {
        val live = current.value ?: return@change
        val connection = live.connection.copy(overview = live.connection.overview + (camera to stream))
        save(connection)
        live.session.overview.value = connection.overview
        current.value = Live(connection, live.tokens, live.session)
    }

    fun grantFor(person: ProfileId, people: Set<ProfileId>, rejected: String? = null): CameraGrant? {
        if (person !in people) return null
        val live = current.value ?: return null
        val token = live.tokens.ready()
        if (token != null && token == rejected) logIn(live) { it.renew(token) }
        else if (live.tokens.wantsLogin()) logIn(live) { it.current() }
        if (token == null) return null
        return CameraGrant(live.connection.address, live.connection.fingerprint, token, live.connection.overview)
    }

    @Synchronized
    private fun logIn(live: Live, block: (LoginTokens) -> Unit) {
        if (login?.isActive == true) return
        login = scope.launch(Dispatchers.IO) {
            try {
                block(live.tokens)
            } catch (_: IOException) {
                // The next request for a grant tries again once the login pause is over.
            }
        }
    }

    private suspend fun save(connection: Connection) {
        store.edit { it[frigateConnectionKey] = Json.encodeToString(Connection.serializer(), connection) }
    }

    private suspend fun <T> change(action: suspend () -> T): T {
        ready.await()
        return changes.withLock { withContext(Dispatchers.IO) { action() } }
    }
}
