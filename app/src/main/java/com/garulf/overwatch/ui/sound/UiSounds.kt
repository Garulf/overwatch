package com.garulf.overwatch.ui.sound

import android.view.Choreographer
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn

const val NAV_REPEAT_MS = 60L
private const val SETTLE_FRAMES = 2
private val TOP_RANK = UiSound.entries.maxOf { it.rank }

fun interface SoundPlayer {
    fun play(sound: UiSound)
}

data class SoundSettings(val uiSounds: Boolean = true, val navigationSounds: Boolean = true) {
    fun allows(sound: UiSound): Boolean = uiSounds && (navigationSounds || !sound.isNavigation)
}

fun Flow<SoundSettings>.readSoundSettings(scope: CoroutineScope): StateFlow<SoundSettings> =
    stateIn(scope, SharingStarted.Eagerly, SoundSettings(uiSounds = false, navigationSounds = false))

/**
 * Plays one sound per user action. A key press begins an action; every sound asked for until it
 * settles a couple of frames later competes, and only the highest ranked one plays (the later one
 * on a tie). A sound asked for outside a key press begins its own action. Main thread only.
 */
class UiSounds(
    private val player: SoundPlayer,
    private val settings: () -> SoundSettings,
    private val afterFrames: (() -> Unit) -> Unit,
) {
    constructor(
        player: SoundPlayer,
        settings: Flow<SoundSettings>,
        scope: CoroutineScope,
        afterFrames: (() -> Unit) -> Unit,
    ) : this(player, settings.readSoundSettings(scope)::value, afterFrames)

    private var pending: UiSound? = null
    private var open = false
    private var spent = false
    private var generation = 0
    private var lastBasicNavAt: Long? = null
    private var lastNavMoved = true

    val navigationAudible: Boolean get() = settings().allows(UiSound.BASIC_NAV)

    fun play(sound: UiSound) {
        if (!settings().allows(sound)) return
        if (!open) open()
        if (spent) return
        if (sound.rank == TOP_RANK) {
            pending = null
            spent = true
            player.play(sound)
            return
        }
        val current = pending
        if (current == null || sound.rank >= current.rank) pending = sound
    }

    fun beginAction() {
        settle()
        open()
    }

    fun withdraw(sound: UiSound) {
        if (pending == sound) pending = null
    }

    fun navigated(moved: Boolean, repeat: Boolean, atMs: Long) {
        val sound = when {
            moved && repeat && lastBasicNavAt?.let { atMs - it < NAV_REPEAT_MS } == true -> null
            moved -> UiSound.BASIC_NAV
            repeat && !lastNavMoved -> null
            else -> UiSound.FAILED_NAV
        }
        lastNavMoved = moved
        if (sound == UiSound.BASIC_NAV) lastBasicNavAt = atMs
        sound?.let(::play)
    }

    private fun open() {
        open = true
        spent = false
        val action = ++generation
        afterFrames { if (action == generation) settle() }
    }

    private fun settle() {
        if (!open) return
        open = false
        val sound = pending ?: return
        pending = null
        player.play(sound)
    }

    companion object {
        val Silent = UiSounds(player = {}, settings = { SoundSettings(uiSounds = false) }, afterFrames = {})
    }
}

fun afterChoreographerFrames(block: () -> Unit) {
    val choreographer = Choreographer.getInstance()
    fun wait(remaining: Int) {
        choreographer.postFrameCallback { if (remaining <= 1) block() else wait(remaining - 1) }
    }
    wait(SETTLE_FRAMES)
}

val LocalUiSounds = staticCompositionLocalOf { UiSounds.Silent }
