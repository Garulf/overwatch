package com.garulf.overwatch.youtube

enum class VideoFilter(val label: String) {
    ALL("ALL UPLOADS"),
    WEEK("THIS WEEK"),
}

private const val WEEK_MS = 7 * 24 * 3_600_000L

fun filterVideos(videos: List<YouTubeVideo>, filter: VideoFilter, now: Long): List<YouTubeVideo> = when (filter) {
    VideoFilter.ALL -> videos
    VideoFilter.WEEK -> videos.filter { it.publishedAt >= now - WEEK_MS }
}

fun videoFilterCounts(videos: List<YouTubeVideo>, now: Long): Map<VideoFilter, Int> =
    VideoFilter.entries.associateWith { filterVideos(videos, it, now).size }
