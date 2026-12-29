package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import com.garulf.overwatch.household.LastLaunch
import com.garulf.overwatch.household.ui.FakeHouseholdSources
import com.garulf.overwatch.household.ui.HouseholdScreen
import com.garulf.overwatch.household.ui.HouseholdViewModel
import com.garulf.overwatch.household.ui.householdCardTag
import com.garulf.overwatch.household.ui.householdOwner
import com.garulf.overwatch.household.ui.householdRepository
import com.garulf.overwatch.plex.PlexSession
import com.garulf.overwatch.next.household.NextHouseholdScreen
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_PROFILE
import com.garulf.overwatch.profile.PlexUserLink
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.steam.SteamArt
import com.garulf.overwatch.steam.SteamArtKind
import com.garulf.overwatch.steam.SteamPresence
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import java.time.ZoneOffset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private val NOW = Instant.parse("2026-12-10T12:00:00Z")
private const val MINUTE = 60_000L
private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders the Household page at 1920x1080 with code-drawn art; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
internal class HouseholdScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.MOUNTAINS, AccentColor.GREEN, null, PlexUserLink(1002, "test-uuid-2", "Test Person", false))
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.SUN, AccentColor.ORANGE, null, PlexUserLink(1003, "test-uuid-3", "Test Kid", false))
    private val guest = Profile(ProfileId("p00000003"), "Test Guest", AvatarArt.AURORA, AccentColor.PURPLE, null, null)
    private val newcomer = Profile(ProfileId("p00000004"), "Test Newcomer", AvatarArt.CITY, AccentColor.PINK, null, null)
    private val steamId = "76561198000000002"

    private val art = FakeArtBook(
        plex = mapOf("/library/metadata/7/art/1" to FakeArt(0xFF4A6B8C.toInt(), "TEST SHOW", 0xFF22344A.toInt())),
        steam = mapOf(SteamArt(440, SteamArtKind.HEADER) to FakeArt(0xFF8A3C2E.toInt(), "TEST GAME", 0xFF3A1A14.toInt())),
    )

    private fun session(userId: Long, paused: Boolean, offset: Long) =
        PlexSession(userId, "Test Show", 1, 2, offset * MINUTE, 30 * MINUTE, "Test TV", paused, "/library/metadata/7/art/1")

    private fun sources(vararg profiles: Profile, sessions: List<PlexSession>? = emptyList()) = FakeHouseholdSources(
        profiles = MutableStateFlow(profiles.toList()),
        sessions = sessions,
        launches = mapOf(
            guest.id.value to LastLaunch("Test App", NOW.minusSeconds(2 * 3600).toEpochMilli()),
            newcomer.id.value to LastLaunch(null, NOW.minusSeconds(26 * 3600).toEpochMilli()),
        ),
        presence = mapOf(steamId to SteamPresence(steamId, "Test Game", 440)),
        steamIds = mapOf(kid.id.value to steamId),
    )

    @Test
    fun mixed() {
        render(sources(householdOwner, person, kid, guest, newcomer, sessions = listOf(session(1001, paused = false, offset = 10))))
        focus(person)
        capture("household-mixed")
    }

    @Test
    fun pausedAndPartial() {
        render(sources(householdOwner, person, sessions = null).also { it.launches = emptyMap() })
        focus(householdOwner)
        capture("household-partial")
    }

    @Test
    fun alone() {
        render(sources(householdOwner, sessions = listOf(session(1001, paused = true, offset = 20))))
        capture("household-alone")
    }

    @Test
    fun nextMixed() {
        render(sources(householdOwner, person, kid, guest, newcomer, sessions = listOf(session(1001, paused = false, offset = 10))), next = true)
        modes.capture("next-household")
        focus(kid)
        modes.capture("next-household-playing")
    }

    @Test
    fun nextAlone() {
        render(sources(householdOwner, sessions = null).also { it.launches = emptyMap() }, next = true)
        modes.capture("next-household-alone")
    }

    private fun render(sources: FakeHouseholdSources, active: ProfileId = OWNER_PROFILE, next: Boolean = false) {
        leaveTouchMode()
        sources.active.value = active
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val viewModel = HouseholdViewModel(active, householdRepository(sources), { NOW }, { ZoneOffset.UTC }, Dispatchers.Unconfined)
        val images = fakeImageLoader(context, art)
        val shell = SectionShell(overlayOpen = false, onEvent = {}, NextSceneLoader(context, images, Dispatchers.Unconfined))
        compose.setContent {
            OverwatchTheme {
                if (next) modes.Page { NextHouseholdScreen(viewModel, images, shell, onPickProfile = {}) }
                else Box(Modifier.fillMaxSize().background(OverwatchColors.Background)) {
                    HouseholdScreen(viewModel, images, overlayOpen = false, onOpenMenu = {}, onPickProfile = {})
                }
            }
        }
        settle()
        Thread.sleep(SETTLE_MS)
        settle()
    }

    @OptIn(ExperimentalTestApi::class)
    private fun focus(profile: Profile) {
        compose.onNodeWithTag(householdCardTag(profile.id)).requestFocus()
        settle()
    }

    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private fun settle() {
        repeat(6) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }

    private val modes = BothModes(::settle, ::capture)

    private fun capture(name: String) {
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }

    private companion object {
        const val SETTLE_MS = 300L
    }
}
