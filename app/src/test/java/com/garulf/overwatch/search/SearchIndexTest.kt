package com.garulf.overwatch.search

import com.garulf.overwatch.apps.LaunchableApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchIndexTest {
    private fun app(label: String) = LaunchableApp(
        packageName = "pkg.${label.lowercase().replace(' ', '.')}",
        activityName = "Main",
        label = label,
        isLeanback = true,
    )

    private fun titles(query: String, vararg labels: String) =
        rankApps(query, labels.map(::app)).map { it.title }

    @Test
    fun prefixBeatsWordPrefixBeatsSubstring() {
        assertEquals(
            listOf("Music Player", "YouTube Music", "Emulator"),
            titles("mu", "Emulator", "YouTube Music", "Music Player"),
        )
    }

    @Test
    fun diacriticsIgnored() {
        assertEquals(listOf("Pokémon"), titles("pokemon", "Pokémon", "Plex"))
    }

    @Test
    fun blankQueryEmpty() {
        assertTrue(titles("   ", "Plex", "Music").isEmpty())
    }

    @Test
    fun noMatchEmpty() {
        assertTrue(titles("zzz", "Plex", "Music").isEmpty())
    }
}
