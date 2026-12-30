package com.garulf.overwatch.music

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.sync.ProtectedPreferences
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val musicConnectionKey = stringPreferencesKey("music_connection")

private const val NOT_SAVED = "Couldn't save the Music Assistant connection on this TV."

@Serializable
private data class Connection(
    val address: String,
    val token: String,
    val madeHere: Boolean,
    val player: String? = null,
    val openApp: Boolean = true,
) {
    override fun toString() = "Connection(***)"
}

/** The connected server, with the player this TV starts music on and whether Music Assistant TV opens afterwards. */
data class MusicSession(val library: MusicLibrary, val address: String, val player: String?, val openApp: Boolean)

/** This TV's connection to Music Assistant. It keeps a token, never the password. */
internal class MusicRuntime(private val scope: CoroutineScope, private val store: DataStore<Preferences>) {
    companion object {
        fun local(scope: CoroutineScope, store: DataStore<Preferences>) =
            MusicRuntime(scope, ProtectedPreferences(store, listOf(musicConnectionKey)))
    }

    private class Live(val connection: Connection, val server: MusicServer, val library: MusicLibrary)

    private val changes = Mutex()
    private val current = MutableStateFlow<Live?>(null)
    private val open = MutableStateFlow<MusicSession?>(null)
    val session: StateFlow<MusicSession?> = open.asStateFlow()
    val address: StateFlow<String?> = open.map { it?.address }.stateIn(scope, SharingStarted.Eagerly, null)

    private val ready = scope.async(Dispatchers.IO) {
        try {
            store.data.first()[musicConnectionKey]?.let { show(live(Json.decodeFromString(Connection.serializer(), it))) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            show(null)
        }
    }

    private fun live(connection: Connection): Live {
        val server = MusicServer(musicAddress(connection.address), connection.token)
        return Live(connection, server, ServerMusicLibrary(server))
    }

    private fun show(live: Live?) {
        current.value = live
        open.value = live?.run { MusicSession(library, connection.address, connection.player, connection.openApp) }
    }

    /** Null when it worked, otherwise why it didn't. */
    suspend fun connect(address: String, user: String, secret: String): String? = change {
        val url = musicAddress(address)
        val token = musicToken(url, user.trim(), secret)
        val previous = current.value?.takeIf { it.connection.address == url.toString() }
        val next = live(
            Connection(url.toString(), token, user.isNotBlank(), previous?.connection?.player, previous?.connection?.openApp ?: true),
        )
        next.library.players()
        save(next.connection)
        show(next)
        if (previous != null && previous.connection.token != token) forget(previous)
    }

    suspend fun disconnect(): String? = change {
        val old = current.value
        store.edit { it.remove(musicConnectionKey) }
        show(null)
        if (old != null) forget(old)
    }

    suspend fun choosePlayer(id: String): String? = update { it.copy(player = id) }

    suspend fun setOpenApp(on: Boolean): String? = update { it.copy(openApp = on) }

    private suspend fun update(edit: (Connection) -> Connection): String? = change {
        val live = current.value ?: return@change
        val connection = edit(live.connection)
        save(connection)
        show(Live(connection, live.server, live.library))
    }

    /** Ends the login on the server too, unless it is a token the owner made and may use elsewhere. */
    private fun forget(live: Live) {
        if (!live.connection.madeHere) return
        scope.launch {
            try {
                live.server.logOut()
            } catch (_: MusicFailure) {
                // An unreachable server keeps the token until it expires or is removed there.
            }
        }
    }

    private suspend fun save(connection: Connection) {
        store.edit { it[musicConnectionKey] = Json.encodeToString(Connection.serializer(), connection) }
    }

    private suspend fun change(action: suspend () -> Unit): String? {
        ready.await()
        return changes.withLock {
            try {
                withContext(Dispatchers.IO) { action() }
                null
            } catch (failure: MusicFailure) {
                failure.reason
            } catch (_: IOException) {
                NOT_SAVED
            }
        }
    }
}
