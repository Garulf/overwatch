package com.garulf.overwatch.profile

import kotlinx.serialization.Serializable

enum class AvatarArt(val label: String, val top: Long, val bottom: Long, val ink: Long) {
    ORBIT("Orbit", 0xFF0A1430, 0xFF1D4F9A, 0xFF8FD0FF),
    SUN("Sun", 0xFF2A0F0A, 0xFFA8401A, 0xFFFFD07A),
    MOUNTAINS("Mountains", 0xFF08201A, 0xFF2F7A4A, 0xFFC8FF9A),
    LANTERNS("Lanterns", 0xFF1E0A2A, 0xFF6A2A8A, 0xFFFFB3F0),
    WAVES("Waves", 0xFF06243A, 0xFF0F6F86, 0xFFFFD27A),
    AURORA("Aurora", 0xFF04121C, 0xFF0D4A4F, 0xFF7DFFCF),
    CITY("City", 0xFF0A0F22, 0xFF3A0F3D, 0xFFFF5F9E),
    EMBER("Ember", 0xFF1D0B2E, 0xFF6B1F4F, 0xFFFFCF5A),
}

enum class AccentColor(val label: String, val argb: Long) {
    BLUE("Blue", 0xFF1A9FFF),
    ORANGE("Orange", 0xFFFF8A3D),
    GREEN("Green", 0xFF59BF40),
    PURPLE("Purple", 0xFFC86BFF),
    PINK("Pink", 0xFFFF5C7A),
    YELLOW("Yellow", 0xFFE8C547),
}

@Serializable
data class PlexUserLink(val id: Long, val uuid: String, val title: String, val admin: Boolean)

data class Profile(
    val id: ProfileId,
    val name: String,
    val avatar: AvatarArt,
    val accent: AccentColor,
    val pinHash: String?,
    val plexUser: PlexUserLink?,
) {
    val hasPin: Boolean get() = pinHash != null

    override fun toString(): String =
        "Profile(id=$id, name=$name, avatar=$avatar, accent=$accent, pinHash=${maskedPinHash(pinHash)}, plexUser=$plexUser)"
}

val OWNER_SEED = Profile(OWNER_PROFILE, "Owner", AvatarArt.ORBIT, AccentColor.BLUE, pinHash = null, plexUser = null)
const val MAX_PROFILES = 6
const val MAX_NAME_LENGTH = 20

@Serializable
data class StoredProfile(
    val id: String,
    val name: String,
    val avatar: String,
    val accent: String,
    val pinHash: String? = null,
    val plexUser: PlexUserLink? = null,
) {
    override fun toString(): String =
        "StoredProfile(id=$id, name=$name, avatar=$avatar, accent=$accent, pinHash=${maskedPinHash(pinHash)}, plexUser=$plexUser)"
}

private fun maskedPinHash(pinHash: String?) = if (pinHash == null) "null" else "***"

fun Profile.toStored() = StoredProfile(id.value, name, avatar.name, accent.name, pinHash, plexUser)

fun StoredProfile.toProfile(): Profile? {
    if (id.isBlank() || name.isBlank()) return null
    return Profile(
        id = ProfileId(id),
        name = name,
        avatar = AvatarArt.entries.firstOrNull { it.name == avatar } ?: AvatarArt.ORBIT,
        accent = AccentColor.entries.firstOrNull { it.name == accent } ?: AccentColor.BLUE,
        pinHash = pinHash,
        plexUser = plexUser,
    )
}

fun normalizeProfiles(list: List<Profile>): List<Profile> {
    val unique = list.distinctBy { it.id }
    val owner = unique.firstOrNull { it.id.isOwner } ?: OWNER_SEED
    return (listOf(owner) + unique.filterNot { it.id.isOwner }).take(MAX_PROFILES)
}

sealed interface NameCheck {
    data class Ok(val name: String) : NameCheck
    data class Invalid(val message: String) : NameCheck
}

fun checkName(text: String, others: List<Profile>): NameCheck {
    val name = text.trim()
    return when {
        name.isEmpty() -> NameCheck.Invalid("Enter a name.")
        name.length > MAX_NAME_LENGTH -> NameCheck.Invalid("That name is too long.")
        others.any { it.name.equals(name, ignoreCase = true) } ->
            NameCheck.Invalid("Someone on this TV already has that name.")
        else -> NameCheck.Ok(name)
    }
}

fun initialOf(name: String): String {
    val codePoint = name.codePoints().filter { Character.isLetterOrDigit(it) }.findFirst()
    return if (codePoint.isPresent) String(Character.toChars(codePoint.asInt)).uppercase() else "?"
}
