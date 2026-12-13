package com.garulf.overwatch.apps

import android.app.Application
import android.content.pm.ApplicationInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class GameDetectionTest {
    @Test
    @Suppress("DEPRECATION")
    fun recognizesGameCategoryAndLegacyGameFlagOnly() {
        val app = ApplicationInfo()
        app.category = ApplicationInfo.CATEGORY_VIDEO
        assertFalse(app.isGameApp())
        app.category = ApplicationInfo.CATEGORY_GAME
        assertTrue(app.isGameApp())
        app.category = ApplicationInfo.CATEGORY_UNDEFINED
        assertFalse(app.isGameApp())
        app.flags = ApplicationInfo.FLAG_HAS_CODE or ApplicationInfo.FLAG_IS_GAME
        assertTrue(app.isGameApp())
    }
}
