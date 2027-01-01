package com.garulf.overwatch.plex.live

/** One place live channels come from. Every call fails with a [LiveFailure] when the source can't answer. */
internal interface LiveSource {
    val origin: LiveOrigin

    suspend fun categories(): List<LiveCategory>

    /** All channels, or those of one [category]. */
    suspend fun channels(category: LiveCategory? = null): List<LiveChannel>

    /**
     * Programmes by [LiveChannel.id], in order. A channel without a schedule has an empty list, and one whose schedule
     * could not be loaded is left out.
     */
    suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long): Map<String, List<Programme>>

    suspend fun tune(channel: LiveChannel): LiveStream
}
