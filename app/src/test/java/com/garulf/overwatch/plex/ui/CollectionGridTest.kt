package com.garulf.overwatch.plex.ui

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.plex.PlexCollection
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class CollectionGridTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val collections = (1..48).map { PlexCollection("$it", "Collection $it", null, "Movies") }
    private val overlay = mutableStateOf(false)
    private var selected: PlexCollection? = null

    private fun render(restoreKey: String? = null) {
        compose.activity.useRemoteInput()
        val loader = ImageLoader.Builder(compose.activity).build()
        val tab = FocusRequester()
        compose.setContent {
            OverwatchTheme {
                Column {
                    Text("Collections", Modifier.focusRequester(tab).focusable())
                    CollectionGrid(
                        collections, loader, tab, overlay.value,
                        onOpenMenu = { overlay.value = true }, onSelect = { selected = it }, restoreKey = restoreKey,
                    )
                }
                LaunchedEffect(Unit) { tab.requestFocus() }
            }
        }
    }

    @Test
    fun newlyLoadedGridKeepsTabFocusAndFirstRowReturnsToIt() {
        render()
        compose.onNodeWithText("Collections").assertIsFocused()
        compose.onNodeWithTag("collection-1").requestFocus()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        compose.onNodeWithText("Collections").assertIsFocused()
        compose.onNodeWithTag("collection-1").performClick()
        assertEquals(collections.first(), selected)
    }

    @Test
    fun restoreWaitsForTheOverlayAndReachesAnOffscreenCollection() {
        overlay.value = true
        render(restoreKey = "45")
        compose.onNodeWithText("Collections").assertIsFocused()
        compose.runOnIdle { overlay.value = false }
        compose.onNodeWithTag("collection-45").assertIsFocused()
    }
}
