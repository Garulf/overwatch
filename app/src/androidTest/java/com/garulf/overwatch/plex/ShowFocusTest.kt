package com.garulf.overwatch.plex

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.platform.app.InstrumentationRegistry
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.data.PlayDefaultEntity
import com.garulf.overwatch.plex.play.PlayDefaultStore
import com.garulf.overwatch.plex.play.PlayOption
import com.garulf.overwatch.plex.play.PlexHandoff
import com.garulf.overwatch.ui.split.SPLIT_MAIN_TAG
import com.garulf.overwatch.plex.ui.ShowPage
import com.garulf.overwatch.plex.ui.ShowViewModel
import com.garulf.overwatch.plex.ui.episodeTag
import com.garulf.overwatch.plex.ui.seasonPillTag
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shell.Page
import java.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class ShowFocusTest {
    @get:Rule
    val rule = createComposeRule()

    private fun item(key: String, kind: PlexKind, index: Int? = null, parentIndex: Int? = null) = PlexItem(
        ratingKey = key, kind = kind, title = "Title $key", titleSort = null, year = null, summary = null,
        thumb = null, art = null, durationMs = 2_700_000, addedAt = null, sectionKey = null,
        parentRatingKey = null, grandparentRatingKey = "5", parentTitle = null, grandparentTitle = null,
        grandparentThumb = null, grandparentArt = null, index = index, parentIndex = parentIndex,
        leafCount = null, childCount = null, resolution = null, viewOffsetMs = 0, viewCount = 0,
        lastViewedAt = null, viewedLeafCount = null,
    )

    private val show = item("5", PlexKind.SHOW)
    private val seasons = (1..30).map { item((100 + it).toString(), PlexKind.SEASON, index = it) }
    private val episodes = (1..12).map { item((20 + it).toString(), PlexKind.EPISODE, index = it, parentIndex = 1) }

    private class FakeLibrary(val children: MutableStateFlow<Map<String, List<PlexItem>>>, private val show: PlexItem) : PlexLibrary {
        override val status: StateFlow<PlexStatus> = MutableStateFlow(PlexStatus.Ready)
        override val serverUri: StateFlow<String?> = MutableStateFlow(null)
        override fun status(profile: ProfileId): Flow<PlexStatus> = status
        override fun continueWatching(profile: ProfileId): Flow<List<PlexItem>> = flowOf(emptyList())
        override fun recent(profile: ProfileId): Flow<List<PlexItem>> = flowOf(emptyList())
        override fun unwatched(profile: ProfileId): Flow<List<PlexItem>> = flowOf(emptyList())
        override fun library(kind: PlexKind, profile: ProfileId): Flow<List<PlexItem>?> = flowOf(null)
        override fun children(ratingKey: String, profile: ProfileId): Flow<List<PlexItem>?> = children.map { it[ratingKey] }
        override fun item(ratingKey: String, profile: ProfileId): Flow<PlexItem?> = flowOf(show.takeIf { it.ratingKey == ratingKey })
        override suspend fun refreshContinue(profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshRecent(profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshLibraries(profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshChildren(ratingKey: String, profile: ProfileId, maxAgeMs: Long) = Unit
        override suspend fun refreshItem(ratingKey: String, profile: ProfileId, includeOnDeck: Boolean) = ItemRefresh.Failed
        override suspend fun setWatched(item: PlexItem, watched: Boolean, profile: ProfileId) = true
        override suspend fun selectStreams(partId: Long, audio: Long?, subtitle: Long?, profile: ProfileId) = true
    }

    private object NoDefaults : PlayDefaultStore {
        override fun observe(profileId: String, itemKey: String): Flow<PlayOption?> = flowOf(null)
        override suspend fun set(profileId: String, itemKey: String, option: PlayOption) = Unit
        override suspend fun all(): List<PlayDefaultEntity> = emptyList()
        override suspend fun replaceProfile(profileId: String, defaults: List<PlayDefaultEntity>) = Unit
    }

    private val children = MutableStateFlow(mapOf("5" to seasons, "101" to episodes))
    private val opened = mutableListOf<Page>()
    private var openPage by mutableStateOf<Page?>(null)

    private fun showPage() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val library = FakeLibrary(children, show)
        val handoff = PlexHandoff({ _, _ -> true }, { _, _, _ -> }, { null }, { Instant.EPOCH })
        val viewModel = ShowViewModel("5", ProfileId("owner"), library, NoDefaults, handoff)
        rule.setContent { Host(viewModel, ImageLoader.Builder(context).build()) }
        rule.waitForIdle()
    }

    @Composable
    private fun Host(viewModel: ShowViewModel, imageLoader: ImageLoader) {
        val holder = rememberSaveableStateHolder()
        val current = openPage
        if (current == null) {
            holder.SaveableStateProvider("show") {
                ShowPage(viewModel, imageLoader, onOpenPage = { opened += it; openPage = it })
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
    fun backFromEpisodeDetailsReturnsFocusToTheSameEpisode() {
        showPage()
        rule.onNodeWithTag(episodeTag("21")).requestFocus()
        press(Key.DirectionRight)
        press(Key.DirectionRight)
        rule.onNodeWithTag(episodeTag("23")).assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(listOf<Page>(Page.Details("23")), opened)
        rule.onNodeWithTag(DETAILS_TAG).assertExists()
        rule.runOnIdle { openPage = null }
        rule.waitForIdle()
        rule.onNodeWithTag(episodeTag("23")).assertIsFocused()
    }

    @Test
    fun lateSeasonPillsAreReachable() {
        showPage()
        rule.onNodeWithTag(seasonPillTag("101")).requestFocus()
        repeat(29) { press(Key.DirectionRight) }
        rule.onNodeWithTag(seasonPillTag("130")).assertIsFocused()
    }

    @Test
    fun upFromEpisodesAfterBrowsingToAFarPillLandsOnAPill() {
        showPage()
        rule.onNodeWithTag(seasonPillTag("101")).requestFocus()
        repeat(29) { press(Key.DirectionRight) }
        press(Key.DirectionDown)
        press(Key.DirectionUp)
        rule.onAllNodes(isFocused().and(SemanticsMatcher("season pill") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("season-") == true
        })).assertCountEquals(1)
    }

    @Test
    fun backToAnEpisodeThatIsGoneFallsBackToPlay() {
        showPage()
        rule.onNodeWithTag(episodeTag("23")).requestFocus()
        press(Key.DirectionCenter)
        rule.runOnIdle {
            children.value = children.value + ("101" to episodes.filterNot { it.ratingKey == "23" })
            openPage = null
        }
        rule.waitForIdle()
        rule.onNodeWithTag(SPLIT_MAIN_TAG).assertIsFocused()
    }

    private companion object {
        const val DETAILS_TAG = "details-stub"
    }
}
