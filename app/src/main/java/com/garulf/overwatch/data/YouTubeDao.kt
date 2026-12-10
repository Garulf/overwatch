package com.garulf.overwatch.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class YouTubeVideoRow(
    val videoId: String,
    val channelId: String,
    val title: String,
    val publishedAt: Long,
    val channelTitle: String?,
)

@Dao
interface YouTubeDao {
    @Query(
        "SELECT v.videoId, v.channelId, v.title, v.publishedAt, c.title AS channelTitle " +
            "FROM YouTubeVideoEntity v LEFT JOIN YouTubeChannelEntity c ON c.channelId = v.channelId " +
            "WHERE v.channelId IN (:channelIds) ORDER BY v.publishedAt DESC, v.videoId",
    )
    fun observeVideos(channelIds: List<String>): Flow<List<YouTubeVideoRow>>

    @Query("SELECT title FROM YouTubeVideoEntity WHERE videoId = :videoId LIMIT 1")
    suspend fun videoTitle(videoId: String): String?

    @Query("SELECT * FROM YouTubeChannelEntity WHERE channelId IN (:channelIds)")
    fun observeChannels(channelIds: List<String>): Flow<List<YouTubeChannelEntity>>

    @Query("SELECT * FROM YouTubeChannelEntity WHERE channelId IN (:channelIds)")
    suspend fun channels(channelIds: List<String>): List<YouTubeChannelEntity>

    @Query("SELECT * FROM YouTubeChannelEntity WHERE channelId = :channelId")
    suspend fun channel(channelId: String): YouTubeChannelEntity?

    @Query("DELETE FROM YouTubeVideoEntity WHERE channelId = :channelId")
    suspend fun deleteVideos(channelId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVideos(videos: List<YouTubeVideoEntity>)

    @Upsert
    suspend fun upsertChannel(channel: YouTubeChannelEntity)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertChannelsIgnoring(channels: List<YouTubeChannelEntity>)

    @Query("UPDATE YouTubeChannelEntity SET title = :title WHERE channelId = :channelId AND title IS NULL")
    suspend fun fillMissingTitle(channelId: String, title: String)

    @Query("DELETE FROM YouTubeVideoEntity WHERE channelId NOT IN (:keep)")
    suspend fun deleteVideosExcept(keep: List<String>)

    @Query("DELETE FROM YouTubeChannelEntity WHERE channelId NOT IN (:keep)")
    suspend fun deleteChannelsExcept(keep: List<String>)

    @Transaction
    suspend fun replaceVideos(channelId: String, title: String?, videos: List<YouTubeVideoEntity>, at: Long) {
        val previous = channel(channelId)
        deleteVideos(channelId)
        insertVideos(videos)
        upsertChannel(YouTubeChannelEntity(channelId, title ?: previous?.title, at, at, failing = false))
    }

    @Transaction
    suspend fun markFailed(channelId: String, at: Long) {
        val previous = channel(channelId)
        upsertChannel(YouTubeChannelEntity(channelId, previous?.title, at, previous?.lastSuccessAt, failing = true))
    }

    @Transaction
    suspend fun seedTitles(seeds: List<YouTubeChannelEntity>) {
        insertChannelsIgnoring(seeds)
        seeds.forEach { seed -> seed.title?.let { fillMissingTitle(seed.channelId, it) } }
    }

    @Transaction
    suspend fun pruneExcept(keep: List<String>) {
        deleteVideosExcept(keep)
        deleteChannelsExcept(keep)
    }
}
