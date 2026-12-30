package com.garulf.overwatch.music

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MusicViewModelTest {
    private val library = FakeMusicLibrary()
    private val session = MutableStateFlow<MusicSession?>(MusicSession(library, "http://10.0.0.5:8095/", "tv", openApp = true))
    private val online = library.found
    private val appears = CompletableDeferred<Unit>()
    private val model by lazy { MusicViewModel(session, MusicStarter({ true }) { appears.await() }, { null }, { null }) }
    private val first = musicItem(MusicKind.ALBUM, "a1")
    private val second = musicItem(MusicKind.ALBUM, "a2")

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() {
        model.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    private fun playWhileOffline() {
        library.found = online.map { it.copy(available = false) }
        model.play(first)
        library.found = online
        assertEquals(emptyList<Any>(), library.played)
    }

    @Test
    fun aNewerPickReplacesOneStillWaitingForItsPlayer() {
        playWhileOffline()
        model.play(second)
        appears.complete(Unit)
        assertEquals(listOf("tv" to MusicPlay(listOf(second.uri))), library.played.toList())
    }

    @Test
    fun disconnectingDropsWhatWasWaiting() {
        playWhileOffline()
        session.value = null
        appears.complete(Unit)
        assertEquals(emptyList<Any>(), library.played)
    }
}
