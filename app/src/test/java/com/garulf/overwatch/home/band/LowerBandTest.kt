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
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getBoundsInRoot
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
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.ui.TAB_PILL_COUNT_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    target = BandTarget.Household,
    subtitle = "Sub $key",
    summary = "Summary $key",
)

private fun cards(prefix: String, count: Int) = (1..count).map { card("$prefix$it") }

private fun band(
    whatsNew: List<BandCard> = cards("new", 3),
    household: List<BandCard>? = cards("house", 2),
    recommended: List<BandCard> = cards("rec", 3),
    householdCount: Int = 0,
) = HomeBand(
    tabs = BandTab.entries.filter { it != BandTab.HOUSEHOLD || household != null },
    cards = mapOf(
        BandTab.WHATS_NEW to whatsNew,
        BandTab.HOUSEHOLD to household.orEmpty(),
        BandTab.RECOMMENDED to recommended,
    ),
    householdCount = householdCount,
)

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class LowerBandTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val bandState = MutableStateFlow(band())
    private val upFocus = FocusRequester()
    private val pillFocus = FocusRequester()
    private val cardFocus = BandCardFocus()

    @Before
    fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    @Test
    fun pillsShowTabsInOrder() {
        render()
        val lefts = BandTab.entries.map { tab ->
            compose.onNodeWithTag(bandPillTag(tab)).assert(hasText(tab.label, substring = true)).getBoundsInRoot().left
        }
        assertEquals(lefts.sorted(), lefts)
    }

    @Test
    fun householdPillHiddenWithOneProfile() {
        bandState.value = band(household = null)
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.HOUSEHOLD)).assertDoesNotExist()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).assertExists()
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).assertExists()
    }

    @Test
    fun householdBadgeShowsCount() {
        bandState.value = band(householdCount = 2)
        render()
        compose.onNode(hasText("2") and hasAnyAncestor(hasTestTag(bandPillTag(BandTab.HOUSEHOLD))), useUnmergedTree = true)
            .assertExists()

        bandState.value = band(householdCount = 0)
        settle()
        compose.onNodeWithTag(TAB_PILL_COUNT_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun focusingPillSelectsTab() {
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).assertIsSelected()
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).requestFocus()
        settle()
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).assertIsSelected()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).assertIsNotSelected()
        compose.onNodeWithTag(bandCardTag("rec1")).assertExists()
        compose.onNodeWithTag(bandCardTag("new1")).assertDoesNotExist()
    }

    @Test
    fun downFromPillFocusesFirstCard() {
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).requestFocus()
        press(Key.DirectionDown)
        compose.onNodeWithTag(bandCardTag("new1")).assertIsFocused()
    }

    @Test
    fun upFromCardFocusesPill() {
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).requestFocus()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        compose.onNodeWithTag(bandCardTag("rec2")).assertIsFocused()
        press(Key.DirectionUp)
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).assertIsFocused()
    }

    @Test
    fun downFromPillReturnsToLastFocusedCard() {
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).requestFocus()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionUp)
        press(Key.DirectionDown)
        compose.onNodeWithTag(bandCardTag("new2")).assertIsFocused()
    }

    @Test
    fun upFromPillGoesToUpFocus() {
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).requestFocus()
        press(Key.DirectionUp)
        compose.onNodeWithTag(SHELF_TAG).assertIsFocused()
    }

    @Test
    fun leftFromFirstPillAndFirstCardStays() {
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).requestFocus()
        press(Key.DirectionLeft)
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).assertIsFocused()
        press(Key.DirectionDown)
        press(Key.DirectionLeft)
        compose.onNodeWithTag(bandCardTag("new1")).assertIsFocused()
    }

    @Test
    fun cardFocusShowsCategoryOverlay() {
        bandState.value = band(whatsNew = listOf(card("a", category = "NEW EPISODE"), card("b", category = "NEW VIDEO")))
        render()
        compose.onNodeWithText("NEW EPISODE").assertDoesNotExist()
        compose.onNodeWithTag(bandCardTag("a")).requestFocus()
        settle()
        compose.onNode(hasText("NEW EPISODE") and hasAnyAncestor(hasTestTag(bandCardTag("a"))), useUnmergedTree = true).assertExists()
        compose.onNode(hasText("Summary a") and hasAnyAncestor(hasTestTag(bandCardTag("a"))), useUnmergedTree = true).assertExists()
        compose.onNodeWithText("NEW VIDEO", useUnmergedTree = true).assertDoesNotExist()

        press(Key.DirectionRight)
        compose.onNodeWithText("NEW EPISODE", useUnmergedTree = true).assertDoesNotExist()
        compose.onNode(hasText("NEW VIDEO") and hasAnyAncestor(hasTestTag(bandCardTag("b"))), useUnmergedTree = true).assertExists()
    }

    @Test
    fun unloadedBandShowsNeitherPillsNorEmptyLine() {
        bandState.value = HomeBand(emptyList(), emptyMap(), 0, loaded = false)
        render()
        compose.onNodeWithText("Nothing new this week.").assertDoesNotExist()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).assertDoesNotExist()
        compose.onNodeWithTag(LOWER_BAND_TAG).assertExists()
    }

    @Test
    fun emptyTabShowsLine() {
        bandState.value = band(whatsNew = emptyList(), household = emptyList(), recommended = emptyList())
        render()
        compose.onNodeWithText("Nothing new this week.").assertExists()
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).requestFocus()
        settle()
        compose.onNodeWithText("Nothing to suggest yet.").assertExists()
        compose.onNodeWithText("Nothing new this week.").assertDoesNotExist()
        compose.onNodeWithTag(bandPillTag(BandTab.HOUSEHOLD)).requestFocus()
        settle()
        compose.onNodeWithText("Checking...").assertExists()
    }

    @Test
    fun emptyRowKeepsBandHeight() {
        render()
        val full = compose.onNodeWithTag(LOWER_BAND_TAG).getBoundsInRoot().let { it.bottom - it.top }
        bandState.value = band(whatsNew = emptyList())
        settle()
        assertEquals(full, compose.onNodeWithTag(LOWER_BAND_TAG).getBoundsInRoot().let { it.bottom - it.top })
    }

    @Test
    fun switchingTabsResetsRow() {
        bandState.value = band(whatsNew = cards("new", 8), recommended = cards("rec", 8))
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).requestFocus()
        press(Key.DirectionDown)
        repeat(6) { press(Key.DirectionRight) }
        compose.onNodeWithTag(bandCardTag("rec7")).assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionLeft)
        press(Key.DirectionLeft)
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).assertIsSelected()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag(bandPillTag(BandTab.RECOMMENDED)).assertIsSelected()
        assertEquals(27.dp, compose.onNodeWithTag(bandCardTag("rec1")).getBoundsInRoot().left)
        press(Key.DirectionDown)
        compose.onNodeWithTag(bandCardTag("rec1")).assertIsFocused()
    }

    @Test
    fun focusedCardRemovedMovesFocus() {
        render()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).requestFocus()
        press(Key.DirectionDown)
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        compose.onNodeWithTag(bandCardTag("new3")).assertIsFocused()

        bandState.value = band(whatsNew = listOf(card("new1"), card("new2")))
        settle()
        compose.onNodeWithTag(bandCardTag("new2")).assertIsFocused()

        bandState.value = band(whatsNew = emptyList())
        settle()
        compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).assertIsFocused()
    }

    @Test
    fun cardsSitUnderPillsAtSpecSizes() {
        render()
        val pill = compose.onNodeWithTag(bandPillTag(BandTab.WHATS_NEW)).getBoundsInRoot()
        assertEquals(25.5.dp, pill.bottom - pill.top)
        val first = compose.onNodeWithTag(bandCardTag("new1")).getBoundsInRoot()
        val second = compose.onNodeWithTag(bandCardTag("new2")).getBoundsInRoot()
        assertEquals(225.dp, first.right - first.left)
        assertEquals(9.dp, second.left - first.right)
        assertEquals(pill.bottom + 18.dp, first.top)
        val row = compose.onNodeWithTag(LOWER_BAND_TAG).getBoundsInRoot()
        val pills = BandTab.entries.map { compose.onNodeWithTag(bandPillTag(it)).getBoundsInRoot() }
        val leftGap = pills.first().left - row.left
        val rightGap = row.right - pills.last().right
        assertTrue("pills centred: $leftGap vs $rightGap", (leftGap - rightGap).value in -1f..1f)
    }

    private fun render() {
        val imageLoader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                Column {
                    Box(
                        Modifier
                            .testTag(SHELF_TAG)
                            .size(40.dp)
                            .focusRequester(upFocus)
                            .focusProperties { down = pillFocus }
                            .focusable(),
                    )
                    LowerBand(
                        band = bandState,
                        imageLoader = imageLoader,
                        pillFocus = pillFocus,
                        cardFocus = cardFocus,
                        upFocus = upFocus,
                        onOpen = {},
                        isActive = { true },
                    )
                }
            }
        }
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
