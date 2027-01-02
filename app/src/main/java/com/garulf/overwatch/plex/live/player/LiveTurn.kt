package com.garulf.overwatch.plex.live.player

import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.profile.ProfileId

internal const val ALL_CHANNELS = "All channels"
internal const val FAVORITE_CHANNELS = "Favorites"
internal const val ON_NOW_CHANNELS = "On now"

/** Channels to change between, in order. */
internal data class LiveList(val title: String, val channels: List<LiveChannel>)

/**
 * One sitting in front of live channels: whose it is, the list it was started from, and the channel it is on.
 * [opening] is that channel when something else has already begun to tune it.
 */
internal class LiveTurn(
    val profile: ProfileId,
    val list: LiveList,
    @Volatile var channel: LiveChannel,
    private var opening: LiveOpening? = null,
) {
    /** The opening is given out once. From then on it is up to the caller to give it back. */
    fun takeOpening(): LiveOpening? = opening.also { opening = null }
}
