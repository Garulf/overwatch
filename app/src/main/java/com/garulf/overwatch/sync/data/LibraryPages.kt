package com.garulf.overwatch.sync.data

import com.garulf.overwatch.sync.BINDER_LIMIT
import com.garulf.overwatch.sync.lan.MAX_FRAME_BYTES
import kotlinx.serialization.json.Json
import okio.utf8Size

internal const val MAX_PAYLOAD = 1_048_576
internal const val MAX_GROUP_FIELDS = 4096
private const val ENVELOPE_RESERVE = 8192

internal class SyncPage(val payload: String, val offset: Int)

/** Page only the wire copy. The journal must observe every library entry, including removals, on every capture. */
internal class LibraryPages {
    private val offsets = mutableMapOf<String, Int>()

    fun next(destination: String, packet: SyncPacket, retryOffset: Int? = null): SyncPage {
        val groups = packet.groups.mapValues { (_, fields) ->
            fields.filterNotTo(linkedMapOf()) { isLibraryKey(it.key) }
        }
        val entries = packet.groups.flatMap { (id, fields) ->
            fields.keys.filter(::isLibraryKey).sorted().map { id to it }
        }
        val page = SyncPacket(packet.schema, groups, packet.retired, packet.personalOnly)
        val base = Json.encodeToString(page)
        require(base.length <= MAX_PAYLOAD)
        val offset = offsets.remove(destination)
        val start = (retryOffset ?: offset)?.takeIf { it in entries.indices } ?: 0
        if (entries.isEmpty()) return SyncPage(base, start)

        // A poll or view may contain both a routed packet and a personal snapshot, each quoted as JSON.
        val baseSize = wireSize(base, packet.personalOnly)
        val limit = if (packet.personalOnly) {
            maxOf(BINDER_LIMIT / 2L, baseSize + 2 * ENVELOPE_RESERVE).coerceAtMost(BINDER_LIMIT.toLong())
        } else MAX_FRAME_BYTES.toLong()
        var wireRoom = limit - ENVELOPE_RESERVE - baseSize
        var room = MAX_PAYLOAD - base.length
        if (wireRoom <= 0 || room <= 0) return SyncPage(base, start)
        var added = false
        for (index in start until entries.size) {
            val (id, key) = entries[index]
            val fields = groups.getValue(id)
            val field = packet.groups.getValue(id).getValue(key)
            // The braces of a one-entry map conservatively cover the separating comma.
            val entry = Json.encodeToString(mapOf(key to field))
            val size = wireSize(entry, packet.personalOnly)
            if (fields.size >= MAX_GROUP_FIELDS || entry.length > room || size > wireRoom) {
                if (!added) continue
                offsets[destination] = index
                break
            }
            fields[key] = field
            room -= entry.length
            wireRoom -= size
            added = true
        }
        return SyncPage(if (added) Json.encodeToString(page) else base, start)
    }

    private fun wireSize(raw: String, personalOnly: Boolean): Long {
        val escaped = raw.count { it == '"' || it == '\\' }
        return (if (personalOnly) raw.length.toLong() else raw.utf8Size()) + escaped
    }

    fun forget(destination: String) {
        offsets.remove(destination)
    }
}
