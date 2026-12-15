package com.garulf.overwatch.ui.sound

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SoundSettingsFlowTest {
    @Test
    fun firstMoveUsesSettingsReceivedBeforeAnyKeyPress() = runTest(UnconfinedTestDispatcher()) {
        val stored = MutableSharedFlow<SoundSettings>()
        val frames = ManualFrames()
        val played = mutableListOf<UiSound>()
        val sounds = UiSounds({ played += it }, stored, backgroundScope, frames::schedule)

        stored.emit(SoundSettings(uiSounds = true, navigationSounds = true))
        sounds.navigated(moved = true, repeat = false, atMs = 0)
        frames.pass()

        assertEquals(listOf(UiSound.BASIC_NAV), played)
    }

    @Test
    fun soundsStaySilentUntilTheStoredSettingsAreRead() = runTest(UnconfinedTestDispatcher()) {
        val stored = MutableSharedFlow<SoundSettings>()
        val current = stored.readSoundSettings(backgroundScope)
        assertFalse(UiSound.entries.any(current.value::allows))
        stored.emit(SoundSettings(uiSounds = true, navigationSounds = false))
        assertEquals(SoundSettings(uiSounds = true, navigationSounds = false), current.value)
    }
}
