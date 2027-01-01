package com.garulf.overwatch.plex

import java.io.IOException

class PlexUnauthorizedException : IOException("Plex rejected the token")

class PlexPinRejectedException : IOException("Plex did not accept the PIN")

/** The server is there but answered with an error [code]. */
class PlexRefusedException(val code: Int) : IOException("Plex server returned $code")
