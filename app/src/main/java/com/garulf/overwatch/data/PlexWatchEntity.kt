package com.garulf.overwatch.data

import androidx.room.Entity
import com.garulf.overwatch.plex.PlexItem

@Entity(primaryKeys = ["profileId", "ratingKey"])
data class PlexWatchEntity(
    val profileId: String,
    val ratingKey: String,
    val viewOffsetMs: Long,
    val viewCount: Int,
    val lastViewedAt: Long?,
    val viewedLeafCount: Int?,
)

fun PlexItem.toWatch(profileId: String) =
    PlexWatchEntity(profileId, ratingKey, viewOffsetMs, viewCount, lastViewedAt, viewedLeafCount)
