package com.garulf.overwatch.ui.sound

import com.garulf.overwatch.ui.sound.UiSound.BASIC_NAV
import com.garulf.overwatch.ui.sound.UiSound.CHANGE_TABS
import com.garulf.overwatch.ui.sound.UiSound.CLOSE_SIDE_MENU
import com.garulf.overwatch.ui.sound.UiSound.DEFAULT_OK
import com.garulf.overwatch.ui.sound.UiSound.FAILED_NAV
import com.garulf.overwatch.ui.sound.UiSound.HIDE_MODAL
import com.garulf.overwatch.ui.sound.UiSound.INTO_GAME_DETAIL
import com.garulf.overwatch.ui.sound.UiSound.LAUNCH_GAME
import com.garulf.overwatch.ui.sound.UiSound.OPEN_SIDE_MENU
import com.garulf.overwatch.ui.sound.UiSound.OUT_OF_GAME_DETAIL
import com.garulf.overwatch.ui.sound.UiSound.SHOW_MODAL
import com.garulf.overwatch.ui.sound.UiSound.TOAST
import com.garulf.overwatch.ui.sound.UiSound.TOGGLE_OFF
import com.garulf.overwatch.ui.sound.UiSound.TOGGLE_ON
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Stands in for Choreographer: [pass] runs whatever was waiting for the action to settle. */
class ManualFrames {
    private val waiting = mutableListOf<() -> Unit>()

    fun schedule(block: () -> Unit) {
        waiting += block
    }

    fun runOldest() {
        waiting.removeAt(0)()
    }

    fun pass() {
        val due = waiting.toList()
        waiting.clear()
        due.forEach { it() }
    }
}

class UiSoundsTest {
    private val played = mutableListOf<UiSound>()
    private val frames = ManualFrames()
    private var settings = SoundSettings()
    private val sounds = UiSounds(player = { played += it }, settings = { settings }, afterFrames = frames::schedule)

    private fun settle(): List<UiSound> {
        frames.pass()
        return played.toList().also { played.clear() }
    }

    private fun winnerOf(vararg requested: UiSound): UiSound? {
        sounds.beginAction()
        requested.forEach(sounds::play)
        return settle().singleOrNull()
    }

    @Test
    fun aSoundWaitsForTheActionToSettle() {
        sounds.play(TOAST)
        assertEquals(emptyList<UiSound>(), played)
        assertEquals(listOf(TOAST), settle())
    }

    @Test
    fun oneSoundPlaysPerAction() {
        sounds.beginAction()
        sounds.play(DEFAULT_OK)
        sounds.play(SHOW_MODAL)
        sounds.play(TOAST)
        assertEquals(listOf(SHOW_MODAL), settle())
    }

    @Test
    fun theMoreSpecificSoundWinsWhicheverComesFirst() {
        val ladder = listOf(BASIC_NAV, DEFAULT_OK, CHANGE_TABS, TOAST, SHOW_MODAL, INTO_GAME_DETAIL, LAUNCH_GAME)
        ladder.zipWithNext().forEach { (generic, specific) ->
            assertEquals("$specific over $generic", specific, winnerOf(generic, specific))
            assertEquals("$specific over $generic", specific, winnerOf(specific, generic))
        }
    }

    @Test
    fun okOnATileThatOpensAPagePlaysOnlyTheIntoSound() {
        assertEquals(INTO_GAME_DETAIL, winnerOf(DEFAULT_OK, INTO_GAME_DETAIL))
    }

    @Test
    fun menusAndModalsRankTogetherAndTheLaterOneWins() {
        assertEquals(SHOW_MODAL, winnerOf(CLOSE_SIDE_MENU, SHOW_MODAL))
        assertEquals(SHOW_MODAL, winnerOf(HIDE_MODAL, SHOW_MODAL))
        assertEquals(OPEN_SIDE_MENU, winnerOf(BASIC_NAV, OPEN_SIDE_MENU))
    }

    @Test
    fun pagesBeatTheModalThatLedToThem() {
        assertEquals(OUT_OF_GAME_DETAIL, winnerOf(OUT_OF_GAME_DETAIL, HIDE_MODAL))
    }

    @Test
    fun aLaunchPlaysAtOnceBecauseNothingOutranksIt() {
        sounds.beginAction()
        sounds.play(DEFAULT_OK)
        sounds.play(LAUNCH_GAME)
        assertEquals(listOf(LAUNCH_GAME), played)
        sounds.play(HIDE_MODAL)
        assertEquals(listOf(LAUNCH_GAME), settle())
    }

    @Test
    fun aNewKeyPressSettlesTheActionBeforeIt() {
        sounds.beginAction()
        sounds.play(BASIC_NAV)
        sounds.beginAction()
        assertEquals(listOf(BASIC_NAV), played)
        sounds.play(BASIC_NAV)
        assertEquals(listOf(BASIC_NAV, BASIC_NAV), settle())
    }

    @Test
    fun aStaleSettleDoesNotCutTheNextActionShort() {
        sounds.beginAction()
        sounds.beginAction()
        sounds.play(SHOW_MODAL)
        frames.runOldest()
        assertEquals(emptyList<UiSound>(), played)
        assertEquals(listOf(SHOW_MODAL), settle())
    }

    @Test
    fun aWithdrawnActivationPlaysNothing() {
        sounds.beginAction()
        sounds.play(DEFAULT_OK)
        sounds.withdraw(DEFAULT_OK)
        assertEquals(emptyList<UiSound>(), settle())
    }

    @Test
    fun withdrawingTheActivationKeepsTheSpecificSound() {
        sounds.beginAction()
        sounds.play(DEFAULT_OK)
        sounds.play(TOGGLE_ON)
        sounds.withdraw(DEFAULT_OK)
        assertEquals(listOf(TOGGLE_ON), settle())
    }

    @Test
    fun movingFocusPlaysBasicNavAndAnEdgePlaysFailedNav() {
        sounds.beginAction()
        sounds.navigated(moved = true, repeat = false, atMs = 0)
        assertEquals(listOf(BASIC_NAV), settle())
        sounds.beginAction()
        sounds.navigated(moved = false, repeat = false, atMs = 100)
        assertEquals(listOf(FAILED_NAV), settle())
    }

    @Test
    fun heldKeyRepeatsPlayBasicNavAtMostOncePer60Ms() {
        val heard = listOf(0L, 30L, 59L, 60L, 100L, 119L, 120L).mapIndexed { index, at ->
            sounds.beginAction()
            sounds.navigated(moved = true, repeat = index > 0, atMs = at)
            at to settle().isNotEmpty()
        }
        assertEquals(listOf(0L, 60L, 120L), heard.filter { it.second }.map { it.first })
    }

    @Test
    fun separatePressesAreNotThrottled() {
        sounds.beginAction()
        sounds.navigated(moved = true, repeat = false, atMs = 0)
        sounds.beginAction()
        sounds.navigated(moved = true, repeat = false, atMs = 10)
        assertEquals(listOf(BASIC_NAV, BASIC_NAV), settle())
    }

    @Test
    fun aHeldKeyBumpsTheEdgeOnce() {
        val steps = listOf(true, true, false, false, false)
        val heard = steps.mapIndexed { index, moved ->
            sounds.beginAction()
            sounds.navigated(moved, repeat = index > 0, atMs = index * 100L)
            settle()
        }
        assertEquals(listOf(listOf(BASIC_NAV), listOf(BASIC_NAV), listOf(FAILED_NAV), emptyList(), emptyList()), heard)
    }

    @Test
    fun uiSoundsOffSilencesEverything() {
        settings = SoundSettings(uiSounds = false)
        UiSound.entries.forEach { sound ->
            sounds.beginAction()
            sounds.play(sound)
        }
        sounds.navigated(moved = true, repeat = false, atMs = 0)
        assertEquals(emptyList<UiSound>(), settle())
        assertFalse(sounds.navigationAudible)
    }

    @Test
    fun navigationSoundsOffSilencesOnlyNavigation() {
        settings = SoundSettings(navigationSounds = false)
        assertFalse(sounds.navigationAudible)
        sounds.beginAction()
        sounds.navigated(moved = true, repeat = false, atMs = 0)
        assertEquals(emptyList<UiSound>(), settle())
        sounds.beginAction()
        sounds.navigated(moved = false, repeat = false, atMs = 100)
        assertEquals(emptyList<UiSound>(), settle())
        assertEquals(CHANGE_TABS, winnerOf(BASIC_NAV, CHANGE_TABS))
        assertEquals(TOGGLE_OFF, winnerOf(TOGGLE_OFF))
    }

    @Test
    fun navigationIsAudibleByDefault() {
        assertTrue(sounds.navigationAudible)
    }
}
