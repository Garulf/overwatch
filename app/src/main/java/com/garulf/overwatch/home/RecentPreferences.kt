package com.garulf.overwatch.home

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.garulf.overwatch.plex.PlexKind
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.shelf.MediaShelfEntry
import com.garulf.overwatch.shelf.ResumeShelfEntry
import com.garulf.overwatch.shelf.ShelfItem
import java.io.IOException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class RecentPreferences(
    val resumePlex: Boolean = true,
    val dismissed: Map<String, Long> = emptyMap(),
) {
    internal fun visible(item: ShelfItem): Boolean {
        val previous = dismissed[item.dismissalKey] ?: return true
        return (item.lastUsedAt ?: 0L) > previous
    }
}

internal val MediaShelfEntry.canResume: Boolean
    get() = (item.kind == PlexKind.MOVIE || item.kind == PlexKind.EPISODE) &&
        item.viewOffsetMs > 0 && (item.durationMs?.takeIf { it > 0 } ?: Long.MAX_VALUE) > item.viewOffsetMs

private val ShelfItem.dismissalKey: String
    get() = if (this is ResumeShelfEntry) "offer:${card.id}" else itemKey

private fun Set<String>.dismissals() = mapNotNull { entry ->
    val used = entry.substringBefore(':').toLongOrNull() ?: return@mapNotNull null
    entry.substringAfter(':') to used
}.toMap()

internal class RecentStore(private val data: DataStore<Preferences>) {
    private fun resume(profile: ProfileId) = booleanPreferencesKey("recent_resume:${profile.value}")
    private fun removed(profile: ProfileId) = stringSetPreferencesKey("recent_removed:${profile.value}")

    fun observe(profile: ProfileId) = data.data.catch {
        if (it !is IOException) throw it
        emit(emptyPreferences())
    }.map { prefs ->
        RecentPreferences(prefs[resume(profile)] ?: true, prefs[removed(profile)].orEmpty().dismissals())
    }.distinctUntilChanged()

    suspend fun setResume(profile: ProfileId, enabled: Boolean) {
        data.edit { it[resume(profile)] = enabled }
    }

    suspend fun dismiss(profile: ProfileId, item: ShelfItem) {
        data.edit { prefs ->
            val key = removed(profile)
            val saved = prefs[key].orEmpty().dismissals().toMutableMap()
            val matched = (item as? ResumeShelfEntry)?.matched
            for (entry in listOfNotNull(item, matched)) {
                saved[entry.dismissalKey] = entry.lastUsedAt ?: 0L
            }
            prefs[key] = saved.mapTo(mutableSetOf()) { (id, used) -> "$used:$id" }
        }
    }

    suspend fun restore(profile: ProfileId) {
        data.edit { it.remove(removed(profile)) }
    }

    suspend fun forget(profile: ProfileId) {
        data.edit {
            it.remove(resume(profile))
            it.remove(removed(profile))
        }
    }
}
