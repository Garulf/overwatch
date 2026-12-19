package com.garulf.overwatch.settings.ui

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.data.FakeOwnEventDao
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.notify.NoticeTarget
import com.garulf.overwatch.notify.NotificationAccess
import com.garulf.overwatch.notify.NotificationCenter
import com.garulf.overwatch.notify.OwnEvent
import com.garulf.overwatch.settings.DEFAULT_LOCKED_AREAS
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NotificationsPaneTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val settings = MutableStateFlow(LauncherSettings(location = null, unit = TemperatureUnit.CELSIUS, lowEffects = false))
    private val access = MutableStateFlow(false)
    private var accessOpened = 0

    private val actions = NotificationActions(
        access = access,
        openAccess = { accessOpened++ },
        setShowToasts = { on -> settings.value = settings.value.copy(showToasts = on) },
        setFamily = { family, on ->
            val families = settings.value.noticeFamilies
            settings.value = settings.value.copy(noticeFamilies = if (on) families + family else families - family)
        },
    )

    private fun render(mainUserLock: Boolean = false) {
        compose.setContent {
            OverwatchTheme {
                val current by settings.collectAsState()
                CompositionLocalProvider(LocalMainUserLock provides mainUserLock) {
                    Column { NotificationsPane(current, actions) }
                }
            }
        }
    }

    @Test
    fun categoryOrderPutsNotificationsAfterAppearance() {
        val order = SettingsCategory.entries
        assertEquals(order.indexOf(SettingsCategory.APPEARANCE) + 1, order.indexOf(SettingsCategory.NOTIFICATIONS))
        assertEquals("Notifications", SettingsCategory.NOTIFICATIONS.label)
    }

    @Test
    fun notificationsAreOpenUntilTheOwnerLocksThem() {
        assertFalse(SettingsCategory.NOTIFICATIONS.area!! in DEFAULT_LOCKED_AREAS)
    }

    @Test
    fun accessRowShowsOnOff() {
        render()
        compose.onNodeWithText("Off").assertExists()
        access.value = true
        compose.waitForIdle()
        compose.onNodeWithText("On").assertExists()
    }

    @Test
    fun accessRowOpensListenerSettings() {
        render()
        compose.onNodeWithText("Notification access").performClick()
        assertEquals(1, accessOpened)
        val intent = NotificationAccess(RuntimeEnvironment.getApplication()).settingsIntent()
        assertEquals(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS, intent.action)
    }

    @Test
    fun familyToggleUpdatesCenter() {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val center = NotificationCenter(FakeOwnEventDao(), scope, clock = { 1_000L })
        scope.launch { center.followFamilies(settings.map { it.noticeFamilies }) }
        center.post(OwnEvent(NoticeFamily.APPS, "com.example.game", "App installed", "Made-up Game", NoticeTarget.OpenApp("com.example.game")))
        assertEquals(1, center.notices.value.size)
        render()

        compose.onNodeWithText("App installs and updates").performClick()
        compose.waitForIdle()

        assertTrue(center.notices.value.isEmpty())
        assertEquals(NoticeFamily.entries.toSet() - NoticeFamily.APPS, settings.value.noticeFamilies)
    }

    @Test
    fun separateUserCopyShowsHouseRowsAsSetOnTheMainUser() {
        render(mainUserLock = true)
        compose.onNodeWithText("Show toasts").performClick()
        compose.waitForIdle()
        assertTrue(settings.value.showToasts)
        assertEquals(familyRows.size + 1, compose.onAllNodesWithText(SET_ON_MAIN_USER).fetchSemanticsNodes().size)
        compose.onNodeWithText("Notification access").performClick()
        assertEquals(1, accessOpened)
    }

    @Test
    fun showToastsToggles() {
        render()
        compose.onNodeWithText("Show toasts").performClick()
        compose.waitForIdle()
        assertFalse(settings.value.showToasts)
        compose.onNodeWithText("Show toasts").performClick()
        compose.waitForIdle()
        assertTrue(settings.value.showToasts)
    }
}
