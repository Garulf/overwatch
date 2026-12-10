package com.garulf.overwatch.profile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.tv.material3.Text
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.profile.MAX_PROFILES
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.requestFocusIfAttached

private val backdrop = Brush.verticalGradient(listOf(Color(0xFF0E141B), Color(0xFF06090D)))
private val hintFade = Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f)))
private val tileFrameShape = RoundedCornerShape(4.dp)
private val addShape = RoundedCornerShape(3.dp)
private val AVATAR_SIZE = 102.dp
private val FRAME = 2.dp
private val ADD_SIZE = 75.dp
private val subtitleColor = Color(0xFFE4E8EC)
private const val FOCUSED_SCALE = 1.08f
private val TITLE_TOP = 159.dp
private val TITLE_TOP_WITH_PAD = 80.dp

internal const val ADD_TAG = "profile:add"
internal fun profileTag(id: ProfileId) = "profile:${id.value}"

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
) {
    BackHandler(enabled = state !is PickerState.Hidden) { onBack() }
    val entering = state as? PickerState.EnteringPin
    val initial = initialFocusId(state, profiles, active)
    val focusTargets = remember { mutableMapOf<ProfileId, FocusRequester>() }
    LaunchedEffect(entering == null, initial) {
        if (entering != null || initial == null) return@LaunchedEffect
        withFrameNanos {}
        focusTargets[initial]?.requestFocusIfAttached()
    }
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
            Text("Who's watching?", color = Color.White, fontSize = 31.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text("Select a profile or add someone new", color = subtitleColor, fontSize = 12.5.sp)
            Spacer(Modifier.height(23.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(15.dp), verticalAlignment = Alignment.Top) {
                profiles.forEach { profile ->
                    androidx.compose.runtime.key(profileTag(profile.id)) {
                        val requester = remember { FocusRequester() }
                        focusTargets[profile.id] = requester
                        ProfileTile(profile, selectable = entering == null, requester) { onPick(profile.id) }
                    }
                }
                if (profiles.size < MAX_PROFILES) {
                    androidx.compose.runtime.key(ADD_TAG) { AddTile(selectable = entering == null, onAdd) }
                }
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
        HintBar(showBack = hintShowsBack(state), Modifier.align(Alignment.BottomCenter))
    }
}

private fun initialFocusId(state: PickerState, profiles: List<Profile>, active: ProfileId?): ProfileId? {
    val wanted = (state as? PickerState.Choosing)?.focus ?: active
    return profiles.firstOrNull { it.id == wanted }?.id ?: profiles.firstOrNull()?.id
}

private fun hintShowsBack(state: PickerState) = when (state) {
    is PickerState.Choosing -> state.dismissible
    is PickerState.EnteringPin -> state.dismissible
    else -> false
}

@Composable
private fun ProfileTile(profile: Profile, selectable: Boolean, requester: FocusRequester, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Column(
        modifier = Modifier
            .width(AVATAR_SIZE + FRAME * 2)
            .testTag(profileTag(profile.id))
            .focusProperties { canFocus = selectable }
            .focusRequester(requester)
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                val scale = if (focused) FOCUSED_SCALE else 1f
                scaleX = scale
                scaleY = scale
            }
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            Box(
                Modifier
                    .border(FRAME, if (focused) Color.White else Color.White.copy(alpha = 0.08f), tileFrameShape)
                    .padding(FRAME),
            ) { AvatarTile(profile, AVATAR_SIZE) }
            if (profile.hasPin) LockBadge(Modifier.align(Alignment.BottomEnd).padding(4.dp))
        }
        Spacer(Modifier.height(5.dp))
        Text(
            profile.name,
            color = Color.White.copy(alpha = if (focused) 1f else 0.85f),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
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

private val lockIcon: ImageVector = ImageVector.Builder(
    defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f,
).apply {
    fill("M5 10.5h14v10H5z", Color.White)
    stroke("M8 10.5V7.5a4 4 0 0 1 8 0v3", Color.White, width = 2.4f)
}.build()

@Composable
private fun AddTile(selectable: Boolean, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    Box(
        modifier = Modifier
            .padding(top = 13.dp)
            .size(ADD_SIZE)
            .testTag(ADD_TAG)
            .focusProperties { canFocus = selectable }
            .onFocusChanged { focused = it.isFocused }
            .graphicsLayer {
                val scale = if (focused) FOCUSED_SCALE else 1f
                scaleX = scale
                scaleY = scale
            }
            .background(Color(0xFF0E141C).copy(alpha = 0.82f), addShape)
            .border(FRAME, if (focused) Color.White else Color.White.copy(alpha = 0.08f), addShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text("+", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Light)
    }
}

@Composable
private fun HintBar(showBack: Boolean, modifier: Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(42.dp)
            .background(hintFade)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Hint("SELECT")
        if (showBack) Hint("BACK")
    }
}

@Composable
private fun Hint(label: String) {
    Text(label, color = Color.White.copy(alpha = 0.8f), fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
}
