package com.garulf.overwatch.youtube

import com.garulf.overwatch.data.YouTubeChannelEntity
import com.garulf.overwatch.data.YouTubeDao
import com.garulf.overwatch.data.YouTubeVideoEntity
import com.garulf.overwatch.data.YouTubeVideoRow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

class InMemoryYouTubeDao : YouTubeDao {
    private data class State(
        val channels: Map<String, YouTubeChannelEntity> = emptyMap(),
        val videos: Map<String, YouTubeVideoEntity> = emptyMap(),
    )

    private val state = MutableStateFlow(State())

    fun seedChannel(channel: YouTubeChannelEntity) = state.update { it.copy(channels = it.channels + (channel.channelId to channel)) }

    fun seedVideo(video: YouTubeVideoEntity) = state.update { it.copy(videos = it.videos + (video.videoId to video)) }

    fun storedChannel(id: String) = state.value.channels[id]

    fun storedChannelIds() = state.value.channels.keys

    fun storedVideoIds(channelId: String) =
        state.value.videos.values.filter { it.channelId == channelId }.map { it.videoId }.toSet()

    fun storedVideoIds() = state.value.videos.keys

    override fun observeVideos(channelIds: List<String>): Flow<List<YouTubeVideoRow>> =
        state.map { s ->
            s.videos.values.filter { it.channelId in channelIds }
                .sortedWith(compareByDescending<YouTubeVideoEntity> { it.publishedAt }.thenBy { it.videoId })
                .map { YouTubeVideoRow(it.videoId, it.channelId, it.title, it.publishedAt, s.channels[it.channelId]?.title) }
        }

    override suspend fun videoTitle(videoId: String): String? = state.value.videos[videoId]?.title

    override fun observeChannels(channelIds: List<String>): Flow<List<YouTubeChannelEntity>> =
        state.map { s -> s.channels.values.filter { it.channelId in channelIds } }

    override suspend fun channels(channelIds: List<String>): List<YouTubeChannelEntity> =
        state.value.channels.values.filter { it.channelId in channelIds }

    override suspend fun channel(channelId: String): YouTubeChannelEntity? = state.value.channels[channelId]

    override suspend fun deleteVideos(channelId: String) {
        state.update { s -> s.copy(videos = s.videos.filterValues { it.channelId != channelId }) }
    }

    override suspend fun insertVideos(videos: List<YouTubeVideoEntity>) {
        state.update { it.copy(videos = it.videos + videos.associateBy { v -> v.videoId }) }
    }

    override suspend fun upsertChannel(channel: YouTubeChannelEntity) = seedChannel(channel)

    override suspend fun insertChannelsIgnoring(channels: List<YouTubeChannelEntity>) {
        state.update { s -> s.copy(channels = channels.associateBy { it.channelId } + s.channels) }
    }

    override suspend fun fillMissingTitle(channelId: String, title: String) {
        state.update { s ->
            val row = s.channels[channelId]
            if (row == null || row.title != null) s else s.copy(channels = s.channels + (channelId to row.copy(title = title)))
        }
    }

    override suspend fun deleteVideosExcept(keep: List<String>) {
        state.update { s -> s.copy(videos = s.videos.filterValues { it.channelId in keep }) }
    }

    override suspend fun deleteChannelsExcept(keep: List<String>) {
        state.update { s -> s.copy(channels = s.channels.filterKeys { it in keep }) }
    }
}
