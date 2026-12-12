package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class AndroidProfileActions(
    val linked: StateFlow<Set<ProfileId>>,
    val create: suspend (Profile) -> Unit,
    val remove: suspend (ProfileId) -> Unit,
    val release: suspend () -> Unit,
)

@Composable
internal fun AndroidProfileRow(profile: Profile, actions: AndroidProfileActions, linked: Boolean) {
    val name = profile.name
    val title = if (linked) "Delete separate app data" else "Separate app sign-ins"
    ManagementRow(
        title = title,
        subtitle = if (linked) "Uses a separate Android user on this TV." else "Give $name separate YouTube and other app accounts.",
        prompt = if (linked) {
            "Permanently delete $name’s Android user, downloads and local app data from this TV? Their launcher profile will use shared apps again."
        } else {
            "Create an Android user for $name? Apps start fresh. Existing settings and sign-ins stay in the shared user. Sign in separately after switching."
        },
        confirm = if (linked) "Delete data" else "Create user",
        action = { if (linked) actions.remove(profile.id) else actions.create(profile) },
    )
}

@Composable
internal fun ManagementRow(
    title: String,
    subtitle: String,
    prompt: String,
    confirm: String,
    action: suspend () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    SettingRow(
        title = title,
        subtitle = when {
            busy -> "Updating Android users…"
            error -> "Android couldn’t complete the change. Check device management and available storage."
            else -> subtitle
        },
        onClick = { if (!busy) confirming = true },
    )
    if (confirming) {
        ConfirmDialog(
            title = "$title?",
            prompt = prompt,
            confirmLabel = confirm,
            onCancel = { confirming = false },
            onConfirm = {
                confirming = false
                busy = true
                error = false
                scope.launch {
                    try {
                        action()
                    } catch (e: Exception) {
                        if (e is CancellationException) throw e
                        android.util.Log.w("AndroidProfiles", "Device management request failed", e)
                        error = true
                    } finally {
                        busy = false
                    }
                }
            },
        )
    }
}
