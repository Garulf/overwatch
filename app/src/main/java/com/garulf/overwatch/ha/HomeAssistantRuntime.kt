package com.garulf.overwatch.ha

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.garulf.overwatch.sync.ProtectedPreferences
import java.util.UUID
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
private data class Connection(
    val address: String,
    val token: String,
    val pins: List<String>,
    val sceneNamespace: String? = null,
) {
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
            val config = if (connection.sceneNamespace != null) connection else {
                connection.copy(sceneNamespace = UUID.randomUUID().toString()).also { save(it) }
            }
            replace(config, client(config.address, config.token))
        }
    }

    suspend fun connect(address: String, token: String): String? = change {
        val api = client(address.trim(), token.trim())
        val entities = api.load()
        val previous = session.value?.takeIf { it.address == api.address }
        val unchanged = previous != null && store.data.first()[connectionKey]?.let {
            Json.decodeFromString(Connection.serializer(), it).token == token.trim()
        } == true
        val connection = Connection(
            api.address, token.trim(), previous?.pins.orEmpty(),
            previous?.sceneNamespace?.takeIf { unchanged } ?: UUID.randomUUID().toString(),
        )
        save(connection)
        replace(connection, api, entities)
    }

    fun runScene(key: String, allowed: () -> Boolean, result: (String) -> Unit) {
        scope.launch {
            ready.await()
            if (!allowed()) return@launch
            val source = current.value
            if (source == null) result("Home Assistant is disconnected.")
            else source.runScene(key, allowed, result)
        }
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
        current.value = HaSession(api, scope, config.pins, entities, requireNotNull(config.sceneNamespace))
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
    internal val sceneNamespace: String = UUID.randomUUID().toString(),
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
    private val refreshed = MutableStateFlow(initial?.let { System.currentTimeMillis() })
    val lastRefresh = refreshed.asStateFlow()

    fun close() = scope.cancel()

    fun updatePins(ids: List<String>) {
        pins = ids
        panel.update { old ->
            val next = homePanel(old.entities, ids)
            old.copy(favorites = next.favorites, scenes = next.scenes, rooms = next.rooms)
        }
    }

    suspend fun refresh() = requests.withLock {
        if (panel.value.error != null) panel.update { HaPanelState(loading = true, pending = it.pending) }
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
        send(entity.id, level, ::notify) {
            panel.value.entities.firstOrNull { it.id == entity.id && it.available }
        }
    }

    // Only opaque, connection-specific keys leave the Home Assistant store.
    private fun sceneKey(entity: HaEntity) =
        UUID.nameUUIDFromBytes("$sceneNamespace/${entity.id}".toByteArray()).toString()

    fun shortcuts(state: HaPanelState): List<SceneShortcut> {
        val scenes = state.entities.filter { it.kind == HaKind.SCENE }
        val names = scenes.groupingBy { it.name }.eachCount()
        return scenes.map {
            val label = if (names[it.name] == 1) it.name else "${it.name} · ${it.room}"
            SceneShortcut(sceneKey(it), label, it.available)
        }.sortedBy { it.label.lowercase() }
    }

    fun runScene(key: String, allowed: () -> Boolean, result: (String) -> Unit) {
        val accepted = send(key, null, result) {
            reload()
            currentCoroutineContext().ensureActive()
            if (!allowed()) return@send null
            val latest = panel.value
            latest.error?.let { throw HaFailure(it) }
            latest.entities.singleOrNull { it.kind == HaKind.SCENE && it.available && sceneKey(it) == key }
                ?: throw HaFailure("Scene unavailable on this TV.")
        }
        if (!accepted) result("Home Assistant is busy.")
    }

    private fun send(
        id: String,
        level: Int?,
        result: (String) -> Unit,
        resolve: suspend () -> HaEntity?,
    ): Boolean {
        val before = state.value
        if (before.pending != null || !panel.compareAndSet(before, before.copy(pending = id, message = null))) return false
        feedback?.cancel()
        scope.launch {
            try {
                requests.withLock {
                    val target = resolve() ?: return@withLock
                    client.execute(target, level)
                    if (target.kind == HaKind.SCENE) result("Sent ${target.name}")
                    reload()
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                result((failure as? HaFailure)?.reason ?: "Couldn’t send the Home Assistant command.")
            } finally {
                panel.update { it.copy(pending = null) }
            }
        }
        return true
    }

    private suspend fun reload() {
        try {
            val entities = client.load()
            currentCoroutineContext().ensureActive()
            refreshed.value = System.currentTimeMillis()
            panel.update { homePanel(entities, pins).copy(message = it.message, pending = it.pending) }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            val error = (failure as? HaFailure)?.reason ?: "Couldn’t reach Home Assistant."
            panel.update { HaPanelState(error = error, pending = it.pending) }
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
