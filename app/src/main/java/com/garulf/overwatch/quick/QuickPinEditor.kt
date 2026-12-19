package com.garulf.overwatch.quick

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.ha.SceneChoices
import com.garulf.overwatch.ui.modal.RegisterModal
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

private data class Move(val id: String, val preview: List<String>)
private const val DONE = "done"

@Composable
internal fun QuickPinEditor(
    pins: QuickPins,
    controls: QuickControls,
    choices: SceneChoices,
    close: () -> Unit,
) {
    RegisterModal()
    val sounds = LocalUiSounds.current
    var moving by remember { mutableStateOf<Move?>(null) }
    val order = moving?.preview ?: pins.order
    val targets = remember { mutableMapOf<String, FocusRequester>() }
    fun target(id: String) = Modifier.focusRequester(targets.getOrPut(id) { FocusRequester() })
    var request by remember { mutableStateOf<String?>(order.firstOrNull() ?: controls.available.firstOrNull() ?: DONE) }
    LaunchedEffect(request) {
        val id = request ?: return@LaunchedEffect
        if (targets[id]?.requestFocusIfAttached() != true) targets[DONE]?.requestFocusIfAttached()
        request = null
    }
    fun back() {
        val move = moving
        if (move == null) close() else {
            moving = null
            request = move.id
        }
    }
    if (LocalOnBackPressedDispatcherOwner.current != null) BackHandler { back() }

    Column(
        Modifier.fillMaxSize().focusProperties { onExit = { cancelFocusChange() } }.focusGroup()
            .onPreviewKeyEvent { event ->
                val move = moving
                when {
                    event.key == Key.Back || event.key == Key.DirectionLeft -> {
                        if (event.type == KeyEventType.KeyUp) back()
                    }
                    move == null -> return@onPreviewKeyEvent false
                    event.key == Key.DirectionUp || event.key == Key.DirectionDown -> {
                        if (event.type == KeyEventType.KeyDown) {
                            val offset = if (event.key == Key.DirectionUp) -1 else 1
                            val next = move.preview.movePin(move.id, offset)
                            sounds.navigated(next != move.preview, event.nativeKeyEvent.repeatCount > 0, event.nativeKeyEvent.eventTime)
                            moving = move.copy(preview = next)
                        }
                    }
                    event.key != Key.DirectionRight -> return@onPreviewKeyEvent false
                }
                true
            },
    ) {
        Text(
            when {
                moving != null -> "↑ ↓ Move    OK Place    Back Cancel"
                order.isEmpty() -> "OK Pin to the top of Quick settings"
                else -> "OK Move pin    → Unpin    Back Done"
            },
            color = LocalAccent.current, fontSize = 11.sp, lineHeight = 15.sp,
            modifier = Modifier.padding(horizontal = QuickInset).padding(bottom = 12.dp),
        )
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (order.isNotEmpty()) QuickSection("Pinned on this TV") {
                order.forEachIndexed { index, id ->
                    key(id) {
                        val selected = moving?.id == id
                        val reveal = remember { BringIntoViewRequester() }
                        LaunchedEffect(selected, index) {
                            if (selected) {
                                withFrameNanos {}
                                reveal.bringIntoView()
                            }
                        }
                        QuickRow(
                            label = controls.label(id),
                            onClick = {
                                if (selected) {
                                    pins.save(order)
                                    moving = null
                                } else moving = Move(id, pins.order)
                            },
                            stateLabel = if (selected) "Moving, position ${index + 1}" else "Pinned, position ${index + 1}",
                            modifier = target(id).bringIntoViewRequester(reveal)
                                .background(if (selected) LocalAccent.current.copy(alpha = .25f) else Color.Transparent)
                                .onPreviewKeyEvent { event ->
                                    if (event.key != Key.DirectionRight || moving != null) return@onPreviewKeyEvent false
                                    if (event.type == KeyEventType.KeyUp) {
                                        val next = order - id
                                        pins.save(next)
                                        sounds.play(UiSound.TOGGLE_OFF)
                                        request = next.getOrNull(index) ?: next.lastOrNull() ?: id
                                    }
                                    true
                                },
                        ) {
                            QuickStatus(when {
                                selected -> "↕  ${index + 1}"
                                id !in controls.items && controls.scenes[id]?.available != true -> "Unavailable"
                                else -> "${index + 1}"
                            })
                        }
                    }
                }
            }
            @Composable
            fun addRow(id: String) = key(id) {
                QuickRow(controls.label(id), modifier = target(id), onClick = {
                    pins.save(pins.order + id)
                    sounds.play(UiSound.TOGGLE_ON)
                    request = id
                }) { QuickStatus("Pin") }
            }
            if (controls.available.isNotEmpty()) QuickSection("Add controls") {
                controls.available.forEach { addRow(it) }
            }
            if (pins.canChooseScenes) {
                val scenes = controls.scenes.filter { (id, scene) -> scene.available && id !in order }
                if (scenes.isNotEmpty() || choices.status != null) QuickSection("Home Assistant scenes") {
                    choices.status?.let {
                        Text(it, color = OverwatchColors.MenuLabel, fontSize = QuickRowText, modifier = Modifier.padding(horizontal = QuickInset))
                    }
                    choices.retry?.let { retry -> QuickRow("Retry", onClick = retry) }
                    scenes.keys.forEach { addRow(it) }
                }
            }
            QuickRow("Done", onClick = ::back, modifier = target(DONE))
        }
    }
}
