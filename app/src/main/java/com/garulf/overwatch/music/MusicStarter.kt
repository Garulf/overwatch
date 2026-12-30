package com.garulf.overwatch.music

import kotlinx.coroutines.delay

private const val WAIT_STEP_MS = 1_000L
private const val WAIT_STEPS = 20

/** Starts music on a player, and hands the screen to the Music Assistant TV app. */
internal class MusicStarter(
    private val openApp: () -> Boolean,
    private val pause: suspend () -> Unit = { delay(WAIT_STEP_MS) },
) {
    suspend fun start(session: MusicSession, player: MusicPlayer, play: MusicPlay) {
        val opened = if (player.available) false else wake(session, player)
        session.library.play(player.id, play)
        if (session.openApp && !opened) openApp()
    }

    /** This TV is only a player while its app runs, so an offline player gets the chance to appear. */
    private suspend fun wake(session: MusicSession, player: MusicPlayer): Boolean {
        if (!session.openApp || !openApp()) throw MusicFailure("${player.name} is offline.")
        repeat(WAIT_STEPS) {
            pause()
            if (session.library.players().any { it.id == player.id && it.available }) return true
        }
        throw MusicFailure("${player.name} stayed offline.")
    }
}
