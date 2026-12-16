package com.garulf.overwatch.web.registry

import com.garulf.overwatch.plex.HomeUsersResult
import com.garulf.overwatch.plex.LinkResult
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.ProfileChange
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.ui.HiddenApp
import com.garulf.overwatch.settings.ui.SettingsCategory
import com.garulf.overwatch.settings.ui.plexUserValue
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

private typealias ProfileBody = suspend (EntryContext, JsonObject) -> ActionResult

private val PIN_FORMAT = Regex("\\d{4}")
private const val BAD_PIN = "Choose a 4-digit PIN."
private const val NO_PLEX_SIGN_IN = "Sign in to Plex in Integrations first."
private const val PLEX_UNREACHABLE = "Couldn't reach plex.tv."
private const val OWNER_STAYS = "The owner can't be removed."
private const val SEPARATE_DATA_FIRST = "Delete this person's separate app data on the TV first."

fun requiresUnlock(entry: SettingEntry, person: ProfileId, active: ProfileId): Boolean =
    entry.scope == Scope.PERSON && person != active

private fun profileJson(profile: Profile, active: ProfileId) = buildJsonObject {
    put("id", profile.id.value)
    put("name", profile.name)
    put("avatar", profile.avatar.name)
    put("accent", profile.accent.name)
    put("hasPin", profile.hasPin)
    put("plexUser", plexUserValue(profile))
    put("active", profile.id == active)
}

private fun profileAction(
    run: suspend (EntryContext, Profile, JsonObject) -> ActionResult,
): ProfileBody = { ctx, args ->
    val id = args.text("id")
    val profile = id?.let { wanted -> ctx.actions.profiles.profiles.first().firstOrNull { it.id.value == wanted } }
    if (profile == null) ActionResult.Stale else run(ctx, profile, args)
}

private fun change(result: ProfileChange): ActionResult = when (result) {
    is ProfileChange.Done -> ActionResult.Ok(buildJsonObject { put("id", result.profile.id.value) })
    is ProfileChange.Invalid -> ActionResult.Invalid(result.message)
}

private val addProfile: ProfileBody = { ctx, args ->
    val name = args.text("name")
    if (name == null) ActionResult.Invalid("Expected a name.") else change(ctx.actions.profiles.add(name))
}

private val renameProfile = profileAction { ctx, profile, args ->
    val name = args.text("name")
    if (name == null) ActionResult.Invalid("Expected a name.") else change(ctx.actions.profiles.rename(profile.id, name))
}

private val setAvatar = profileAction { ctx, profile, args ->
    val art = AvatarArt.entries.firstOrNull { it.name == args.text("art") }
    if (art == null) {
        ActionResult.Invalid("Not one of the listed avatars.")
    } else {
        ctx.actions.profiles.setAvatar(profile.id, art)
        ActionResult.Ok()
    }
}

private val setAccent = profileAction { ctx, profile, args ->
    val color = AccentColor.entries.firstOrNull { it.name == args.text("color") }
    if (color == null) {
        ActionResult.Invalid("Not one of the listed colors.")
    } else {
        ctx.actions.profiles.setAccent(profile.id, color)
        ActionResult.Ok()
    }
}

private val setPin = profileAction { ctx, profile, args ->
    val pin = args.text("pin")
    if (pin == null || !PIN_FORMAT.matches(pin)) {
        ActionResult.Invalid(BAD_PIN)
    } else {
        ctx.actions.profiles.setPin(profile.id, pin)
        ActionResult.Ok()
    }
}

private val removePin = profileAction { ctx, profile, _ ->
    ctx.actions.profiles.removePin(profile.id)
    ActionResult.Ok()
}

private val removeProfile = profileAction { ctx, profile, _ ->
    val separate = ctx.actions.profiles.androidUsers?.linked?.value?.contains(profile.id) == true
    when {
        profile.id.isOwner -> ActionResult.Invalid(OWNER_STAYS)
        separate -> ActionResult.Invalid(SEPARATE_DATA_FIRST)
        else -> {
            ctx.actions.profiles.remove(profile.id)
            ActionResult.Ok()
        }
    }
}

private val plexUsers: ProfileBody = { ctx, _ ->
    when (val result = ctx.actions.profiles.plexUsers()) {
        is HomeUsersResult.Ok -> ActionResult.Ok(
            buildJsonArray {
                result.users.forEach { user ->
                    add(
                        buildJsonObject {
                            put("id", user.uuid)
                            put("title", user.title)
                            put("admin", user.admin)
                            put("protected", ctx.actions.profiles.requiresPlexPin(user))
                        },
                    )
                }
            },
        )
        HomeUsersResult.NotSignedIn -> ActionResult.Invalid(NO_PLEX_SIGN_IN)
        HomeUsersResult.Unreachable -> ActionResult.Invalid(PLEX_UNREACHABLE)
    }
}

private val linkPlex = profileAction { ctx, profile, args ->
    val users = ctx.actions.profiles.plexUsers()
    val user = (users as? HomeUsersResult.Ok)?.users?.firstOrNull { it.uuid == args.text("userId") }
    when {
        users == HomeUsersResult.NotSignedIn -> ActionResult.Invalid(NO_PLEX_SIGN_IN)
        users == HomeUsersResult.Unreachable -> ActionResult.Invalid(PLEX_UNREACHABLE)
        user == null -> ActionResult.Invalid("That Plex user is not on this account.")
        ctx.actions.profiles.requiresPlexPin(user) && args.text("pin").isNullOrBlank() -> ActionResult.Invalid("Enter ${user.title}'s Plex PIN.")
        else -> when (ctx.actions.profiles.linkPlex(profile.id, user, args.text("pin"))) {
            LinkResult.Linked -> ActionResult.Ok()
            LinkResult.WrongPin -> ActionResult.Invalid("Plex didn't accept that PIN.")
            LinkResult.NotSignedIn -> ActionResult.Invalid(NO_PLEX_SIGN_IN)
            LinkResult.Unreachable -> ActionResult.Invalid(PLEX_UNREACHABLE)
        }
    }
}

private val unlinkPlex = profileAction { ctx, profile, _ ->
    ctx.actions.profiles.unlinkPlex(profile.id)
    ActionResult.Ok()
}

private fun profileListEntry() = SettingEntry(
    id = "profiles.list",
    category = SettingsCategory.PROFILES,
    label = "People on this TV",
    gate = Gate.OWNER,
    scope = Scope.DEVICE,
    kind = Kind.ListOf(
        listOf("add", "rename", "avatar", "accent", "setPin", "removePin", "remove", "plexUsers", "linkPlex", "unlinkPlex"),
    ),
    covers = setOf(
        "settings.profiles", "profiles.profiles", "profiles.add", "profiles.rename", "profiles.setAvatar", "profiles.setAccent",
        "profiles.setPin", "profiles.removePin", "profiles.remove", "profiles.plexUsers", "profiles.linkPlex", "profiles.unlinkPlex",
        "profiles.managedSecondary",
    ),
    read = { ctx ->
        combine(ctx.actions.profiles.profiles, ctx.activeProfile) { people, active ->
            buildJsonArray { people.forEach { add(profileJson(it, active)) } }
        }.json { it }
    },
    actions = mapOf(
        "add" to addProfile,
        "rename" to renameProfile,
        "avatar" to setAvatar,
        "accent" to setAccent,
        "setPin" to setPin,
        "removePin" to removePin,
        "remove" to removeProfile,
        "plexUsers" to plexUsers,
        "linkPlex" to linkPlex,
        "unlinkPlex" to unlinkPlex,
    ),
)

private fun hiddenRows(apps: List<HiddenApp>) = buildJsonArray {
    apps.forEach { add(buildJsonObject { put("package", it.packageName); put("label", it.label) }) }
}

private fun hiddenAppsEntry(
    hiddenApps: (ProfileId) -> Flow<List<HiddenApp>>,
    unhide: suspend (ProfileId, String) -> Unit,
) = SettingEntry(
    id = "homeRows.hidden",
    category = SettingsCategory.HOME_ROWS,
    label = "Hidden apps",
    gate = Gate.OWNER,
    scope = Scope.PERSON,
    kind = Kind.ListOf(listOf("unhide")),
    covers = setOf("unhide"),
    read = { ctx -> hiddenApps(ctx.person).map(::hiddenRows).json { it } },
    actions = mapOf(
        "unhide" to { ctx, args ->
            val pkg = args.text("package")?.takeIf { it.isNotBlank() }
            if (pkg == null) {
                ActionResult.Invalid("Unknown app.")
            } else {
                unhide(ctx.person, pkg)
                ActionResult.Ok()
            }
        },
    ),
)

fun profileEntries(
    hiddenApps: (ProfileId) -> Flow<List<HiddenApp>>,
    unhide: suspend (ProfileId, String) -> Unit,
): List<SettingEntry> = listOf(profileListEntry(), hiddenAppsEntry(hiddenApps, unhide))
