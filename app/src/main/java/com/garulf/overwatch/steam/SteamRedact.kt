package com.garulf.overwatch.steam

fun redactSteam(text: String, key: SteamApiKey?): String {
    if (key == null || key.value.isEmpty()) return text
    return text.replace(key.value, "***", ignoreCase = true)
}
