package com.garulf.overwatch.screenshots

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.garulf.overwatch.next.stage.AccentStage
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.plex.ui.useRemoteInput
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AfterPick
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.ProfilePicker
import com.garulf.overwatch.profile.ui.UserSwitchSplash
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.WithInterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders Next's "Who's watching?" page at 1920x1080; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextPickerScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val sceneLoader = NextSceneLoader(context, fakeImageLoader(context, FakeArtBook()), worker = Dispatchers.Unconfined)
    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, "hash", null)
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.CITY, AccentColor.PINK, null, null)
    private val household = listOf(OWNER_SEED, person, kid)
    private val modes = BothModes(::settle, ::save)

    @Before
    fun remote() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        compose.activity.useRemoteInput()
    }

    @Test
    fun picker() = capture("next-picker") { Picker(choosing(kid), household) }

    @Test
    fun fullHousehold() = capture("next-picker-full") {
        val more = listOf(AvatarArt.AURORA, AvatarArt.LANTERNS, AvatarArt.WAVES).mapIndexed { index, art ->
            Profile(ProfileId("p1000000$index"), "Test Guest ${index + 1}", art, AccentColor.GREEN, null, null)
        }
        Picker(choosing(more.first(), "Couldn’t switch profiles. Try again or choose another person."), household + more)
    }

    @Test
    fun pin() = capture("next-picker-pin") { Picker(entering(digits = 2, message = null), household) }

    @Test
    fun wrongPin() = capture("next-picker-wrong-pin") { Picker(entering(digits = 0, message = "Wrong PIN."), household) }

    @Test
    fun switching() = capture("next-picker-switching") { Picker(PickerState.Switching(person.id, AfterPick.HOME), household) }

    @Test
    fun switchingUser() = capture("next-user-switch") {
        CompositionLocalProvider(LocalLowEffects provides true) { UserSwitchSplash() }
    }

    private fun choosing(focus: Profile, message: String? = null) = PickerState.Choosing(dismissible = true, focus.id, message)

    private fun entering(digits: Int, message: String?) =
        PickerState.EnteringPin(person, digits, message, busy = false, dismissible = true, then = AfterPick.HOME)

    @Composable
    private fun Picker(state: PickerState, profiles: List<Profile>) = ProfilePicker(
        state, profiles, OWNER_SEED.id, {}, {}, {}, {}, {},
        activeRooms = mapOf(kid.id to listOf("Bedroom")),
        onGuest = {},
        nextStage = { AccentStage(sceneLoader) },
    )

    private fun capture(name: String, content: @Composable () -> Unit) {
        compose.setContent {
            OverwatchTheme { WithInterfaceStyle(InterfaceStyle.NEXT) { modes.Page(content) } }
        }
        settle()
        modes.capture(name)
    }

    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(250)
        compose.waitForIdle()
    }

    private fun save(name: String) {
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }
}
