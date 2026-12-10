package com.garulf.overwatch.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity
data class YouTubeChannelEntity(
    @PrimaryKey val channelId: String,
    val title: String?,
    val lastAttemptAt: Long?,
    val lastSuccessAt: Long?,
    val failing: Boolean,
)
