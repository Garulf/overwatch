package com.garulf.overwatch.household.ui

import android.app.Application
import android.view.View
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.footer.WithFooter
import com.garulf.overwatch.ui.theme.OverwatchTheme
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class, qualifiers = "w960dp-h540dp-land-television-xhdpi")
class HouseholdScreenFocusTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val picked = mutableListOf<ProfileId>()
    private var menuOpens = 0
    private lateinit var viewModel: HouseholdViewModel

    @After
    fun tearDown() {
        compose.runOnUiThread { viewModel.viewModelScope.cancel() }
    }

    private fun render(sources: FakeHouseholdSources = FakeHouseholdSources()) {
        val decor = compose.activity.window.decorView
        val attachInfo = View::class.java.getDeclaredField("mAttachInfo").apply { isAccessible = true }.get(decor)
        attachInfo.javaClass.getDeclaredField("mInTouchMode").apply { isAccessible = true }.setBoolean(attachInfo, false)
        viewModel = householdViewModel(sources)
        val loader = ImageLoader.Builder(ApplicationProvider.getApplicationContext()).build()
        compose.setContent {
            OverwatchTheme {
                WithFooter {
                    HouseholdScreen(viewModel, loader, overlayOpen = false, onOpenMenu = { menuOpens++ }, onPickProfile = { picked += it })
                }
            }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    @Test
    fun firstCardFocused() {
        render()
        compose.onNodeWithTag(householdCardTag(householdOwner.id)).assertIsFocused()
    }

    @Test
    fun okOnOtherPicks() {
        render()
        compose.onNodeWithTag(householdCardTag(householdKid.id)).requestFocus()
        compose.onNodeWithText("SWITCH PERSON").assertExists()
        press(Key.DirectionCenter)
        assertEquals(listOf(householdKid.id), picked)
    }

    @Test
    fun okOnOwnDoesNothing() {
        render()
        compose.onNodeWithTag(householdCardTag(householdOwner.id)).assertIsFocused().assertHasNoClickAction()
        compose.onNodeWithText("SELECT").assertDoesNotExist()
        compose.onNodeWithText("SWITCH PERSON").assertDoesNotExist()
        press(Key.DirectionCenter)
        assertEquals(emptyList<ProfileId>(), picked)
    }

    @Test
    fun leftOpensMenu() {
        render()
        compose.onNodeWithTag(householdCardTag(householdOwner.id)).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
        compose.onNodeWithTag(householdCardTag(householdKid.id)).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
    }

    @Test
    fun leftOpensMenuWhileNothingIsLoaded() {
        render(FakeHouseholdSources(profiles = MutableStateFlow(emptyList())))
        press(Key.DirectionLeft)
        assertEquals(1, menuOpens)
    }

    @Test
    fun firstCardTakesFocusWhenCardsArrive() {
        val profiles = MutableStateFlow(emptyList<Profile>())
        render(FakeHouseholdSources(profiles = profiles))
        compose.onNodeWithText(HOUSEHOLD_ALONE).assertExists()
        compose.onNodeWithText("SELECT").assertDoesNotExist()
        press(Key.DirectionDown)
        profiles.value = listOf(householdOwner, householdKid)
        compose.waitUntil(5_000) { compose.onAllNodesWithTag(householdCardTag(householdOwner.id)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithTag(householdCardTag(householdOwner.id)).assertIsFocused()
    }
}
