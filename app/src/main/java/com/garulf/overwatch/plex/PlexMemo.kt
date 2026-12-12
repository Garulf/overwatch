package com.garulf.overwatch.plex

/** A small in-memory LRU of per-profile values, each kept for at most [maxAgeMs]. */
internal class PlexMemo<V>(private val capacity: Int, private val maxAgeMs: Long, private val clock: () -> Long) {
    private class Entry<V>(val value: V, val storedAt: Long)

    private val entries = object : LinkedHashMap<Pair<String, String>, Entry<V>>(capacity, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, String>, Entry<V>>) = size > capacity
    }

    @Synchronized
    fun get(profileId: String, key: String): V? {
        val entry = entries[profileId to key] ?: return null
        if (clock() - entry.storedAt < maxAgeMs) return entry.value
        entries.remove(profileId to key)
        return null
    }

    @Synchronized
    fun put(profileId: String, key: String, value: V) {
        entries[profileId to key] = Entry(value, clock())
    }

    @Synchronized
    fun clearProfile(profileId: String) {
        entries.keys.removeAll { it.first == profileId }
    }

    @Synchronized
    fun clear() = entries.clear()
}
