package com.garulf.overwatch.data

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity
data class OwnEventEntity(
    @PrimaryKey val key: String,
    val family: String,
    val title: String,
    val body: String?,
    val packageName: String?,
    val target: String,
    val postedAt: Long,
    val firstSeenAt: Long?,
)
