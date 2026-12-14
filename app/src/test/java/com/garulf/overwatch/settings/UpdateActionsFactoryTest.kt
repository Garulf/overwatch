package com.garulf.overwatch.settings

import android.os.UserManager
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.OverwatchApp
import com.garulf.overwatch.update.ui.UpdateActions
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

@RunWith(RobolectricTestRunner::class)
class UpdateActionsFactoryTest {
    private val app = ApplicationProvider.getApplicationContext<OverwatchApp>()
    private val hooks = SettingsHooks(openSettings = {}, openMenu = {}, showMessage = {}, lanIp = { null })

    @Test fun secondaryUserGetsUpdateActionsThatDoNothing() {
        shadowOf(app.getSystemService(UserManager::class.java)).setIsSystemUser(false)

        assertSame(UpdateActions.Unavailable, app.container.updateActions(hooks))
    }

    @Test fun ownerGetsTheLiveUpdater() {
        val actions = app.container.updateActions(hooks)

        assertNotSame(UpdateActions.Unavailable, actions)
        assertTrue(actions.mainUser)
        assertSame(app.container.updates.state, actions.state)
    }
}
