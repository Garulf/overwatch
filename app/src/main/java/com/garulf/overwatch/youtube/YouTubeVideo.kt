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

fun watchUrl(videoId: String): String = "https://www.youtube.com/watch?v=$videoId"
