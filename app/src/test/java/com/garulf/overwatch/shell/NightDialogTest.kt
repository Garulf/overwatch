package com.garulf.overwatch.shell

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.lifecycleScope
import com.garulf.overwatch.gamestream.GameHostConfig
import com.garulf.overwatch.gamestream.PairedWake
import com.garulf.overwatch.ha.HaClient
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaFailure
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaSession
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.SettingsArea
import com.garulf.overwatch.settings.SettingsLocks
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NightDialogTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val scene = HaEntity("scene.dim", "Dim", "Den", HaKind.SCENE)
    private val pc = GameHostConfig("test.invalid", name = "Desk")
    private val connected = MutableStateFlow(false)
    private val requests = mutableListOf<String>()
    private val events = mutableListOf<ShellEvent>()
    private var message: String? = null
    private var open by mutableStateOf(true)

    private fun finish(event: ShellEvent, feedback: String?) {
        events += event
        message = feedback
        open = false
    }

    private fun movies(fail: Boolean = false) {
        val client = object : HaClient {
            override val address = "https://example.invalid"
            override suspend fun load() = listOf(scene, scene.copy(id = "scene.other", name = "Other"))
            override suspend fun execute(entity: HaEntity, level: Int?) {
                requests += entity.id
                if (fail) throw HaFailure("Access denied.")
            }
        }
        val session = HaSession(client, compose.activity.lifecycleScope, listOf("scene.other"), null)
        compose.setContent {
            OverwatchTheme {
                if (open) MovieNightDialog(session, { open = false }, ::finish)
            }
        }
    }

    private fun games(target: GameHostConfig? = pc, wake: suspend () -> PairedWake = { PairedWake.SENT }) {
        compose.setContent {
            OverwatchTheme {
                if (open) GameNightDialog(
                    pairedPc = { target },
                    controllerConnected = connected,
                    wake = {
                        requests += it.address
                        wake()
                    },
                    onDismiss = { open = false },
                    onFinish = ::finish,
                )
            }
        }
    }

    @Test
    fun withoutHomeAssistantOnlyRegularMoviesCanOpen() {
        compose.setContent {
            OverwatchTheme {
                if (open) MovieNightDialog(null, { open = false }, ::finish)
            }
        }
        compose.onNodeWithText("Connect Home Assistant in Settings > Integrations.").assertExists()
        assertTrue(events.isEmpty())
        compose.onNodeWithText("Open Movies only").performClick()
        compose.runOnIdle {
            assertEquals(listOf(ShellEvent.Choose(MenuItem.MOVIES)), events)
            assertNull(message)
        }
    }

    @Test
    fun choosingASceneRequiresConfirmationBeforeStartingMovieNight() {
        movies()
        compose.onNodeWithText("Dim · Den").performClick()
        compose.onNodeWithText("Start movie night").assertExists()
        assertTrue(requests.isEmpty())
        compose.onNodeWithText("Start movie night").performClick()
        compose.runOnIdle {
            assertEquals(listOf(scene.id), requests)
            assertEquals(listOf(ShellEvent.StartMovieNight), events)
        }
    }

    @Test
    fun aFailedSceneOffersMoviesWithoutSilencingAnything() {
        movies(fail = true)
        compose.onNodeWithText("Dim · Den").performClick()
        compose.onNodeWithText("Start movie night").performClick()
        compose.onNodeWithText("Access denied.").assertExists()
        assertTrue(events.isEmpty())
        compose.onNodeWithText("Open Movies only").performClick()
        compose.runOnIdle { assertEquals(listOf(ShellEvent.Choose(MenuItem.MOVIES)), events) }
    }

    @Test
    fun theControllerCheckUpdatesLiveAndOnlyStartRequestsWake() {
        games()
        compose.onNodeWithText("No controller connected.", substring = true).assertExists()
        compose.runOnIdle { connected.value = true }
        compose.onNodeWithText("Controller connected.", substring = true).assertExists()
        assertTrue(requests.isEmpty())
        compose.onNodeWithText("Start game night").performClick()
        compose.runOnIdle {
            assertEquals(listOf(pc.address), requests)
            assertEquals(listOf(ShellEvent.Choose(MenuItem.GAMES)), events)
            assertEquals("Wake request sent. Controller connected.", message)
        }
    }

    @Test
    fun cancellingTheConfirmationLeavesThePcAsleepAndTheMenuOpen() {
        games()
        compose.onNodeWithText("Start game night").assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle {
            assertTrue(requests.isEmpty())
            assertTrue(events.isEmpty())
        }
    }

    @Test
    fun anUnpairedPcAndCancelAreSideEffectFree() {
        games(target = null)
        compose.onNodeWithText("Pair your gaming PC", substring = true).assertExists()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle {
            assertTrue(requests.isEmpty())
            assertTrue(events.isEmpty())
        }
    }

    @Test
    fun cancellingWhileCheckingThePcPreventsLateNavigation() {
        val gate = CompletableDeferred<PairedWake>()
        games { gate.await() }
        compose.onNodeWithText("Start game night").performClick()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { gate.complete(PairedWake.SENT) }
        compose.runOnIdle { assertTrue(events.isEmpty()) }
    }

    @Test
    fun bothActionsRespectIntegrationsAndOnlyMovieNightNeedsNotifications() {
        fun locked(area: SettingsArea) = SettingsAccess(SettingsLocks(locked = setOf(area)), false, false)
        val integrations = locked(SettingsArea.INTEGRATIONS)
        assertNotNull(nightLock(MenuItem.MOVIES, integrations))
        assertNotNull(nightLock(MenuItem.GAMES, integrations))
        assertNotNull(nightLock(MenuItem.MOVIES, locked(SettingsArea.NOTIFICATIONS)))
        assertNull(nightLock(MenuItem.GAMES, locked(SettingsArea.NOTIFICATIONS)))
        assertNull(nightLock(MenuItem.MOVIES, SettingsAccess.Open))
    }
}
