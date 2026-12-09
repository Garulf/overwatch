package com.garulf.overwatch.data

import androidx.room.Entity

@Entity(primaryKeys = ["profileId", "packageName"])
data class AppPref(
    val profileId: String,
    val packageName: String,
    val pinned: Boolean,
    val hidden: Boolean,
    val pinOrder: Int,
)
