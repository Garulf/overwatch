package com.garulf.overwatch.steam

import java.io.IOException

sealed class SteamApiException(message: String) : IOException(message) {
    class Unauthorized : SteamApiException("Steam rejected the key")
    class RateLimited : SteamApiException("Steam is rate limiting requests")
    class Http(val code: Int) : SteamApiException("Steam returned $code")
}
