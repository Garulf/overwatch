package com.garulf.overwatch.web.registry

import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.update.UpdateChannel
import com.garulf.overwatch.update.UpdateInterval
import com.garulf.overwatch.update.ui.UPDATE_INTERVAL_HINT
import com.garulf.overwatch.update.ui.updateStatusText
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val channels = listOf(
    Kind.Option(UpdateChannel.STABLE.name, "Stable"),
    Kind.Option(UpdateChannel.BETA.name, "Beta"),
)

private val intervals = UpdateInterval.entries.map { Kind.Option(it.name, it.label) }

private fun runAction(run: (EntryContext) -> Unit): suspend (EntryContext, JsonObject) -> ActionResult = { ctx, _ ->
    run(ctx)
    ActionResult.Ok()
}

private fun statusEntry() = SettingEntry(
    id = "system.updates.status",
    category = SettingsCategory.SYSTEM,
    label = "Software updates",
    gate = Gate.NONE,
    scope = Scope.DEVICE,
    kind = Kind.Info,
    covers = setOf("updates.state", "updates.checkNow", "updates.applyFromPhone"),
    read = { ctx -> ctx.actions.updates.state.json { JsonPrimitive(updateStatusText(it)) } },
    actions = mapOf(
        "check" to runAction { it.actions.updates.checkNow() },
        "apply" to runAction { it.actions.updates.applyFromPhone() },
    ),
)

private fun channelEntry() = SettingEntry(
    id = "system.updates.channel",
    category = SettingsCategory.SYSTEM,
    label = "Update channel",
    gate = Gate.OWNER,
    scope = Scope.DEVICE,
    kind = Kind.Choice(channels),
    covers = setOf("updates.setChannel", "updates.prefs"),
    read = { ctx -> ctx.actions.updates.prefs.json { JsonPrimitive(it.channel.name) } },
    write = choiceWrite(channels) { ctx, choice -> ctx.actions.updates.setChannel(UpdateChannel.valueOf(choice)) },
)

private fun intervalEntry() = SettingEntry(
    id = "system.updates.interval",
    category = SettingsCategory.SYSTEM,
    label = "Update check interval",
    subtitle = UPDATE_INTERVAL_HINT,
    gate = Gate.OWNER,
    scope = Scope.DEVICE,
    kind = Kind.Choice(intervals),
    covers = setOf("updates.setInterval"),
    read = { ctx -> ctx.actions.updates.prefs.json { JsonPrimitive(it.interval.name) } },
    write = choiceWrite(intervals) { ctx, choice -> ctx.actions.updates.setInterval(UpdateInterval.valueOf(choice)) },
)

private fun autoInstallEntry() = SettingEntry(
    id = "system.updates.auto",
    category = SettingsCategory.SYSTEM,
    label = "Install updates automatically",
    gate = Gate.OWNER,
    scope = Scope.DEVICE,
    kind = Kind.Toggle,
    covers = setOf("updates.setAutoInstall"),
    read = { ctx -> ctx.actions.updates.prefs.json { JsonPrimitive(it.autoInstall) } },
    write = toggleWrite { ctx, on -> ctx.actions.updates.setAutoInstall(on) },
)

fun updateEntries(): List<SettingEntry> = listOf(statusEntry(), channelEntry(), intervalEntry(), autoInstallEntry())
