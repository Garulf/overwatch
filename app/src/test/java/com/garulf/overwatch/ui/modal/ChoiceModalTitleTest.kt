package com.garulf.overwatch.ui.modal

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Real text measurement is needed to see a title wrap. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ChoiceModalTitleTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val wake = ModalRow("wake", "Wake PC only")

    private fun titleHeights(vararg titles: String): List<Float> {
        val title = mutableStateOf(titles.first())
        compose.setContent { ChoiceModal(title.value, listOf(listOf(wake)), onChoose = {}, onDismiss = {}) }
        return titles.map { text ->
            title.value = text
            compose.waitForIdle()
            val bounds = compose.onNodeWithText(text, useUnmergedTree = true).getUnclippedBoundsInRoot()
            assertTrue("title wider than the column: $bounds", (bounds.right - bounds.left).value <= MenuMinWidth.value)
            (bounds.bottom - bounds.top).value
        }
    }

    @Test
    fun longTitleWrapsToTwoLines() {
        val (oneLine, twoLines) = titleHeights("Skyrim", "The Elder Scrolls V: Skyrim Special Edition")
        assertTrue("two lines $twoLines vs one $oneLine", twoLines > oneLine * 1.8f)
    }

    @Test
    fun veryLongTitleStopsAtTwoLines() {
        val (oneLine, capped) = titleHeights(
            "Skyrim",
            "The Elder Scrolls V: Skyrim Special Edition Anniversary Upgrade With Every Creation Club Add On Included",
        )
        assertTrue("capped $capped vs one $oneLine", capped > oneLine * 1.8f && capped < oneLine * 2.2f)
    }
}
