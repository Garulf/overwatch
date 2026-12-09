package com.garulf.overwatch.data

import androidx.room.Entity

@Entity(primaryKeys = ["profileId", "listKey", "position"])
data class PlexListEntry(
    val profileId: String,
    val listKey: String,
    val position: Int,
    val ratingKey: String,
)
