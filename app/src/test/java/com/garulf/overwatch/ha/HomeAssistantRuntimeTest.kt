package com.garulf.overwatch.ha

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.garulf.overwatch.settings.SecretKeys
import com.garulf.overwatch.settings.SettingsKeys
import com.garulf.overwatch.sync.ProtectedPreferences
import com.garulf.overwatch.sync.SealedValue
import javax.crypto.KeyGenerator
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeAssistantRuntimeTest {
    private val lamp = HaEntity("light.desk", "Desk", "Office", HaKind.LIGHT, level = 0)
    private val fan = HaEntity("fan.ceiling", "Fan", "Bedroom", HaKind.FAN, on = true)
    private val scene = HaEntity("scene.reading", "Reading", "Office", HaKind.SCENE)
    private val patio = HaEntity("switch.patio", "Lamp", "Patio", HaKind.SWITCH)
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            transform(data.value).also { data.value = it }
    }
    private val key = KeyGenerator.getInstance("AES").generateKey()
    private val protected = ProtectedPreferences(store, listOf(connectionKey)) { SealedValue(it) { key } }
    private val api = object : HaClient {
        override val address = "https://ha.example"
        var items = listOf(scene, fan, lamp, patio)
        var fail = false
        var loading: CompletableDeferred<Unit>? = null
        val calls = mutableListOf<Pair<String, Int?>>()
        override suspend fun load(): List<HaEntity> {
            loading?.await()
            if (fail) throw HaFailure("Could not connect")
            return items
        }
        override suspend fun execute(entity: HaEntity, level: Int?) {
            calls += entity.id to level
            items = items.map { if (it == lamp) lamp.copy(on = true, level = level ?: 50) else it }
        }
    }

    @Test fun pinsAcrossRoomsPreserveOrderAndNeverAppearTwice() {
        val panel = homePanel(api.items, listOf(patio.id, scene.id, lamp.id, "light.gone", lamp.id))
        assertEquals(listOf(patio, lamp), panel.favorites)
        assertEquals(listOf(scene), panel.scenes)
        assertEquals(listOf(HaRoom("Bedroom", listOf(fan))), panel.rooms)
        val unpinned = homePanel(api.items, emptyList())
        assertEquals(listOf("Bedroom", "Office", "Patio"), unpinned.rooms.map { it.name })
        assertEquals(listOf(lamp, scene), unpinned.rooms[1].entities)
    }

    @Test fun movieNightOffersAvailableScenesWithFavoritesFirstAndRunsOnlyTheSelection() = runTest {
        val cinema = HaEntity("scene.cinema", "Cinema", "Den", HaKind.SCENE)
        val offline = scene.copy(id = "scene.offline", available = false)
        api.items += listOf(cinema, offline)
        val session = HaSession(api, backgroundScope, listOf(scene.id, lamp.id, offline.id), api.items)
        assertEquals(listOf(scene, cinema), session.state.value.availableScenes)
        session.activateScene(cinema.id)
        assertEquals(listOf(cinema.id to null), api.calls)
    }

    @Test fun movieNightRechecksTheSceneAndConnectionBeforeSending() = runTest {
        val session = HaSession(api, backgroundScope, emptyList(), api.items)
        api.items = listOf(scene.copy(available = false), lamp)
        assertTrue(runCatching { session.activateScene(scene.id) }.exceptionOrNull() is HaFailure)
        assertTrue(runCatching { session.activateScene(lamp.id) }.exceptionOrNull() is HaFailure)
        api.items = emptyList()
        assertTrue(runCatching { session.activateScene(scene.id) }.exceptionOrNull() is HaFailure)
        api.items = listOf(scene)
        api.fail = true
        assertEquals("Could not connect", runCatching { session.activateScene(scene.id) }.exceptionOrNull()?.message)
        api.fail = false
        session.close()
        assertTrue(runCatching { session.activateScene(scene.id) }.exceptionOrNull() is HaFailure)
        assertTrue(api.calls.isEmpty())
    }

    @Test fun cancellingTheSceneCheckDoesNotLeaveACommandRunningInTheSession() = runTest {
        val session = HaSession(api, backgroundScope, emptyList(), api.items)
        val gate = CompletableDeferred<Unit>()
        api.loading = gate
        val request = launch { session.activateScene(scene.id) }
        runCurrent()
        request.cancel()
        gate.complete(Unit)
        runCurrent()
        assertTrue(api.calls.isEmpty())
    }

    @Test fun savesOnlyVerifiedConnectionsAndRestoresEncryptedLocalPins() = runTest {
        val runtime = HomeAssistantRuntime(backgroundScope, protected) { _, _ -> api }
        assertNull(runtime.connect(api.address, "private-value"))
        val session = runtime.session.value!!
        assertNull(runtime.setFavorite(session, fan.id, true).await())
        assertNull(runtime.setFavorite(session, scene.id, true).await())
        val saved = store.data.value[connectionKey]!!
        assertFalse(saved.contains("private-value"))
        assertFalse(saved.contains(api.address))
        assertFalse(saved.contains(fan.id))
        assertFalse((SecretKeys.all + SettingsKeys.all).contains(connectionKey))
        api.fail = true
        assertEquals("Could not connect", runtime.connect("https://other.example", "test"))
        assertSame(session, runtime.session.value)
        assertEquals(saved, store.data.value[connectionKey])
        api.fail = false
        val restored = HomeAssistantRuntime(backgroundScope, protected) { url, token ->
            assertEquals(api.address, url)
            assertEquals("private-value", token)
            api
        }
        val next = restored.session.filterNotNull().first()
        next.refresh()
        assertEquals(listOf(fan), next.state.value.favorites)
        assertEquals(listOf(scene), next.state.value.scenes)
        assertNull(restored.setFavorite(next, fan.id, false).await())
        assertTrue(next.state.value.favorites.isEmpty())
        assertEquals(listOf(fan), next.state.value.rooms.first().entities)
        assertNull(restored.disconnect())
        assertNull(restored.session.value)
        assertNull(store.data.value[connectionKey])
        assertNotNull(restored.setFavorite(next, scene.id, false).await())
        assertNull(store.data.value[connectionKey])
    }

    @Test fun leavingThePickerDoesNotCancelAnAcceptedChange() = runTest {
        val runtime = HomeAssistantRuntime(backgroundScope, store) { _, _ -> api }
        assertNull(runtime.connect(api.address, "test"))
        val session = runtime.session.value!!
        val save = runtime.setFavorite(session, lamp.id, true)
        val dialog = launch { save.await() }
        dialog.cancel()
        runCurrent()
        assertEquals(listOf(lamp), session.state.value.favorites)
    }

    @Test fun commandsRefreshBothFavoritesAndRoomsAndIgnoreRepeatedOrUnavailableRequests() = runTest {
        val session = HaSession(api, backgroundScope, listOf(scene.id), api.items)
        session.command(lamp.copy(available = false), null)
        session.command(lamp, 120)
        session.command(scene, null)
        session.command(scene, null)
        assertEquals(scene.id, session.state.value.pending)
        runCurrent()
        assertEquals(listOf(scene.id to null), api.calls)
        assertEquals(50, session.state.value.rooms[1].entities.single().level)
        assertNull(session.state.value.pending)
        api.fail = true
        session.refresh()
        assertEquals("Could not connect", session.state.value.error)
        assertTrue(session.state.value.rooms.isEmpty())
        api.fail = false
        session.retry()
        runCurrent()
        assertNull(session.state.value.error)
        assertEquals(listOf(scene), session.state.value.scenes)
        session.close()
        session.command(fan, null)
        runCurrent()
        assertEquals(1, api.calls.size)
    }
}
