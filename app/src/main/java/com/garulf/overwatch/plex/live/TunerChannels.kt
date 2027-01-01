package com.garulf.overwatch.plex.live

import com.garulf.overwatch.plex.PlexArt
import com.garulf.overwatch.plex.PlexArtSizes
import com.garulf.overwatch.plex.PlexLiveLookup
import com.garulf.overwatch.plex.PlexLiveTv
import com.garulf.overwatch.plex.PlexRefusedException
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

internal const val TUNER_UNREACHABLE = "Couldn't reach your Plex server."
internal const val TUNER_BUSY = "All tuners are in use."
internal const val TUNER_REFUSED = "This Plex user can't use the tuner."
internal const val TUNER_MISSING = "No tuner found on your Plex server."
internal const val TUNER_FOUND = "Found on your Plex server."
internal const val TUNER_FAILED = "Your Plex server couldn't tune this channel."
internal const val TUNER_CATEGORY = "My tuner"

private const val SESSIONS = "/livetv/sessions/"
internal const val TUNER_RETRY_MS = 30_000L
private val BUSY_CODES = setOf(409, 503)

/**
 * The channels of a tuner on the person's own Plex server. [find] returns null when the server can't be reached.
 * A server found for one [account] is never used for the next. A server that is off is left alone for a moment, so
 * it doesn't hold up the other channels again and again.
 */
internal class TunerChannels(
    private val releases: LiveReleases,
    private val account: suspend () -> Any? = { null },
    private val clock: () -> Long = System::currentTimeMillis,
    private val find: suspend () -> PlexLiveLookup?,
) : LiveSource {
    private class Airing(val path: String, val ratingKey: String?)
    private class Known(val account: Any?, val server: PlexLiveTv)
    private class Down(val account: Any?, val until: Long)

    override val origin = LiveOrigin.TUNER

    @Volatile
    private var known: Known? = null

    @Volatile
    private var down: Down? = null

    /** What the settings say about the tuner. */
    suspend fun status(): String {
        val lookup = find() ?: return TUNER_UNREACHABLE
        return if (lookup.refused) TUNER_REFUSED else if (lookup.found == null) TUNER_MISSING else TUNER_FOUND
    }

    override suspend fun categories(): List<LiveCategory> =
        if (ask { it } == null) emptyList() else listOf(LiveCategory("tuner", TUNER_CATEGORY, LiveOrigin.TUNER))

    override suspend fun channels(category: LiveCategory?): List<LiveChannel> {
        val body = ask { it.lineup() } ?: return emptyList()
        return container(body).objects("Channel").filterNot { it.isProtected() }.mapNotNull { it.toChannel() }.distinctBy { it.id }
    }

    override suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long): Map<String, List<Programme>> {
        val body = ask { it.grid(fromMs / 1000, untilMs / 1000) } ?: return emptyMap()
        val keys = channels.associate { it.key to it.id }
        val numbers = channels.mapNotNull { channel -> channel.number?.let { it to channel.id } }.toMap()
        return container(body).objects("Metadata")
            .flatMap { item ->
                item.airings { PlexArt(it, PlexArtSizes.EPISODE) }.mapNotNull { (media, programme) ->
                    (item.channelIn(keys, media) ?: media.text("channelVcn")?.let(numbers::get))?.to(programme)
                }
            }
            .groupBy({ it.first }, { it.second })
            .mapValues { (_, found) -> found.within(fromMs, untilMs) }
            .filterValues { it.isNotEmpty() }
    }

    override suspend fun tune(channel: LiveChannel): LiveStream {
        releases.wait()
        val opening = releases.scope.async { runCatching { open(channel) } }
        return try {
            opening.await().getOrThrow()
        } catch (stop: CancellationException) {
            releases.add { giveBack(opening) }
            throw stop
        }
    }

    private suspend fun giveBack(opening: Deferred<Result<LiveStream>>) {
        opening.await().getOrNull()?.release?.invoke()
    }

    private suspend fun open(channel: LiveChannel): LiveStream {
        val server = server() ?: lookUp() ?: throw LiveFailure(TUNER_MISSING)
        val session = UUID.randomUUID().toString()
        val airing = try {
            airingIn(server.tune(channel.key, session))
        } catch (refusal: PlexRefusedException) {
            if (refusal.code !in BUSY_CODES) known = null
            throw LiveFailure(reasonFor(refusal.code), refusal)
        } catch (problem: IOException) {
            known = null
            throw LiveFailure(TUNER_UNREACHABLE, problem)
        } ?: throw LiveFailure(TUNER_FAILED)
        return stream(server, session, airing)
    }

    private suspend fun stream(server: PlexLiveTv, session: String, airing: Airing): LiveStream {
        val player = server.player(session)
        val started = clock()
        val conversion = UUID.randomUUID().toString()
        var converting = false
        suspend fun tell(state: String) = quietly { server.report(session, airing.path, airing.ratingKey, state, clock() - started) }
        return LiveStream(
            url = player.original(airing.path),
            http = player.http,
            convert = {
                converting = true
                player.converted(airing.path, conversion)
            },
            report = { state -> tell(state.word) },
            release = {
                if (!tell(PlexLiveTv.STOPPED)) tell(PlexLiveTv.STOPPED)
                if (converting) quietly { server.stopConverting(session, conversion) }
            },
        )
    }

    private suspend fun quietly(call: suspend () -> Unit): Boolean = try {
        call()
        true
    } catch (_: IOException) {
        false
    }

    private fun reasonFor(code: Int) = when (code) {
        in BUSY_CODES -> TUNER_BUSY
        403 -> TUNER_REFUSED
        else -> TUNER_FAILED
    }

    /** Asks the server found before, and looks for it again when that one no longer answers. Null means no tuner. */
    private suspend fun <T> ask(question: suspend (PlexLiveTv) -> T): T? {
        down?.let { if (it.account == account() && clock() < it.until) throw LiveFailure(TUNER_UNREACHABLE) }
        server()?.let { kept ->
            try {
                return question(kept)
            } catch (_: IOException) {
                known = null
            }
        }
        val found = lookUp() ?: return null
        return try {
            question(found)
        } catch (problem: IOException) {
            known = null
            throw LiveFailure(TUNER_UNREACHABLE, problem)
        }
    }

    private suspend fun server(): PlexLiveTv? = known?.takeIf { it.account == account() }?.server

    private suspend fun lookUp(): PlexLiveTv? {
        val person = account()
        val lookup = find()
        down = if (lookup == null) Down(person, clock() + TUNER_RETRY_MS) else null
        if (lookup == null) throw LiveFailure(TUNER_UNREACHABLE)
        return lookup.found.also { found -> known = found?.let { Known(person, it) } }
    }

    private fun airingIn(body: String): Airing? = parse(body)?.let(::airingIn)

    /** The session sits somewhere below what the server recorded, so it is looked for by its address. */
    private fun airingIn(element: JsonElement): Airing? = when (element) {
        is JsonObject -> element.text("key")?.takeIf { it.startsWith(SESSIONS) }?.let { Airing(it, element.text("ratingKey")) }
            ?: element.values.firstNotNullOfOrNull(::airingIn)
        is JsonArray -> element.firstNotNullOfOrNull(::airingIn)
        else -> null
    }

    private fun container(body: String): JsonObject =
        (parse(body) as? JsonObject)?.obj("MediaContainer") ?: throw LiveFailure(LIVE_UNREADABLE)

    private fun parse(body: String): JsonElement? = try {
        Json.parseToJsonElement(body)
    } catch (_: SerializationException) {
        null
    }

    private fun JsonObject.toChannel(): LiveChannel? {
        val key = (text("gridKey") ?: text("id"))?.takeIf { '/' !in it } ?: return null
        val number = text("vcn")
        val name = text("title") ?: text("callSign") ?: return null
        val title = if (number == null) name else name.removePrefix("$number ").trim()
        return LiveChannel(LiveOrigin.TUNER, key, key, title, number, text("thumb")?.let { PlexArt(it, PlexArtSizes.LOGO) })
    }
}
