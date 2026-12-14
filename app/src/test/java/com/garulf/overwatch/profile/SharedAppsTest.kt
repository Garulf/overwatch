package com.garulf.overwatch.profile

import org.junit.Assert.assertEquals
import org.junit.Test

class SharedAppsTest {
    @Test
    fun sharesPlexJellyfinAndMoonlight() {
        assertEquals(
            listOf("com.plexapp.android", "org.jellyfin.androidtv", "com.limelight"),
            sharedAppsMissing { false },
        )
    }

    @Test
    fun skipsAppsThisUserAlreadyHas() {
        assertEquals(listOf("org.jellyfin.androidtv"), sharedAppsMissing { it != "org.jellyfin.androidtv" })
    }

    @Test
    fun nothingToDoWhenAllAreInstalled() {
        assertEquals(emptyList<String>(), sharedAppsMissing { true })
    }
}
