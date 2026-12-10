package com.garulf.overwatch.plex

import com.garulf.overwatch.data.LaunchDao
import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.settings.SecretStore

internal suspend fun clearPlexForEveryProfile(
    playDefaults: PlayDefaultDao,
    launches: LaunchDao,
    secrets: SecretStore,
) {
    playDefaults.clearPlexAll()
    launches.clearPlexStatsAll()
    secrets.updatePlexProfileTokens { tokens -> tokens.mapValues { it.value.copy(serverToken = null) } }
}
