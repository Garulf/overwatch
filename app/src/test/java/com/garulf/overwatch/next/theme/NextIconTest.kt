package com.garulf.overwatch.next.theme

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class NextIconTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun playerIconsStayCenteredWithAndWithoutFocus() {
        val controls = listOf(
            NextGlyph.PLAY, NextGlyph.PAUSE, NextGlyph.STOP, NextGlyph.RESTART,
            NextGlyph.SKIP_BACK, NextGlyph.SKIP_FORWARD, NextGlyph.SUBTITLES,
            NextGlyph.BOOKMARK, NextGlyph.MORE_VERTICAL,
        )
        val styles = listOf(false, true)
        compose.setContent {
            Column(Modifier.background(Color.Black)) {
                styles.forEach { filled ->
                    Row {
                        controls.forEach { glyph ->
                            val size = if (glyph == NextGlyph.PLAY || glyph == NextGlyph.PAUSE) 20.dp else 16.dp
                            NextIcon(glyph, Color.White, size = size, filled = filled, description = "$glyph-$filled")
                        }
                    }
                }
            }
        }

        styles.forEach { filled ->
            controls.forEach { glyph ->
                val name = "$glyph-$filled"
                val pixels = compose.onNodeWithContentDescription(name).captureToImage().toPixelMap()
                // Weight by ink to account for the asymmetry of the play triangle.
                var ink = 0f
                var moment = 0f
                for (x in 0 until pixels.width) {
                    for (y in 0 until pixels.height) {
                        val weight = pixels[x, y].red
                        ink += weight
                        moment += weight * (x + 0.5f)
                    }
                }
                assertEquals(name, pixels.width / 2f, moment / ink, 2f)
            }
        }
    }
}
