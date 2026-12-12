package com.garulf.overwatch.data

class FakeOwnEventDao : OwnEventDao {
    private val rows = linkedMapOf<String, OwnEventEntity>()

    override suspend fun all(): List<OwnEventEntity> = rows.values.sortedByDescending { it.postedAt }

    override suspend fun upsert(event: OwnEventEntity) {
        rows[event.key] = event
    }

    override suspend fun markAllSeen(at: Long) {
        rows.replaceAll { _, row -> if (row.firstSeenAt == null) row.copy(firstSeenAt = at) else row }
    }

    override suspend fun deleteSeenAtOrBefore(cutoff: Long) {
        rows.values.removeAll { row -> row.firstSeenAt?.let { it <= cutoff } == true }
    }

    override suspend fun keepNewest(keep: Int) {
        val kept = all().take(keep).map { it.key }.toSet()
        rows.keys.retainAll(kept)
    }
}
