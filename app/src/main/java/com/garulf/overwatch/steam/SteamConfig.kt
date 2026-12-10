package com.garulf.overwatch.steam

@JvmInline
value class SteamApiKey(val value: String) {
    override fun toString(): String = "SteamApiKey(***)"
}

private val apiKeyPattern = Regex("^[0-9A-Fa-f]{32}$")
private val steamIdPattern = Regex("^7656119\\d{10}$")

fun parseSteamApiKey(text: String): SteamApiKey? =
    text.trim().takeIf { apiKeyPattern.matches(it) }?.let { SteamApiKey(it.uppercase()) }

fun parseSteamId(text: String): String? = text.trim().takeIf { steamIdPattern.matches(it) }
