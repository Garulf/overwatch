package com.garulf.overwatch.profile

import com.garulf.overwatch.settings.SettingsStore
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

sealed interface ProfileChange {
    data class Done(val profile: Profile) : ProfileChange
    data class Invalid(val message: String) : ProfileChange
}

class ProfileRepository(
    private val settings: SettingsStore,
    private val session: ProfileSession,
    private val eraser: ProfileEraser,
    private val hasher: PinHasher,
    private val random: Random,
    private val compute: CoroutineDispatcher,
) {
    val profiles: Flow<List<Profile>> = settings.profiles

    suspend fun add(name: String): ProfileChange {
        var change: ProfileChange = ProfileChange.Invalid(LIMIT_MESSAGE)
        settings.updateProfiles { list ->
            if (list.size >= MAX_PROFILES) return@updateProfiles list
            when (val check = checkName(name, list)) {
                is NameCheck.Invalid -> {
                    change = ProfileChange.Invalid(check.message)
                    list
                }
                is NameCheck.Ok -> {
                    val added = Profile(
                        id = newProfileId(random, list.map { it.id.value }.toSet()),
                        name = check.name,
                        avatar = AvatarArt.entries.firstOrNull { art -> list.none { it.avatar == art } } ?: AvatarArt.entries.first(),
                        accent = AccentColor.entries.firstOrNull { color -> list.none { it.accent == color } } ?: AccentColor.entries.first(),
                        pinHash = null,
                        plexUser = null,
                    )
                    change = ProfileChange.Done(added)
                    list + added
                }
            }
        }
        return change
    }

    suspend fun rename(id: ProfileId, name: String): ProfileChange {
        var change: ProfileChange = ProfileChange.Invalid(UNKNOWN_MESSAGE)
        settings.updateProfiles { list ->
            val target = list.firstOrNull { it.id == id } ?: return@updateProfiles list
            when (val check = checkName(name, list - target)) {
                is NameCheck.Invalid -> {
                    change = ProfileChange.Invalid(check.message)
                    list
                }
                is NameCheck.Ok -> {
                    val renamed = target.copy(name = check.name)
                    change = ProfileChange.Done(renamed)
                    list.map { if (it.id == id) renamed else it }
                }
            }
        }
        return change
    }

    suspend fun setAvatar(id: ProfileId, avatar: AvatarArt) = edit(id) { it.copy(avatar = avatar) }

    suspend fun setAccent(id: ProfileId, accent: AccentColor) = edit(id) { it.copy(accent = accent) }

    suspend fun setPin(id: ProfileId, pin: String) {
        val hash = withContext(compute) { hasher.hash(pin) }
        edit(id) { it.copy(pinHash = hash) }
    }

    suspend fun removePin(id: ProfileId) = edit(id) { it.copy(pinHash = null) }

    suspend fun linkPlexUser(id: ProfileId, link: PlexUserLink?) = edit(id) { it.copy(plexUser = link) }

    suspend fun remove(id: ProfileId): Boolean {
        if (id.isOwner) return false
        eraser.erase(id)
        settings.updateProfiles { list -> list.filterNot { it.id == id } }
        if (session.active.value == id) session.setActive(OWNER_PROFILE)
        return true
    }

    suspend fun switchTo(id: ProfileId) = session.setActive(id)

    private suspend fun edit(id: ProfileId, change: (Profile) -> Profile) {
        settings.updateProfiles { list -> list.map { if (it.id == id) change(it) else it } }
    }

    private companion object {
        const val LIMIT_MESSAGE = "This TV has 6 people. Remove one first."
        const val UNKNOWN_MESSAGE = "That person is no longer on this TV."
    }
}
