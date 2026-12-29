package com.garulf.overwatch.ui.footer

import android.app.Application
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.home.homeFooterHints
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AfterPick
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.pickerFooterHints
import com.garulf.overwatch.settings.DisplaySettings
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.ui.ConfirmDialog
import com.garulf.overwatch.ui.LauncherDisplay
import com.garulf.overwatch.ui.modal.ChoiceModal
import com.garulf.overwatch.ui.modal.ModalRow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ScreenFooterHintsTest {
    @get:Rule val compose = createComposeRule()

    private val ann = Profile(ProfileId("ann"), "Ann", AvatarArt.SUN, AccentColor.ORANGE, pinHash = null, plexUser = null)

    private fun shown(hints: List<FooterHint>): List<Pair<FooterButton, String?>> =
        FooterHintHost().apply { push(hints) }.resolved.value.map { it.button to it.label }

    @Test
    fun homeHidesBackAtTheRootAndOffersSearch() {
        assertEquals(
            listOf(FooterButton.Search to "Search", FooterButton.Ok to "Open"),
            shown(homeFooterHints(onTopBar = false, inBand = false)),
        )
        assertEquals(
            listOf(FooterButton.Search to "Search", FooterButton.Ok to "Select", FooterButton.Back to "Back"),
            shown(homeFooterHints(onTopBar = true, inBand = false)),
        )
    }

    @Test
    fun homeShowsBackInTheBandWhereItReturnsToTheShelf() {
        assertEquals(
            listOf(FooterButton.Search to "Search", FooterButton.Ok to "Open", FooterButton.Back to "Back"),
            shown(homeFooterHints(onTopBar = false, inBand = true)),
        )
    }

    @Test
    fun thePickerShowsBackOnlyWhenItCanBeDismissed() {
        assertEquals(
            listOf(FooterButton.Ok to "Select"),
            shown(pickerFooterHints(PickerState.Choosing(dismissible = false, focus = null))),
        )
        assertEquals(
            listOf(FooterButton.Ok to "Select", FooterButton.Back to "Back"),
            shown(pickerFooterHints(PickerState.Choosing(dismissible = true, focus = null))),
        )
    }

    @Test
    fun thePickerAsksForThePinWithEnter() {
        val entering = PickerState.EnteringPin(ann, 0, null, busy = false, dismissible = true, then = AfterPick.HOME)

        assertEquals(listOf(FooterButton.Ok to "Enter", FooterButton.Back to "Back"), shown(pickerFooterHints(entering)))
    }

    @Test
    fun backLeavesThePinPadEvenWhenThePickerCannotBeDismissed() {
        val entering = PickerState.EnteringPin(ann, 0, null, busy = false, dismissible = false, then = AfterPick.HOME)

        assertEquals(listOf(FooterButton.Ok to "Enter", FooterButton.Back to "Back"), shown(pickerFooterHints(entering)))
    }

    @Test
    fun backDoesNothingWhileThePinIsBeingChecked() {
        val checking = PickerState.EnteringPin(ann, 4, null, busy = true, dismissible = true, then = AfterPick.HOME)

        assertEquals(listOf(FooterButton.Ok to "Enter"), shown(pickerFooterHints(checking)))
    }

    @Test
    fun theNextInterfaceHasNoFooterEvenUnderADialog() {
        compose.setContent {
            LauncherDisplay(DisplaySettings(interfaceStyle = InterfaceStyle.NEXT)) {
                WithFooter {
                    FooterScreenHints(BrowseFooterHints)
                    ConfirmDialog("Remove", "Remove it?", "Remove", onConfirm = {}, onCancel = {})
                }
            }
        }

        compose.onAllNodesWithTag(FOOTER_TAG).assertCountEquals(0)
    }

    @Test
    fun aDialogWindowReplacesTheScreensHintsInASingleFooter() {
        compose.setContent {
            WithFooter {
                FooterScreenHints(BrowseFooterHints)
                ConfirmDialog("Remove", "Remove it?", "Remove", onConfirm = {}, onCancel = {})
            }
        }

        compose.onNodeWithText("CANCEL").assertExists()
        compose.onNodeWithText("SEARCH").assertDoesNotExist()
        compose.onAllNodesWithTag(FOOTER_TAG).assertCountEquals(1)
    }

    @Test
    fun aConfirmDialogsFooterNamesItsCancelButton() {
        compose.setContent {
            WithFooter {
                ConfirmDialog("Update Ready", "Restart?", "Restart Now", onConfirm = {}, onCancel = {}, cancelLabel = "Later")
            }
        }

        compose.onAllNodesWithText("LATER").assertCountEquals(1)
        compose.onNodeWithText("CANCEL").assertDoesNotExist()
    }

    @Test
    fun aChoiceModalNamesBackCancel() {
        compose.setContent {
            ProvideFooterHost {
                FooterScreenHints(BrowseFooterHints)
                ChoiceModal("Sort", listOf(listOf(ModalRow(1, "Newest"))), onChoose = {}, onDismiss = {})
                Footer()
            }
        }

        compose.onNodeWithText("CANCEL").assertExists()
        compose.onNodeWithText("SEARCH").assertDoesNotExist()
    }
}
