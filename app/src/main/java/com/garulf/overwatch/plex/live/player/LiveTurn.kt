package com.garulf.overwatch.plex.live.player

import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.profile.ProfileId

/** One sitting in front of live channels: whose it is, the list to change channels in, and the channel it is on. */
internal class LiveTurn(val profile: ProfileId, val channels: List<LiveChannel>, @Volatile var channel: LiveChannel)
