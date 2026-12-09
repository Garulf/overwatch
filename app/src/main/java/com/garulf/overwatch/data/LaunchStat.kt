package com.garulf.overwatch.data

import androidx.room.Entity

@Entity(primaryKeys = ["profileId", "itemKey"])
data class LaunchStat(
    val profileId: String,
    val itemKey: String,
    val lastLaunchedAt: Long,
    val launchCount: Int,
)
