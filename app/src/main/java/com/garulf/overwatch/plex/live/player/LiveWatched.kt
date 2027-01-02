package com.garulf.overwatch.plex.live.player

import com.garulf.overwatch.plex.live.LiveChannel

internal const val COUNTS_AS_WATCHED_MS = 60_000L

/** Says which channels were really watched, and not only passed on the way to another. */
internal class LiveWatched(private val tell: (LiveChannel) -> Unit) {
    private var channel: LiveChannel? = null
    private var playedMs = 0L

    fun tick(on: LiveChannel, playing: Boolean, ms: Long) {
        if (on != channel) {
            channel = on
            playedMs = 0
        }
        if (!playing) return
        val before = playedMs
        playedMs += ms
        if (before < COUNTS_AS_WATCHED_MS && playedMs >= COUNTS_AS_WATCHED_MS) tell(on)
    }
}
