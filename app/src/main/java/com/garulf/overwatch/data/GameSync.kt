package com.garulf.overwatch.data

import androidx.room.Entity

@Entity(primaryKeys = ["scope", "listKey"])
data class GameSync(
    val scope: String,
    val listKey: String,
    val fetchedAt: Long,
)
