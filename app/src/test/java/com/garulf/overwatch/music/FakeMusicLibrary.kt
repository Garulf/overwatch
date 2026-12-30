package com.garulf.overwatch.music

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

internal class FakeMusicLibrary(private val shelves: Map<String, List<MusicItem>> = emptyMap()) : MusicLibrary {
    var found = listOf(MusicPlayer("tv", "Den TV", available = true))
    var failure: MusicFailure? = null
    val played = mutableListOf<Pair<String, MusicPlay>>()
    val asked = mutableListOf<MusicView>()

    override fun items(view: MusicView): Flow<List<MusicItem>> = flow {
        asked += view
        failure?.let { throw it }
        emit(shelves[if (view is MusicView.Inside) view.item.uri else (view as MusicView.Shelf).shelf.name].orEmpty())
    }

    override suspend fun about(item: MusicItem): String? = "About ${item.name}"
    override suspend fun players(): List<MusicPlayer> = found
    override suspend fun play(player: String, play: MusicPlay) {
        played += player to play
    }
}

internal fun musicItem(kind: MusicKind, id: String, name: String = id, artist: String? = null, picture: MusicPicture? = null, number: Int = 0) =
    MusicItem(
        kind, id, "library", "library://${kind.wire}/$id", name, artist = artist, picture = picture, number = number,
        seconds = 200.takeIf { kind == MusicKind.SONG },
    )
