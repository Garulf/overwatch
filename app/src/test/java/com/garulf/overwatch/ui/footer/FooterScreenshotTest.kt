package com.garulf.overwatch.ui.footer

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.garulf.overwatch.screenshots.ScreenshotTest
import com.garulf.overwatch.ui.theme.OverwatchTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.experimental.categories.Category
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the footer with every glyph over a busy backdrop at the TV's 1920x1080; writes a PNG only. */
@Category(ScreenshotTest::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class FooterScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun everyGlyph() {
        compose.setContent {
            OverwatchTheme {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Brush.linearGradient(listOf(Color(0xFF3B6E9C), Color(0xFF1B2838), Color(0xFF9C6A3B)))),
                ) {
                    FooterBar(
                        listOf(
                            FooterHint.search(),
                            FooterHint(FooterButton.HoldOk, "Options"),
                            FooterHint.ok("Launch"),
                            FooterHint.back("Back"),
                        ),
                        Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
        compose.onNodeWithTag(FOOTER_TAG).captureRoboImage("build/outputs/roborazzi/footer-glyphs.png")
    }
}
