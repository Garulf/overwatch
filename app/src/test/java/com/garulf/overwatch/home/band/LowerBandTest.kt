package com.garulf.overwatch.home.band

import android.app.Application
import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

private const val SHELF_TAG = "test-shelf"

private fun card(key: String, category: String = "NEW VIDEO") = BandCard(
    key = key,
    dateLabel = "Today",
    title = "Title $key",
    category = category,
    art = BandArt.Plex(null),
    target = BandTarget.Open(Page.Details("$key")),
    subtitle = "Sub $key",
    summary = "Summary $key",
)

private fun cards(prefix: String, count: Int) = (1..count).map { card("$prefix$it") }

private fun band(
    whatsNew: List<BandCard> = cards("new", 3),
    recommended: List<BandCard> = cards("rec", 3),
) = HomeBand(
    rows = listOf(
        BandRow(BandRowKind.WHATS_NEW, whatsNew),
        BandRow(BandRowKind.RECOMMENDED, recommended),
    ).filter { it.cards.isNotEmpty() },
)

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LowerBandTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val bandState = MutableStateFlow(band())
    private val upFocus = FocusRequester()
    private val focus = BandFocus()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    @Test
    fun rowsStackInOrderUnderTheirHeadings() {
        render()
        val tops = bandState.value.rows.map { (kind) ->
            compose.onNode(hasText(kind.heading) and hasAnyAncestor(hasTestTag(bandRowTag(kind)))).assertExists()
            row(kind).top
        }
        assertEquals(tops.sorted(), tops)
        assertEquals(BAND_ROW_HEIGHT, row(BandRowKind.RECOMMENDED).top - row(BandRowKind.WHATS_NEW).top)
    }

    @Test
    fun rowsTallerThanTheScreenKeepTheirFullHeight() {
        render(shelfHeight = 200.dp)
        bandState.value.rows.forEach { (kind) ->
            val bounds = compose.onNodeWithTag(bandRowTag(kind)).getUnclippedBoundsInRoot()
            assertEquals(kind.name, BAND_ROW_HEIGHT, bounds.bottom - bounds.top)
        }
    }

    @Test
    fun watchLaterIsReachableAndReturnsFocusWhenTheLastSaveGoesAway() {
        val rows = HomeRows(hidden = setOf(BandRowKind.APPS))
        bandState.value = homeBand(cards("new", 1), cards("rec", 1), cards("saved", 1), rows)
        render()
        repeat(3) { press(Key.DirectionDown) }
        cardNode("saved1").assertIsFocused()
        assertEquals(BandRowKind.WATCH_LATER, focus.focusedRow)
        bandState.value = homeBand(cards("new", 1), cards("rec", 1), settings = rows)
        settle()
        compose.onNodeWithTag(bandRowTag(BandRowKind.WATCH_LATER)).assertDoesNotExist()
        cardNode("rec1").assertIsFocused()
    }

    @Test
    fun emptyRowsAreLeftOut() {
        bandState.value = band(whatsNew = emptyList())
        render()
        compose.onNodeWithTag(bandRowTag(BandRowKind.WHATS_NEW)).assertDoesNotExist()
        compose.onNodeWithText(BandRowKind.WHATS_NEW.heading).assertDoesNotExist()
        assertEquals(compose.onNodeWithTag(LOWER_BAND_TAG).getBoundsInRoot().top, row(BandRowKind.RECOMMENDED).top)
    }

    @Test
    fun downFromAboveEntersTheFirstRow() {
        render()
        press(Key.DirectionDown)
        cardNode("new1").assertIsFocused()
    }

    @Test
    fun upAndDownMoveBetweenRowsAndOutToTheShelf() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionDown)
        cardNode("rec1").assertIsFocused()
        press(Key.DirectionDown)
        cardNode("rec1").assertIsFocused()
        press(Key.DirectionUp)
        cardNode("new1").assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(SHELF_TAG).assertIsFocused()
    }

    @Test
    fun eachRowReturnsToItsLastCard() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        cardNode("new2").assertIsFocused()
        press(Key.DirectionDown)
        cardNode("rec1").assertIsFocused()
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        cardNode("new2").assertIsFocused()
        press(Key.DirectionDown)
        cardNode("rec2").assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        cardNode("new2").assertIsFocused()
    }

    @Test
    fun rowsStopAtTheirEnds() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        cardNode("new1").assertIsFocused()
        repeat(3) { press(Key.DirectionRight) }
        cardNode("new3").assertIsFocused()
    }

    @Test
    fun theFocusedRowIsReported() {
        render()
        press(Key.DirectionDown)
        assertEquals(BandRowKind.WHATS_NEW, focus.focusedRow)
        press(Key.DirectionDown)
        assertEquals(BandRowKind.RECOMMENDED, focus.focusedRow)
    }

    @Test
    fun focusShowsTheCaptionUnderTheCard() {
        bandState.value = band(whatsNew = listOf(card("a", category = "NEW EPISODE"), card("b", category = "NEW VIDEO")))
        render()
        compose.onNodeWithText("Title a").assertDoesNotExist()
        press(Key.DirectionDown)
        compose.onNode(hasText("Title a") and hasAnyAncestor(hasTestTag(bandRowTag(BandRowKind.WHATS_NEW))), useUnmergedTree = true)
            .assertExists()
        compose.onNodeWithText("NEW EPISODE", substring = true, useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Today \u00B7 Sub a", useUnmergedTree = true).assertExists()

        press(Key.DirectionRight)
        compose.onNodeWithText("Title a").assertDoesNotExist()
        compose.onNodeWithText("NEW VIDEO", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun aChannelShortcutWithoutArtworkHasALabelBeforeFocus() {
        val channel = card("channel").copy(target = BandTarget.Channel("channel"), shortcut = "channel/channel")
        bandState.value = band(whatsNew = listOf(channel, card("other")))
        render()
        compose.onNodeWithText("Title channel").assertExists()
        compose.onNodeWithText("Title other").assertDoesNotExist()
    }

    @Test
    fun unloadedBandShowsNoRows() {
        bandState.value = LOADING_BAND
        render()
        BandRowKind.entries.forEach { compose.onNodeWithTag(bandRowTag(it)).assertDoesNotExist() }
        compose.onNodeWithTag(LOWER_BAND_TAG).assertExists()
        press(Key.DirectionDown)
        compose.onNodeWithTag(SHELF_TAG).assertIsFocused()
    }

    @Test
    fun focusedCardRemovedMovesFocusAlongItsRowThenToTheNextRow() {
        render()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        cardNode("new3").assertIsFocused()

        bandState.value = band(whatsNew = listOf(card("new1"), card("new2")))
        settle()
        cardNode("new2").assertIsFocused()

        bandState.value = band(whatsNew = emptyList())
        settle()
        cardNode("rec1").assertIsFocused()
    }

    @Test
    fun lastRowRemovedMovesFocusUpThenToTheShelf() {
        render()
        repeat(2) { press(Key.DirectionDown) }
        cardNode("rec1").assertIsFocused()

        bandState.value = band(recommended = emptyList())
        settle()
        cardNode("new1").assertIsFocused()

        bandState.value = band(whatsNew = emptyList(), recommended = emptyList())
        settle()
        compose.onNodeWithTag(SHELF_TAG).assertIsFocused()
    }

    @Test
    fun capsulesSitUnderTheHeadingAtSpecSizes() {
        render()
        val first = cardNode("new1").getBoundsInRoot()
        val second = cardNode("new2").getBoundsInRoot()
        assertEquals(256.dp, first.right - first.left)
        assertEquals(144.dp, first.bottom - first.top)
        assertEquals(9.dp, second.left - first.right)
        assertEquals(27.dp, first.left)
        assertEquals(row(BandRowKind.WHATS_NEW).top + 33.dp, first.top)
    }

    private fun cardNode(key: String) = compose.onNodeWithTag(bandCardTag(key))

    private fun row(kind: BandRowKind) = compose.onNodeWithTag(bandRowTag(kind)).getBoundsInRoot()

    private fun render(shelfHeight: Dp = 40.dp) {
        val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                Column {
                    Box(
                        Modifier
                            .testTag(SHELF_TAG)
                            .size(shelfHeight)
                            .focusRequester(upFocus)
                            .focusProperties { down = focus.entry() ?: FocusRequester.Cancel }
                            .focusable(),
                    )
                    LowerBand(
                        band = bandState,
                        imageLoader = imageLoader,
                        focus = focus,
                        upFocus = upFocus,
                        onOpen = {},
                        isActive = { true },
                    )
                }
            }
        }
        settle()
        compose.onNodeWithTag(SHELF_TAG).requestFocus()
        settle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() {
        repeat(4) {
            compose.mainClock.advanceTimeBy(250)
            compose.waitForIdle()
        }
    }
}
