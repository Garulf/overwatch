package com.garulf.overwatch.steam

data class SteamTagWeight(val tagId: Int, val weight: Int)

enum class ControllerSupport { FULL, PARTIAL }

/** A game's public store data: what its page shows beside the summary and what local recommendations compare. */
data class SteamStoreInfo(
    val appId: Int,
    val description: String? = null,
    val developers: List<String> = emptyList(),
    val publishers: List<String> = emptyList(),
    val franchises: List<String> = emptyList(),
    val releasedAt: Long? = null,
    val reviewPercent: Int? = null,
    val reviewLabel: String? = null,
    val tags: List<SteamTagWeight> = emptyList(),
    val controller: ControllerSupport? = null,
)

/** One item of the store batch: the art and the store data arrive together. */
data class SteamStoreItem(val assets: SteamAssets, val info: SteamStoreInfo)

/** Tag names from the store's tag list, and the version the list was read at. */
data class SteamTagList(val versionHash: String?, val names: Map<Int, String>)
