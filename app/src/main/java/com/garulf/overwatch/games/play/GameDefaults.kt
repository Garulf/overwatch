package com.garulf.overwatch.games.play

import com.garulf.overwatch.data.PlayDefaultDao
import com.garulf.overwatch.data.RoomEnumDefaultStore
import kotlinx.coroutines.flow.Flow

interface GameDefaultStore {
    fun observe(profileId: String, key: String): Flow<GameOption?>
    suspend fun set(profileId: String, key: String, option: GameOption)
}

class RoomGameDefaultStore(dao: PlayDefaultDao) : GameDefaultStore {
    private val options = RoomEnumDefaultStore(dao, GameOption.entries)

    override fun observe(profileId: String, key: String): Flow<GameOption?> = options.observe(profileId, key)

    override suspend fun set(profileId: String, key: String, option: GameOption) = options.set(profileId, key, option)
}
