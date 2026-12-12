package com.garulf.overwatch.screenshots

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.NetworkKind
import com.garulf.overwatch.home.RemoteStatus
import com.garulf.overwatch.home.TopBar
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.garulf.overwatch.ui.theme.color
import com.garulf.overwatch.weather.WeatherState
import com.github.takahirom.roborazzi.captureRoboImage
import java.time.Instant
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val OUT_DIR = "build/outputs/roborazzi"

/** Renders the eight avatars and the top bar for each accent at 1920x1080; writes PNGs only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ProfilesScreenshotTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private fun person(art: AvatarArt, accent: AccentColor, name: String) =
        Profile(ProfileId("p00000001"), name, art, accent, null, null)

    @Test
    fun avatarGallery() {
        compose.setContent {
            OverwatchTheme {
                Row(
                    Modifier.fillMaxWidth().background(OverwatchColors.Background).padding(24.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    AvatarArt.entries.forEach { art -> AvatarTile(person(art, AccentColor.BLUE, art.label), 72.dp) }
                }
            }
        }
        capture("profiles-avatars")
    }

    @Test
    fun topBarBlue() = topBar("profiles-topbar-blue", person(AvatarArt.ORBIT, AccentColor.BLUE, "Owner"))

    @Test
    fun topBarOrange() = topBar("profiles-topbar-orange", person(AvatarArt.SUN, AccentColor.ORANGE, "Test Person"))

    @Test
    fun topBarPink() = topBar("profiles-topbar-pink", person(AvatarArt.CITY, AccentColor.PINK, "Test Kid"))

    @Test
    fun remoteBattery() = topBar("remote-battery", person(AvatarArt.ORBIT, AccentColor.BLUE, "Owner"), RemoteStatus(true, 74))

    @Test
    fun remoteLow() = topBar("remote-low", person(AvatarArt.ORBIT, AccentColor.BLUE, "Owner"), RemoteStatus(true, 9))

    @Test
    fun remoteOffline() = topBar("remote-offline", person(AvatarArt.ORBIT, AccentColor.BLUE, "Owner"), RemoteStatus(false))

    private fun topBar(name: String, profile: Profile, remote: RemoteStatus = RemoteStatus(true)) {
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalAccent provides profile.accent.color) {
                    Box(Modifier.fillMaxWidth().background(OverwatchColors.Background)) {
                        TopBar(
                            weather = WeatherState(null, null, TemperatureUnit.CELSIUS),
                            network = NetworkKind.WIFI,
                            remote = remote,
                            now = Instant.parse("2026-12-10T20:41:00Z"),
                            searchFocus = FocusRequester(),
                            notificationsFocus = FocusRequester(),
                            weatherFocus = FocusRequester(),
                            downFocus = FocusRequester(),
                            onOpenMenu = {},
                            onSearch = {},
                            onNotifications = {},
                            onWeather = {},
                            profile = profile,
                            onProfiles = {},
                        )
                    }
                }
            }
        }
        capture(name)
    }

    private fun capture(name: String) {
        compose.waitForIdle()
        compose.onRoot().captureRoboImage("$OUT_DIR/$name.png")
    }
}
