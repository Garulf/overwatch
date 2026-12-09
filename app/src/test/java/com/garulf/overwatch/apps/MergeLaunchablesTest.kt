package com.garulf.overwatch.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MergeLaunchablesTest {
    private fun app(pkg: String, label: String, leanback: Boolean) =
        LaunchableApp(pkg, "$pkg.Main", label, leanback)

    @Test
    fun leanbackWinsOverLauncherForSamePackage() {
        val result = mergeLaunchables(
            leanback = listOf(app("com.plexapp.android", "Plex", true)),
            launcher = listOf(app("com.plexapp.android", "Plex", false)),
            selfPackage = "com.garulf.overwatch",
        )
        assertEquals(1, result.size)
        assertTrue(result.single().isLeanback)
    }

    @Test
    fun launcherOnlyAppsIncluded() {
        val result = mergeLaunchables(
            leanback = emptyList(),
            launcher = listOf(app("com.termux", "Termux", false)),
            selfPackage = "com.garulf.overwatch",
        )
        assertEquals("com.termux", result.single().packageName)
        assertFalse(result.single().isLeanback)
    }

    @Test
    fun selfExcluded() {
        val result = mergeLaunchables(
            leanback = listOf(app("com.garulf.overwatch", "Overwatch", true)),
            launcher = emptyList(),
            selfPackage = "com.garulf.overwatch",
        )
        assertTrue(result.isEmpty())
    }

    @Test
    fun sortedByLabelIgnoringCase() {
        val result = mergeLaunchables(
            leanback = listOf(app("a", "perch", true), app("b", "Plex", true), app("c", "Moonlight", true)),
            launcher = emptyList(),
            selfPackage = "self",
        )
        assertEquals(listOf("Moonlight", "perch", "Plex"), result.map { it.label })
    }
}
