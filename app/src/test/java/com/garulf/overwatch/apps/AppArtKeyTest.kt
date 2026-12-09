package com.garulf.overwatch.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppArtKeyTest {
    private fun app(lastUpdateTime: Long) = LaunchableApp("pkg.a", "A.Main", "A", true, lastUpdateTime)

    @Test
    fun keyChangesWhenPackageIsUpdated() {
        val before = app(100).artKey(ArtKind.BANNER).cacheKey
        val after = app(200).artKey(ArtKind.BANNER).cacheKey
        assertNotEquals(before, after)
    }

    @Test
    fun keyIsStableForSameUpdateTime() {
        assertEquals(app(100).artKey(ArtKind.ICON).cacheKey, app(100).artKey(ArtKind.ICON).cacheKey)
    }

    @Test
    fun keyDiffersByKind() {
        assertNotEquals(app(100).artKey(ArtKind.ICON).cacheKey, app(100).artKey(ArtKind.BANNER).cacheKey)
    }
}
