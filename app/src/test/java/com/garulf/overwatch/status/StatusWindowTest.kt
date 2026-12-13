package com.garulf.overwatch.status

import android.app.Application
import android.view.Gravity
import android.view.View
import android.view.WindowManager.LayoutParams
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import android.os.Looper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class StatusWindowTest {
    @Test fun overlayIsPassiveAndDisposesItsComposition() {
        val window = StatusWindow(ApplicationProvider.getApplicationContext())
        window.attach {
            OverwatchTheme {
                StatusStrip(StatusSettings(enabled = true), emptyList(), VisibleItems(system = setOf(SystemItem.CLOCK)),
                    SystemReadings(NetworkKind.WIFI))
            }
        }
        val view = window.view
        assertEquals(View.INVISIBLE, view.visibility)
        window.show(true)
        shadowOf(Looper.getMainLooper()).idle()
        val params = view.layoutParams as LayoutParams
        assertEquals(LayoutParams.TYPE_APPLICATION_OVERLAY, params.type)
        assertEquals(LayoutParams.MATCH_PARENT, params.width)
        assertEquals(Gravity.TOP, params.gravity)
        assertTrue(params.flags and LayoutParams.FLAG_NOT_FOCUSABLE != 0)
        assertTrue(params.flags and LayoutParams.FLAG_NOT_TOUCHABLE != 0)
        assertTrue(view.hasComposition)
        window.show(false)
        assertEquals(View.INVISIBLE, view.visibility)
        window.close()
        assertFalse(view.hasComposition)
        assertNull(view.parent)
        assertEquals(Lifecycle.State.DESTROYED, window.lifecycle.currentState)
    }
}
