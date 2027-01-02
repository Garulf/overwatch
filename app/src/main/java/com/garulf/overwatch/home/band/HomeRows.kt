package com.garulf.overwatch.home.band

/** What tells one row below Recent from another. */
interface BandRowId {
    val name: String
    val heading: String
}

/** A themed movie row. Unlike a [BandRowKind] it comes and goes by the hour, so it is never saved in the row order. */
data class ThemedRowId(val key: String, override val heading: String) : BandRowId {
    override val name get() = "themed:$key"
}

/** [LIVE] and [APPS] load their own cards. */
enum class BandRowKind(override val heading: String) : BandRowId {
    LIVE("On Now"),
    WHATS_NEW("What's New"),
    RECOMMENDED("Recommended"),
    WATCH_LATER("Watch Later"),
    APPS("Apps"),
    SHORTCUTS("Shortcuts"),
    SAVED_VIEW("Saved movies"),
    FINISH("Finish Watching"),
    REDISCOVER("Rediscover"),
    RELEASES("Recent Releases");

    companion object {
        val standard = entries.takeWhile { it != SHORTCUTS }
    }
}

enum class RowSource(val row: BandRowKind, val label: String) {
    NEW_PLEX(BandRowKind.WHATS_NEW, "New on Plex"),
    NEW_YOUTUBE(BandRowKind.WHATS_NEW, "YouTube uploads"),
    MOVIES(BandRowKind.RECOMMENDED, "Unwatched Plex movies"),
    GAMES(BandRowKind.RECOMMENDED, "Steam games"),
    VIDEOS(BandRowKind.RECOMMENDED, "YouTube recommendations"),
    SAVED_YOUTUBE(BandRowKind.WATCH_LATER, "Saved YouTube videos"),
    SAVED_PLEX(BandRowKind.WATCH_LATER, "Saved Plex movies and shows"),
    UNPINNED_APPS(BandRowKind.APPS, "Include unpinned apps"),
}

data class HomeRows(
    val order: List<BandRowKind> = BandRowKind.standard,
    val hidden: Set<BandRowKind> = emptySet(),
    val disabled: Set<RowSource> = emptySet(),
    val layout: PersonalLayout = PersonalLayout(),
) {
    fun add(row: BandRowKind) = copy(order = (order + row).distinct(), hidden = hidden - row)

    fun includes(source: RowSource): Boolean = source.row !in hidden && source !in disabled

    /** Counts only the rows that aren't [unlisted], because nobody can see the others go by. */
    fun move(row: BandRowKind, by: Int, unlisted: Set<BandRowKind> = emptySet()): HomeRows {
        val listed = order - unlisted
        val index = listed.indexOf(row)
        val neighbor = listed.getOrNull(index + by)
        if (index < 0 || neighbor == null || by == 0) return this
        return copy(order = (order - row).toMutableList().apply {
            add(indexOf(neighbor) + if (by > 0) 1 else 0, row)
        })
    }

    fun show(row: BandRowKind, visible: Boolean): HomeRows =
        copy(hidden = if (visible) hidden - row else hidden + row)

    fun enable(source: RowSource, enabled: Boolean): HomeRows =
        copy(disabled = if (enabled) disabled - source else disabled + source)
}
