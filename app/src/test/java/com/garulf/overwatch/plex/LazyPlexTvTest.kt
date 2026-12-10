package com.garulf.overwatch.plex

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LazyPlexTvTest {
    @Test
    fun delegateIsBuiltOnFirstUse() = runTest {
        var built = 0
        val lazyTv = LazyPlexTv {
            built++
            object : PlexTvApi {
                override suspend fun createPin() = error("unused")
                override suspend fun pollPin(id: Long) = error("unused")
                override suspend fun homeUsers(accountToken: String): List<PlexHomeUser> = error("unused")
                override suspend fun switchUser(accountToken: String, uuid: String, pin: String?): String = error("unused")
                override suspend fun resources(accountToken: String) = emptyList<PlexResource>()
            }
        }
        assertEquals(0, built)
        lazyTv.resources("t")
        lazyTv.resources("t")
        assertEquals(1, built)
    }
}
