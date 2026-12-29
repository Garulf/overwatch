package com.garulf.overwatch.next.profile

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.rememberMinuteTick
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.next.theme.SAFE_X
import com.garulf.overwatch.next.theme.accent
import com.garulf.overwatch.next.ui.NextClock
import com.garulf.overwatch.next.ui.NextMark
import com.garulf.overwatch.next.ui.NextPill
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.profile.ui.GUEST_TAG
import com.garulf.overwatch.profile.ui.PickerState
import com.garulf.overwatch.profile.ui.PinPad
import com.garulf.overwatch.profile.ui.SWITCHING_PROFILES
import com.garulf.overwatch.profile.ui.initialFocusId
import com.garulf.overwatch.profile.ui.profileTag
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.color

private val BAR_TOP = 24.dp
private val BAR_HEIGHT = 48.dp
private val CAPTION_HEIGHT = 24.dp
private val SLOT_MAX = 168.dp
private val CARD_MAX = 125.dp
private const val CARD_SHARE = 0.8f
private val PORTRAIT = 80.dp

internal const val PORTRAIT_TAG = "profile-portrait"

internal class PickerPeople(
    val profiles: List<Profile>,
    val active: ProfileId?,
    val rooms: Map<ProfileId, List<String>>,
    val canAdd: Boolean,
    val needsPin: (Profile) -> Boolean,
) {
    val addShown get() = canAdd && profiles.size < MAX_PROFILES
}

internal class PickerActions(
    val pick: (ProfileId) -> Unit,
    val add: () -> Unit,
    val guest: (() -> Unit)?,
    val digit: (Int) -> Unit,
    val delete: () -> Unit,
)

/** "Who's watching?" as a room of its own, lit by the accent of the person in focus. */
@Composable
internal fun NextProfilePicker(state: PickerState, people: PickerPeople, actions: PickerActions, stage: @Composable () -> Unit) {
    val initial = initialFocusId(state, people.profiles, people.active)
    var lit by remember { mutableStateOf<ProfileId?>(null) }
    val chosen = chosenPerson(state, people.profiles)
    val lamp = chosen ?: people.profiles.firstOrNull { it.id == (lit ?: initial) }
    val accent = lamp?.let { LocalNextTokens.current.accent(it.accent.color) } ?: LocalAccent.current
    CompositionLocalProvider(LocalAccent provides accent) {
        NextScreen {
            Box(Modifier.fillMaxSize().focusProperties { onExit = { cancelFocusChange() } }.focusGroup()) {
                stage()
                Header()
                if (chosen != null) Chosen(chosen, state as? PickerState.EnteringPin, actions)
                else Choices(state, people, actions, initial) { lit = it }
            }
        }
    }
}

private fun chosenPerson(state: PickerState, profiles: List<Profile>): Profile? = when (state) {
    is PickerState.EnteringPin -> state.profile
    is PickerState.Switching -> profiles.firstOrNull { it.id == state.target }
    else -> null
}

@Composable
private fun Header() {
    Row(
        Modifier.padding(horizontal = SAFE_X).offset(y = BAR_TOP).fillMaxWidth().height(BAR_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NextMark()
        BasicText(
            "Overwatch",
            style = NextType.wordmark.copy(color = LocalNextTokens.current.screen),
            modifier = Modifier.padding(start = 12.dp).weight(1f),
        )
        NextClock(rememberMinuteTick().value)
    }
}

@Composable
private fun BoxScope.Choices(
    state: PickerState,
    people: PickerPeople,
    actions: PickerActions,
    initial: ProfileId?,
    onFocused: (ProfileId) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(initial) {
        if (initial == null) return@LaunchedEffect
        withFrameNanos {}
        first.requestFocusIfAttached()
    }
    val tokens = LocalNextTokens.current
    Column(Modifier.align(Alignment.Center).fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        BasicText("Who's watching?", style = NextType.title.copy(color = tokens.screen))
        Caption(caption(state).orEmpty())
        People(people, actions, { if (it == initial) Modifier.focusRequester(first) else Modifier }, onFocused)
        if (state is PickerState.Choosing && actions.guest != null) {
            NextPill("Guest", actions.guest, Modifier.testTag(GUEST_TAG))
        }
    }
}

private fun caption(state: PickerState): String? = when (state) {
    is PickerState.Choosing -> state.message
    PickerState.StartingGuest -> "Starting Guest…"
    is PickerState.Switching -> SWITCHING_PROFILES
    else -> null
}

@Composable
private fun Caption(text: String) {
    BasicText(
        text,
        style = NextType.body.copy(color = LocalNextTokens.current.dim, textAlign = TextAlign.Center),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(top = 6.dp).height(CAPTION_HEIGHT),
    )
}

@Composable
private fun People(people: PickerPeople, actions: PickerActions, focus: (ProfileId) -> Modifier, onFocused: (ProfileId) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = SAFE_X), contentAlignment = Alignment.TopCenter) {
        val count = people.profiles.size + if (people.addShown) 1 else 0
        val slot = minOf(SLOT_MAX, maxWidth / count.coerceAtLeast(1))
        val card = minOf(CARD_MAX, slot * CARD_SHARE)
        Row(
            Modifier.padding(top = 20.dp).focusRestorer().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(slot - card),
        ) {
            people.profiles.forEach { profile ->
                key(profile.id.value) {
                    PersonCard(
                        profile = profile,
                        size = card,
                        locked = people.needsPin(profile),
                        signedIn = profile.id == people.active,
                        rooms = people.rooms[profile.id].orEmpty(),
                        onClick = { actions.pick(profile.id) },
                        onFocused = { onFocused(profile.id) },
                        modifier = focus(profile.id).testTag(profileTag(profile.id)),
                    )
                }
            }
            if (people.addShown) AddCard(card, actions.add)
        }
    }
}

/** The person being let in, with the keypad while their PIN is wanted. */
@Composable
private fun BoxScope.Chosen(person: Profile, entering: PickerState.EnteringPin?, actions: PickerActions) {
    val portrait = remember { FocusRequester() }
    LaunchedEffect(entering == null) { if (entering == null) portrait.requestFocusIfAttached() }
    Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
        AvatarTile(
            person,
            PORTRAIT,
            Modifier
                .testTag(PORTRAIT_TAG)
                .focusRequester(portrait)
                .focusProperties { canFocus = entering == null }
                .focusable(),
            RoundedCornerShape(PERSON_CORNER),
        )
        Spacer(Modifier.size(14.dp))
        if (entering == null) {
            BasicText(person.name, style = NextType.row.copy(color = LocalNextTokens.current.screen), maxLines = 1)
            Caption(SWITCHING_PROFILES)
        } else {
            PinPad(
                title = "Enter ${person.name}'s PIN",
                filled = entering.digits,
                message = entering.message,
                enabled = !entering.busy,
                onDigit = actions.digit,
                onDelete = actions.delete,
            )
        }
    }
}
