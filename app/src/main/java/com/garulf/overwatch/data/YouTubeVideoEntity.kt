package com.garulf.overwatch.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(indices = [Index("channelId"), Index("publishedAt")])
data class YouTubeVideoEntity(
    @PrimaryKey val videoId: String,
    val channelId: String,
    val title: String,
    val publishedAt: Long,
)
