package com.garulf.overwatch.next.profile

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.theme.NextIcon
import com.garulf.overwatch.next.theme.NextMotion
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.ui.nextFocusRing
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ui.ADD_TAG
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.profile.ui.activeRoomsTag
import com.garulf.overwatch.profile.ui.personDescription
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.theme.OverwatchColors

internal val PERSON_CORNER = 14.dp
private const val ZOOM = 1.08f
private val BADGE = 24.dp
private val BADGE_INSET = 8.dp
private val LABEL_HEIGHT = 72.dp

@Composable
internal fun PersonCard(
    profile: Profile,
    size: Dp,
    locked: Boolean,
    signedIn: Boolean,
    rooms: List<String>,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val description = personDescription(signedIn, rooms)
    LabelledCard(
        title = profile.name,
        note = { focused -> if (focused && rooms.isNotEmpty()) "Active on ${rooms.joinToString(", ")}" else "Signed in".takeIf { signedIn } },
        size = size,
        onClick = onClick,
        onFocused = onFocused,
        modifier = modifier.semantics { description?.let { stateDescription = it } },
    ) {
        AvatarTile(profile, size, shape = RoundedCornerShape(PERSON_CORNER))
        if (rooms.isNotEmpty()) {
            Badge(NextGlyph.TV_SHOWS, null, OverwatchColors.PersonaOnline, OverwatchColors.Deep, Modifier.align(Alignment.TopEnd).testTag(activeRoomsTag(profile.id)))
        }
        if (locked) {
            val tokens = LocalNextTokens.current
            Badge(NextGlyph.LOCK, "PIN", tokens.room, tokens.screen, Modifier.align(Alignment.BottomEnd))
        }
    }
}

@Composable
internal fun AddCard(size: Dp, onClick: () -> Unit) {
    val tokens = LocalNextTokens.current
    LabelledCard("Add a person", { null }, size, onClick, onFocused = {}, Modifier.testTag(ADD_TAG)) {
        Box(Modifier.matchParentSize().background(tokens.seat, RoundedCornerShape(PERSON_CORNER)), contentAlignment = Alignment.Center) {
            NextIcon(NextGlyph.PLUS, tokens.dim, size = 32.dp)
        }
    }
}

@Composable
private fun LabelledCard(
    title: String,
    note: (focused: Boolean) -> String?,
    size: Dp,
    onClick: () -> Unit,
    onFocused: () -> Unit,
    modifier: Modifier,
    picture: @Composable BoxScope.() -> Unit,
) {
    val tokens = LocalNextTokens.current
    val lowEffects = LocalLowEffects.current
    var focused by remember { mutableStateOf(false) }
    val zoom by animateFloatAsState(if (focused && !lowEffects) ZOOM else 1f, NextMotion.focus(lowEffects), label = "personZoom")
    Column(
        modifier
            .width(size)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onFocused()
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
    ) {
        Box(
            Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = zoom
                    scaleY = zoom
                }
                .nextFocusRing(focused, PERSON_CORNER),
            content = picture,
        )
        Column(Modifier.fillMaxWidth().height(LABEL_HEIGHT).padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Label(title, NextType.item.copy(color = if (focused) tokens.screen else tokens.dim), maxLines = 1)
            note(focused)?.let { Label(it, NextType.meta.copy(color = tokens.dim), maxLines = 2) }
        }
    }
}

@Composable
private fun Label(text: String, style: TextStyle, maxLines: Int) {
    BasicText(text, style = style.copy(textAlign = TextAlign.Center), maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Badge(glyph: NextGlyph, description: String?, fill: Color, ink: Color, modifier: Modifier) {
    Box(modifier.padding(BADGE_INSET).size(BADGE).background(fill, CircleShape), contentAlignment = Alignment.Center) {
        NextIcon(glyph, ink, size = 13.dp, description = description)
    }
}
