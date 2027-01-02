package com.garulf.overwatch.plex.live

import android.content.SharedPreferences
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** One person's favorite channels on this TV, by [LiveChannel.id]. */
internal class LiveFavorites(private val store: SharedPreferences, private val profile: ProfileId) {
    private val chosen = MutableStateFlow(store.getStringSet(profile.value, null).orEmpty().toSet())
    val ids: StateFlow<Set<String>> = chosen.asStateFlow()

    fun toggle(id: String) {
        val next = if (id in chosen.value) chosen.value - id else chosen.value + id
        chosen.value = next
        store.edit().putStringSet(profile.value, next).apply()
    }

    fun forget() {
        chosen.value = emptySet()
        store.edit().remove(profile.value).apply()
    }
}
