package com.garulf.overwatch.sync.media

import com.garulf.overwatch.plex.player.BuiltInState

internal fun builtInPlayback(state: BuiltInState, viewer: String, plex: PlexViewer?, signer: String): Playback? {
    if (state.profile.value != viewer || plex == null) return null
    val track = Track(
        BUILT_IN_PLEX, signer, state.ratingKey, state.title, state.durationMs, plex.account,
        server = plex.machine, show = state.showKey,
    )
    val status = when {
        state.buffering -> PlayerState.BUFFERING
        state.playing -> PlayerState.PLAYING
        else -> PlayerState.PAUSED
    }
    return Playback(state.token, track, status, state.positionMs, canSeek = true, canStop = true, speed = state.speed)
}

internal sealed interface PlexTarget {
    data class BuiltIn(val ratingKey: String, val machine: String, val positionMs: Long?) : PlexTarget
    data class App(val link: String) : PlexTarget
}

internal fun plexTarget(offer: Offer, builtIn: Boolean): PlexTarget {
    val track = offer.track
    return if (builtIn) PlexTarget.BuiltIn(track.id, checkNotNull(track.server), offer.positionMs)
    else PlexTarget.App(track.plexLink())
}

/** Only the built-in player starts at the offered position; the Plex app link opens the details page. */
internal fun resumesHere(offer: Offer, builtIn: Boolean): Boolean =
    offer.canResume && (offer.track.packageName !in PLEX_TRACKS || builtIn)

internal fun parkedBookmark(previous: Bookmark?, peer: String, room: String, update: Packet.Update): Bookmark? {
    val offer = update.offer
    return when {
        offer == null -> previous?.takeUnless { it.peer == peer && it.offer.reference == update.finished }
        !offer.valid() || offer.finished -> previous
        else -> Bookmark(peer, room, offer)
    }
}
