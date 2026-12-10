package com.garulf.overwatch.screenshots

import android.app.Application
import android.view.View
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AfterPick
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.ProfilePicker
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"
private const val FIXTURE_HASH = "pbkdf2-sha256\$10000\$AQIDBAUGBwgJCgsMDQ4PEA\$s+XxWKzEMmVhQgG/QA8ewfWpR5xshANaHnOTCi8IigY"

/** Renders the Who's watching? picker and its PIN pad at 1920x1080; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class PickerScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, FIXTURE_HASH, null)
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.CITY, AccentColor.PINK, null, null)
    private val profiles = listOf(OWNER_SEED, person, kid)

    @Test
    fun picker() = render("picker-choosing", PickerState.Choosing(dismissible = true, focus = null))

    @Test
    fun pinPad() = render(
        "picker-pin",
        PickerState.EnteringPin(person, 2, "Wrong PIN.", busy = false, dismissible = true, then = AfterPick.HOME),
    )

    private fun render(name: String, state: PickerState) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            OverwatchTheme { ProfilePicker(state, profiles, OWNER_SEED.id, {}, {}, {}, {}, {}) }
        }
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }
}
