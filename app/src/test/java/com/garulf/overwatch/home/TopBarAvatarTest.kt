package com.garulf.overwatch.home

import android.app.Application
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.weather.WeatherState
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class TopBarAvatarTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private var opened = 0
    private val person = Profile(ProfileId("p00000001"), "Test Person", AvatarArt.SUN, AccentColor.ORANGE, null, null)

    private fun render() = compose.setContent {
        TopBar(
            weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
            network = NetworkKind.WIFI,
            now = Instant.EPOCH,
            searchFocus = FocusRequester(),
            notificationsFocus = FocusRequester(),
            weatherFocus = FocusRequester(),
            downFocus = FocusRequester(),
            onOpenMenu = {},
            onSearch = {},
            onNotifications = {},
            onWeather = {},
            profile = person,
            onProfiles = { opened++ },
        )
    }

    @Test
    fun avatarFocusableAndOpensProfiles() {
        render()
        val avatar = compose.onNodeWithContentDescription("Profile: Test Person")
        avatar.assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Focused))
        avatar.assertHasClickAction()
        avatar.performClick()
        assertEquals(1, opened)
    }

    @Test
    fun contentDescriptionNamesProfile() {
        render()
        compose.onNodeWithContentDescription("Profile: Test Person").assertExists()
    }
}
