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
    fun soundsStaySilentUntilTheStoredSettingsAreRead() = runTest(UnconfinedTestDispatcher()) {
        val stored = MutableSharedFlow<SoundSettings>()
        val current = stored.readSoundSettings(backgroundScope)
        assertFalse(UiSound.entries.any(current.value::allows))
        stored.emit(SoundSettings(uiSounds = true, navigationSounds = false))
        assertEquals(SoundSettings(uiSounds = true, navigationSounds = false), current.value)
    }
}
