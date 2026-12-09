package com.garulf.overwatch.apps

import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AppRepositoryTest {
    private class FakeSource(var items: List<LaunchableApp>) : AppSource {
        override fun query() = items
    }

    private class ScriptedSource(private val steps: List<() -> List<LaunchableApp>>) : AppSource {
        private val calls = AtomicInteger()
        override fun query() = steps[calls.getAndIncrement()]()
    }

    private fun app(pkg: String) = LaunchableApp(pkg, "$pkg.Main", pkg, true)

    @Test
    fun uninstalledAppsDropOut() = runTest {
        val source = FakeSource(listOf(app("a"), app("b")))
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(source, TestScope(dispatcher), dispatcher)

        repository.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b"), repository.apps.value.orEmpty().map { it.packageName })

        source.items = listOf(app("a"))
        repository.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a"), repository.apps.value.orEmpty().map { it.packageName })
    }

    @Test
    fun appsAreNullUntilFirstQuery() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val repository = AppRepository(FakeSource(emptyList()), TestScope(dispatcher), dispatcher)
        assertNull(repository.apps.value)
        repository.refresh()
        advanceUntilIdle()
        assertEquals(emptyList<LaunchableApp>(), repository.apps.value)
    }

    @Test
    fun slowOlderQueryDoesNotOverwriteNewerOne() {
        val release = CountDownLatch(1)
        val source = ScriptedSource(
            listOf(
                { release.await(); listOf(app("old")) },
                { listOf(app("new")) },
            ),
        )
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val repository = AppRepository(source, scope, Dispatchers.IO)

        repository.refresh()
        Thread.sleep(200)
        repository.refresh()
        awaitTrue { repository.apps.value?.map { it.packageName } == listOf("new") }
        release.countDown()
        Thread.sleep(300)

        assertEquals(listOf("new"), repository.apps.value.orEmpty().map { it.packageName })
        scope.cancel()
    }

    @Test
    fun throwingSourceKeepsPreviousList() = runTest {
        val source = ScriptedSource(
            listOf(
                { listOf(app("a")) },
                { throw IllegalStateException("package manager died") },
            ),
        )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val uncaught = mutableListOf<Throwable>()
        val scope = CoroutineScope(dispatcher + CoroutineExceptionHandler { _, e -> uncaught += e })
        val repository = AppRepository(source, scope, dispatcher)

        repository.refresh()
        advanceUntilIdle()
        repository.refresh()
        advanceUntilIdle()

        assertEquals(emptyList<Throwable>(), uncaught)
        assertEquals(listOf("a"), repository.apps.value.orEmpty().map { it.packageName })
    }

    private fun awaitTrue(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) Thread.sleep(20)
        assertTrue(condition())
    }
}
