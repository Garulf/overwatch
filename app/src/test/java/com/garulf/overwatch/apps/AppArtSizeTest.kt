package com.garulf.overwatch.apps

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class AppArtSizeTest {
    @Test
    fun iconIsCappedWhenRequestIsLarger() {
        assertEquals(ArtSize(160, 160), artRasterSize(ArtKind.ICON, 512, 512, requested = ArtSize(1000, 1000)))
    }

    @Test
    fun bannerIsCappedWhenRequestIsLarger() {
        assertEquals(ArtSize(644, 362), artRasterSize(ArtKind.BANNER, 320, 180, requested = ArtSize(4000, 4000)))
    }

    @Test
    fun smallerRequestWins() {
        assertEquals(ArtSize(56, 56), artRasterSize(ArtKind.ICON, 192, 192, requested = ArtSize(56, 56)))
    }

    @Test
    fun missingRequestFallsBackToTheCap() {
        assertEquals(ArtSize(160, 160), artRasterSize(ArtKind.ICON, 48, 48, requested = null))
    }

    @Test
    fun drawableWithoutIntrinsicSizeFillsTheBounds() {
        assertEquals(ArtSize(774, 362), artRasterSize(ArtKind.BANNER, -1, -1, requested = null))
    }

    @Test
    fun aspectRatioIsKept() {
        assertEquals(ArtSize(160, 80), artRasterSize(ArtKind.ICON, 400, 200, requested = null))
    }

    @Test
    fun coverFillsAPortraitTileInsteadOfFittingItsWidth() {
        assertEquals(ArtSize(200, 113), artRasterSize(ArtKind.BANNER, 640, 360, requested = ArtSize(200, 300)))
        assertEquals(ArtSize(533, 300), artRasterSize(ArtKind.BANNER, 640, 360, requested = ArtSize(200, 300), cover = true))
    }

    @Test
    fun coverIsStillCapped() {
        assertEquals(ArtSize(644, 362), artRasterSize(ArtKind.BANNER, 320, 180, requested = ArtSize(400, 900), cover = true))
    }

    @Test
    fun cacheKeyDoesNotDependOnRequestedSize() {
        val key = AppArtKey("pkg.a", ArtKind.ICON, 1)
        assertEquals(key.cacheKey, key.copy().cacheKey)
        assertNotEquals(key.cacheKey, key.copy(kind = ArtKind.BANNER).cacheKey)
    }
}
