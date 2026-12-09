package com.garulf.overwatch.data

import androidx.room.Entity

@Entity(primaryKeys = ["profileId", "listKey"])
data class PlexSync(
    val profileId: String,
    val listKey: String,
    val fetchedAt: Long,
)
