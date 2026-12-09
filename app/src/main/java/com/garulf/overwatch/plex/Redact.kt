package com.garulf.overwatch.plex

import com.garulf.overwatch.settings.PlexSecrets

fun redact(text: String, secrets: PlexSecrets?): String {
    if (secrets == null) return text
    return listOf(secrets.accountToken, secrets.serverToken)
        .filter { it.isNotEmpty() }
        .fold(text) { line, token -> line.replace(token, "***") }
}
