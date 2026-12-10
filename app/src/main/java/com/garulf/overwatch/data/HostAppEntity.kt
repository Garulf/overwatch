package com.garulf.overwatch.data

import androidx.room.Entity

@Entity(primaryKeys = ["hostId", "appId"])
data class HostAppEntity(
    val hostId: String,
    val appId: String,
    val title: String,
    val hdr: Boolean,
    val position: Int,
)
