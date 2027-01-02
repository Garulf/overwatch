package com.garulf.overwatch.settings.ui

import com.garulf.overwatch.home.band.LocalLayout
import android.app.Application
import android.os.SystemClock
import android.provider.Settings
import android.view.View
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import coil3.ImageLoader
import com.garulf.overwatch.home.band.BandRowKind
import com.garulf.overwatch.home.band.HomeRows
import com.garulf.overwatch.home.band.PersonalLayout
import com.garulf.overwatch.home.band.RowSource
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.PinCheck
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent
import com.garulf.overwatch.shell.ShellScreen
import com.garulf.overwatch.shell.ShellViewModel
import com.garulf.overwatch.sync.data.Field
import com.garulf.overwatch.sync.data.PIN
import com.garulf.overwatch.sync.data.SyncChoice
import com.garulf.overwatch.sync.data.Version
import com.garulf.overwatch.sync.data.conflict
import com.garulf.overwatch.sync.lan.LanPeer
import com.garulf.overwatch.sync.lan.LanState
import com.garulf.overwatch.sync.lan.PAIR_WINDOW_MS
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.footer.FOOTER_TAG
import com.garulf.overwatch.ui.footer.ProvideFooterHost
import com.garulf.overwatch.ui.modal.CHOICE_MODAL_TAG
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog

private const val MAX_ROW_MOVES = 40

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class SettingsBigPictureTest {
    @get:Rule
    val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val display = mutableStateOf(DisplaySettings())
    private val units = mutableListOf<TemperatureUnit>()
    private val profiles = MutableStateFlow(listOf(OWNER_SEED))
    private val accents = mutableListOf<Pair<ProfileId, AccentColor>>()
    private val homeKeyConnected = MutableStateFlow(false)
    private val launchedSettings = mutableListOf<String?>()

    private fun render(category: SettingsCategory, unit: TemperatureUnit = TemperatureUnit.CELSIUS, inShell: Boolean = false) {
        leaveTouchMode()
        val actions = SettingsActions(
            setUnit = { units += it }, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = { launchedSettings += it.action }, openMenu = {},
            homeKeyConnected = homeKeyConnected,
            setAutoUiScale = { display.value = display.value.copy(autoUiScale = it) },
            setAutoScreenSize = { display.value = display.value.copy(autoScreenSize = it) },
            setUiScale = { display.value = display.value.copy(uiScale = it) },
            setScreenSize = { display.value = display.value.copy(screenSize = it) },
            profiles = ProfilesActions.Unavailable.copy(
                profiles = profiles,
                setAccent = { id, color -> accents += id to color },
            ),
        )
        val settings = @Composable {
            SettingsScreen(
                settings = LauncherSettings(null, unit, lowEffects = false, display = display.value),
                hiddenApps = emptyList(),
                imageLoader = ImageLoader.Builder(compose.activity).build(),
                actions = actions,
                initialCategory = category,
            )
        }
        val shell = ShellViewModel(flowOf(false)).apply { dispatch(ShellEvent.Choose(MenuItem.SETTINGS)) }
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(display.value) {
                    if (inShell) {
                        ShellScreen(
                            viewModel = shell, home = {}, apps = {}, settings = { settings() }, quickAccess = {}, search = {}, power = {},
                        )
                    } else {
                        settings()
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun managedDisplayShowsMainUserChoicesWithoutScaleSliders() {
        val actions = SettingsActions(
            setUnit = {}, setLocation = {}, setLowEffects = {}, searchPlaces = { emptyList() },
            unhide = {}, launchSettings = {}, openMenu = {},
        )
        val next = DisplaySettings(interfaceStyle = InterfaceStyle.NEXT, autoUiScale = false, autoScreenSize = false)
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalMainUserLock provides true) {
                    Column { DisplayPane(next, actions, lowEffects = false, deviceUnlocked = true) }
                }
            }
        }
        assertEquals(5, compose.onAllNodesWithText(SET_ON_MAIN_USER).fetchSemanticsNodes().size)
        compose.onNodeWithText("UI Scale").assertDoesNotExist()
        compose.onNodeWithText("Image Scale").assertDoesNotExist()
        compose.onNodeWithText("Android screensaver settings").assertExists()
    }

    /** A remote never puts the TV in touch mode, and Compose only focuses clickables outside it. */
    private fun leaveTouchMode() {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
    }

    private val isHeading = SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading)

    @Test
    fun themedMovieSwitchesAreIndependent() {
        leaveTouchMode()
        val layout = mutableStateOf(PersonalLayout())
        compose.setContent { OverwatchTheme { Column { ThemedMovieSettings(layout.value) { layout.value = it(layout.value) } } } }
        compose.onNodeWithText(THEMED_ROWS_LABEL).requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(PersonalLayout(themes = false), layout.value)
        compose.onNodeWithText(THEMED_COLLECTIONS_LABEL).requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(PersonalLayout(themes = false, themedCollections = false), layout.value)
    }

    @Test
    fun remoteEditsHomeRowsAndFocusFollowsTheMovedRow() {
        leaveTouchMode()
        val rows = MutableStateFlow(HomeRows())
        val actions = HomeRowsActions(rows) { change -> rows.value = change(rows.value) }
        val imageLoader = ImageLoader.Builder(compose.activity).build()
        val hidden = mutableStateOf(listOf(HiddenApp("pkg.hidden", null)))
        compose.setContent {
            OverwatchTheme {
                Column { HomeRowsPane(actions, hidden.value, imageLoader) { hidden.value = emptyList() } }
            }
        }
        fun pressInDialog(key: Key) {
            compose.onNode(isFocused() and hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG))).performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Apps").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("Show on Home").assertIsFocused()
        compose.onNodeWithText("Move down").assertDoesNotExist()
        pressInDialog(Key.DirectionCenter)
        pressInDialog(Key.DirectionDown)
        pressInDialog(Key.DirectionDown)
        compose.onNodeWithText("Include unpinned apps").assertIsFocused()
        pressInDialog(Key.DirectionCenter)
        pressInDialog(Key.DirectionUp)
        compose.onNodeWithText("Move up").assertIsFocused()
        pressInDialog(Key.DirectionCenter)
        assertEquals(
            listOf(BandRowKind.LIVE, BandRowKind.WHATS_NEW, BandRowKind.RECOMMENDED, BandRowKind.APPS, BandRowKind.WATCH_LATER),
            rows.value.order,
        )
        assertEquals(setOf(BandRowKind.APPS), rows.value.hidden)
        assertEquals(setOf(RowSource.UNPINNED_APPS), rows.value.disabled)
        compose.onNode(hasText("Apps") and hasText("Hidden")).assertIsFocused()
        compose.onNodeWithText("pkg.hidden").requestFocus().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("No hidden apps").assertExists()
        compose.onNodeWithText("Watch Later").assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
        compose.onNodeWithText("Show on Home").assertIsFocused()
        pressInDialog(Key.DirectionDown)
        pressInDialog(Key.DirectionDown)
        compose.onNodeWithText("Saved YouTube videos").assertIsFocused()
        pressInDialog(Key.DirectionCenter)
        pressInDialog(Key.DirectionDown)
        compose.onNode(hasText("Saved Plex movies and shows") and hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG)))
            .assertIsFocused()
        pressInDialog(Key.DirectionCenter)
        assertEquals(setOf(RowSource.UNPINNED_APPS, RowSource.SAVED_YOUTUBE, RowSource.SAVED_PLEX), rows.value.disabled)
        pressInDialog(Key.DirectionUp)
        pressInDialog(Key.DirectionUp)
        compose.onNodeWithText("Move up").assertIsFocused()
        pressInDialog(Key.DirectionCenter)
        assertEquals(BandRowKind.standard, rows.value.order)
        compose.onNode(hasText("Watch Later") and hasText("No sources selected")).assertIsFocused()
    }

    @Test
    fun theLiveRowIsListedOnlyWithLiveTv() {
        val live = mutableStateOf(false)
        val imageLoader = ImageLoader.Builder(compose.activity).build()
        compose.setContent {
            OverwatchTheme {
                CompositionLocalProvider(LocalLayout provides PersonalLayout(liveTv = live.value)) {
                    Column { HomeRowsPane(HomeRowsActions(), emptyList(), imageLoader) {} }
                }
            }
        }
        compose.onNodeWithText("On Now").assertDoesNotExist()
        live.value = true
        compose.waitForIdle()
        compose.onNodeWithText("On Now").assertExists()
    }

    @Test
    fun plexPlayerSwitchesBothWaysWithTheRemote() {
        leaveTouchMode()
        val builtIn = mutableStateOf(false)
        val actions = PlexActions.Unavailable.copy(setBuiltInPlayer = { builtIn.value = it })
        compose.setContent {
            OverwatchTheme { Column { PlexIntegration(actions, builtIn.value) } }
        }
        compose.onNodeWithText("Plex").requestFocus()
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        val player = compose.onNodeWithText("Use built-in Plex client")
        for (expected in listOf(true, false)) {
            player.assertIsFocused().performKeyInput { pressKey(Key.DirectionCenter) }
            compose.waitForIdle()
            assertEquals(expected, builtIn.value)
        }
    }

    @Test
    fun ownerPinHandsFocusToPairingAndShowsTheCodeWithItsRemainingTime() {
        leaveTouchMode()
        val unlocked = mutableStateOf(false)
        val lan = mutableStateOf(LanState())
        compose.setContent {
            OverwatchTheme {
                Column {
                    SettingRow("Paired TVs") {}
                    if (!unlocked.value) {
                        OwnerGatePane("Owner", { if (it == "2222") PinCheck.Ok else PinCheck.Wrong }) {
                            unlocked.value = true
                        }
                    } else {
                        TvPairingControls(
                            lan.value, focusOnOpen = unlocked.value,
                            open = {
                                lan.value = LanState(
                                    pairingOpen = true,
                                    hostCode = "0042",
                                    expiresAtMs = SystemClock.elapsedRealtime() + PAIR_WINDOW_MS / 2,
                                )
                            },
                            join = {},
                            close = { lan.value = LanState() },
                            pair = { _, _ -> error("Unexpected outbound pairing") },
                        )
                    }
                }
            }
        }
        fun press(key: Key) {
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        fun pressInDialog(key: Key) {
            compose.onNode(isFocused() and hasAnyAncestor(hasTestTag(SETTINGS_DIALOG_TAG))).performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        compose.onNodeWithText("Ask the owner to unlock").performClick()
        repeat(4) { pressInDialog(Key.DirectionCenter) }
        compose.onNodeWithText("Wrong PIN.").assertExists()
        compose.onNodeWithTag("pin:1").assertIsFocused()
        pressInDialog(Key.DirectionRight)
        repeat(4) { pressInDialog(Key.DirectionCenter) }
        compose.onNodeWithText("Pair another TV").assertIsFocused()
        press(Key.DirectionCenter)
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertExists()
        compose.onNodeWithText("0042").assertExists()
        compose.onNodeWithText("Expires in ", substring = true).assertExists()
        val timer = compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.ProgressBarRangeInfo))
        val range = timer.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(0.5f, range.current, 0.02f)
        compose.onNodeWithText("Everyone, house settings and playback will sync.").assertExists()
        compose.onNodeWithText("Launcher settings and integrations").assertDoesNotExist()
        compose.onNodeWithText("Profiles, PINs, sign-ins and playback").assertDoesNotExist()
        compose.onNodeWithText("Cancel").assertIsFocused().performClick()
        compose.onNodeWithText("0042").assertDoesNotExist()
        compose.onNodeWithText("Pair another TV").assertIsFocused()
    }

    @Test
    fun enterACodeFindsTheOnlyTvAndSubmitsOnTheFourthDigit() {
        leaveTouchMode()
        val tv = LanPeer("other", "Living room")
        val lan = mutableStateOf(LanState())
        val attempts = mutableListOf<Pair<String, String>>()
        compose.setContent {
            OverwatchTheme {
                Column {
                    TvPairingControls(
                        lan.value, focusOnOpen = true, open = {},
                        join = { lan.value = LanState(pairingOpen = true) },
                        close = { lan.value = LanState() },
                        pair = { id, code ->
                            attempts += id to code
                            lan.value = lan.value.copy(connecting = true, error = null)
                        },
                    )
                }
            }
        }
        compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        compose.onNodeWithText("Enter a code").assertIsFocused().performClick()
        compose.onNodeWithText("Looking for TVs…").assertExists()
        lan.value = lan.value.copy(nearby = listOf(tv))
        compose.onNodeWithText("Pair with Living room").assertExists()
        val first = compose.onNodeWithTag("pin:1")
        first.assertIsFocused().performKeyInput {
            pressKey(Key.Zero)
            pressKey(Key.Four)
            pressKey(Key.Three)
        }
        assertTrue(attempts.isEmpty())
        first.performKeyInput { pressKey(Key.Two) }
        compose.onNodeWithText("Checking code…").assertExists()
        assertEquals(listOf(tv.id to "0432"), attempts)
        lan.value = lan.value.copy(connecting = false, error = "Check the code.")
        compose.onNodeWithText("Check the code.").assertExists()
        repeat(4) { first.performKeyInput { pressKey(Key.DirectionCenter) } }
        compose.onNodeWithText("Check the code.").assertDoesNotExist()
        assertEquals(listOf(tv.id to "0432", tv.id to "1111"), attempts)
        lan.value = LanState(peers = listOf(tv))
        compose.onNodeWithTag(SETTINGS_DIALOG_TAG).assertDoesNotExist()
    }

    @Test
    fun chooseTheTvWhenMoreThanOneCodeIsAvailable() {
        leaveTouchMode()
        val tvs = listOf(LanPeer("one", "Kitchen"), LanPeer("two", "Bedroom"))
        val lan = mutableStateOf(LanState(pairingOpen = true, nearby = tvs))
        val attempts = mutableListOf<Pair<String, String>>()
        compose.setContent {
            OverwatchTheme {
                Column {
                    TvPairingControls(
                        lan.value, focusOnOpen = false, open = {}, join = {}, close = {},
                        pair = { id, code -> attempts += id to code },
                    )
                }
            }
        }
        compose.onNodeWithText("Bedroom").performClick()
        compose.onNodeWithText("Pair with Bedroom").assertExists()
        compose.onNodeWithTag("pin:2").performClick()
        lan.value = lan.value.copy(nearby = tvs.take(1))
        compose.onNodeWithText("Pair with Kitchen").assertExists()
        repeat(3) { compose.onNodeWithTag("pin:3").performClick() }
        assertTrue(attempts.isEmpty())
        compose.onNodeWithTag("pin:4").performClick()
        assertEquals(listOf("one" to "3334"), attempts)
    }

    @Test
    fun backFromSyncChoicesOrPinConfirmationReturnsToTheReviewWithoutApplyingIt() {
        leaveTouchMode()
        val review = conflict("owner", "Owner", PIN, Field("set", Version.first("a")), Field(null, Version.first("b")))
        val choices = mutableListOf<SyncChoice>()
        compose.setContent {
            OverwatchTheme {
                LauncherDisplay(display.value) {
                    Column {
                        SettingRow("Paired TVs") {}
                        ReviewChange("Den", review) { choices += it }
                    }
                }
            }
        }
        val row = compose.onNode(hasText(review.label) and hasClickAction())
        compose.onNodeWithText("Paired TVs").requestFocus()
        row.performClick()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        compose.runOnIdle { ShadowDialog.getLatestDialog().onBackPressed() }
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
        row.assertIsFocused().performClick()
        compose.onNodeWithText("Den · No PIN").performClick()
        compose.onNodeWithText("Remove PIN").assertExists()
        compose.runOnIdle { ShadowDialog.getLatestDialog().onBackPressed() }
        compose.onNodeWithText("Remove PIN").assertDoesNotExist()
        row.assertIsFocused()
        assertTrue(choices.isEmpty())
    }

    @Test
    fun syncSwitchShowsItsTitleAndTurnsSyncOff() {
        leaveTouchMode()
        val on = mutableStateOf(true)
        compose.setContent {
            OverwatchTheme {
                Column { SyncSwitch(on.value) { on.value = it } }
            }
        }
        compose.onNodeWithText(SYNC_SWITCH_TITLE).assertExists()
        compose.onNodeWithText("Screen size and Low effects stay per TV.", substring = true).assertExists()
        compose.onNodeWithText(SYNC_SWITCH_TITLE).performClick()
        compose.waitForIdle()
        assertEquals(false, on.value)
    }

    @Test
    fun remoteAdjustsEachSliderWithoutLosingFocusOrClippingTheFooter() {
        render(SettingsCategory.DISPLAY, inShell = true)
        fun footer() = compose.onNodeWithTag(FOOTER_TAG).fetchSemanticsNode().boundsInRoot
        fun press(key: Key) {
            compose.onRoot().performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }
        val original = footer()
        val ui = compose.onNodeWithContentDescription("UI Scale")
        val image = compose.onNodeWithContentDescription("Image Scale")
        ui.assertDoesNotExist()
        image.assertDoesNotExist()
        compose.onNodeWithText("Automatically Scale User Interface").requestFocus()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        ui.assertIsFocused()
        repeat(3) { press(Key.DirectionRight) }
        ui.assertIsFocused()
        assertEquals(110, display.value.uiScale)
        assertEquals(original.height * 1.1f, footer().height, 1f)
        assertEquals(original.width, footer().width, 1f)
        press(Key.DirectionDown)
        compose.onNodeWithText("Automatically Scale Image").assertIsFocused()
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        repeat(6) { press(Key.DirectionLeft) }
        image.assertIsFocused()
        assertEquals(90, display.value.screenSize)
        val inset = footer()
        assertEquals(original.width * 0.9f, inset.width, 1f)
        assertEquals(original.width * 0.05f, inset.left, 1f)
        assertEquals(original.bottom * 0.95f, inset.bottom, 1f)
        press(Key.DirectionCenter)
        assertEquals(100, display.value.screenSize)
        image.assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        ui.assertIsFocused()
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        ui.assertDoesNotExist()
        assertEquals(original, footer())
        press(Key.DirectionCenter)
        assertEquals(110, display.value.uiScale)
        assertEquals(original.height * 1.1f, footer().height, 1f)
    }

    @Test
    fun temperatureUnitOpensAListPickerAndAppliesThePick() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertExists()
        assertTrue(units.isEmpty())
        compose.onNodeWithText("Fahrenheit").performClick()
        compose.waitForIdle()
        assertEquals(listOf(TemperatureUnit.FAHRENHEIT), units)
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun thePickerFocusesTheCurrentValue() {
        render(SettingsCategory.INTEGRATIONS, unit = TemperatureUnit.FAHRENHEIT)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Fahrenheit") and isFocused()).assertExists()
    }

    @Test
    fun backingOutOfThePickerChangesNothing() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        assertTrue(units.isEmpty())
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun pickingTheCurrentValueDoesNotApplyIt() {
        render(SettingsCategory.INTEGRATIONS, unit = TemperatureUnit.FAHRENHEIT)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Fahrenheit") and isFocused()).performClick()
        compose.waitForIdle()
        assertTrue(units.isEmpty())
        compose.onNodeWithTag(CHOICE_MODAL_TAG, useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun focusReturnsToTheValueRowAfterAPick() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Fahrenheit").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Temperature unit") and isFocused()).assertExists()
    }

    @Test
    fun focusReturnsToTheValueRowAfterCancel() {
        render(SettingsCategory.INTEGRATIONS)
        compose.onNodeWithText("Temperature unit").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Cancel").performClick()
        compose.waitForIdle()
        compose.onNode(hasText("Temperature unit") and isFocused()).assertExists()
    }

    @Test
    fun accentColorOpensAListPickerAndAppliesThePick() {
        render(SettingsCategory.APPEARANCE)
        compose.onNodeWithText("Accent color").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(AccentColor.PURPLE.label).performClick()
        compose.waitForIdle()
        assertEquals(listOf(OWNER_SEED.id to AccentColor.PURPLE), accents)
    }

    @Test
    fun allCategoriesFitAtLargeScaleAndTheRemoteSkipsGroupHeadings() {
        display.value = DisplaySettings(uiScale = 110, autoUiScale = false)
        render(SettingsCategory.HEALTH, inShell = true)
        fun category(item: SettingsCategory) = compose.onNode(hasText(item.label) and hasClickAction())
        compose.onNode(hasText("OVERVIEW") and isHeading).assertIsDisplayed()
        val footer = compose.onNodeWithTag(FOOTER_TAG).getBoundsInRoot()
        val last = category(SettingsCategory.ABOUT).getUnclippedBoundsInRoot()
        assertTrue("About ends at ${last.bottom}, footer starts at ${footer.top}", last.bottom <= footer.top)

        category(SettingsCategory.HEALTH).requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
        category(SettingsCategory.HOME_ROWS).assertIsFocused().assertIsSelected()
        category(SettingsCategory.NOTIFICATIONS).requestFocus().performKeyInput { pressKey(Key.DirectionDown) }
        category(SettingsCategory.BACKUP).assertIsFocused().assertIsSelected()
    }

    @Test
    fun categoryStaysSelectedWhileEditingItsRows() {
        render(SettingsCategory.INTEGRATIONS)
        val integrations = compose.onNode(hasText("Integrations") and hasClickAction())
        integrations.requestFocus()
        integrations.performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("Location").assertIsFocused()
        integrations.assertIsSelected()
    }

    @Test
    fun backFromASettingReturnsToItsCategory() {
        render(SettingsCategory.INTEGRATIONS, inShell = true)
        val category = compose.onNode(hasText("Integrations") and hasClickAction())
        category.assertIsFocused().performKeyInput { pressKey(Key.DirectionRight) }
        compose.onNodeWithText("Location").assertIsFocused()
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        category.assertIsFocused().assertIsSelected()
    }

    @Test
    fun categoryHeadingAndProfileLineAreShown() {
        render(SettingsCategory.DEVICE)
        compose.onNode(hasText("Device") and isHeading).assertExists()
        compose.onNodeWithText("Owner · owner, all settings unlocked").assertExists()
    }

    @Test
    fun holdHomeOpensAndroidAccessibilityAndTracksTheServiceConnection() {
        render(SettingsCategory.DEVICE)
        val row = hasText("Hold Home for quick settings")
        compose.onNode(row and hasText("Inactive") and hasText("Overwatch Home button", substring = true)).performClick()
        assertEquals(listOf(Settings.ACTION_ACCESSIBILITY_SETTINGS), launchedSettings)
        homeKeyConnected.value = true
        compose.onNode(row and hasText("Active")).assertExists()
        homeKeyConnected.value = false
        compose.onNode(row and hasText("Inactive")).assertExists()
    }

    @Test
    fun confirmIsFocusedFirst() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme { ConfirmDialog("Remove channel?", "Test Channel is taken off the channel list for this profile.", "Remove", {}, {}) }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Remove channel?").assertExists()
        compose.onNodeWithText("Remove").assertIsFocused()
    }

    @Test
    fun longDialogScrollsWhileKeepingTheFocusedButtonAboveItsFooter() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme {
                ProvideFooterHost {
                    ConfirmDialog("Remove channels?", "Channel name\n".repeat(50), "Remove", {}, {})
                }
            }
        }
        val remove = compose.onNodeWithText("Remove").assertIsFocused()
        val button = remove.getUnclippedBoundsInRoot()
        val footer = compose.onNodeWithTag(FOOTER_TAG).getBoundsInRoot()
        assertTrue("button ends at ${button.bottom}, footer starts at ${footer.top}", button.bottom <= footer.top)
        val scroll = compose.onNode(hasScrollAction()).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        remove.performKeyInput { pressKey(Key.DirectionDown) }
        compose.runOnIdle { assertTrue(scroll.value() > 0f) }
        remove.assertIsFocused().performKeyInput { pressKey(Key.DirectionUp) }
        compose.runOnIdle { assertEquals(0f, scroll.value(), 1f) }
        remove.assertIsFocused()
    }

    @Test
    fun aLoneCloseButtonIsFocused() {
        leaveTouchMode()
        compose.setContent {
            OverwatchTheme { ImportConfirmDialog(com.garulf.overwatch.backup.DecodeResult.Invalid("bad"), {}, {}) }
        }
        compose.waitForIdle()
        compose.onNodeWithText(INVALID_MESSAGE).assertExists()
        compose.onNodeWithText("Close").assertIsFocused()
    }

    @Test
    fun movingDownTheRowsKeepsTheHeadingFixedAndTheFocusedRowAboveTheFooter() {
        render(SettingsCategory.INTEGRATIONS, inShell = true)
        val heading = compose.onNode(hasText("Integrations") and isHeading)
        val initialBounds = heading.getUnclippedBoundsInRoot()
        compose.onNodeWithText("Temperature unit").requestFocus()
        compose.waitForIdle()
        var moves = 0
        while (moves < MAX_ROW_MOVES) {
            moves++
            val before = compose.onNode(isFocused()).fetchSemanticsNode().id
            compose.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            compose.waitForIdle()
            val focused = compose.onNode(isFocused())
            if (focused.fetchSemanticsNode().id == before) break
            val footerTop = compose.onNodeWithTag(FOOTER_TAG).getBoundsInRoot().top
            val bottom = focused.getBoundsInRoot().bottom
            assertTrue("focused row ends at $bottom, the footer starts at $footerTop", bottom <= footerTop)
        }
        assertTrue("walked past at least a screen of rows", moves > 3)
        compose.onNodeWithText("Weather").assertIsNotDisplayed()
        assertEquals(initialBounds, heading.getUnclippedBoundsInRoot())
        compose.onNodeWithText("Owner · owner, all settings unlocked").assertIsDisplayed()
    }
}
