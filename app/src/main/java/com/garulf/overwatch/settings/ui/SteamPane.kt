package com.garulf.overwatch.settings.ui

import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.garulf.overwatch.steam.SteamApiKey
import com.garulf.overwatch.steam.SteamStatus
import com.garulf.overwatch.steam.parseSteamApiKey
import com.garulf.overwatch.steam.parseSteamId
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val TAG = "SteamPane"
private const val INVALID_KEY = "A Steam Web API key is 32 letters and numbers."
private const val INVALID_STEAM_ID = "A SteamID64 is 17 digits starting with 7656119."
private const val KEY_HELP = "Get a key at steamcommunity.com/dev/apikey"
private const val REMOVE_KEY_PROMPT = "Remove the Steam key from this TV?"

data class SteamActions(
    val status: StateFlow<SteamStatus>,
    val keySet: Flow<Boolean>,
    val steamId: Flow<String?>,
    val saveKey: (String) -> String?,
    val saveSteamId: (String) -> String?,
    val clearKey: () -> Unit,
) {
    companion object {
        val Unavailable = SteamActions(
            status = MutableStateFlow(SteamStatus.NotSetUp),
            keySet = flowOf(false),
            steamId = flowOf(null),
            saveKey = { null },
            saveSteamId = { null },
            clearKey = {},
        )
    }
}

internal fun steamSubtitle(status: SteamStatus, keySet: Boolean, steamId: String?): String = when {
    !keySet || steamId == null -> "Not set up"
    else -> when (status) {
        SteamStatus.NotSetUp -> "Not set up"
        SteamStatus.Loading -> "Checking Steam..."
        SteamStatus.Ready -> "Connected · SteamID $steamId"
        SteamStatus.KeyRejected -> "Key rejected by Steam"
        SteamStatus.Private -> "Game details are private"
        SteamStatus.Unreachable -> "Steam unreachable"
    }
}

internal fun saveSteamKey(
    text: String,
    scope: CoroutineScope,
    store: suspend (SteamApiKey) -> Unit,
    refresh: suspend () -> Unit,
): String? {
    val key = parseSteamApiKey(text) ?: return INVALID_KEY
    scope.launchSaving("Could not save the Steam key", { store(key) }, refresh)
    return null
}

internal fun saveSteamId(
    text: String,
    scope: CoroutineScope,
    store: suspend (String) -> Unit,
    refresh: suspend () -> Unit,
): String? {
    val id = parseSteamId(text) ?: return INVALID_STEAM_ID
    scope.launchSaving("Could not save the SteamID", { store(id) }, refresh)
    return null
}

private fun CoroutineScope.launchSaving(failure: String, store: suspend () -> Unit, refresh: suspend () -> Unit) {
    launch {
        try {
            store()
            refresh()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "$failure (${e::class.java.simpleName})")
        }
    }
}

private enum class Entry { KEY, STEAM_ID }

@Composable
internal fun SteamIntegration(actions: SteamActions) {
    val status by actions.status.collectAsState()
    val keySet by actions.keySet.collectAsState(false)
    val steamId by actions.steamId.collectAsState(null)
    var expanded by remember { mutableStateOf(false) }
    var entry by remember { mutableStateOf<Entry?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmingRemove by remember { mutableStateOf(false) }
    var refocus by remember { mutableStateOf<Entry?>(null) }
    val keyRow = remember { FocusRequester() }
    val idRow = remember { FocusRequester() }

    val close = {
        refocus = entry
        entry = null
        error = null
    }
    LaunchedEffect(refocus) {
        val target = refocus ?: return@LaunchedEffect
        withFrameNanos {}
        (if (target == Entry.KEY) keyRow else idRow).requestFocusIfAttached()
        refocus = null
    }
    val open = { which: Entry ->
        error = null
        entry = which
    }

    SettingRow(
        title = "Steam",
        subtitle = steamSubtitle(status, keySet, steamId),
        onClick = {
            expanded = !expanded
            if (!expanded) entry = null
        },
    )
    if (!expanded) return

    SettingRow(
        title = "API key",
        value = if (keySet) "Set" else "Not set",
        modifier = Modifier.focusRequester(keyRow),
        onClick = { open(Entry.KEY) },
    )
    if (entry == Entry.KEY) {
        TextEntryPanel(
            title = "Steam Web API key",
            initial = "",
            hint = null,
            error = error,
            secret = true,
            onSubmit = { text -> actions.saveKey(text).also { error = it; if (it == null) close() } },
            onClose = close,
        )
    }
    SettingRow(
        title = "SteamID64",
        value = steamId ?: "Not set",
        modifier = Modifier.focusRequester(idRow),
        onClick = { open(Entry.STEAM_ID) },
    )
    if (entry == Entry.STEAM_ID) {
        TextEntryPanel(
            title = "SteamID64",
            initial = steamId.orEmpty(),
            hint = null,
            error = error,
            onSubmit = { text -> actions.saveSteamId(text).also { error = it; if (it == null) close() } },
            onClose = close,
        )
    }
    InfoRow(KEY_HELP)
    if (keySet) SettingRow(title = "Remove key", onClick = { confirmingRemove = true })
    if (confirmingRemove) {
        RemoveKeyConfirm(
            onConfirm = {
                confirmingRemove = false
                actions.clearKey()
            },
            onCancel = { confirmingRemove = false },
        )
    }
}

@Composable
private fun RemoveKeyConfirm(onConfirm: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = onCancel) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocusIfAttached() }
        Column(
            modifier = Modifier
                .width(300.dp)
                .background(OverwatchColors.QuickAccessPanel, RoundedCornerShape(8.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            DialogText(REMOVE_KEY_PROMPT)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                DialogButton("Remove", onConfirm, Modifier.focusRequester(first))
                DialogButton("Cancel", onCancel)
            }
        }
    }
}
