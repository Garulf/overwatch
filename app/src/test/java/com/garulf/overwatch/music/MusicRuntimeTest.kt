package com.garulf.overwatch.music

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicRuntimeTest {
    private val fake = FakeMusicServer()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val store = object : DataStore<Preferences> {
        override val data = MutableStateFlow(emptyPreferences())
        override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
            transform(data.value).also { data.value = it }
    }
    private val address get() = fake.server.url("/").toString()

    private fun runtime() = MusicRuntime(scope, store)
    private fun saved() = store.data.value.asMap().values.joinToString()

    @After
    fun tearDown() {
        scope.cancel()
        fake.server.shutdown()
    }

    private suspend fun until(done: () -> Boolean) = withTimeout(5_000) { while (!done()) delay(20) }

    @Test
    fun keepsItsOwnTokenAndNeverThePassword() = runBlocking {
        assertNull(runtime().connect(address, " $TEST_USER ", TEST_PHRASE))
        assertTrue(LASTING in saved())
        assertFalse(TEST_PHRASE in saved())
        assertEquals("the short login is over", setOf(LASTING), fake.accepted.toSet())
        val next = runtime()
        val session = withTimeout(5_000) { next.session.first { it != null }!! }
        assertEquals(address, session.address)
        assertEquals(emptyList<MusicPlayer>(), session.library.players())
    }

    @Test
    fun keepsTheShortLoginWhenItMayNotMakeATokenItself() = runBlocking {
        fake.answers["auth/token/create"] = { fake.json("{}", 403) }
        val runtime = runtime()
        assertNull(runtime.connect(address, TEST_USER, TEST_PHRASE))
        assertEquals(emptyList<MusicPlayer>(), runtime.session.value!!.library.players())
    }

    @Test
    fun aWrongPasswordKeepsTheOldConnection() = runBlocking {
        val runtime = runtime()
        runtime.connect(address, TEST_USER, TEST_PHRASE)
        val before = saved()
        assertNotNull(runtime.connect(address, TEST_USER, "wrong"))
        assertNotNull(runtime.connect("not an address", TEST_USER, TEST_PHRASE))
        assertEquals(before, saved())
        assertNotNull(runtime.session.value)
    }

    @Test
    fun disconnectingEndsTheLoginOnTheServer() = runBlocking {
        val runtime = runtime()
        runtime.connect(address, TEST_USER, TEST_PHRASE)
        assertNull(runtime.disconnect())
        assertNull(runtime.session.value)
        assertTrue(store.data.value.asMap().isEmpty())
        until { fake.accepted.isEmpty() }
    }

    @Test
    fun aPastedTokenSurvivesDisconnecting() = runBlocking {
        fake.accepted += "pasted"
        val runtime = runtime()
        assertNotNull(runtime.connect(address, "", "unknown"))
        assertNull(runtime.connect(address, "", " pasted "))
        assertNull(runtime.disconnect())
        delay(200)
        assertEquals(setOf("pasted"), fake.accepted.toSet())
    }

    @Test
    fun remembersThePlayerWithoutReloadingTheLibrary() = runBlocking {
        val runtime = runtime()
        runtime.connect(address, TEST_USER, TEST_PHRASE)
        val library = runtime.session.value!!.library
        assertTrue(runtime.session.value!!.openApp)
        runtime.choosePlayer("tv")
        runtime.setOpenApp(false)
        assertSame(library, runtime.session.value!!.library)
        val again = withTimeout(5_000) { runtime().session.first { it != null }!! }
        assertEquals("tv", again.player)
        assertFalse(again.openApp)
    }
}
