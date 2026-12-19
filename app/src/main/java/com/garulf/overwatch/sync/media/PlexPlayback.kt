package com.garulf.overwatch.sync.media

import android.os.SystemClock
import com.garulf.overwatch.plex.PlexAccount
import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.plex.play.PLEX_PACKAGE
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private const val REFRESH_MS = 10_000L
private const val LOCAL_OWNER = 1L

internal data class PlexViewer(val machine: String, val userId: Long, val account: String)

internal fun PlexAccount.viewer(id: ProfileId): PlexViewer? {
    val link = links[id.value]
    if (link == null && !id.isOwner || tokenFor(id) == null) return null
    val account = digest((server.machineId + "/" + (link?.uuid ?: "admin")).toByteArray())
    return PlexViewer(server.machineId, link?.id ?: LOCAL_OWNER, account)
}

internal fun matchingPlexSession(
    sessions: List<PlexSession>,
    viewer: PlexViewer,
    mediaId: String,
    position: Long,
): PlexSession? {
    val key = mediaId.removePrefix("/library/metadata/")
    if (!plexKey.matches(key)) return null
    val session = sessions.singleOrNull { it.ratingKey == key } ?: return null
    if (session.userId != viewer.userId || session.playerId.isNullOrBlank() || session.sessionId.isNullOrBlank()) return null
    if (abs((session.viewOffsetMs ?: return null) - position) > 20_000L) return null
    if (session.episode != null && !plexKey.matches(session.showKey.orEmpty())) return null
    return session
}

internal fun Track.plexLink(): String {
    require(packageName in PLEX_TRACKS && valid())
    val path = if (show == null) "" else "tv/"
    return "plex://libraries/$server/unmatched/$path%2Flibrary%2Fmetadata%2F${show ?: id}"
}

/** The existing Plex links only open details. Server data corroborates identity, never authorizes Stop. */
internal class PlexPlayback(
    private val scope: CoroutineScope,
    private val accounts: StateFlow<PlexAccount?>,
    private val sessions: suspend () -> List<PlexSession>?,
) {
    private var checked: PlexViewer? = null
    private var last = -REFRESH_MS
    private var cached = emptyList<PlexSession>()
    private var refresh: Job? = null

    fun reset() {
        refresh?.cancel()
        checked = null
        cached = emptyList()
        last = -REFRESH_MS
    }

    fun viewerFor(profile: String): PlexViewer? = accounts.value?.viewer(ProfileId(profile))

    fun matches(profile: String, track: Track): Boolean {
        val viewer = viewerFor(profile) ?: return false
        return track.server == viewer.machine && track.account == viewer.account
    }

    fun track(profile: String, signer: String, mediaId: String, position: Long?): Track? {
        val viewer = accounts.value?.viewer(ProfileId(profile)) ?: return null
        val now = SystemClock.elapsedRealtime()
        if (checked != viewer) reset()
        checked = viewer
        if (now - last >= REFRESH_MS && refresh?.isActive != true) {
            last = now
            refresh = scope.launch(Dispatchers.Main.immediate) {
                cached = try {
                    withTimeoutOrNull(REFRESH_MS) { sessions() }.orEmpty()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    emptyList()
                }
            }
        }
        val session = matchingPlexSession(cached, viewer, mediaId, position ?: return null) ?: return null
        val title = if (session.episode == null) session.title
        else "${session.title} · S${session.season} E${session.episode}"
        return Track(
            PLEX_PACKAGE, signer, session.ratingKey ?: return null, title.take(240),
            session.durationMs, viewer.account, server = viewer.machine, show = session.showKey,
        )
    }
}
