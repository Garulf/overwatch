package com.garulf.overwatch.sync.media

import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.youtube.play.YOUTUBE_TV_PACKAGE
import java.security.MessageDigest
import java.util.UUID
import kotlin.math.abs
import kotlinx.serialization.Serializable

internal data class LocalPlayer(val packageName: String, val label: String)

internal data class ResumeCard(
    val id: String,
    val title: String,
    val app: String,
    val room: String,
    val action: String,
    val detail: String,
    val positionMs: Long?,
    val durationMs: Long?,
    val live: Boolean,
    val packageName: String,
    val itemKey: String?,
    val viewer: String,
    val playing: Boolean,
)

internal fun newId() = UUID.randomUUID().toString()

internal fun digest(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
    .joinToString("") { "%02x".format(it) }

private val packagePattern = Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z][a-zA-Z0-9_]*)+")
private val digestPattern = Regex("[0-9a-f]{64}")
private val unsafeText = Regex("[\\p{Cc}\\p{Cf}]")
private val opaqueId = Regex("[A-Za-z0-9_~+@.:-]{1,256}")
internal val youtubeId = Regex("[A-Za-z0-9_-]{11}")
internal val plexMachine = Regex("[A-Za-z0-9_-]{1,96}")
internal val plexKey = Regex("[0-9]{1,18}")
private const val MAX_DURATION = 7 * 24 * 60 * 60_000L
internal const val BUILT_IN_PLEX = "com.garulf.overwatch.player"
internal val PLEX_TRACKS = setOf(PLEX_PACKAGE, BUILT_IN_PLEX)

@Serializable
internal data class Track(
    val packageName: String,
    val signer: String,
    val id: String,
    val title: String,
    val durationMs: Long?,
    val account: String? = null,
    val uriHash: String? = null,
    val server: String? = null,
    val show: String? = null,
) {
    fun valid(): Boolean {
        if (packageName.length > 255 || !packagePattern.matches(packageName) || !digestPattern.matches(signer)) return false
        if (title.isBlank() || title.length > 240 || unsafeText.containsMatchIn(title)) return false
        if (durationMs != null && durationMs !in 1..MAX_DURATION) return false
        if (account != null && !digestPattern.matches(account)) return false
        if (uriHash != null && !digestPattern.matches(uriHash)) return false
        if (packageName in PLEX_TRACKS) {
            return account != null && plexMachine.matches(server.orEmpty()) && plexKey.matches(id) &&
                (show == null || plexKey.matches(show))
        }
        if (server != null || show != null) return false
        return when (packageName) {
            YOUTUBE_TV_PACKAGE -> youtubeId.matches(id)
            else -> opaqueId.matches(id) && !id.startsWith("file:", true) && !id.startsWith("content:", true)
        }
    }

    fun matches(other: Track): Boolean {
        if (packageName != other.packageName || signer != other.signer || id != other.id || account != other.account ||
            server != other.server || uriHash != other.uriHash
        ) return false
        if (durationMs != null && other.durationMs != null && abs(durationMs - other.durationMs) > 2_000) return false
        return packageName == YOUTUBE_TV_PACKAGE || packageName in PLEX_TRACKS || title == other.title
    }

    val itemKey get() = when (packageName) {
        YOUTUBE_TV_PACKAGE -> "youtube:$id"
        in PLEX_TRACKS -> "plex:$id"
        else -> null
    }
}

@Serializable
internal data class Offer(
    val reference: String,
    val track: Track,
    val positionMs: Long?,
    val playing: Boolean,
    val canStop: Boolean,
) {
    fun valid(): Boolean = reference.length == 36 && track.valid() &&
        (positionMs == null || positionMs in 0..(track.durationMs ?: MAX_DURATION))

    val finished: Boolean get() = positionMs != null && track.durationMs != null &&
        track.durationMs - positionMs <= 1_000L

    val canResume: Boolean get() = positionMs != null && track.durationMs != null &&
        track.packageName != PLEX_PACKAGE

    fun card(player: LocalPlayer, room: String, live: Boolean, viewer: String, resumes: Boolean): ResumeCard {
        val detail = when {
            !live -> "Last watched in $room"
            !resumes || !canStop -> if (playing) "$room will keep playing" else "Paused in $room"
            else -> "Playback in $room will stop once this starts."
        }
        return ResumeCard(
            reference, track.title, player.label, room, if (resumes) "Resume here" else "Open in ${player.label}", detail,
            positionMs, track.durationMs, live, player.packageName, track.itemKey, viewer, playing,
        )
    }
}

@Serializable
internal data class Bookmark(val peer: String, val room: String, val offer: Offer)

internal enum class PlayerState { PLAYING, PAUSED, BUFFERING, STOPPED, OTHER }

internal data class Playback(
    val token: Any,
    val track: Track?,
    val state: PlayerState,
    val positionMs: Long?,
    val canSeek: Boolean = false,
    val canStop: Boolean = false,
    val speed: Float = 1f,
) {
    fun transferable() = track?.valid() == true && (state == PlayerState.PLAYING || state == PlayerState.PAUSED)

    fun continues(next: Playback, elapsedMs: Long): Boolean {
        if (token != next.token || next.track == null || track?.matches(next.track) != true || state != next.state) return false
        if (positionMs == null || next.positionMs == null) return positionMs == next.positionMs
        val elapsed = if (state == PlayerState.PLAYING) elapsedMs * speed else 0f
        return abs(next.positionMs - positionMs - elapsed) < 3_000f
    }
}

internal interface Players {
    fun canControl(viewer: String): Boolean
    fun target(track: Track): LocalPlayer?
    fun sessions(): List<Playback>?
    fun open(offer: Offer, valid: () -> Boolean, started: (Boolean) -> Unit)
    fun resumes(offer: Offer): Boolean = offer.canResume
    fun matchesDestination(token: Any): Boolean = true
    fun cancelOpen()
    fun seek(session: Playback, positionMs: Long, valid: () -> Boolean): Boolean
    fun stop(session: Playback, valid: () -> Boolean): Boolean
}
