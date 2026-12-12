package com.garulf.overwatch.ui.footer

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.garulf.overwatch.home.homeFooterHints
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AfterPick
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.pickerFooterHints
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

    private fun shown(hints: List<FooterHint>): List<Pair<FooterButton, String?>> =
        FooterHintHost().apply { push(hints) }.resolved.value.map { it.button to it.label }

    @Test
    fun homeHidesBackAtTheRootAndOffersSearch() {
        assertEquals(
            listOf(FooterButton.Search to "Search", FooterButton.Ok to "Open"),
            shown(homeFooterHints(onTopBar = false, inBand = false)),
        )
        assertEquals(
            listOf(FooterButton.Search to "Search", FooterButton.Ok to "Select"),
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
        val ann = Profile(ProfileId("ann"), "Ann", AvatarArt.SUN, AccentColor.ORANGE, pinHash = null, plexUser = null)
        val entering = PickerState.EnteringPin(ann, 0, null, busy = false, dismissible = true, then = AfterPick.HOME)

        assertEquals(listOf(FooterButton.Ok to "Enter", FooterButton.Back to "Back"), shown(pickerFooterHints(entering)))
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
