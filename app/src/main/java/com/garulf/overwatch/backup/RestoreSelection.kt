package com.garulf.overwatch.backup

import kotlinx.serialization.Serializable

@Serializable
enum class RestoreCategory(val label: String) {
    APPEARANCE("Appearance and display"),
    INTEGRATIONS("Integrations"),
    REMOTE("Remote buttons"),
    HOME("Home and apps"),
    NOTIFICATIONS("Notifications"),
    PROFILES("Profiles"),
}

sealed interface RestoreSelection {
    data object Full : RestoreSelection
    data class Only(val categories: Set<RestoreCategory>) : RestoreSelection

    operator fun contains(category: RestoreCategory) = when (this) {
        Full -> true
        is Only -> category in categories
    }
}

data class RestoreRequest(val preview: DecodeResult.Ok, val selection: RestoreSelection)

data class RestoreOption(
    val category: RestoreCategory,
    val detail: String,
    val unavailable: String? = null,
)

const val SELECT_CATEGORIES = "Choose at least one available category."
const val REVIEW_BACKUP = "This backup or this TV's profiles changed. Preview the backup again."
const val SELECTIVE_NOTE = "Choosing categories keeps the profile list, sign-ins, keys, Plex connection and TV sync setting."

data class RestoreOptions(
    val fullUnavailable: String?,
    val fullDetail: String,
    val categories: List<RestoreOption>,
    val initial: RestoreSelection,
    internal val localIds: Set<String>,
) {
    fun refusal(selection: RestoreSelection): String? = when (selection) {
        RestoreSelection.Full -> fullUnavailable
        is RestoreSelection.Only -> {
            if (selection.categories.isEmpty()) SELECT_CATEGORIES
            else categories.firstOrNull { it.category in selection && it.unavailable != null }?.unavailable
        }
    }
}

internal fun BackupFile.restoreOptions(
    profileImportAllowed: Boolean = true,
    remoteAvailable: Boolean = true,
    localIds: Set<String> = profiles.mapTo(mutableSetOf()) { it.id },
): RestoreOptions {
    val separate = !profileImportAllowed
    val matches = profiles.map { it.id }.toSet().intersect(localIds).size
    val matching = if (matches == 1) "1 matching profile" else "$matches matching profiles"
    val unavailable = if (separate) "Full import is unavailable while this TV uses separate Android users." else null
    val integrations = buildList {
        add("Weather")
        if (launcher.builtInPlexPlayer != null) add("Plex player")
        if (schemaVersion >= 3) add("gaming PC")
        if (launcher.streaming != null) add("streaming")
        if (!separate && schemaVersion >= 3) {
            val personal = if (schemaVersion >= 4) "Steam IDs and manual YouTube channels" else "Steam IDs"
            add("$personal for $matching")
        }
    }
    val options = listOf(
        RestoreOption(RestoreCategory.APPEARANCE, "Effects, Recent art, sounds, scale, screen size and status bar"),
        RestoreOption(RestoreCategory.INTEGRATIONS, integrations.joinToString(", ")),
        RestoreOption(
            RestoreCategory.REMOTE,
            if (separate) "Shared buttons and the personal binding switch. Personal bindings stay on this TV."
            else "Defaults, personal binding switch and bindings for matching profiles",
            when {
                remote == null -> "This backup has no remote bindings."
                !remoteAvailable -> "Restore shared remote buttons from the TV owner's Android user."
                else -> null
            },
        ),
        RestoreOption(
            RestoreCategory.HOME,
            "App order" + (if (steamArtPins != null) " and Steam artwork" else "") +
                if (separate) ". Each Android user keeps their app preferences."
                else ". Pins, hidden apps and play defaults for $matching.",
        ),
        RestoreOption(
            RestoreCategory.NOTIFICATIONS, "Toasts and muted notifications",
            if (launcher.showToasts == null && launcher.mutedNotices == null) "This backup has no notification settings." else null,
        ),
        RestoreOption(
            RestoreCategory.PROFILES, "Names, avatars, colors and PINs for $matching, plus picker and access settings",
            when {
                separate -> "Separate Android users keep their profiles, access settings and sign-ins."
                schemaVersion < 5 -> "This backup predates profile settings."
                matches == 0 -> "No profile IDs in this backup match this TV."
                else -> null
            },
        ),
    )
    val initial = when {
        undoCategories != null -> RestoreSelection.Only(
            options.filter { it.unavailable == null && it.category in undoCategories }.map { it.category }.toSet(),
        )
        separate -> RestoreSelection.Only(emptySet())
        else -> RestoreSelection.Full
    }
    val people = if (schemaVersion >= 5) "Replaces profiles and removes people missing from the backup." else "Keeps the current profile list."
    val credentials = if (secrets != null) "Replaces saved sign-ins and keys." else "No sign-ins or keys in this file."
    return RestoreOptions(unavailable, "$people $credentials", options, initial, localIds)
}
