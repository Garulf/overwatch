package com.garulf.overwatch.plex.live

import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

internal const val LINEUP_MAX_AGE_MS = 24 * 60 * 60 * 1000L
internal const val SCHEDULE_MAX_AGE_MS = 30 * 60 * 1000L

/** What could be loaded. [problem] is set when a source [failed], even if another one answered. */
internal data class Loaded<T>(val value: T, val problem: String? = null, val failed: Set<LiveOrigin> = emptySet())

/**
 * One list of channels over every source. A source that fails never hides the others.
 * What was loaded for one [account] is never shown to the next.
 * [work] is where the answers are read, which takes long enough for a day of programmes to hold up the screen.
 */
internal class LiveGuide(
    private val sources: List<LiveSource>,
    private val enabled: suspend () -> Set<LiveOrigin> = { LiveOrigin.entries.toSet() },
    private val account: suspend () -> Any? = { null },
    private val work: CoroutineContext = EmptyCoroutineContext,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private class Kept<T>(val value: T, val at: Long, val account: Any?)

    private val lineups = ConcurrentHashMap<String, Kept<List<LiveChannel>>>()
    private val categories = ConcurrentHashMap<LiveOrigin, Kept<List<LiveCategory>>>()
    private val schedules = ConcurrentHashMap<String, Kept<List<Programme>>>()

    suspend fun categories(): Loaded<List<LiveCategory>> = merge { source ->
        categories.orAsk(source.origin) { source.categories() }
    }

    suspend fun channels(category: LiveCategory? = null): Loaded<List<LiveChannel>> = merge { source ->
        if (category != null && category.origin != source.origin) return@merge emptyList()
        lineups.orAsk("${source.origin}/${category?.id.orEmpty()}") { source.channels(category) }
    }

    /**
     * Programmes for [channels] by id. Only channels whose schedule is missing or old are asked for again, and a
     * channel that isn't in the answer could not be loaded.
     */
    suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long): Loaded<Map<String, List<Programme>>> {
        val person = account()
        val due = channels.filter { schedules.fresh(it.id, SCHEDULE_MAX_AGE_MS, person) == null }
        val asked = merge { source ->
            val own = due.filter { it.origin == source.origin }
            if (own.isEmpty()) return@merge emptyList()
            source.programmes(own, fromMs, untilMs).forEach { (id, found) -> schedules[id] = Kept(found, clock(), person) }
            emptyList<Unit>()
        }
        val known = channels.mapNotNull { channel -> schedules[channel.id]?.takeIf { it.account == person }?.let { channel.id to it.value } }
        return Loaded(known.toMap(), asked.problem, asked.failed)
    }

    suspend fun tune(channel: LiveChannel): LiveStream =
        sources.firstOrNull { it.origin == channel.origin }?.tune(channel) ?: throw LiveFailure(LIVE_UNREACHABLE)

    private fun <K : Any, T> ConcurrentHashMap<K, Kept<T>>.fresh(key: K, maxAge: Long, person: Any?): T? =
        get(key)?.takeIf { it.account == person && clock() - it.at in 0 until maxAge }?.value

    private suspend fun <K : Any, T> ConcurrentHashMap<K, Kept<List<T>>>.orAsk(key: K, ask: suspend () -> List<T>): List<T> {
        val person = account()
        return fresh(key, LINEUP_MAX_AGE_MS, person) ?: ask().also { if (it.isNotEmpty()) put(key, Kept(it, clock(), person)) }
    }

    private suspend fun <T> merge(ask: suspend (LiveSource) -> List<T>): Loaded<List<T>> = withContext(work) {
        val wanted = enabled()
        val answers = sources.filter { it.origin in wanted }.map { source -> async { answer(source, ask) } }.awaitAll()
        Loaded(answers.flatMap { it.value }, answers.firstNotNullOfOrNull { it.problem }, answers.flatMap { it.failed }.toSet())
    }

    private suspend fun <T> answer(source: LiveSource, ask: suspend (LiveSource) -> List<T>): Loaded<List<T>> = try {
        Loaded(ask(source))
    } catch (failure: LiveFailure) {
        Loaded(emptyList(), failure.reason, setOf(source.origin))
    }
}
