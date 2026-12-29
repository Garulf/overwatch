package com.garulf.overwatch.profile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.next.profile.NextProfilePicker
import com.garulf.overwatch.next.profile.PickerActions
import com.garulf.overwatch.next.profile.PickerPeople
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.PillButton
import com.garulf.overwatch.ui.RectShadow
import com.garulf.overwatch.ui.footer.Footer
import com.garulf.overwatch.ui.footer.FooterButton
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterLevel
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.ProvideFooterHost
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.rectShadow
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private val backdrop = Brush.verticalGradient(listOf(Color(0xFF0E141B), Color(0xFF06090D)))
private val AVATAR_SIZE = 75.dp
private val BORDER = 1.5.dp
private val ADD_SIZE = 45.dp
private val TILE_GAP = 15.dp
private val NAME_GAP = 4.5.dp
private val LIFT = 4.5.dp
private const val LIFT_MS = 240
private val CssEaseInOut = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)
private val TileBorder = OverwatchColors.MenuRaised
private val TileFill = Color(0xFF1C1C21)
private val TileShadow = RectShadow(Color.Black.copy(alpha = 0.5f), blurRadius = 9.dp, spread = 2.25.dp, offset = DpOffset(0.dp, 3.dp))
private val TITLE_TOP = 159.dp
private val TITLE_TOP_WITH_PAD = 80.dp

internal const val ADD_TAG = "profile:add"
internal fun profileTag(id: ProfileId) = "profile:${id.value}"
internal const val GUEST_TAG = "profile:guest"
internal fun profileNameTag(id: ProfileId) = "profile-name:${id.value}"
internal fun activeRoomsTag(id: ProfileId) = "profile-active:${id.value}"

@Composable
fun ProfilePicker(
    state: PickerState,
    profiles: List<Profile>,
    active: ProfileId?,
    onPick: (ProfileId) -> Unit,
    onAdd: () -> Unit,
    onDigit: (Int) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
    canAdd: Boolean = true,
    needsPin: (Profile) -> Boolean = { it.hasPin },
    activeRooms: Map<ProfileId, List<String>> = emptyMap(),
    onGuest: (() -> Unit)? = null,
    nextStage: @Composable () -> Unit = {},
) {
    BackHandler(enabled = state !is PickerState.Hidden) { onBack() }
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextProfilePicker(
            state,
            PickerPeople(profiles, active, activeRooms, canAdd, needsPin),
            PickerActions(onPick, onAdd, onGuest, onDigit, onDelete),
            nextStage,
        )
        return
    }
    var focusedId by remember { mutableStateOf<ProfileId?>(null) }
    val focusedRooms = activeRooms[focusedId].orEmpty()
    val entering = state as? PickerState.EnteringPin
    val initial = initialFocusId(state, profiles, active)
    val focusTargets = remember { mutableMapOf<ProfileId, FocusRequester>() }
    LaunchedEffect(entering == null, initial) {
        if (entering != null || initial == null) return@LaunchedEffect
        withFrameNanos {}
        focusTargets[initial]?.requestFocusIfAttached()
    }
    ProvideFooterHost {
        FooterScreenHints(pickerFooterHints(state), FooterLevel.Modal)
        Box(
            Modifier
                .fillMaxSize()
                .background(backdrop)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            Column(
                Modifier.fillMaxWidth().padding(top = if (entering == null) TITLE_TOP else TITLE_TOP_WITH_PAD),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Who's watching?",
                    color = Color.White,
                    fontSize = 21.sp,
                    lineHeight = 25.5.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(6.dp))
                val hint = when (state) {
                    PickerState.StartingGuest -> "Starting Guest…"
                    is PickerState.Switching -> "Switching profiles…"
                    is PickerState.Choosing -> state.message
                    else -> null
                }
                val current = profiles.firstOrNull { it.id == active }
                Text(
                    buildAnnotatedString {
                        when {
                            hint != null -> append(hint)
                            state is PickerState.Choosing && focusedRooms.isNotEmpty() -> {
                                append("Active on ")
                                val names = focusedRooms.joinToString(", ")
                                val label = if (names.length <= 64 || focusedRooms.size == 1) names
                                    else focusedRooms.first() + " +" + (focusedRooms.size - 1)
                                withStyle(SpanStyle(color = Color.White)) { append(label) }
                            }
                            current != null -> {
                                append("Signed in as ")
                                withStyle(SpanStyle(color = Color.White)) { append(current.name) }
                            }
                            canAdd -> append("Select a profile or add someone new")
                            else -> append("Select a profile")
                        }
                    },
                    color = OverwatchColors.MenuIdle,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(TILE_GAP))
                Row(horizontalArrangement = Arrangement.spacedBy(TILE_GAP), verticalAlignment = Alignment.Top) {
                    profiles.forEach { profile ->
                        androidx.compose.runtime.key(profileTag(profile.id)) {
                            val requester = remember { FocusRequester() }
                            focusTargets[profile.id] = requester
                            ProfileTile(
                                profile = profile,
                                locked = needsPin(profile),
                                signedIn = profile.id == active,
                                rooms = activeRooms[profile.id].orEmpty(),
                                onFocus = { focused ->
                                    if (focused) focusedId = profile.id else if (focusedId == profile.id) focusedId = null
                                },
                                selectable = entering == null,
                                requester = requester,
                            ) { onPick(profile.id) }
                        }
                    }
                    if (canAdd && profiles.size < MAX_PROFILES) {
                        androidx.compose.runtime.key(ADD_TAG) { AddTile(selectable = entering == null, onAdd) }
                    }
                }
                if (state is PickerState.Choosing && onGuest != null) {
                    Spacer(Modifier.height(18.dp))
                    PillButton("Guest", onClick = onGuest, modifier = Modifier.testTag(GUEST_TAG))
                }
                if (entering != null) {
                    Spacer(Modifier.height(16.dp))
                    PinPad(
                        title = "Enter ${entering.profile.name}'s PIN",
                        filled = entering.digits,
                        message = entering.message,
                        enabled = !entering.busy,
                        onDigit = onDigit,
                        onDelete = onDelete,
                    )
                }
            }
            Footer(Modifier.align(Alignment.BottomCenter))
        }
    }
}

internal fun initialFocusId(state: PickerState, profiles: List<Profile>, active: ProfileId?): ProfileId? {
    val wanted = (state as? PickerState.Choosing)?.focus ?: active
    return profiles.firstOrNull { it.id == wanted }?.id ?: profiles.firstOrNull()?.id
}

internal fun pickerFooterHints(state: PickerState): List<FooterHint> = listOfNotNull(
    FooterHint.ok("Enter").takeIf { state is PickerState.EnteringPin },
    FooterHint.hidden(FooterButton.Back).takeUnless { backWorks(state) },
)

/** Mirrors [PickerViewModel.back]: the PIN pad always returns to choosing unless the PIN is being checked. */
private fun backWorks(state: PickerState) = when (state) {
    is PickerState.Choosing -> state.dismissible
    is PickerState.EnteringPin -> !state.busy
    else -> false
}

internal fun personDescription(signedIn: Boolean, rooms: List<String>): String? = listOfNotNull(
    "Signed in".takeIf { signedIn },
    rooms.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "Active on "),
).joinToString(". ").ifEmpty { null }

@Composable
private fun ProfileTile(
    profile: Profile,
    locked: Boolean,
    signedIn: Boolean,
    rooms: List<String>,
    onFocus: (Boolean) -> Unit,
    selectable: Boolean,
    requester: FocusRequester,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    val lift = focusProgress(focused)
    Column(
        modifier = Modifier
            .width(AVATAR_SIZE)
            .testTag(profileTag(profile.id))
            .semantics {
                personDescription(signedIn, rooms)?.let { stateDescription = it }
            }
            .focusProperties { canFocus = selectable }
            .focusRequester(requester)
            .onFocusChanged {
                focused = it.isFocused
                onFocus(focused)
            }
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .liftedTile(lift)
                .rectShadow(TileShadow)
                .size(AVATAR_SIZE)
                .background(TileFill)
                .tileBorder(lift, TileBorder),
            contentAlignment = Alignment.Center,
        ) {
            AvatarTile(profile, AVATAR_SIZE - BORDER * 2, shape = RectangleShape)
            if (rooms.isNotEmpty()) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(4.dp).size(19.dp)
                        .background(OverwatchColors.PersonaOnline, CircleShape)
                        .testTag(activeRoomsTag(profile.id)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(tvIcon, contentDescription = null, modifier = Modifier.size(13.dp))
                }
            }
            if (locked) LockBadge(Modifier.align(Alignment.BottomEnd).padding(4.dp))
        }
        Spacer(Modifier.height(NAME_GAP))
        Text(
            profile.name,
            color = if (focused) Color.White else OverwatchColors.MenuIdle,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(profileNameTag(profile.id)),
        )
    }
}

@Composable
private fun focusProgress(focused: Boolean): State<Float> =
    animateFloatAsState(if (focused) 1f else 0f, tween(LIFT_MS, easing = CssEaseInOut), label = "tileLift")

private fun Modifier.liftedTile(progress: State<Float>): Modifier =
    graphicsLayer { translationY = -LIFT.toPx() * progress.value }

private fun Modifier.tileBorder(progress: State<Float>, idle: Color): Modifier = drawWithContent {
    drawContent()
    val width = BORDER.toPx()
    val color = lerp(idle, Color.White, progress.value)
    drawRect(color, Offset(width / 2f, width / 2f), Size(size.width - width, size.height - width), style = Stroke(width))
}

@Composable
private fun LockBadge(modifier: Modifier) {
    Box(
        modifier
            .size(19.dp)
            .semantics { contentDescription = "PIN" }
            .background(Color(0xFF05080C).copy(alpha = 0.78f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Image(lockIcon, contentDescription = null, modifier = Modifier.size(10.dp))
    }
}

private val tvIcon: ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    stroke("M3 4h18v13H3zM8 21h8", OverwatchColors.Deep, width = 2.3f)
}.build()

private val lockIcon: ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    fill("M5 10.5h14v10H5z", Color.White)
    stroke("M8 10.5V7.5a4 4 0 0 1 8 0v3", Color.White, width = 2.4f)
}.build()

@Composable
private fun AddTile(selectable: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val lift = focusProgress(focused)
    Box(
        modifier = Modifier
            .padding(top = (AVATAR_SIZE - ADD_SIZE) / 2)
            .testTag(ADD_TAG)
            .focusProperties { canFocus = selectable }
            .onFocusChanged { focused = it.isFocused }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .liftedTile(lift)
            .then(if (focused) Modifier.rectShadow(TileShadow) else Modifier)
            .size(ADD_SIZE)
            .background(Color.Black)
            .tileBorder(lift, Color.Transparent),
        contentAlignment = Alignment.Center,
    ) {
        Text("+", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Light)
    }
}
