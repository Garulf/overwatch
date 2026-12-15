package com.garulf.overwatch.youtube

data class YouTubeVideo(
    val videoId: String,
    val channelId: ChannelId,
    val channelTitle: String?,
    val title: String,
    val publishedAt: Long,
    val durationMs: Long? = null,
)

val YouTubeVideo.itemKey: String get() = "youtube:$videoId"

fun watchUrl(videoId: String, positionMs: Long = 0L): String {
    val url = "https://www.youtube.com/watch?v=$videoId"
    return if (positionMs >= 1_000) "$url&t=${positionMs / 1_000}s" else url
}
