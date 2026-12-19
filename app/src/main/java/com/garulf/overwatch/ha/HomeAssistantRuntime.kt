package com.garulf.overwatch.ha

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.sync.ProtectedPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val connectionKey = stringPreferencesKey("home_assistant_connection")

@Serializable
private data class Connection(val address: String, val token: String, val pins: List<String>) {
    override fun toString() = "Connection(***)"
}

internal class HomeAssistantRuntime(
    private val scope: CoroutineScope,
    private val store: DataStore<Preferences>,
    private val client: (String, String) -> HaClient = { address, token -> HomeAssistantClient(address, token) },
) {
    companion object {
        fun local(scope: CoroutineScope, store: DataStore<Preferences>) =
            HomeAssistantRuntime(scope, ProtectedPreferences(store, listOf(connectionKey)))
    }

    private val changes = Mutex()
    private val current = MutableStateFlow<HaSession?>(null)
    val session = current.asStateFlow()
    val address: StateFlow<String?> = session.map { it?.address }.stateIn(scope, SharingStarted.Eagerly, null)
    private val ready = scope.async {
        guarded {
            val saved = store.data.first()[connectionKey] ?: return@guarded
            val connection = Json.decodeFromString(Connection.serializer(), saved)
            replace(connection, client(connection.address, connection.token))
        }
    }

    suspend fun connect(address: String, token: String): String? = change {
        val api = client(address.trim(), token.trim())
        val entities = api.load()
        val pins = session.value?.takeIf { it.address == api.address }?.pins.orEmpty()
        val connection = Connection(api.address, token.trim(), pins)
        save(connection)
        replace(connection, api, entities)
    }

    suspend fun disconnect(): String? = change {
        store.edit { it.remove(connectionKey) }
        current.value?.close()
        current.value = null
    }

    fun setFavorite(source: HaSession, id: String, pinned: Boolean) = scope.async {
        saveFavorite(source, id, pinned)
    }

    private suspend fun saveFavorite(source: HaSession, id: String, pinned: Boolean): String? = change {
        if (source !== current.value) throw HaFailure("Home Assistant connection changed.")
        val pins = if (pinned) (source.pins + id).distinct() else source.pins - id
        val saved = store.data.first()[connectionKey] ?: throw HaFailure("Home Assistant disconnected.")
        val connection = Json.decodeFromString(Connection.serializer(), saved)
        save(connection.copy(pins = pins))
        source.updatePins(pins)
    }

    private suspend fun save(connection: Connection) {
        store.edit { it[connectionKey] = Json.encodeToString(Connection.serializer(), connection) }
    }

    private fun replace(config: Connection, api: HaClient, entities: List<HaEntity>? = null) {
        current.value?.close()
        current.value = HaSession(api, scope, config.pins, entities)
    }

    private suspend fun change(action: suspend () -> Unit): String? {
        ready.await()
        return changes.withLock { guarded(action) }
    }

    private suspend fun guarded(action: suspend () -> Unit): String? = try {
        action()
        null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: HaFailure) {
        failure.reason
    } catch (_: Exception) {
        "Couldn’t update Home Assistant. Check your connection and try again."
    }
}

internal class HaSession(
    private val client: HaClient,
    parent: CoroutineScope,
    pins: List<String>,
    initial: List<HaEntity>?,
) {
    private val scope = CoroutineScope(parent.coroutineContext + SupervisorJob(parent.coroutineContext[Job]))
    private val requests = Mutex()
    private var feedback: Job? = null
    val address = client.address
    var pins = pins
        private set

    private val panel = MutableStateFlow(
        initial?.let { homePanel(it, pins) } ?: HaPanelState(loading = true),
    )
    val state = panel.asStateFlow()

    fun close() = scope.cancel()

    fun updatePins(ids: List<String>) {
        pins = ids
        panel.update { old ->
            val items = old.favorites + old.scenes + old.rooms.flatMap { it.entities }
            val next = homePanel(items, ids)
            old.copy(favorites = next.favorites, scenes = next.scenes, rooms = next.rooms)
        }
    }

    suspend fun refresh() = requests.withLock {
        if (panel.value.error != null) panel.value = HaPanelState(loading = true)
        reload()
    }

    fun retry() {
        scope.launch { refresh() }
    }

    suspend fun activateScene(id: String) = requests.withLock {
        checkConnected()
        reload()
        checkConnected()
        val latest = panel.value
        latest.error?.let { throw HaFailure(it) }
        val scene = latest.availableScenes.firstOrNull { it.id == id }
            ?: throw HaFailure("This scene is no longer available.")
        client.execute(scene)
        checkConnected()
    }

    private suspend fun checkConnected() {
        currentCoroutineContext().ensureActive()
        if (!scope.isActive) throw HaFailure("Home Assistant connection changed.")
    }

    fun command(entity: HaEntity, level: Int?) {
        if (!entity.available || level != null && (entity.level == null || level !in 0..100)) return
        val before = state.value
        if (before.pending != null || !panel.compareAndSet(before, before.copy(pending = entity.id, message = null))) return
        feedback?.cancel()
        scope.launch {
            try {
                requests.withLock {
                    val latest = panel.value
                    val found = latest.favorites + latest.scenes + latest.rooms.flatMap { it.entities }
                    val target = found.firstOrNull { it.id == entity.id && it.available } ?: return@withLock
                    client.execute(target, level)
                    if (target.kind == HaKind.SCENE) notify("Sent ${target.name}")
                    reload()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                notify((failure as? HaFailure)?.reason ?: "Couldn’t control ${entity.name}.")
            } finally {
                panel.update { it.copy(pending = null) }
            }
        }
    }

    private suspend fun reload() {
        try {
            val entities = client.load()
            currentCoroutineContext().ensureActive()
            panel.update { homePanel(entities, pins).copy(message = it.message, pending = it.pending) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val error = (failure as? HaFailure)?.reason ?: "Couldn’t reach Home Assistant."
            panel.value = HaPanelState(error = error)
        }
    }

    private fun notify(message: String) {
        panel.update { it.copy(message = message) }
        feedback = scope.launch {
            delay(3_000)
            panel.update { it.copy(message = null) }
        }
    }
}
