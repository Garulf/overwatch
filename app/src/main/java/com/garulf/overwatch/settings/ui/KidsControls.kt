package com.garulf.overwatch.settings.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.profile.*
import com.garulf.overwatch.quick.SettingsIntents
import kotlinx.coroutines.launch

@Composable
internal fun KidsControls(profile: Profile, actions: ProfilesActions, session: ProfileSession) {
    val people by actions.profiles.collectAsState(emptyList())
    val owner = people.firstOrNull { it.id.isOwner }
    val rules by remember(profile.id) { session.kids(profile.id) }.collectAsState(null)
    val scope = rememberCoroutineScope()
    var approving by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    if (owner?.hasPin != true) {
        InfoRow("Kids profile", "Set an owner PIN first.")
        return
    }
    if (approving) {
        OwnerPinEntry(owner.name, { actions.checkPin(owner.id, it) }, {
            approving = false
            editing = true
        }, { approving = false }, "Manage kids profile")
    }
    if (!editing) {
        SettingRow("Kids profile", if (rules == null) "Off" else "On · ${rules?.minutes} minutes per day") { approving = true }
        return
    }
    ToggleRow("Kids profile", "Limits launches in Overwatch. Other apps keep their own controls.", on = rules != null) { on ->
        scope.launch { session.editKids(profile.id) { if (on) KidsRules() else null } }
    }
    val current = rules ?: return
    InfoRow("When time runs out", "The Home button service can return the TV to Home. Without it, open apps keep running.")
    fun edit(change: (KidsRules) -> KidsRules) {
        scope.launch { session.editKids(profile.id) { it?.let(change) } }
    }
    ValueRow("Daily screen time", listOf(15, 30, 45, 60, 90, 120, 180, 240), current.minutes,
        { "$it minutes" }, { value -> edit { it.copy(minutes = value) } })
    val hours = (0..23).toList()
    val clock = { value: Int -> value.toString().padStart(2, '0') + ":00" }
    ValueRow("Available from", hours, current.start, clock, { hour -> edit { it.copy(start = hour) } })
    ValueRow("Until", hours, current.end, clock, { hour -> edit { it.copy(end = hour) } }, "Equal times allow all hours.")
    var choosing by remember { mutableStateOf(false) }
    SettingRow("Allowed apps", "${current.packages.size} selected") { choosing = !choosing }
    if (choosing) {
        val apps by actions.installed.collectAsState(null)
        val context = LocalContext.current
        val settings = remember(context) {
            context.packageManager.queryIntentActivities(SettingsIntents.all(), 0).map { it.activityInfo.packageName }.toSet()
        }
        apps.orEmpty().filterNot { it.packageName in settings }.forEach { app ->
            val pkg = app.packageName
            ToggleRow(app.label, on = pkg in current.packages) { allow ->
                edit { it.copy(packages = if (allow) it.packages + pkg else it.packages - pkg) }
            }
        }
    }
}
