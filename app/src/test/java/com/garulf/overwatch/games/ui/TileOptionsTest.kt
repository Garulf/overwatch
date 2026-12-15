package com.garulf.overwatch.games.ui

import android.app.Application
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppTile
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.games.GameLists
import com.garulf.overwatch.games.NativeGame
import com.garulf.overwatch.games.StreamTarget
import com.garulf.overwatch.home.CapsuleStyle
import com.garulf.overwatch.home.EmptyCapsule
import com.garulf.overwatch.home.GameCapsule
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.footer.footerGlyphTag
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.OverwatchTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class TileOptionsTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val options = TileOptions()
    private val chosen = mutableListOf<TileAction>()
    private var clicks = 0
    private val style = CapsuleStyle(230.dp, 108.dp, hero = true, focused = true, tint = OverwatchColors.Pill)

    private fun render(tag: String, content: @Composable (ImageLoader) -> Unit) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalTileOptions provides options, LocalLowEffects provides true) {
                    WithFooter {
                        content(loader)
                        options.item?.let { item ->
                            val menu = tileMenu(item, GameLists(), emptyList())
                            ChoiceModal(
                                title = item.title,
                                groups = menu.groups,
                                submenus = menu.submenus,
                                onChoose = { chosen += it },
                                onDismiss = options::close,
                            )
                        }
                    }
                }
            }
        }
        compose.onNodeWithTag(tag).requestFocus()
        compose.onNodeWithTag(tag).assertIsFocused()
    }

    private fun tapThenHold(item: TileItem, first: String, ok: String) {
        compose.onNodeWithText(ok).assertExists()
        compose.onNodeWithText("OPTIONS").assertExists()
        compose.onNodeWithTag(footerGlyphTag(FooterButton.HoldOk)).assertExists()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(1, clicks)
        assertNull(options.item)

        compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
        compose.mainClock.advanceTimeBy(ViewConfiguration.getLongPressTimeout() + 100L)
        compose.onNodeWithText(first).assertIsFocused()
        assertEquals(item, options.item)
        assertFalse(options.editing)
        compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(1, clicks)
        assertTrue(chosen.isEmpty())
        assertEquals(item, options.item)
        compose.onNodeWithText("OPTIONS").assertDoesNotExist()
    }

    @Test
    fun anAppHoldOpensOptionsWithoutLaunchingOnRelease() {
        val player = LaunchableApp("local.player", "Main", "Player", true)
        render("player") { loader ->
            AppTile(player, loader, { clicks++ }, Modifier.width(160.dp).testTag("player"), okLabel = "Launch")
        }
        tapThenHold(TileItem(player), "Launch", "LAUNCH")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf(TileAction.PLAY), chosen)
    }

    @Test
    fun aNativeGameCardOpensItsPageOnTapAndOffersPlayOnHold() {
        val game = NativeGame(LaunchableApp("local.game", "Main", "Game", true, isGame = true))
        render(gameTag(game.key)) { loader ->
            GameCard(game, 100.dp, null, loader, onClick = { clicks++ }, onFocused = {})
        }
        tapThenHold(TileItem(game), "Play", "OPEN")
    }

    @Test
    fun holdingAnUnstreamableGameOnTheShelfOffersArtworkWithoutSelectingIt() {
        val game = GameEntry("steam:620", "Portal 2", null, null, StreamTarget.None)
        render("recent") { loader ->
            GameCapsule(game, "host", style, loader, { clicks++ }, Modifier.testTag("recent"))
        }
        tapThenHold(TileItem(game), CHANGE_ARTWORK, "OPEN")
        compose.onRoot().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf(TileAction.ARTWORK), chosen)
    }

    @Test
    fun anEmptyShelfDoesNotAdvertiseOptions() {
        render("empty") { EmptyCapsule(style, { clicks++ }, Modifier.testTag("empty")) }
        compose.onNodeWithTag(footerGlyphTag(FooterButton.HoldOk)).assertDoesNotExist()
        compose.onNodeWithText("OPTIONS").assertDoesNotExist()
    }
}
