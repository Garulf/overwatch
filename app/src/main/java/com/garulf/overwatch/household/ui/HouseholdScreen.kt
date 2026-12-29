package com.garulf.overwatch.household.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import java.util.Locale
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.ui.ART_CORNER
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.consumeLeft
import com.garulf.overwatch.ui.focusFlash
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.isFirstColumn
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.color

private const val FOCUS_ATTEMPTS = 20
private const val COLUMNS = 2
private val SCREEN_EDGE = 27.dp
private val CARD_DESIGN_WIDTH = 443.dp
private val CARD_HEIGHT = 118.dp
private val AVATAR_SIZE = 94.dp
private val STATUS_BAR_WIDTH = 2.25.dp
private val ART_WIDTH = 160.dp
private val ART_HEIGHT = 90.dp
private val CARD_COLOR = Color(0xFF21303E)
private val TAG_COLOR = Color(0xFF34475A)
private val TAG_TEXT = Color(0xFFCFE0EE)
private val FocusFlash = Color.White.copy(alpha = 0.25f)
private val FocusFill = Color.White.copy(alpha = 0.15f)

internal fun presenceColor(presence: HouseholdPresence): Color = when (presence) {
    HouseholdPresence.LIVE -> OverwatchColors.Green
    HouseholdPresence.ONLINE -> OverwatchColors.PersonaOnline
    HouseholdPresence.OFFLINE -> OverwatchColors.PersonaOffline
}

internal fun presenceTextColor(presence: HouseholdPresence): Color = when (presence) {
    HouseholdPresence.OFFLINE -> OverwatchColors.MenuIcon
    else -> presenceColor(presence)
}

internal fun presenceNameColor(presence: HouseholdPresence): Color = when (presence) {
    HouseholdPresence.LIVE -> OverwatchColors.PersonaInGameName
    HouseholdPresence.ONLINE -> OverwatchColors.PersonaOnlineName
    HouseholdPresence.OFFLINE -> OverwatchColors.MenuIdle
}

private class FocusMemory {
    var key: String? = null
}

fun householdCardTag(id: ProfileId) = "household-card-${id.value}"

internal fun householdStatusTag(id: ProfileId) = "household-status-${id.value}"

@Composable
fun HouseholdScreen(
    viewModel: HouseholdViewModel,
    imageLoader: ImageLoader,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    onPickProfile: (ProfileId) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Header()
        HouseholdGrid(
            state = state,
            overlayOpen = overlayOpen,
            onOpenMenu = onOpenMenu,
            spacing = HouseholdSpacing(PaddingValues(start = SCREEN_EDGE, end = SCREEN_EDGE, top = 8.dp, bottom = 32.dp), 8.5.dp, 10.dp),
            message = {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    Text(it, color = OverwatchColors.Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 24.dp))
                }
            },
            note = { Text(text = it, color = OverwatchColors.MenuIdle, fontSize = 10.sp) },
        ) { row, onFocused, modifier ->
            HouseholdCard(row, imageLoader, onClick = { onPickProfile(row.profile.id) }, onFocused, modifier)
        }
    }
}

internal class HouseholdSpacing(val padding: PaddingValues, val between: Dp, val rows: Dp)

/** The people of the house two to a row, and where focus goes among them. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun HouseholdGrid(
    state: HouseholdUi,
    overlayOpen: Boolean,
    onOpenMenu: () -> Unit,
    spacing: HouseholdSpacing,
    message: @Composable (String) -> Unit,
    note: @Composable (String) -> Unit,
    modifier: Modifier = Modifier,
    card: @Composable (row: HouseholdRow, onFocused: () -> Unit, modifier: Modifier) -> Unit,
) {
    val rows = state.rows.orEmpty()
    val focusMemory = remember { FocusMemory() }
    var restoreKey by remember { mutableStateOf<String?>(null) }
    val restoreFocus = remember { FocusRequester() }
    val emptyFocus = remember { FocusRequester() }
    val overlayOpenNow by rememberUpdatedState(overlayOpen)
    var screenHasFocus by remember { mutableStateOf(false) }
    val target = remember(rows, restoreKey) { rows.firstOrNull { it.key == restoreKey }?.key ?: rows.firstOrNull()?.key }
    val hasTarget = target != null
    var userMoved by remember(hasTarget) { mutableStateOf(false) }

    LaunchedEffect(overlayOpen) {
        if (overlayOpen) restoreKey = focusMemory.key
    }

    LaunchedEffect(hasTarget) {
        val requester = if (hasTarget) restoreFocus else emptyFocus
        repeat(FOCUS_ATTEMPTS) {
            withFrameNanos {}
            if (overlayOpenNow || userMoved || (!hasTarget && screenHasFocus)) return@LaunchedEffect
            if (requester.requestFocusIfAttached()) return@LaunchedEffect
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown) userMoved = true; false }
            .onFocusChanged { screenHasFocus = it.hasFocus }
            .focusRestorer { if (hasTarget) restoreFocus else emptyFocus }
            .focusGroup(),
    ) {
        if (rows.isEmpty()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .focusRequester(emptyFocus)
                    .footerHints(FooterHint.hidden(FooterButton.Ok))
                    .onPreviewKeyEvent { consumeLeft(it, onOpenMenu) }
                    .focusable(),
            ) { message(if (state.rows == null) "Loading household…" else HOUSEHOLD_ALONE) }
            return@Box
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(COLUMNS),
            contentPadding = spacing.padding,
            horizontalArrangement = Arrangement.spacedBy(spacing.between),
            verticalArrangement = Arrangement.spacedBy(spacing.rows),
            modifier = Modifier.fillMaxWidth(),
        ) {
            itemsIndexed(rows, key = { _, row -> row.key }, contentType = { _, _ -> "household" }) { index, row ->
                card(
                    row,
                    { focusMemory.key = row.key },
                    Modifier
                        .then(if (row.key == target) Modifier.focusRequester(restoreFocus) else Modifier)
                        .onPreviewKeyEvent { consumeLeft(it, onOpenMenu.takeIf { isFirstColumn(index, COLUMNS) }) },
                )
            }
            item(key = "household:notes", span = { GridItemSpan(maxLineSpan) }, contentType = "notes") {
                Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    note(HOUSEHOLD_NOTE)
                    if (state.partial) note(HOUSEHOLD_PARTIAL)
                    if (state.alone) note(HOUSEHOLD_ALONE)
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Column(Modifier.padding(start = SCREEN_EDGE, end = SCREEN_EDGE, top = 24.dp, bottom = 8.dp)) {
        Text(text = HOUSEHOLD_TITLE, color = OverwatchColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(text = HOUSEHOLD_SUBTITLE, color = OverwatchColors.MenuIdle, fontSize = 12.sp)
    }
}

@Composable
private fun HouseholdCard(
    row: HouseholdRow,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val accent = row.profile.accent.color
    val action = if (row.you) {
        Modifier.footerHints(FooterHint.hidden(FooterButton.Ok)).semantics(mergeDescendants = true) {}.focusable()
    } else {
        Modifier.footerHints(FooterHint.ok("Switch person"))
            .clickable(interactionSource = null, indication = null, onClick = onClick)
    }
    Row(
        modifier
            .testTag(householdCardTag(row.profile.id))
            .width(CARD_DESIGN_WIDTH)
            .height(CARD_HEIGHT)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .background(CARD_COLOR, RoundedCornerShape(ART_CORNER))
            .focusFlash(focused, flash = FocusFlash, settle = FocusFill)
            .then(action)
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StatusAvatar(row)
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            NameRow(row)
            Status(row)
            Text(text = row.line, color = OverwatchColors.Text, fontSize = 11.sp, lineHeight = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            row.sub?.let { Text(text = it.uppercase(Locale.ROOT), color = OverwatchColors.MenuIdle, fontSize = 10.sp, maxLines = 1) }
        }
        row.art?.let { Art(row, imageLoader, accent) }
    }
}

@Composable
private fun StatusAvatar(row: HouseholdRow) {
    Box(Modifier.size(AVATAR_SIZE)) {
        AvatarTile(row.profile, AVATAR_SIZE, shape = RectangleShape)
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .width(STATUS_BAR_WIDTH)
                .fillMaxHeight()
                .background(presenceColor(row.presence))
                .testTag(householdStatusTag(row.profile.id)),
        )
    }
}

@Composable
private fun NameRow(row: HouseholdRow) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = row.profile.name,
            color = presenceNameColor(row.presence),
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        row.tag?.let {
            Text(
                text = it.uppercase(Locale.ROOT),
                color = TAG_TEXT,
                fontSize = 7.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .padding(start = 6.dp)
                    .background(TAG_COLOR, RoundedCornerShape(ART_CORNER))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
private fun Status(row: HouseholdRow) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = row.status.uppercase(Locale.ROOT),
            color = presenceTextColor(row.presence),
            fontSize = 8.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun Art(row: HouseholdRow, imageLoader: ImageLoader, accent: Color) {
    Box(Modifier.size(ART_WIDTH, ART_HEIGHT).background(OverwatchColors.Deep)) {
        AsyncImage(
            model = row.art,
            contentDescription = null,
            imageLoader = imageLoader,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
        row.progress?.let {
            CompositionLocalProvider(LocalAccent provides accent) {
                ProgressBar(it, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}
