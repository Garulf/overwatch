package com.garulf.overwatch.games.ui

import android.app.Application
import android.graphics.Bitmap
import android.view.View
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.Uri
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.Options
import com.garulf.overwatch.games.GridGame
import com.garulf.overwatch.games.GridKeyException
import com.garulf.overwatch.games.GridKind
import com.garulf.overwatch.games.GridPage
import com.garulf.overwatch.ui.theme.OverwatchTheme
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class ArtworkPickerTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val portal = GridGame(1, "Portal")
    private val sequel = GridGame(2, "Portal 2")
    private val image = "https://cdn.steamgriddb.com/grid/cover.png"
    private val selected = mutableStateOf(emptyMap<GridKind, String>())
    private val requested = mutableListOf<Triple<GridGame, GridKind, Int>>()
    private var settings = 0
    private var dismissals = 0

    private fun render(
        search: suspend (String) -> List<GridGame> = { listOf(sequel, portal) },
        page: suspend (Int) -> GridPage = { GridPage(listOf(image), false) },
    ) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext())
            .coroutineContext(Dispatchers.Unconfined)
            .components {
                add(object : Fetcher.Factory<Uri> {
                    override fun create(data: Uri, options: Options, imageLoader: ImageLoader) = Fetcher {
                        ImageFetchResult(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).asImage(), false, DataSource.MEMORY)
                    }
                }, Uri::class)
            }
            .build()
        compose.setContent {
            OverwatchTheme {
                ArtworkPicker(
                    title = "Portal",
                    kinds = GridKind.entries,
                    selected = selected.value,
                    imageLoader = loader,
                    search = search,
                    choices = { game, kind, index -> requested += Triple(game, kind, index); page(index) },
                    onSave = { kind, url ->
                        selected.value = if (url == null) selected.value - kind else selected.value + (kind to url)
                    },
                    onSettings = { settings++ },
                    onDismiss = { dismissals++ },
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun exactMatchOpensItsPreviewsAndOkChangesOnlyTheFocusedSlot() {
        selected.value = mapOf(GridKind.LOGO to "existing")
        render()
        assertEquals(listOf(Triple(portal, GridKind.COVER, 0)), requested)
        compose.onNodeWithText("COVER").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithContentDescription("cover 1").assertIsFocused()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithContentDescription("cover 1").assertIsSelected()
        assertEquals(mapOf(GridKind.COVER to image, GridKind.LOGO to "existing"), selected.value)
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(1, dismissals)
    }

    @Test
    fun editingTheSearchAndChoosingAMatchResetsThePageForEachSlot() {
        render(
            search = { if (it == "Portal") emptyList() else listOf(sequel, portal) },
            page = { GridPage(emptyList(), hasMore = it == 0) },
        )
        compose.onNodeWithText("No matches. Try another title.").assertExists()
        compose.onNode(hasSetTextAction()).performTextReplacement("Port")
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertTrue(requested.isEmpty())
        compose.onNodeWithText("Portal 2").performClick()
        compose.onNodeWithText("Next page").performClick()
        compose.onNodeWithText("Page 2").assertExists()
        compose.onNodeWithText("HERO").performClick()
        compose.waitForIdle()
        assertEquals(
            listOf(Triple(sequel, GridKind.COVER, 0), Triple(sequel, GridKind.COVER, 1), Triple(sequel, GridKind.HERO, 0)),
            requested,
        )
    }

    @Test
    fun missingKeyStillAllowsAnOfflineResetAndLinksToIntegrations() {
        selected.value = mapOf(GridKind.LOGO to "existing", GridKind.HEADER to "wide")
        render(search = { throw GridKeyException(missing = true) })
        compose.onNodeWithText("HEADER").performClick()
        compose.onNodeWithText("Use automatic").performClick()
        compose.onNodeWithText("Use automatic").assertIsSelected()
        assertEquals(mapOf(GridKind.LOGO to "existing"), selected.value)
        compose.onNodeWithText("Open Integrations").performClick()
        assertEquals(1, settings)
        assertTrue(requested.isEmpty())
    }

    @Test
    fun retryReloadsTheSamePageAndLeavesTheSelectionAlone() {
        render(page = { if (requested.size == 1) throw IOException() else GridPage(emptyList(), false) })
        compose.onNodeWithText("Retry").performClick()
        compose.onNodeWithText("No artwork found. Try another title.").assertExists()
        assertEquals(List(2) { Triple(portal, GridKind.COVER, 0) }, requested)
        assertTrue(selected.value.isEmpty())
    }
}
