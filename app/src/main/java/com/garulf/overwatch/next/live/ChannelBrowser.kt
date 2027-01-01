package com.garulf.overwatch.next.live

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.garulf.overwatch.plex.live.LiveChannel
import com.garulf.overwatch.plex.live.player.LiveList

/**
 * Looks through channels while another one plays. It starts on [watched] in the list that channel was picked from.
 * [cursor] has no end in either direction, because a list goes round.
 */
@Stable
internal class ChannelBrowser(lists: List<LiveList>, among: List<LiveChannel>, watched: LiveChannel) {
    var lists by mutableStateOf(lists)
    var list by mutableStateOf(lists.firstOrNull { it.channels == among } ?: lists.first())
        private set
    var cursor by mutableIntStateOf(list.placeOf(watched))
        private set

    /** Steps taken in this list. It is 0 until the person has moved, and again after changing to another list. */
    var steps by mutableIntStateOf(0)
        private set
    val selected: LiveChannel get() = at(cursor)

    fun at(place: Int): LiveChannel = list.channels[place.mod(list.channels.size)]

    fun step(by: Int) {
        cursor += by
        steps++
    }

    /** Goes to the list beside this one and stays on the same channel when that list has it. */
    fun turn(by: Int) {
        val next = lists.getOrNull(lists.indexOfFirst { it.title == list.title } + by) ?: return
        val channel = selected
        list = next
        cursor = next.placeOf(channel)
        steps = 0
    }

    private fun LiveList.placeOf(channel: LiveChannel) = channels.indexOfFirst { it.id == channel.id }.coerceAtLeast(0)
}
