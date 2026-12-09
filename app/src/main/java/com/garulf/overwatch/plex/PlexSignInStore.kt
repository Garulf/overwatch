package com.garulf.overwatch.plex

import com.garulf.overwatch.settings.PlexSecrets

/** Never leaves a window where the stored server pairs with another server's tokens. */
suspend fun storePlexSignIn(
    server: PlexServerConfig,
    secrets: PlexSecrets,
    setServer: suspend (PlexServerConfig?) -> Unit,
    setSecrets: suspend (PlexSecrets?) -> Unit,
) {
    setServer(null)
    setSecrets(secrets)
    setServer(server)
}
