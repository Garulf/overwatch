package com.garulf.overwatch.plex.live

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/**
 * What is being given back at the moment, by any player and for anyone on this TV. A server may have a single tuner,
 * so the next person has to wait for it. [scope] has to outlive every player.
 */
internal class LiveReleases(val scope: CoroutineScope) {
    private val pending: MutableSet<Job> = ConcurrentHashMap.newKeySet()

    fun add(release: suspend () -> Unit): Job {
        val job = scope.launch { release() }
        pending += job
        job.invokeOnCompletion { pending -= job }
        return job
    }

    suspend fun wait() = pending.toList().joinAll()
}
