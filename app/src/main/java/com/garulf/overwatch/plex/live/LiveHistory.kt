package com.garulf.overwatch.plex.live

import android.content.SharedPreferences
import com.garulf.overwatch.profile.ProfileId
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal const val CHANNELS_REMEMBERED = 8
private const val SEPARATOR = "\n"

/** The channels one person watched last on this TV, newest first, by [LiveChannel.id]. */
internal class LiveHistory(private val store: SharedPreferences, private val profile: ProfileId) {
    private val latest = MutableStateFlow(store.getString(profile.value, null).orEmpty().split(SEPARATOR).filter { it.isNotEmpty() })
    val ids: StateFlow<List<String>> = latest.asStateFlow()

    fun watched(id: String) {
        val next = (listOf(id) + (latest.value - id)).take(CHANNELS_REMEMBERED)
        latest.value = next
        store.edit().putString(profile.value, next.joinToString(SEPARATOR)).apply()
    }

    fun forget() {
        latest.value = emptyList()
        store.edit().remove(profile.value).apply()
    }
}
