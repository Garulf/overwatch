package com.garulf.overwatch.plex

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.focusable
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.tv.material3.Text
import androidx.test.platform.app.InstrumentationRegistry
import coil3.ImageLoader
import com.garulf.overwatch.plex.ui.LibraryScreen
import com.garulf.overwatch.plex.ui.LibraryViewModel
import com.garulf.overwatch.plex.ui.SIGN_IN_LABEL
import com.garulf.overwatch.plex.ui.continueTag
import com.garulf.overwatch.plex.ui.posterTag
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class LibraryFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private fun movie(key: String, offsetMs: Long = 0) = PlexItem(
        ratingKey = key, kind = PlexKind.MOVIE, title = "Movie $key", titleSort = null, year = null, summary = null,
        thumb = null, art = null, durationMs = 6_000_000, addedAt = key.toLong(), sectionKey = null,
        parentRatingKey = null, grandparentRatingKey = null, parentTitle = null, grandparentTitle = null,
        grandparentThumb = null, grandparentArt = null, index = null, parentIndex = null, leafCount = null,
        childCount = null, resolution = null, viewOffsetMs = offsetMs, viewCount = 0, lastViewedAt = null,
        viewedLeafCount = null,
    )

    private val posters = (1..16).map { movie(it.toString()) }
    private val started = movie("99", offsetMs = 3_000_000)

    private class FakeLibrary(
        private val items: List<PlexItem>?,
        private val continuing: List<PlexItem>,
        initial: PlexStatus,
    ) : PlexLibrary {
        override val status: StateFlow<PlexStatus> = MutableStateFlow(initial)
        override val serverUri: StateFlow<String?> = MutableStateFlow(null)
        override fun status(profile: ProfileId): Flow<PlexStatus> = status
        override fun continueWatching(profile: ProfileId): Flow<List<PlexItem>> = flowOf(continuing)
        override fun recent(profile: ProfileId): Flow<List<PlexItem>> = flowOf(emptyList())
        override fun unwatched(profile: ProfileId): Flow<List<PlexItem>> = flowOf(emptyList())
        override fun library(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?> = flowOf(items)
        override fun children(ratingKey: String, profile: ProfileId): Flow<List<PlexItem>?> = flowOf(null)
        override fun item(ratingKey: String, profile: ProfileId): Flow<PlexItem?> = flowOf(null)
        override suspend fun refreshContinue(profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshRecent(profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshLibraries(profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshChildren(ratingKey: String, profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshItem(ratingKey: String, profile: ProfileId, includeOnDeck: Boolean) = ItemRefresh.Failed
        override suspend fun setWatched(item: PlexItem, watched: Boolean, profile: ProfileId) = true
        override suspend fun selectStreams(partId: Long, audio: Long?, subtitle: Long?, profile: ProfileId) = true
    }

    private var menuOpened = 0
    private var signInTapped = 0
    private val opened = mutableListOf<Page>()
    private val contentFocus = FocusRequester()
    private var openPage by mutableStateOf<Page?>(null)

    private fun library(items: List<PlexItem>?, status: PlexStatus = PlexStatus.Ready) =
        LibraryViewModel(PlexKind.MOVIE, ProfileId("owner"), FakeLibrary(items, listOf(started), status))

    private fun show(viewModel: LibraryViewModel) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        rule.setContent { Host(viewModel, ImageLoader.Builder(context).build()) }
        rule.waitForIdle()
    }

    @Composable
    private fun Host(viewModel: LibraryViewModel, imageLoader: ImageLoader) {
        val holder = rememberSaveableStateHolder()
        val current = openPage
        if (current == null) {
            holder.SaveableStateProvider("library") {
                Box(Modifier.focusRequester(contentFocus).focusGroup()) {
                LibraryScreen(
                    kind = PlexKind.MOVIE,
                    viewModel = viewModel,
                    imageLoader = imageLoader,
                    overlayOpen = false,
                    onOpenMenu = { menuOpened++ },
                    onOpenPage = { opened += it; openPage = it },
                    onSignIn = { signInTapped++ },
                )
                }
            }
        } else {
            Box(Modifier.testTag(DETAILS_TAG).focusable()) { Text("Details") }
        }
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    @Test
    fun downFromPillsEntersContinueRowThenGrid() {
        show(library(posters))
        rule.onNodeWithText("RECENTLY ADDED").requestFocus()
        press(Key.DirectionDown)
        rule.onNodeWithTag(continueTag(started.ratingKey)).assertIsFocused()
        press(Key.DirectionDown)
        rule.onNodeWithTag(posterTag("1")).assertIsFocused()
    }

    @Test
    fun leftOnFirstColumnOpensMenu() {
        show(library(posters))
        rule.onNodeWithTag(posterTag("1")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpened)
        rule.onNodeWithTag(posterTag("2")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpened)
        rule.onNodeWithTag(posterTag("1")).assertIsFocused()
    }

    @Test
    fun closingTheMenuReturnsFocusToThePosterThatOpenedIt() {
        show(library(posters))
        rule.onNodeWithTag(posterTag("8")).requestFocus()
        press(Key.DirectionLeft)
        assertEquals(1, menuOpened)
        rule.runOnIdle { contentFocus.requestFocus() }
        rule.waitForIdle()
        rule.onNodeWithTag(posterTag("8")).assertIsFocused()
    }

    @Test
    fun signedOutOffersSignIn() {
        show(library(null, PlexStatus.SignedOut))
        rule.onNodeWithText("Connect Plex to see your movies here.").assertExists()
        rule.onNodeWithText(SIGN_IN_LABEL).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(1, signInTapped)
    }

    @Test
    fun backFromDetailsReturnsFocusToTheSamePoster() {
        show(library(posters))
        rule.onNodeWithTag(posterTag("3")).requestFocus()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("3")), opened)
        rule.onNodeWithTag(DETAILS_TAG).assertExists()
        rule.runOnIdle { openPage = null }
        rule.waitForIdle()
        rule.onNodeWithTag(posterTag("3")).assertIsFocused()
    }

    private companion object {
        const val DETAILS_TAG = "details-stub"
    }
}
