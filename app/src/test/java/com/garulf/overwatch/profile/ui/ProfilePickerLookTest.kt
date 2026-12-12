package com.garulf.overwatch.profile.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Names are checked by their drawn pixels, so a name hidden by opacity would fail. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ProfilePickerLookTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, null, null)
    private val kid = Profile(ProfileId("p00000002"), "Test Kid", AvatarArt.CITY, AccentColor.PINK, null, null)
    private val profiles = listOf(OWNER_SEED, person, kid)

    private fun render() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        compose.setContent {
            OverwatchTheme { ProfilePicker(PickerState.Choosing(dismissible = true, focus = null), profiles, OWNER_SEED.id, {}, {}, {}, {}, {}) }
        }
        compose.waitForIdle()
    }

    @Test
    fun everyTileShowsItsName() {
        render()
        compose.onNodeWithTag(profileTag(OWNER_SEED.id)).assertIsFocused()
        val focused = brightestNamePixel(OWNER_SEED)
        assertTrue("focused name is not white: $focused", focused.red > 0.99f && focused.blue > 0.99f)
        listOf(person, kid).forEach { profile ->
            val idle = brightestNamePixel(profile)
            assertTrue("${profile.name} is not drawn: $idle", idle.red > 0.5f)
            assertTrue("${profile.name} is brighter than #B8BCBF: $idle", idle.red <= 0xB8 / 255f + 0.01f)
            assertTrue("${profile.name} $idle vs focused $focused", focused.red > idle.red + 0.1f)
        }
    }

    /** The brightest pixel of the drawn name stands in for its text colour. */
    private fun brightestNamePixel(profile: Profile): Color {
        val name = compose.onNodeWithTag(profileNameTag(profile.id), useUnmergedTree = true)
        name.assertIsDisplayed()
        val pixels = name.captureToImage().toPixelMap()
        return (0 until pixels.width).flatMap { x -> (0 until pixels.height).map { y -> pixels[x, y] } }
            .maxBy { it.red + it.green + it.blue }
    }
}
