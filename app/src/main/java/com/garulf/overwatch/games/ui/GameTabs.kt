package com.garulf.overwatch.games.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.ImageLoader
import com.garulf.overwatch.games.GameEntry
import com.garulf.overwatch.shell.Page
import com.garulf.overwatch.steam.SteamGame
import com.garulf.overwatch.ui.pageMenuEdge
import com.garulf.overwatch.ui.DetailsColumn
import com.garulf.overwatch.ui.InfoItem
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.PAGE_EDGE
import com.garulf.overwatch.ui.PageRestore
import com.garulf.overwatch.ui.PageRow
import com.garulf.overwatch.ui.SECTION_LANDING
import com.garulf.overwatch.ui.SectionHeader
import com.garulf.overwatch.ui.SectionRow
import com.garulf.overwatch.ui.SummaryAndDetails
import com.garulf.overwatch.ui.TAB_PILL_GAP
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.detailRows
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.formatStatDate
import com.garulf.overwatch.ui.pageSectionTag
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.FOCUS_MS
import com.garulf.overwatch.ui.theme.SteamFocusEasing
import java.time.Instant
import java.time.ZoneId

private enum class GameTab(val label: String) {
    INFO("Game Info"), ACTIVITY("Activity"), RELATED("Related"),
}

private val SteamGame.hasActivity: Boolean
    get() = lastPlayedAt != null || playtimeForeverMin > 0 || playtime2WeeksMin > 0

@Composable
internal fun GameTabs(
    state: GameUiState,
    entry: GameEntry,
    imageLoader: ImageLoader,
    playFocus: FocusRequester,
    restore: PageRestore,
    onOpenPage: (Page) -> Unit,
    now: Instant,
    viewport: Dp,
    header: @Composable () -> Unit,
) {
    val description = state.store?.description?.takeIf { it.isNotBlank() }
    val session = sessionSummary(entry, state)
    val rows = remember(state.store, state.tagNames, entry.hostApp) {
        gameDetailRows(state.store, state.tagNames) + detailRows(
            "HDR" to "Supported by app".takeIf { entry.hostApp?.hdr == true },
        )
    }
    val tabs = buildList {
        if (description != null || session != null || rows.isNotEmpty()) add(GameTab.INFO)
        if (state.lastLaunch != null || entry.steam?.hasActivity == true) add(GameTab.ACTIVITY)
        if (state.sections.isNotEmpty()) add(GameTab.RELATED)
    }
    var choice by rememberSaveable { mutableStateOf<GameTab?>(null) }
    val selected = choice?.takeIf { it in tabs } ?: tabs.firstOrNull()
    val tabFocus = remember { FocusRequester() }
    val cards = remember { FocusRequester() }
    var inTabs by remember { mutableStateOf(false) }
    var inCards by remember { mutableStateOf(false) }
    val scroll = rememberScrollState()
    val lowEffects = LocalLowEffects.current

    BackHandler(enabled = inTabs && !state.showProperties && !state.waking) {
        if (inCards) tabFocus.requestFocusIfAttached() else playFocus.requestFocusIfAttached()
    }
    LaunchedEffect(inTabs, scroll.maxValue) {
        if (scroll.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val target = if (inTabs) scroll.maxValue else 0
        if (lowEffects) scroll.scrollTo(target) else scroll.animateScrollTo(target, tween(FOCUS_MS, easing = SteamFocusEasing))
    }
    LaunchedEffect(Unit) {
        if (restore.pending) {
            repeat(20) {
                withFrameNanos {}
                if (restore.focus.requestFocusIfAttached()) {
                    restore.target = null
                    return@LaunchedEffect
                }
            }
            restore.target = null
            playFocus.requestFocusIfAttached()
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(scroll, enabled = false)) {
        Column(
            Modifier.onPreviewKeyEvent {
                it.key == Key.DirectionDown && it.type == KeyEventType.KeyDown &&
                    (selected == null || tabFocus.requestFocusIfAttached())
            },
        ) {
            header()
        }
        if (selected == null) return@Column
        val related = selected == GameTab.RELATED
        Column(
            Modifier.fillMaxWidth()
                .then(if (related) Modifier.height(viewport) else Modifier)
                .onFocusChanged { inTabs = it.hasFocus }
                .focusGroup()
                .padding(top = if (related) SECTION_LANDING else 12.dp, bottom = 12.dp),
        ) {
            GameTabStrip(tabs, selected, state.sections.sumOf { it.entries.size }, tabFocus, playFocus, cards) { choice = it }
            when (selected) {
                GameTab.INFO -> if (description == null && session == null) {
                    DetailsColumn(rows, Modifier.padding(horizontal = PAGE_EDGE, vertical = 16.dp))
                } else {
                    SummaryAndDetails(description ?: session, "Moonlight session".takeIf { description == null }, rows)
                }
                GameTab.ACTIVITY -> GameActivity(entry, state, now)
                GameTab.RELATED -> Column(
                    Modifier.focusRequester(cards).onFocusChanged { inCards = it.hasFocus }.focusGroup(),
                ) {
                    val width = if (state.sections.size > 1) 110.dp else LIBRARY_CAPSULE_WIDTH
                    state.sections.forEachIndexed { index, section ->
                        key(section.key) {
                            val row = section.toPageRow(state.hostId, imageLoader, onOpenPage, width)
                            Column(Modifier.weight(1f, fill = false)) {
                                SectionHeader(section.title, Modifier.padding(top = 12.dp).testTag(pageSectionTag(section.key)))
                                SectionRow(row, restore, upTarget = tabFocus.takeIf { index == 0 })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameTabStrip(
    tabs: List<GameTab>,
    selected: GameTab,
    relatedCount: Int,
    tabFocus: FocusRequester,
    playFocus: FocusRequester,
    cards: FocusRequester,
    select: (GameTab) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(TAB_PILL_GAP, Alignment.CenterHorizontally),
    ) {
        tabs.forEach { tab ->
            key(tab) {
                val related = tab == GameTab.RELATED
                TabPill(
                    label = tab.label,
                    selected = selected == tab,
                    count = if (related) relatedCount else 0,
                    onFocused = { select(tab) },
                    modifier = Modifier
                        .testTag("game-tab-${tab.name}")
                        .pageMenuEdge(tab == tabs.first())
                        .then(if (tab == selected) Modifier.focusRequester(tabFocus) else Modifier)
                        .focusProperties {
                            up = playFocus
                            down = if (related) cards else FocusRequester.Cancel
                            if (tab == tabs.first()) left = FocusRequester.Cancel
                            if (tab == tabs.last()) right = FocusRequester.Cancel
                        }
                        .onPreviewKeyEvent {
                            related && it.type == KeyEventType.KeyDown &&
                                (it.key == Key.DirectionCenter || it.key == Key.Enter) && cards.requestFocusIfAttached()
                        }
                        .footerHints(if (related) FooterHint.ok("Browse") else FooterHint.hidden(FooterButton.Ok)),
                )
            }
        }
    }
}

@Composable
private fun GameActivity(entry: GameEntry, state: GameUiState, now: Instant) {
    val zone = ZoneId.systemDefault()
    Row(Modifier.fillMaxWidth().padding(top = 18.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        val steam = entry.steam
        if (steam?.hasActivity == true) {
            Column(Modifier.weight(1f)) {
                SectionHeader("Steam")
                Row(Modifier.padding(start = PAGE_EDGE, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                    InfoItem("Last played", lastPlayedStat(steam, now, zone))
                    InfoItem("Last two weeks", formatPlayTime(steam.playtime2WeeksMin))
                    InfoItem("Total play time", formatPlayTime(steam.playtimeForeverMin))
                }
            }
        }
        state.lastLaunch?.let { launch ->
            Column(Modifier.weight(1f)) {
                SectionHeader("Launches")
                Row(Modifier.padding(start = PAGE_EDGE, top = 12.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
                    InfoItem("Last launch", formatStatDate(launch.lastLaunchedAt, now, zone))
                    InfoItem("On this TV", launch.launchCount.toString())
                }
            }
        }
    }
}

private fun GameSection.toPageRow(hostId: String?, imageLoader: ImageLoader, onOpenPage: (Page) -> Unit, width: Dp) = PageRow(
    key = key,
    title = title,
    items = entries,
    itemKey = { it.key },
    tile = { game, modifier, onClick ->
        GameCard(game, width, hostId, imageLoader, onClick = onClick, onFocused = {}, modifier = modifier)
    },
    onOpen = { onOpenPage(Page.Game(it.key)) },
)
