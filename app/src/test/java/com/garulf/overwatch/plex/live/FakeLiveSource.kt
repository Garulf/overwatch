package com.garulf.overwatch.plex.live

import okhttp3.OkHttpClient

internal const val LIVE_NOON = 1_798_804_800_000L
internal const val LIVE_HOUR = 3_600_000L

internal fun liveChannel(key: String, origin: LiveOrigin = LiveOrigin.FREE) = LiveChannel(origin, key, "/$key.m3u8", "Channel $key")

internal fun programme(title: String, startMs: Long, endMs: Long) = Programme(title, null, "About $title", startMs, endMs)

internal class FakeLiveSource(
    override val origin: LiveOrigin = LiveOrigin.FREE,
    var lineup: List<LiveChannel> = emptyList(),
    var schedule: Map<String, List<Programme>> = emptyMap(),
) : LiveSource {
    var problem: String? = null
    var unanswered: Set<String> = emptySet()
    var genres: List<LiveCategory> = listOf(LiveCategory("news", "News", origin))
    var channelsIn: (LiveCategory) -> List<LiveChannel> = { lineup.take(1) }
    val calls = mutableListOf<String>()

    private fun <T> answer(call: String, value: T): T {
        calls += call
        problem?.let { throw LiveFailure(it) }
        return value
    }

    override suspend fun categories() = answer("categories", genres)

    override suspend fun channels(category: LiveCategory?) =
        answer("channels ${category?.id}", if (category == null) lineup else channelsIn(category))

    override suspend fun programmes(channels: List<LiveChannel>, fromMs: Long, untilMs: Long) =
        answer("programmes ${channels.size}", channels.filterNot { it.id in unanswered }.associate { it.id to schedule[it.id].orEmpty() })

    override suspend fun tune(channel: LiveChannel) = answer("tune ${channel.key}", LiveStream("https://example.test/${channel.key}", OkHttpClient()))
}
