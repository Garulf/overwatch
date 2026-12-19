package com.garulf.overwatch.sync.data

import com.garulf.overwatch.profile.Profile
import kotlinx.serialization.json.Json

internal class ProfileName(val id: String, val here: Field, val there: Field, setup: SyncPreference) {
    val automatic = reconcile(NAME, here, there, setup)

    fun overlaps(other: ProfileName) =
        here.value.equals(other.there.value, ignoreCase = true) ||
            there.value.equals(other.here.value, ignoreCase = true) ||
            there.value.equals(other.there.value, ignoreCase = true)
}

internal fun mergeNames(
    profiles: List<Profile>,
    names: List<ProfileName>,
    origin: String,
    choice: SyncChoice?,
    conflicts: MutableList<SyncConflict>,
): Map<String, Field> = buildMap {
    val remaining = names.toMutableList()
    while (remaining.isNotEmpty()) {
        // Follow the entire chain of renames, including swaps and longer cycles.
        val group = mutableListOf(remaining.removeAt(0))
        while (true) {
            val next = remaining.firstOrNull { group.any(it::overlaps) } ?: break
            remaining.remove(next)
            group += next
        }
        val outside = profiles.filter { person -> group.none { it.id == person.id.value } }
        fun fits(select: (ProfileName) -> Field?): Boolean {
            val taken = outside.mapTo(sortedSetOf<String>(String.CASE_INSENSITIVE_ORDER)) { it.name }
            return group.all { name -> select(name)?.value?.let(taken::add) == true }
        }
        if (fits { it.automatic }) {
            for (name in group) put(name.id, checkNotNull(name.automatic))
            continue
        }
        val review = group.review().copy(nameTaken = !fits { it.there })
        if (choice == null || choice.conflict != review || (review.nameTaken && !choice.keepHere)) {
            conflicts += review
            continue
        }
        for (name in group) {
            val selected = if (choice.keepHere) name.here else name.there
            put(name.id, Field(selected.value, name.here.version.join(name.there.version).next(origin)))
        }
    }
}

private fun List<ProfileName>.review(): SyncConflict {
    val first = first()
    val review = conflict(first.id, first.here.value, NAME, first.here, first.there)
    if (size == 1) return review
    val revisions = map { it.id to listOf(it.here, it.there) }
    return review.copy(
        revision = digest(Json.encodeToString(revisions)),
        label = "Profile names",
        here = joinToString { requireNotNull(it.here.value) },
        there = joinToString { requireNotNull(it.there.value) },
    )
}
