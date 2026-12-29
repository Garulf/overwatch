package com.garulf.overwatch.next.household

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.compose.AsyncImage
import com.garulf.overwatch.home.ImageBackdrop
import com.garulf.overwatch.household.ui.HouseholdGrid
import com.garulf.overwatch.household.ui.HouseholdPresence
import com.garulf.overwatch.household.ui.HouseholdRow
import com.garulf.overwatch.household.ui.HouseholdSpacing
import com.garulf.overwatch.household.ui.HouseholdViewModel
import com.garulf.overwatch.household.ui.householdCardTag
import com.garulf.overwatch.household.ui.householdStatusTag
import com.garulf.overwatch.household.ui.presenceColor
import com.garulf.overwatch.next.section.RailPage
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.theme.CARD_GAP
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.accent
import com.garulf.overwatch.next.ui.nextFocusRing
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.ui.ProgressBar
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.color

private val CARD_HEIGHT = 118.dp
private val CARD_CORNER = 14.dp
private val AVATAR = 64.dp
private val PRESENCE_DOT = 16.dp
private val SPACING = HouseholdSpacing(PaddingValues(top = 14.dp, bottom = 32.dp), between = CARD_GAP, rows = 16.dp)

@Composable
internal fun NextHouseholdScreen(
    viewModel: HouseholdViewModel,
    imageLoader: ImageLoader,
    shell: SectionShell,
    onPickProfile: (ProfileId) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val rows = state.rows
    var focusedKey by remember { mutableStateOf<String?>(null) }
    RailPage(MenuItem.HOUSEHOLD, shell, art = { rows?.firstOrNull { it.key == focusedKey }?.art?.let(::ImageBackdrop) }) {
        HouseholdGrid(
            state = state,
            overlayOpen = focusElsewhere,
            onOpenMenu = openRail,
            spacing = SPACING,
            message = {
                BasicText(it, style = NextType.item.copy(color = LocalNextTokens.current.dim), modifier = Modifier.padding(top = 14.dp))
            },
            note = { BasicText(it, style = NextType.meta.copy(color = LocalNextTokens.current.dim)) },
            modifier = modifier,
        ) { row, onFocused, cardModifier ->
            PersonCard(
                row = row,
                imageLoader = imageLoader,
                onClick = { onPickProfile(row.profile.id) },
                onFocused = {
                    focusedKey = row.key
                    onFocused()
                },
                modifier = cardModifier,
            )
        }
    }
}

@Composable
private fun PersonCard(row: HouseholdRow, imageLoader: ImageLoader, onClick: () -> Unit, onFocused: () -> Unit, modifier: Modifier) {
    val tokens = LocalNextTokens.current
    var focused by remember { mutableStateOf(false) }
    val press = if (row.you) Modifier.semantics(mergeDescendants = true) {}.focusable()
    else Modifier.clickable(interactionSource = null, indication = null, onClick = onClick)
    Row(
        modifier
            .testTag(householdCardTag(row.profile.id))
            .fillMaxWidth()
            .height(CARD_HEIGHT)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .nextFocusRing(focused, CARD_CORNER)
            .background(tokens.seat, RoundedCornerShape(CARD_CORNER))
            .then(press)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Portrait(row)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    row.profile.name,
                    style = NextType.row.copy(color = tokens.screen),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                row.tag?.let { BasicText(it, style = NextType.meta.copy(color = tokens.dim), maxLines = 1) }
            }
            if (row.line.isNotEmpty()) {
                BasicText(row.line, style = NextType.body.copy(color = tokens.screen), maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            listOfNotNull(row.status, row.sub).forEach {
                BasicText(it, style = NextType.meta.copy(color = tokens.dim), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (row.art != null) Watching(row, imageLoader)
    }
}

@Composable
private fun Portrait(row: HouseholdRow) {
    val seat = LocalNextTokens.current.seat
    Box(Modifier.size(AVATAR)) {
        AvatarTile(row.profile, AVATAR, shape = CircleShape)
        if (row.presence == HouseholdPresence.OFFLINE) return@Box
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .testTag(householdStatusTag(row.profile.id))
                .size(PRESENCE_DOT)
                .background(presenceColor(row.presence), CircleShape)
                .border(3.dp, seat, CircleShape),
        )
    }
}

@Composable
private fun Watching(row: HouseholdRow, imageLoader: ImageLoader) {
    Box(Modifier.size(width = 128.dp, height = 72.dp).clip(RoundedCornerShape(9.dp)).background(LocalNextTokens.current.line)) {
        AsyncImage(row.art, contentDescription = null, imageLoader, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        row.progress?.let {
            CompositionLocalProvider(LocalAccent provides LocalNextTokens.current.accent(row.profile.accent.color)) { ProgressBar(it, Modifier.align(Alignment.BottomStart)) }
        }
    }
}
