package com.garulf.overwatch.plex

import java.io.IOException

class PlexUnauthorizedException : IOException("Plex rejected the token")

class PlexPinRejectedException : IOException("Plex did not accept the PIN")
