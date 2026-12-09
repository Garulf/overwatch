package com.garulf.overwatch.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.garulf.overwatch.plex.PlexItem
import com.garulf.overwatch.plex.PlexKind

@Entity
data class PlexItemEntity(
    @PrimaryKey val ratingKey: String,
    val kind: PlexKind,
    val title: String,
    val titleSort: String?,
    val year: Int?,
    val summary: String?,
    val thumb: String?,
    val art: String?,
    val durationMs: Long?,
    val addedAt: Long?,
    val sectionKey: String?,
    val parentRatingKey: String?,
    val grandparentRatingKey: String?,
    val parentTitle: String?,
    val grandparentTitle: String?,
    val grandparentThumb: String?,
    val grandparentArt: String?,
    val index: Int?,
    val parentIndex: Int?,
    val leafCount: Int?,
    val childCount: Int?,
    val resolution: String?,
)

fun PlexItem.toEntity() = PlexItemEntity(
    ratingKey, kind, title, titleSort, year, summary, thumb, art, durationMs, addedAt, sectionKey,
    parentRatingKey, grandparentRatingKey, parentTitle, grandparentTitle, grandparentThumb, grandparentArt,
    index, parentIndex, leafCount, childCount, resolution,
)

fun PlexItemEntity.toItem(watch: PlexWatchEntity?) = PlexItem(
    ratingKey = ratingKey, kind = kind, title = title, titleSort = titleSort, year = year, summary = summary,
    thumb = thumb, art = art, durationMs = durationMs, addedAt = addedAt, sectionKey = sectionKey,
    parentRatingKey = parentRatingKey, grandparentRatingKey = grandparentRatingKey, parentTitle = parentTitle,
    grandparentTitle = grandparentTitle, grandparentThumb = grandparentThumb, grandparentArt = grandparentArt,
    index = index, parentIndex = parentIndex, leafCount = leafCount, childCount = childCount,
    resolution = resolution, viewOffsetMs = watch?.viewOffsetMs ?: 0L, viewCount = watch?.viewCount ?: 0,
    lastViewedAt = watch?.lastViewedAt, viewedLeafCount = watch?.viewedLeafCount,
)
