package com.garulf.overwatch.youtube

enum class VideoFilter(val label: String) {
    APP("YOUTUBE APP"),
    ALL("ALL UPLOADS"),
    WEEK("THIS WEEK"),
}

private const val WEEK_MS = 7 * 24 * 3_600_000L

fun filterVideos(
    videos: List<YouTubeVideo>,
    filter: VideoFilter,
    now: Long,
    appVideos: List<YouTubeVideo> = emptyList(),
): List<YouTubeVideo> = when (filter) {
    VideoFilter.APP -> appVideos
    VideoFilter.ALL -> videos
    VideoFilter.WEEK -> videos.filter { it.publishedAt >= now - WEEK_MS }
}

fun videoFilterCounts(videos: List<YouTubeVideo>, now: Long, appVideos: List<YouTubeVideo> = emptyList()): Map<VideoFilter, Int> =
    buildMap {
        if (appVideos.isNotEmpty()) put(VideoFilter.APP, appVideos.size)
        put(VideoFilter.ALL, videos.size)
        put(VideoFilter.WEEK, filterVideos(videos, VideoFilter.WEEK, now).size)
    }
