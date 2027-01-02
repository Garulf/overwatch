package com.garulf.overwatch.plex.live.player

import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.LiveReleases
import com.garulf.overwatch.plex.live.LiveStream
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeoutOrNull

internal const val RELEASE_LIMIT_MS = 5_000L

/**
 * A channel that is being tuned or is ready to play. It doesn't belong to the player that asked for it, so another one
 * can go on with it. Whoever has it last gives it back.
 */
internal class LiveOpening(
    val channel: LiveChannel,
    private val releases: LiveReleases,
    tune: suspend (LiveChannel) -> LiveStream,
) {
    private val answer = releases.scope.async { runCatching { tune(channel) } }

    suspend fun stream(): LiveStream = answer.await().getOrThrow()

    fun giveBack() {
        releases.add {
            val opened = answer.await().getOrNull() ?: return@add
            withTimeoutOrNull(RELEASE_LIMIT_MS) { opened.release() }
        }
    }
}
