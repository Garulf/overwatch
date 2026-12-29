package com.garulf.overwatch.quick

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ha.HaEntity
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaPanelState
import com.garulf.overwatch.ha.HaRoom
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.next.theme.LocalNextTokens
import com.garulf.overwatch.next.theme.NextType
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.SettingsToggle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.onPage

private val Soft: Color
    @Composable get() = if (interfaceStyle() == InterfaceStyle.NEXT) LocalInk.current.idle else Color(0xFFB4C2D1)
private val Warm: Color
    @Composable get() = Color(0xFFFFD38B).onPage()
private val Cool: Color
    @Composable get() = Color(0xFF70C7FF).onPage()
private val Corner = RoundedCornerShape(5.dp)
private val NextCorner = RoundedCornerShape(9.dp)
private val Confirm = setOf(Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.ButtonA)

private class Adjustment(val entity: HaEntity, val original: Int) {
    var value by mutableStateOf(original)
}

private class HomeNavigation {
    var expanded by mutableStateOf<String?>(null)
    var editing by mutableStateOf<Adjustment?>(null)
    var selected by mutableStateOf<String?>(null)
    var request by mutableStateOf<String?>(null)
    private val targets = mutableMapOf<String, FocusRequester>()

    fun target(id: String) = Modifier
        .focusRequester(targets.getOrPut(id) { FocusRequester() })
        .onFocusChanged { if (it.isFocused) selected = id }

    fun focus(id: String) = targets[id]?.requestFocusIfAttached() == true

    fun collapse() {
        request = expanded?.let { "room:$it" }
        expanded = null
    }

    fun open(room: HaRoom) {
        expanded = room.name
        request = room.entities.firstOrNull()?.id
    }
}

@Composable
internal fun HomeAssistantTab(
    state: HaPanelState,
    onCommand: (HaEntity, Int?) -> Unit,
    onRetry: () -> Unit,
    onBackHandler: ((() -> Unit)?) -> Unit,
    onExitToRail: () -> Unit,
) {
    val nav = remember { HomeNavigation() }
    val scroll = rememberScrollState()
    var focused by remember { mutableStateOf(false) }
    val room = state.rooms.firstOrNull { it.name == nav.expanded }
    val entities = state.favorites + state.scenes + room?.entities.orEmpty()
    val selected = entities.firstOrNull { it.id == nav.selected }
    val edit = nav.editing
    val empty = state.rooms.isEmpty() && entities.isEmpty()
    val showStatus = state.error != null || empty
    val back by rememberUpdatedState<() -> Unit> {
        if (edit != null) {
            nav.editing = null
            nav.request = edit.entity.id
            if (edit.value != edit.original && selected != null && selected.id == edit.entity.id &&
                selected.available && selected.level != null && state.pending == null
            ) {
                onCommand(selected, edit.value)
            }
        } else nav.collapse()
    }
    val nested = focused && !showStatus && (edit != null || room != null)
    DisposableEffect(nested) {
        if (nested) onBackHandler { back() }
        onDispose { if (nested) onBackHandler(null) }
    }
    LaunchedEffect(nav.request) {
        val target = nav.request ?: return@LaunchedEffect
        if (!nav.focus(target)) onExitToRail()
        nav.request = null
    }
    val lostControl = nav.request == null && nav.selected != null && selected == null &&
        state.rooms.none { "room:${it.name}" == nav.selected }
    LaunchedEffect(lostControl, showStatus, selected?.available, selected?.level != null) {
        if (room == null) nav.expanded = null
        if (showStatus || lostControl || (edit != null && (selected?.available != true || selected.level == null))) {
            nav.editing = null
            nav.selected = null
            if (focused) onExitToRail()
        }
    }

    Column(Modifier.fillMaxSize().onFocusChanged { focused = it.hasFocus }.focusGroup()) {
        if (showStatus) {
            val text = state.error ?: if (state.loading) "Connecting…" else "No devices or scenes available."
            Text(text, Modifier.padding(QuickInset), color = Soft, fontSize = QuickRowText)
            if (!state.loading) QuickRow("Retry", onClick = {
                onExitToRail()
                onRetry()
            })
            return@Column
        }
        if (edit != null) {
            LevelEditor(edit, onDone = { back() })
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(scroll).onPreviewKeyEvent { event ->
                if (event.key != Key.DirectionLeft) return@onPreviewKeyEvent false
                val pins = if (selected?.kind == HaKind.SCENE) state.scenes else state.favorites
                val index = pins.indexOfFirst { it.id == selected?.id }
                if (index >= 0 && index % 2 == 1) return@onPreviewKeyEvent false
                if (event.type == KeyEventType.KeyDown) onExitToRail()
                true
            },
        ) {
            if (state.favorites.isNotEmpty() || state.scenes.isNotEmpty()) {
                SectionLabel("Favorites")
                Column(Modifier.padding(horizontal = QuickInset), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    for (pair in state.favorites.chunked(2) + state.scenes.chunked(2)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            pair.forEach { entity ->
                                key(entity.id) {
                                    Control(entity, nav, state.pending, onCommand, Modifier.weight(1f), pinned = true)
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }
            if (state.rooms.isNotEmpty()) SectionLabel("Rooms")
            state.rooms.forEach { group ->
                key(group.name) {
                    val open = group.name == nav.expanded
                    RoomHeader(group, open, nav.target("room:${group.name}")) {
                        if (open) nav.collapse() else nav.open(group)
                    }
                    if (open) group.entities.forEach { entity ->
                        key(entity.id) {
                            Control(entity, nav, state.pending, onCommand, Modifier.fillMaxWidth(), pinned = false)
                        }
                    }
                }
            }
        }
        val status = when {
            state.pending != null -> "Sending…"
            focused && selected?.available == false -> "Unavailable"
            else -> null
        }
        val hint = when {
            interfaceStyle() == InterfaceStyle.NEXT -> ""
            !focused -> "→   Controls"
            selected == null -> if (room != null && nav.selected == "room:${room.name}") "OK   Collapse" else "OK   Open room"
            selected.kind == HaKind.SCENE -> "OK   Run scene"
            selected.level != null -> "OK   Toggle       Hold OK   Adjust"
            else -> "OK   Toggle"
        }
        Box(Modifier.fillMaxWidth().height(42.dp).padding(horizontal = QuickInset), contentAlignment = Alignment.CenterStart) {
            Text(
                state.message ?: status ?: hint, color = Soft, fontSize = 10.5.sp, lineHeight = 14.sp,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionLabel(title: String) {
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        BasicText(
            title,
            style = NextType.meta.copy(color = LocalNextTokens.current.dim),
            modifier = Modifier.padding(horizontal = QuickInset).height(22.dp),
        )
        return
    }
    Text(
        title.uppercase(), Modifier.padding(horizontal = QuickInset).height(22.dp),
        fontSize = 11.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.48.sp, color = Soft,
    )
}

@Composable
private fun RoomHeader(room: HaRoom, open: Boolean, modifier: Modifier, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val accent = LocalAccent.current
    val count = room.entities.size
    val next = interfaceStyle() == InterfaceStyle.NEXT
    Row(
        modifier.fillMaxWidth().height(36.dp)
            .onFocusChanged { focused = it.isFocused }
            .quickRowFocus(focused, open, idle = if (open) OverwatchColors.Slate else Color.Transparent)
            .drawBehind {
                if (next) return@drawBehind
                drawLine(Color.White.copy(alpha = 0.1f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                if (open) drawLine(accent, Offset.Zero, Offset(0f, size.height), 5.dp.toPx())
            }
            .semantics { stateDescription = if (open) "Expanded" else "Collapsed" }
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = QuickInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Icon(RoomIcon, if (open) Cool else LocalInk.current.text, Modifier.size(16.dp))
        Label(room.name, Modifier.weight(1f))
        Caption(if (count == 1) "1 item" else "$count items")
        Icon(if (open) UpIcon else DownIcon, Soft, Modifier.size(13.dp))
    }
}

@Composable
private fun Control(
    entity: HaEntity,
    nav: HomeNavigation,
    pending: String?,
    onCommand: (HaEntity, Int?) -> Unit,
    modifier: Modifier,
    pinned: Boolean,
) {
    var focused by remember { mutableStateOf(false) }
    val enabled = entity.available && pending == null
    val level = entity.level
    val adjust: (() -> Unit)? = if (enabled && level != null) {
        {
            nav.selected = entity.id
            nav.editing = Adjustment(entity, level)
        }
    } else null
    val status = when {
        !entity.available -> "Unavailable"
        pending == entity.id -> "Sending…"
        entity.kind == HaKind.SCENE -> "Scene"
        entity.kind == HaKind.COVER && level == 100 -> "Open"
        level != null && level > 0 -> "$level%"
        entity.kind == HaKind.COVER -> if (entity.on) "Open" else "Closed"
        entity.on -> "On"
        else -> "Off"
    }
    val target = modifier.then(nav.target(entity.id))
        .onFocusChanged { focused = it.isFocused }
        .semantics {
            if (!enabled) disabled()
            if (!entity.available) stateDescription = "Unavailable"
        }
        .combinedClickable(
            interactionSource = null, indication = null, onLongClickLabel = "Adjust", onLongClick = adjust,
            onClick = { if (enabled) onCommand(entity, null) },
        )
    if (pinned) Favorite(entity, status, focused, target)
    else DeviceRow(entity, status, focused, target)
}

@Composable
private fun Favorite(entity: HaEntity, status: String, focused: Boolean, modifier: Modifier) {
    val scene = entity.kind == HaKind.SCENE
    val lit = entity.on && entity.available
    val warm = entity.kind == HaKind.LIGHT
    val tokens = LocalNextTokens.current
    val next = interfaceStyle() == InterfaceStyle.NEXT
    val background = when {
        next -> if (lit) tokens.line else tokens.room
        scene -> Color(0xFF232E3B)
        !lit -> Color(0xFF1B2530)
        warm -> Color(0xFF33302C)
        else -> Color(0xFF162E45)
    }
    val color = when {
        scene && entity.available -> Cool
        !lit -> Soft
        warm -> Warm
        else -> Cool
    }
    val corner = if (next) NextCorner else Corner
    val card = modifier.background(background, corner)
        .then(if (focused) Modifier.border(2.dp, if (next) LocalAccent.current else Color.White, corner) else Modifier)
    if (scene) {
        Row(
            card.height(35.dp).padding(horizontal = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(SceneIcon, color, Modifier.size(15.dp))
            Text(
                entity.name, color = if (entity.available) LocalInk.current.text else LocalInk.current.muted,
                fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Column(card.height(81.dp).padding(horizontal = 9.dp, vertical = 7.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                val level = entity.level
                Box(
                    Modifier.size(32.dp).drawBehind {
                        if (warm && lit && level != null) {
                            val stroke = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                            drawCircle(color.copy(alpha = 0.18f), style = stroke)
                            drawArc(color, -90f, level * 3.6f, false, style = stroke)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(entity.icon(), color, Modifier.size(if (warm) 19.dp else 22.dp))
                }
                Caption(if (!entity.available) "Offline" else status, color)
            }
            Spacer(Modifier.weight(1f))
            Label(entity.name, Modifier.fillMaxWidth())
            Caption(entity.room)
        }
    }
}

@Composable
private fun DeviceRow(entity: HaEntity, status: String, focused: Boolean, modifier: Modifier) {
    val accent = LocalAccent.current
    Row(
        modifier.height(37.dp)
            .quickRowFocus(focused)
            .drawBehind {
                val x = 19.dp.toPx()
                drawLine(accent, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
            }
            .padding(start = 35.dp, end = QuickInset),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        Label(entity.name, Modifier.weight(1f))
        Caption(status)
        if (entity.available) {
            when (entity.kind) {
                HaKind.SCENE -> Icon(SceneIcon, Cool, Modifier.size(14.dp))
                HaKind.COVER -> Icon(ShadeIcon, Soft, Modifier.size(16.dp))
                else -> SettingsToggle(entity.on, focused)
            }
        }
    }
}

@Composable
private fun LevelEditor(edit: Adjustment, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    var confirmPressed by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { focus.requestFocusIfAttached() }
    val device = edit.entity
    val label = when (device.kind) {
        HaKind.FAN -> "Speed"
        HaKind.COVER -> "Position"
        else -> "Brightness"
    }
    val next = interfaceStyle() == InterfaceStyle.NEXT
    SectionLabel(device.room)
    Column(
        Modifier.padding(QuickInset).fillMaxWidth()
            .background(if (next) LocalNextTokens.current.room else OverwatchColors.Slate, if (next) NextCorner else Corner)
            .padding(vertical = 22.dp)
            .onPreviewKeyEvent { event ->
                when (event.key) {
                    Key.DirectionLeft, Key.DirectionRight -> {
                        if (event.type == KeyEventType.KeyDown) {
                            val direction = if (event.key == Key.DirectionLeft) -1 else 1
                            edit.value = device.adjacentLevel(edit.value, direction)
                        }
                        true
                    }
                    in Confirm -> {
                        if (event.type == KeyEventType.KeyDown && event.nativeKeyEvent.repeatCount == 0) {
                            confirmPressed = true
                        } else if (event.type == KeyEventType.KeyUp && confirmPressed) {
                            confirmPressed = false
                            onDone()
                        }
                        true
                    }
                    Key.DirectionUp, Key.DirectionDown -> true
                    else -> false
                }
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Label(device.name, Modifier.padding(horizontal = QuickInset))
        Icon(device.icon(), if (device.kind == HaKind.LIGHT) Warm else Cool, Modifier.size(24.dp))
        Text("${edit.value}%", color = LocalInk.current.text, fontSize = 28.sp, fontWeight = FontWeight.SemiBold)
        QuickSliderRow(label, VolumeLevel(edit.value, 100), { edit.value = it }, Modifier.focusRequester(focus))
        if (!next) Caption("← →   Adjust       OK   Done")
    }
}

@Composable
private fun Label(text: String, modifier: Modifier) {
    Text(
        text, modifier, color = LocalInk.current.text, fontSize = QuickRowText, lineHeight = 15.sp,
        fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun Caption(text: String, color: Color = Soft) {
    Text(text, color = color, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun Icon(vector: ImageVector, color: Color, modifier: Modifier) {
    Image(vector, contentDescription = null, modifier = modifier, colorFilter = ColorFilter.tint(color))
}

private fun HaEntity.icon() = when (kind) {
    HaKind.LIGHT -> BulbIcon
    HaKind.FAN -> FanIcon
    HaKind.COVER -> ShadeIcon
    HaKind.SWITCH -> PowerIcon
    HaKind.SCENE -> SceneIcon
}

private fun outline(path: String) =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply { stroke(path, Color.White, width = 1.75f) }
        .build()

private val RoomIcon = outline("M4 21V4h16v17M8 21V8h8v13M2 21h20M13 15h.5")
private val UpIcon = outline("M5 15l7-7 7 7")
private val DownIcon = outline("M5 9l7 7 7-7")
private val BulbIcon = outline("M9 17v-1c0-2-4-3.6-4-7a7 7 0 1 1 14 0c0 3.5-4 5-4 7v1ZM10 20h4m-3 2h2")
private val PowerIcon = outline("M12 3v10m-5-7a8 8 0 1 0 10 0")
private val SceneIcon = outline("M3 10h18v10H3zM3 10L2 6l18-4 1 4ZM7 5l3 3m4-4 3 3")
private val ShadeIcon = outline("M3 3h18v3H3zM5 6v15m14-15v15M5 9h14M5 12h14m-3 0v6m0 .5v.5")
private val FanIcon = outline(
    "M14 12a2 2 0 1 1-4 0 2 2 0 1 1 4 0ZM10 11C4 6 10 0 14 2c3 2-1 5-1 8" +
        "m1 1c7-2 10 6 6 8-4 2-4-3-7-5m-2 0C9 21 1 20 2 15c0-3 5-1 8-3",
)
