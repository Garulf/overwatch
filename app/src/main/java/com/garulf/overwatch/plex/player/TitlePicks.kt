package com.garulf.overwatch.plex.player

import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.ui.TransientMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

internal const val NOTHING_TO_PLAY = "Couldn't play this title."

/** Carries out what was picked for other titles. A show has to be looked up first, which [scope] has to outlive. */
internal class TitlePicks(private val scope: CoroutineScope, private val library: PlayerLibrary) {
    private val message = TransientMessage(scope)
    private var looking: Job? = null
    val queues get() = library.queues
    val note: StateFlow<String?> = message.text

    fun play(item: PlexItem) = look(item) { if (!library.play(item)) message.replace(NOTHING_TO_PLAY) }

    fun playNext(item: PlexItem) = look(item) {
        message.replace(if (library.playNext(item)) "${item.title} plays next." else NOTHING_TO_PLAY)
    }

    private fun look(item: PlexItem, pick: suspend () -> Unit) {
        looking?.cancel()
        if (item.kind == PlexKind.SHOW) message.replace("Finding an episode of ${item.title}…")
        looking = scope.launch { pick() }
    }
}
