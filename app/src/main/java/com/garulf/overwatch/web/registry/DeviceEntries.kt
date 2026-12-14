package com.garulf.overwatch.web.registry

import android.content.Intent
import android.provider.Settings
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.settings.ui.SettingsCategory
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

typealias OpenOnTv = (Intent) -> ActionResult

internal const val OPEN_ON_TV_FIRST = "Open Overwatch on the TV first."
internal const val COULD_NOT_OPEN = "Couldn't open that on the TV."

internal fun openAction(openOnTv: OpenOnTv, intent: () -> Intent): suspend (EntryContext, JsonObject) -> ActionResult =
    { _, _ -> openOnTv(intent()) }

private fun deviceEntry(
    id: String,
    label: String,
    covers: Set<String>,
    openOnTv: OpenOnTv,
    intent: () -> Intent,
) = SettingEntry(
    id = id,
    category = SettingsCategory.DEVICE,
    label = label,
    gate = Gate.OWNER,
    scope = Scope.DEVICE,
    kind = Kind.OnTv,
    covers = covers,
    read = { flowOf(buildJsonObject { }) },
    actions = mapOf("open" to openAction(openOnTv, intent)),
)

private fun notificationAccessEntry(openOnTv: OpenOnTv) = SettingEntry(
    id = "notifications.access",
    category = SettingsCategory.NOTIFICATIONS,
    label = "Notification access",
    gate = Gate.NONE,
    scope = Scope.DEVICE,
    kind = Kind.OnTv,
    covers = setOf("notifications.access", "notifications.openAccess"),
    read = { ctx -> ctx.actions.notifications.access.json { granted -> buildJsonObject { put("granted", granted) } } },
    actions = mapOf("open" to openAction(openOnTv) { notificationAccessIntent() }),
)

private fun notificationAccessIntent() = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

fun deviceEntries(openOnTv: OpenOnTv): List<SettingEntry> = listOf(
    notificationAccessEntry(openOnTv),
    deviceEntry("device.wifi", "Wi-Fi", emptySet(), openOnTv, SettingsIntents::wifi),
    deviceEntry("device.display", "Display", emptySet(), openOnTv, SettingsIntents::display),
    deviceEntry("device.sound", "Sound", emptySet(), openOnTv, SettingsIntents::sound),
    deviceEntry("device.all", "All settings", setOf("launchSettings"), openOnTv, SettingsIntents::all),
)
