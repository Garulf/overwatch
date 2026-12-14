package com.garulf.overwatch.update

import com.garulf.overwatch.BuildConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    @Test fun stableCode() = assertEquals(2_200_000, versionCodeOf("0.22.0", null))

    @Test fun previewCode() = assertEquals(2_299_003, versionCodeOf("0.23.0", 3))

    @Test fun previewSortsBelowItsRelease() =
        assertTrue(versionCodeOf("0.23.0", 99) < versionCodeOf("0.23.0", null))

    @Test fun parsesPreviewName() =
        assertEquals(ReleaseVersion("0.23.0", 3), parseVersionName("0.23.0-rc.3"))

    @Test fun parsesAsset() =
        assertEquals(ReleaseVersion("0.23.0", null), assetVersion("overwatch-0.23.0.apk", "apk"))

    @Test fun parsesPreviewAsset() =
        assertEquals(ReleaseVersion("0.23.0", 3), assetVersion("overwatch-0.23.0-rc.3.apk", "apk"))

    @Test fun rejectsOtherAssets() {
        assertNull(assetVersion("SHA256SUMS", "apk"))
        assertNull(assetVersion("overwatch-0.23.apk", "apk"))
    }

    @Test fun nameRoundTrips() {
        assertEquals("0.23.0", ReleaseVersion("0.23.0", null).name)
        assertEquals("0.23.0-rc.3", ReleaseVersion("0.23.0", 3).name)
    }

    @Test fun rejectsMinorOrPatchOfOneHundred() {
        assertThrows(IllegalArgumentException::class.java) { versionCodeOf("0.100.0", null) }
        assertThrows(IllegalArgumentException::class.java) { versionCodeOf("0.1.100", null) }
    }

    @Test fun matchesGradle() =
        assertEquals(BuildConfig.VERSION_CODE, parseVersionName(BuildConfig.VERSION_NAME)!!.code)
}
