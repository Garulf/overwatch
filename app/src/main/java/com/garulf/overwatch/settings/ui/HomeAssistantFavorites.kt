package com.garulf.overwatch.settings.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.ha.HaKind
import com.garulf.overwatch.ha.HaSession
import com.garulf.overwatch.ha.HomeAssistantRuntime
import com.garulf.overwatch.ha.byRoom
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.requestFocusIfAttached
import kotlinx.coroutines.launch

@Composable
internal fun HomeAssistantFavorites(runtime: HomeAssistantRuntime) {
    val current by runtime.session.collectAsStateWithLifecycle()
    val session = current ?: return
    var open by remember(session) { mutableStateOf(false) }
    SettingRow("Quick Access favorites", "Pin devices and scenes from any room.") { open = true }
    if (open) FavoritePicker(runtime, session) { open = false }
}

@Composable
private fun FavoritePicker(runtime: HomeAssistantRuntime, session: HaSession, close: () -> Unit) {
    val state by session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var saveError by remember { mutableStateOf<String?>(null) }
    val pinned = state.favorites + state.scenes
    val rooms = remember(state) { (pinned + state.rooms.flatMap { it.entities }).byRoom() }
    val first = remember { FocusRequester() }
    LaunchedEffect(session) { session.refresh() }
    SettingsDialogFrame("Quick Access favorites", close, listOf(FooterHint.back("Done"))) {
        LaunchedEffect(rooms.isEmpty(), state.error) { first.requestFocusIfAttached() }
        DialogText("Choose favorites in the order you want them to appear. Other controls stay in their rooms.")
        saveError?.let { InfoRow(it) }
        when {
            state.loading -> InfoRow("Loading devices…")
            state.error != null -> SettingRow("Try again", state.error, modifier = Modifier.focusRequester(first)) {
                session.retry()
            }
            rooms.isEmpty() -> InfoRow("No supported devices or scenes found.")
            else -> LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth().focusRequester(first)) {
                rooms.forEach { room ->
                    item(key = "room:${room.name}") { SectionHeader(room.name) }
                    items(room.entities, key = { it.id }) { entity ->
                        val detail = when {
                            entity.kind == HaKind.SCENE -> "Scene"
                            !entity.available -> "Unavailable"
                            else -> null
                        }
                        ToggleRow(entity.name, detail, on = entity in pinned) { on ->
                            val saving = runtime.setFavorite(session, entity.id, on)
                            scope.launch { saveError = saving.await() }
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            DialogButton("Done", close, if (rooms.isEmpty() && state.error == null) Modifier.focusRequester(first) else Modifier)
        }
    }
}
