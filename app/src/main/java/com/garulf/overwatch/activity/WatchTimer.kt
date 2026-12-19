package com.garulf.overwatch.activity

import com.garulf.overwatch.profile.ProfileId

// The player checkpoints once a minute. Discard gaps after a stalled or suspended player.
internal const val MAX_INTERVAL_MS = 90_000L

/** A single clock for all built-in player sessions on the main thread. */
internal class WatchTimer(
    private val uptime: () -> Long,
    private val viewer: () -> ProfileId?,
    private val record: (ProfileId, Long) -> Unit,
) {
    private data class Playing(val profile: ProfileId, val token: String, val start: Long)

    private var current: Playing? = null

    fun sample(profile: ProfileId, token: String, playing: Boolean) {
        val previous = current
        val sameSession = previous?.token == token && previous.profile == profile
        if (!playing && !sameSession) return
        val now = uptime()
        val active = viewer() == profile
        current = if (playing && active) Playing(profile, token, now) else null
        if (active && sameSession && previous != null) {
            val elapsed = now - previous.start
            if (elapsed in 1L..MAX_INTERVAL_MS) record(profile, elapsed)
        }
    }
}
