package com.garulf.overwatch.stream

import kotlinx.serialization.Serializable

@Serializable
data class StreamingSettings(
    val client: StreamClient = StreamClient.MOONLIGHT_APP,
    val options: StreamOptions = StreamOptions(),
)
