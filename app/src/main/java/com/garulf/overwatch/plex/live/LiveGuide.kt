package com.garulf.overwatch.plex.live

import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

internal const val LINEUP_MAX_AGE_MS = 24 * 60 * 60 * 1000L
internal const val SCHEDULE_MAX_AGE_MS = 30 * 60 * 1000L

/** What could be loaded. [problem] is set when a source failed, even if another one answered. */
internal data class Loaded<T>(val value: T, val problem: String? = null)

/**
 * One list of channels over every source. A source that fails never hides the others.
 * [work] is where the answers are read, which takes long enough for a day of programmes to hold up the screen.
 */
internal class LiveGuide(
    private val sources: List<LiveSource>,
    private val work: CoroutineContext = EmptyCoroutineContext,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Kept<T>(val value: T, val at: Long)

    private val lineups = ConcurrentHashMap<String, Kept<List<LiveChannel>>>()
    private val categories = ConcurrentHashMap<LiveOrigin, Kept<List<LiveCategory>>>()
    private val schedules = ConcurrentHashMap<String, Kept<List<Programme>>>()

    suspend fun categories(): Loaded<List<LiveCategory>> = merge { source ->
        categories.fresh(source.origin, LINEUP_MAX_AGE_MS) ?: source.categories().also { categories[source.origin] = Kept(it, clock()) }
    }

    suspend fun channels(category: LiveCategory? = null): Loaded<List<LiveChannel>> = merge { source ->
        val key = "${source.origin}/${category?.id.orEmpty()}"
        lineups.fresh(key, LINEUP_MAX_AGE_MS) ?: source.channels(category).also { lineups[key] = Kept(it, clock()) }
    }

    /** Programmes for [channels] by id. Only channels whose schedule is missing or old are asked for again. */
    suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long): Loaded<Map<String, List<Programme>>> {
        val due = channels.filter { schedules.fresh(it.id, SCHEDULE_MAX_AGE_MS) == null }
        val asked = merge { source ->
            val own = due.filter { it.origin == source.origin }
            if (own.isEmpty()) return@merge emptyList()
            val found = source.programmes(own, fromMs, untilMs)
            own.forEach { schedules[it.id] = Kept(found[it.id].orEmpty(), clock()) }
            emptyList<Unit>()
        }
        val known = channels.mapNotNull { channel -> schedules[channel.id]?.value?.takeIf { it.isNotEmpty() }?.let { channel.id to it } }
        return Loaded(known.toMap(), asked.problem)
    }

    suspend fun tune(channel: LiveChannel): LiveStream =
        sources.firstOrNull { it.origin == channel.origin }?.tune(channel) ?: throw LiveFailure(LIVE_UNREACHABLE)

    private fun <K : Any, T> ConcurrentHashMap<K, Kept<T>>.fresh(key: K, maxAge: Long): T? =
        get(key)?.takeIf { clock() - it.at in 0 until maxAge }?.value

    private suspend fun <T> merge(ask: suspend (LiveSource) -> List<T>): Loaded<List<T>> = withContext(work) {
        val answers = sources.map { source -> async { answer(source, ask) } }.awaitAll()
        Loaded(answers.flatMap { it.value }, answers.firstNotNullOfOrNull { it.problem })
    }

    private suspend fun <T> answer(source: LiveSource, ask: suspend (LiveSource) -> List<T>): Loaded<List<T>> = try {
        Loaded(ask(source))
    } catch (failure: LiveFailure) {
        Loaded(emptyList(), failure.reason)
    }
}
