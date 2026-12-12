package com.garulf.overwatch.ui.sound

import org.junit.Assert.assertEquals
import org.junit.Test

private class FakePool(
    private val missing: Set<UiSound> = emptySet(),
    private val rejected: Set<UiSound> = emptySet(),
) : SamplePool {
    val loads = mutableListOf<UiSound>()
    val plays = mutableListOf<Pair<Int, Float>>()
    private var listener: (Int, Boolean) -> Unit = { _, _ -> }

    override fun load(sound: UiSound): Int? {
        if (sound in missing) return null
        if (sound in rejected) return 0
        loads += sound
        return loads.size
    }

    override fun play(id: Int, gain: Float) {
        plays += id to gain
    }

    override fun setOnLoaded(listener: (id: Int, ok: Boolean) -> Unit) {
        this.listener = listener
    }

    fun finish(id: Int, ok: Boolean = true) = listener(id, ok)

    fun finishAll() = (1..loads.size).forEach { finish(it) }

    fun idOf(sound: UiSound) = loads.indexOf(sound) + 1
}

class SoundBankTest {
    @Test
    fun loadsEverySound() {
        val pool = FakePool()
        SoundBank(pool).loadAll()
        assertEquals(UiSound.entries.toList(), pool.loads)
    }

    @Test
    fun playsNothingUntilLoadingHasFinished() {
        val pool = FakePool()
        val bank = SoundBank(pool).apply { loadAll() }
        pool.finish(pool.idOf(UiSound.BASIC_NAV))
        bank.play(UiSound.BASIC_NAV)
        assertEquals(emptyList<Pair<Int, Float>>(), pool.plays)

        pool.finishAll()
        bank.play(UiSound.BASIC_NAV)
        assertEquals(listOf(pool.idOf(UiSound.BASIC_NAV) to UI_SOUND_GAIN), pool.plays)
    }

    @Test
    fun aMissingFileNeverPlaysAndTheRestStillDo() {
        val pool = FakePool(missing = setOf(UiSound.TOAST))
        val bank = SoundBank(pool).apply { loadAll() }
        pool.finishAll()
        bank.play(UiSound.TOAST)
        bank.play(UiSound.DEFAULT_OK)
        assertEquals(listOf(pool.idOf(UiSound.DEFAULT_OK) to UI_SOUND_GAIN), pool.plays)
    }

    @Test
    fun aFileThatFailsToDecodeNeverPlays() {
        val pool = FakePool()
        val bank = SoundBank(pool).apply { loadAll() }
        (1..pool.loads.size).forEach { pool.finish(it, ok = pool.loads[it - 1] != UiSound.SHOW_MODAL) }
        bank.play(UiSound.SHOW_MODAL)
        assertEquals(emptyList<Pair<Int, Float>>(), pool.plays)
    }

    @Test
    fun aLoadThePoolRejectsCountsAsMissing() {
        val pool = FakePool(rejected = setOf(UiSound.TOAST))
        val bank = SoundBank(pool).apply { loadAll() }
        pool.finishAll()
        bank.play(UiSound.TOAST)
        bank.play(UiSound.DEFAULT_OK)
        assertEquals(listOf(pool.idOf(UiSound.DEFAULT_OK) to UI_SOUND_GAIN), pool.plays)
    }

    @Test
    fun noFilesAtAllIsASilentApp() {
        val pool = FakePool(missing = UiSound.entries.toSet())
        val bank = SoundBank(pool).apply { loadAll() }
        UiSound.entries.forEach(bank::play)
        assertEquals(emptyList<Pair<Int, Float>>(), pool.plays)
    }

    @Test
    fun gainIsSixTenths() {
        assertEquals(0.6f, UI_SOUND_GAIN)
    }
}
