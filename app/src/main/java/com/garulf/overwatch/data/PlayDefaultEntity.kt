package com.garulf.overwatch.data

import androidx.room.Entity

@Entity(primaryKeys = ["profileId", "itemKey"])
data class PlayDefaultEntity(
    val profileId: String,
    val itemKey: String,
    val option: String,
)
