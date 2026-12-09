package com.garulf.overwatch.apps

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppRepositoryTest {
    private class FakeSource(var items: List<LaunchableApp>) : AppSource {
        override fun query() = items
    }

    private fun app(pkg: String) = LaunchableApp(pkg, "$pkg.Main", pkg, true)

    @Test
    fun uninstalledAppsDropOut() = runTest {
        val source = FakeSource(listOf(app("a"), app("b")))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(source, TestScope(dispatcher), dispatcher)

        repository.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), repository.apps.value.map { it.packageName })

        source.items = listOf(app("a"))
        repository.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a"), repository.apps.value.map { it.packageName })
    }
}
