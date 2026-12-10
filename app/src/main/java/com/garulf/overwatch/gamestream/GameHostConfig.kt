package com.garulf.overwatch.gamestream

import kotlinx.serialization.Serializable

@Serializable
data class GameHostConfig(
    val address: String,
    val name: String? = null,
    val uniqueId: String? = null,
    val mac: String? = null,
    val httpPort: Int = 47989,
    val httpsPort: Int = 47984,
)

fun GameHostConfig.displayName(): String = name ?: address
