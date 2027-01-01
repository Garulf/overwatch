package com.garulf.overwatch.plex.live.player

import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.profile.ProfileId

internal const val ALL_CHANNELS = "All channels"
internal const val FAVORITE_CHANNELS = "Favorites"

/** Channels to change between, in order. */
internal data class LiveList(val title: String, val channels: List<LiveChannel>)

/** One sitting in front of live channels: whose it is, the list it was started from, and the channel it is on. */
internal class LiveTurn(val profile: ProfileId, val list: LiveList, @Volatile var channel: LiveChannel)
