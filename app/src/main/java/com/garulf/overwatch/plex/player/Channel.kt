package com.garulf.overwatch.plex.player

import android.content.Intent
import kotlin.random.Random

internal const val PROGRAMS = "channelPrograms"
internal const val SPOTS = "channelCommercials"
internal const val SERIES = "channelSeries"

internal class Channel(
    programs: List<Long>,
    private val commercials: List<Long>,
    val series: Boolean,
    private val random: Random = Random.Default,
) {
    private val titles = programs.distinct() - commercials.toSet()
    private var remaining = emptyList<Long>().iterator()
    private var last: Long? = null
    private var breakDue = false

    fun advance(): Long? {
        if (titles.isEmpty()) return null
        if (breakDue) {
            breakDue = false
            return commercials.random(random)
        }
        if (!remaining.hasNext()) {
            val cycle = titles.shuffled(random).toMutableList()
            if (cycle.size > 1 && cycle.first() == last) cycle.add(cycle.removeAt(0))
            remaining = cycle.iterator()
        }
        breakDue = commercials.isNotEmpty()
        return remaining.next().also { last = it }
    }
}

internal fun Intent.channel(): Channel? = getLongArrayExtra(PROGRAMS)?.let {
    Channel(it.toList(), getLongArrayExtra(SPOTS)?.toList().orEmpty(), getBooleanExtra(SERIES, false))
}
